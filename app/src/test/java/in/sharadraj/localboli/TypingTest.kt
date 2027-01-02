package `in`.sharadraj.localboli

import `in`.sharadraj.localboli.data.Clips
import `in`.sharadraj.localboli.service.Layout
import `in`.sharadraj.localboli.data.DictionaryWord
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.text.Hinglish
import `in`.sharadraj.localboli.text.Romanizer
import `in`.sharadraj.localboli.text.TextPipeline
import `in`.sharadraj.localboli.text.Next
import `in`.sharadraj.localboli.text.Typist
import `in`.sharadraj.localboli.text.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class TypingTest {
    private fun lines(file: String) = File("src/main/assets/$file").readLines()
    private val hinglish by lazy { lines("words/en.txt").take(8000).map { it.lowercase() }.toSet().let { en -> Hinglish(lines("words/hi-latn.txt"), lines("words/hi.txt")) { it in en } } }

    private fun typist(language: String, indian: Boolean = false) = Typist(
        Words(lines("words/$language.txt"), Locale.forLanguageTag(language)), Next(File("src/main/assets/next/$language.bin").readBytes()),
        if (language == "hi") emptySet() else lines("known/$language.txt").toSet(), Layout.of(listOf(language))[0].places(), if (indian) hinglish else null, language != "de",
    )

    @Test fun mendsClearSlips() {
        val en = typist("en")
        for ((typed, meant) in listOf("teh" to "the", "recieve" to "receive", "dont" to "don't", "im" to "I'm", "i" to "I", "Becuase" to "Because", "tomorow" to "tomorrow"))
            assertEquals(meant, en.mend(typed, "", emptyList()))
        assertEquals("não", typist("pt").mend("nao", "", emptyList()))
        assertEquals("très", typist("fr").mend("tres", "", emptyList()))
    }

    @Test fun leavesTheRestAlone() {
        val en = typist("en", indian = true)
        for (w in listOf("its", "were", "ill", "lol", "gonna", "ok", "USA", "iPhone", "bhai", "nahi", "xqzt", "u")) assertNull(w, en.mend(w, "", emptyList()))
        assertNull(en.mend("teh", "", listOf("Teh")))
        // a name in the middle of a sentence
        assertNull(en.mend("Helo", "I met ", emptyList()))
        assertNull(typist("fr").mend("l'histoire", "", emptyList()))
    }

    @Test fun knowsWhatComesNext() {
        for (l in listOf("en", "hi", "es", "pt", "fr", "de", "ru")) {
            val t = typist(l)
            val first = lines("words/$l.txt")[20]
            assertTrue(l, t.next("$first ").isNotEmpty())
            assertTrue(l, t.next("$first. ").isEmpty())
            assertTrue(l, t.next(first).isEmpty())
        }
        assertEquals("you", typist("en").next("thank ").first())
    }

    @Test fun writesHindi() {
        val hi = typist("hi")
        fun write(s: String) = s.split(' ').fold("") { done, w -> done + hinglish.convert(w, hi.likely(done)).first() + " " }.trim()
        assertEquals("कैसे हो भाई", write("kaise ho bhai"))
        assertEquals("मुझे बहुत अच्छा लगा", write("mujhe bahut acha laga"))
        assertEquals("मैं कल ऑफिस नहीं आऊंगा", write("main kal office nahi aaunga"))
        assertTrue(hinglish.convert("42").isEmpty())
    }

    @Test fun goesBackByWords() {
        assertEquals(8, Words.back("one two three", 1))
        assertEquals(4, Words.back("one two three  ", 2))
        assertEquals(3, Words.back("one!", 1))
        assertEquals(0, Words.back("one", 9))
        assertEquals(4, Words.back("मैं नहीं", 1))
    }

    @Test fun keepsClipsForAnHour() {
        val file = File.createTempFile("clips", null).apply { delete() }
        var now = 1_000_000_000L
        val clips = Clips(file) { now }
        clips.add("one"); now++; clips.add("two"); now++; clips.add("one")
        assertEquals(listOf("one", "two"), clips.all.map { it.text })
        clips.pin(clips.all.last())
        assertEquals(listOf("two", "one"), Clips(file) { now }.all.map { it.text })
        now += 3_700_000
        assertEquals(listOf("two"), clips.all.map { it.text })
        clips.add("old", now - 4_000_000)
        assertEquals(1, clips.all.size)
        clips.deleteAll()
        assertTrue(!file.exists())
    }

    private val romanizer by lazy { Romanizer(lines("words/hi-write.txt")) }

    @Test fun writesHindiInLatinLetters() {
        assertEquals("Yaar kal ki meeting mein main thoda late ho jaunga, sharad ko bol dena ki presentation ready rakhe.",
            romanizer.write("यार कल की meeting में मैं थोड़ा late हो जाऊँगा, शरद को बोल देना कि presentation ready रखे."))
        assertEquals("Kya aap 5 baje office aa rahe hain? Haan.", romanizer.write("क्या आप ५ बजे ऑफिस आ रहे हैं? हाँ।"))
        assertEquals("Message nahi aaya", romanizer.write("मैसेज नहीं आया"))
        assertEquals("Hello there.", romanizer.write("Hello there."))
        assertEquals("Pooja aur Sharad", romanizer.write("पूजा और शरद", listOf("Pooja", "Sharad")))
        // nothing may be left in Hindi letters
        for (w in lines("words/hi.txt")) assertTrue(w, romanizer.write(w).none { it in '\u0900'..'\u097F' })
    }

    @Test fun mendsNamesThatWereHeardAlmostRight() {
        val names = listOf("Sharad", "Nabina", "Aishwarya", "Kubernetes", "Priyanka").map { DictionaryWord(it) }
        val english = lines("words/en.txt").mapTo(HashSet()) { it.lowercase() } + lines("known/en.txt")
        fun mend(t: String) = TextPipeline.names(t, names) { it in english }
        assertEquals("Please ask Sharad and Nabina to send it to Aishwarya.", mend("Please ask Sharadd and Nabeena to send it to Ashwaria."))
        assertEquals("Nabin and Sherry share a prize.", mend("Nabin and Sherry share a prize."))
        assertEquals("शरद", mend("शरद"))
        assertEquals("He was nabbing a shard.", mend("He was nabbing a shard."))
    }

    @Test fun remembersTheLettersForEachApp() {
        val s = Settings(languages = listOf("en", "hi"))
        assertEquals(false, s.latinHindiIn("notes"))
        val t = s.withOtherScript("chat")
        assertEquals(true, t.latinHindiIn("chat"))
        assertEquals(false, t.latinHindiIn("notes"))
        assertEquals(false, t.withOtherScript("chat").latinHindiIn("chat"))
        assertEquals(null, Settings(languages = listOf("en")).latinHindiIn("chat"))
    }
}
