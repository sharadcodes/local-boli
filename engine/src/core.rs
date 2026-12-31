//! Recognition without any Android types, so it can be tested on a desktop (see examples/transcribe.rs).
//!
//! Two engines sit behind [`Recognizer`], chosen by the model file:
//! - `.tzf`: tinyasr, ~35 MB language packs that show text while the user speaks;
//! - `.gguf`: transcribe.cpp, the engine and model files Handy uses.
use std::sync::Arc;
use tinyasr::{lid, Event, Models, Options, Transcription, Word, DEFAULT_BEAM, DEFAULT_CONTEXT_SCORE};
use transcribe_cpp as gg;

const RATE: usize = 16_000;

enum Engine {
    Tiny(Arc<Models>),
    Gguf { model: gg::Model, threads: i32 },
}

pub struct Recognizer(Engine);

fn err(e: impl ToString) -> String {
    e.to_string()
}

fn session(model: &gg::Model, threads: i32) -> Result<gg::Session, String> {
    model.session_with(&gg::SessionOptions { n_threads: threads, ..Default::default() }).map_err(err)
}

/// The model's own code for `lang` ("en" finds "en-US"), or None when the model does not list it.
fn model_lang(langs: &[String], lang: &str) -> Option<String> {
    let base = |c: &str| c.split(['-', '_']).next().unwrap_or("").to_ascii_lowercase();
    langs.iter().find(|l| l.eq_ignore_ascii_case(lang)).or_else(|| langs.iter().find(|l| base(l) == base(lang))).cloned()
}

fn run_options(model: &gg::Model, lang: &str, phrases: &[&str]) -> Result<gg::RunOptions, String> {
    let caps = model.capabilities().map_err(err)?;
    let mut o = gg::RunOptions { timestamps: gg::TimestampKind::None, ..Default::default() };
    if !lang.is_empty() && !caps.languages.is_empty() {
        o.language = model_lang(&caps.languages, lang);
        if o.language.is_none() && !caps.supports_language_detect {
            return Err(format!("this model does not know the language \"{lang}\""));
        }
    }
    if !phrases.is_empty() {
        if model.supports(gg::Feature::Vocabulary) {
            o.vocabulary = phrases.iter().map(|p| p.to_string()).collect();
        } else if model.supports(gg::Feature::InitialPrompt) {
            o.family = Some(gg::RunExtension::Whisper(gg::WhisperRunOptions { initial_prompt: Some(phrases.join(", ")), ..Default::default() }));
        }
    }
    Ok(o)
}

/// Cuts `pcm` into pieces of at most `max` samples, each at the quietest moment of its last third.
pub fn split_quiet(pcm: &[f32], max: usize) -> Vec<&[f32]> {
    const STEP: usize = RATE / 10;
    let (mut out, mut rest) = (vec![], pcm);
    while rest.len() > max.max(3 * STEP) {
        let from = max.max(3 * STEP) * 2 / 3;
        let energy = |i: usize| rest[i..i + STEP].iter().map(|x| x * x).sum::<f32>();
        let cut = (from..max.max(3 * STEP) - STEP + 1).step_by(STEP).min_by(|&a, &b| energy(a).total_cmp(&energy(b))).unwrap_or(from) + STEP / 2;
        let (a, b) = rest.split_at(cut);
        out.push(a);
        rest = b;
    }
    out.push(rest);
    out
}

impl Recognizer {
    /// `vad` and `para` are only used by tinyasr.
    pub fn load(model: &str, vad: &str, para: Option<&str>, threads: usize) -> Result<Self, String> {
        if model.ends_with(".gguf") {
            return Ok(Self(Engine::Gguf { model: gg::Model::load(model).map_err(err)?, threads: threads as i32 }));
        }
        let mut m = Models::load_file(model, vad)?;
        m.set_para_file(para.map(std::path::Path::new))?;
        m.set_threads(threads);
        Ok(Self(Engine::Tiny(Arc::new(m))))
    }

    pub fn languages(&self) -> Vec<String> {
        match &self.0 {
            Engine::Tiny(m) => m.langs().iter().map(|l| l.to_string()).collect(),
            Engine::Gguf { model, .. } => model.capabilities().map(|c| c.languages).unwrap_or_default(),
        }
    }

    pub fn can_stream(&self) -> bool {
        match &self.0 {
            Engine::Tiny(_) => true,
            Engine::Gguf { model, .. } => model.capabilities().is_ok_and(|c| c.supports_streaming),
        }
    }

    /// Recognizes a finished recording with full context.
    pub fn transcribe(&self, pcm: &[f32], lang: &str, phrases: &[&str]) -> Result<String, String> {
        match &self.0 {
            Engine::Tiny(m) => {
                let mut t = Transcription::new(m, lang, DEFAULT_BEAM)?;
                if !phrases.is_empty() {
                    t.set_context_phrases(phrases, DEFAULT_CONTEXT_SCORE);
                }
                t.push(pcm);
                t.finish();
                Ok(join(&t.flatten().collect::<Vec<_>>()))
            }
            Engine::Gguf { model, threads } => {
                let options = run_options(model, lang, phrases)?;
                let mut s = session(model, *threads)?;
                let max_ms = model.capabilities().map_err(err)?.max_audio_ms;
                let max = if max_ms > 0 { max_ms as usize * RATE / 1000 } else { usize::MAX };
                let mut parts = vec![];
                for piece in split_quiet(pcm, max) {
                    match s.run(piece, &options) {
                        Ok(t) => parts.push(t.text.trim().to_string()),
                        Err(gg::Error::InputTooShort { .. }) => {}
                        // text cut at the model's limit is still worth keeping
                        Err(e) => match e.partial().map(|t| t.text.trim().to_string()) {
                            Some(t) if !t.is_empty() => parts.push(t),
                            _ => return Err(err(e)),
                        },
                    }
                }
                parts.retain(|p| !p.is_empty());
                Ok(parts.join(" "))
            }
        }
    }
}

struct TinyLive {
    // Declared first, so it is dropped before the models it borrows.
    session: tinyasr::Session<'static>,
    _models: Arc<Models>,
    committed: Vec<Word>,
    open: Vec<Word>,
}

/// Owns the session that a live stream borrows.
struct SessionBox(*mut gg::Session);
impl Drop for SessionBox {
    fn drop(&mut self) {
        // SAFETY: made by Box::into_raw in Live::new, freed only here.
        drop(unsafe { Box::from_raw(self.0) });
    }
}

enum LiveKind {
    Tiny(TinyLive),
    /// The stream comes first, so it is dropped before the session it borrows.
    Gguf(gg::Stream<'static>, #[allow(dead_code)] SessionBox),
}

/// A live recognition: text appears while the user speaks.
pub struct Live(LiveKind);

impl Live {
    pub fn new(r: &Recognizer, lang: &str, low_cpu: bool, phrases: &[&str]) -> Result<Self, String> {
        match &r.0 {
            Engine::Tiny(models) => {
                let models = models.clone();
                // SAFETY: the Arc kept in the same struct outlives the session, and its contents never move.
                let m: &'static Models = unsafe { &*Arc::as_ptr(&models) };
                let start = std::time::Instant::now();
                let opt = Options { clock: Some(Box::new(move || start.elapsed().as_secs_f64())), low_cpu, ..Default::default() };
                let mut session = tinyasr::Session::new(m, lang, opt)?;
                if !phrases.is_empty() {
                    session.set_context_phrases(phrases, DEFAULT_CONTEXT_SCORE);
                }
                Ok(Self(LiveKind::Tiny(TinyLive { session, _models: models, committed: vec![], open: vec![] })))
            }
            Engine::Gguf { model, threads } => {
                let options = run_options(model, lang, phrases)?;
                let owner = SessionBox(Box::into_raw(Box::new(session(model, *threads)?)));
                // SAFETY: the box is freed by `owner`, which is dropped after the stream.
                let s: &'static mut gg::Session = unsafe { &mut *owner.0 };
                let stream = s.stream(&options, &Default::default()).map_err(err)?;
                Ok(Self(LiveKind::Gguf(stream, owner)))
            }
        }
    }

    /// All text so far, including words that may still change.
    pub fn push(&mut self, pcm: &[f32]) -> Result<String, String> {
        match &mut self.0 {
            LiveKind::Tiny(t) => {
                let e = t.session.push(pcm);
                t.apply(e);
                let mut all = t.committed.clone();
                all.extend(t.open.iter().cloned());
                Ok(join(&all))
            }
            LiveKind::Gguf(g, _) => {
                g.feed(pcm).map_err(err)?;
                Ok(g.text().display().trim().to_string())
            }
        }
    }

    pub fn finish(&mut self) -> Result<String, String> {
        match &mut self.0 {
            LiveKind::Tiny(t) => {
                let e = t.session.finish();
                t.apply(e);
                Ok(join(&t.committed))
            }
            LiveKind::Gguf(g, _) => {
                g.finalize().map_err(err)?;
                Ok(g.text().display().trim().to_string())
            }
        }
    }
}

impl TinyLive {
    fn apply(&mut self, events: Vec<Event>) {
        for e in events {
            match e {
                Event::Commit(w) => {
                    self.committed.extend(w);
                    self.open.clear();
                }
                Event::Replace(w) => {
                    self.committed = w;
                    self.open.clear();
                }
                Event::Partial { open, tail } => {
                    self.open = open;
                    self.open.extend(tail);
                }
                Event::Eou { .. } => {}
            }
        }
    }
}

/// Spoken language detection (tinylid), used for every engine.
pub struct Detector(lid::Model);

impl Detector {
    pub fn load(model: &str, vad: &str, threads: usize) -> Result<Self, String> {
        let mut m = lid::Model::from_file(model)?;
        m.set_vad(&std::fs::read(vad).map_err(err)?)?;
        m.set_threads(threads);
        Ok(Self(m))
    }

    /// The likeliest of `candidates`, or None when nobody speaks.
    pub fn detect(&self, pcm: &[f32], candidates: &[&str]) -> Option<(String, f32)> {
        self.0.detect(pcm, candidates)
    }
}

/// Words to text. Line breaks arrive as words of their own; no space may follow them.
pub fn join(words: &[Word]) -> String {
    let mut out = String::new();
    for w in words {
        if !(w.join || out.is_empty() || out.ends_with('\n')) {
            out.push(' ');
        }
        out.push_str(&w.text);
    }
    out.trim().to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn w(t: &str, join: bool) -> Word {
        Word { text: t.into(), start: 0.0, end: 0.0, join }
    }

    #[test]
    fn joins_words_and_breaks() {
        assert_eq!(join(&[w("Hello,", false), w("world.", false), w("\n\n", true), w("Next", false), w("one.", false)]), "Hello, world.\n\nNext one.");
        assert_eq!(join(&[w("你", false), w("好", true)]), "你好");
        assert_eq!(join(&[]), "");
    }

    #[test]
    fn splits_at_the_quietest_moment() {
        let mut pcm = vec![0.5f32; RATE * 25];
        pcm[RATE * 9..RATE * 9 + RATE / 5].fill(0.0);
        let parts = split_quiet(&pcm, RATE * 10);
        assert_eq!(parts.iter().map(|p| p.len()).sum::<usize>(), pcm.len());
        assert!(parts.iter().all(|p| p.len() <= RATE * 10));
        assert!((RATE * 9..RATE * 9 + RATE / 5).contains(&parts[0].len()));
        assert_eq!(split_quiet(&pcm, usize::MAX).len(), 1);
    }

    #[test]
    fn finds_the_models_code_for_a_language() {
        let l: Vec<String> = ["en-US", "hi", "zh"].map(String::from).to_vec();
        assert_eq!(model_lang(&l, "en"), Some("en-US".into()));
        assert_eq!(model_lang(&l, "hi"), Some("hi".into()));
        assert_eq!(model_lang(&l, "fr"), None);
    }
}
