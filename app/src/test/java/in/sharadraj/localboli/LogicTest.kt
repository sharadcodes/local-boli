package `in`.sharadraj.localboli

import `in`.sharadraj.localboli.service.isPassword
import `in`.sharadraj.localboli.service.landed
import `in`.sharadraj.localboli.ai.AiClient
import `in`.sharadraj.localboli.ai.AiConfig
import `in`.sharadraj.localboli.ai.Prompts
import `in`.sharadraj.localboli.ai.Styles
import `in`.sharadraj.localboli.ai.Where
import `in`.sharadraj.localboli.ai.Tongue
import `in`.sharadraj.localboli.ai.LocalModels
import `in`.sharadraj.localboli.data.DictionaryWord
import `in`.sharadraj.localboli.data.Snippet
import `in`.sharadraj.localboli.engine.Catalog
import `in`.sharadraj.localboli.engine.libraryFor
import `in`.sharadraj.localboli.text.TextPipeline
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import kotlin.concurrent.thread

class LogicTest {
    @Test fun `the published update file can be read`() {
        val f = UpdateFile.parse(File("../update.json").readText())
        val (major, minor, patch) = f.versionName.split(".").map(String::toInt)
        assertEquals(major * 10000 + minor * 100 + patch, f.versionCode)
        f.message?.let { m ->
            assertTrue("The message needs an English text", !m.text["en"].isNullOrBlank())
            assertTrue("The message is too long for a notification", m.text.values.all { it.length <= 200 })
            assertTrue("The link must start with https://", m.url.isEmpty() || m.url.startsWith("https://"))
        }
    }

    @Test fun `messages come in the reader's language`() {
        val f = UpdateFile.parse("""{"versionCode":101,"versionName":"0.1.1","later":1,"message":{"id":3,"text":{"en":"Hi","hi":"नमस्ते"}}}""")
        assertEquals("नमस्ते", f.message?.textFor("hi"))
        assertEquals("Hi", f.message?.textFor("fr"))
        assertEquals(null, UpdateFile.parse("""{"versionCode":1,"versionName":"0.0.1","message":null}""").message)
    }

    @Test fun `notices when text did not arrive`() {
        assertTrue(landed("", "Hello there.", "Hello there."))
        assertTrue(landed("Ok.", "Ok. Ok.", "Ok."))
        assertTrue(landed("a", "a one\u00a0two  three", "one two\nthree"))
        assertTrue(landed(null, "x".repeat(260) + " the very end of it", "the very end of it"))
        assertFalse(landed("Ok.", "Ok.", "Ok.")) // it was there before
        assertFalse(landed("", "", "Hello"))
        assertFalse(landed("", "Hel", "Hello"))
        assertFalse(landed("", null, "Hello"))
    }

    @Test fun `knows password fields`() {
        for (type in listOf(0x81, 0x91, 0xe1, 0x12, 0x81 or 0x80000)) assertTrue(isPassword(type))
        for (type in listOf(0, 0x1, 0x21, 0x2, 0x3)) assertFalse(isPassword(type))
    }

    @Test fun `removes fillers and repairs what is left`() {
        assertEquals("So I think, we should go.", TextPipeline.removeFillers("Um, so I think, uh, we should go."))
        assertEquals("I like this.", TextPipeline.removeFillers("I uh like this."))
        assertEquals("Is it?", TextPipeline.removeFillers("Is it, um?"))
        assertEquals("", TextPipeline.removeFillers("Um."))
    }

    @Test fun `leaves real words alone`() {
        for (t in listOf("The umbrella and the drum.", "Er kommt um acht Uhr nach Hause.", "Hum a tune for me.", "मैं घर जा रहा हूँ।", "Um dia eu vou viajar para o Brasil."))
            assertEquals(t, TextPipeline.removeFillers(t))
    }

    @Test fun `turns spoken line breaks into real ones`() {
        assertEquals("Dear Sam\nThank you.", TextPipeline.lineBreaks("Dear Sam, new line, thank you."))
        assertEquals("First part.\n\nSecond part.", TextPipeline.lineBreaks("First part. New paragraph. Second part."))
        assertEquals("We opened a new line of shoes.", TextPipeline.lineBreaks("We opened a new line of shoes."))
        assertEquals("Renew lines.", TextPipeline.lineBreaks("Renew lines."))
    }

    @Test fun `writes dictionary words the user's way`() {
        val words = listOf(DictionaryWord("Sharad", "sherad, shared raj"), DictionaryWord("GitHub"))
        assertEquals("Sharad uses GitHub.", TextPipeline.correct("sherad uses github.", words))
        assertEquals("Ask Sharad.", TextPipeline.correct("Ask shared Raj.", words))
        assertEquals("githubber", TextPipeline.correct("githubber", words))
        assertEquals("costs \$5", TextPipeline.correct("costs five", listOf(DictionaryWord("\$5", "five"))))
    }

    @Test fun `expands snippets`() {
        val s = listOf(Snippet("my email", "me@example.com"), Snippet("my email signature", "Best,\nMe"))
        assertEquals("me@example.com", TextPipeline.expand("My email.", s))
        assertEquals("Best,\nMe", TextPipeline.expand("My email signature!", s))
        assertEquals("Write to me@example.com, please.", TextPipeline.expand("Write to my email, please.", s))
        assertEquals("my emails", TextPipeline.expand("my emails", s))
    }

    @Test fun `fits text to the place it lands in`() {
        assertEquals(" there", TextPipeline.fit("there", "Hello"))
        assertEquals("there", TextPipeline.fit("there", "Hello "))
        assertEquals("there", TextPipeline.fit("there", ""))
        assertEquals("there", TextPipeline.fit("there", "("))
        assertEquals("好", TextPipeline.fit("好", "你"))
        assertEquals(" घर", TextPipeline.fit("घर", "मेरा"))
    }

    private val catalog = Catalog.parse(File("src/main/assets/catalog.json").readText())

    @Test fun `picks few packs for the wanted languages`() {
        fun packs(vararg l: String) = catalog.packsFor(l.toList()) { it.id == "en-ru-uk" }.map { it.id }
        assertEquals(listOf("en-ru-uk"), packs("en"))
        assertEquals(setOf("en-ru-uk", "hi-mr-ur"), packs("en", "hi").toSet())
        assertEquals(listOf("en-es-it-pt"), packs("en", "es"))
        assertEquals(listOf("bn"), packs("bn"))
        for (l in catalog.languages) assertTrue(l, catalog.packsFor(listOf(l)) { false }.single().languages.contains(l))
    }

    @Test fun `catalog entries are complete`() {
        for (d in catalog.packs.map { it.download } + catalog.models.map { it.download }) {
            assertTrue(d.file, d.url.startsWith("https://") && d.sha256.length == 64 && d.size > 1_000_000)
        }
    }

    @Test fun `chooses the library the processor can run`() {
        assertEquals("localboli", libraryFor(setOf("fp", "asimd")))
        assertEquals("localboli_dotprod", libraryFor(setOf("asimd", "asimddp", "asimdhp", "fphp")))
        assertEquals("localboli_i8mm", libraryFor(setOf("asimd", "asimddp", "asimdhp", "fphp", "i8mm")))
        assertEquals("localboli", libraryFor(emptySet()))
    }

    @Test fun `builds endpoints and refuses open http`() {
        assertEquals("https://api.openai.com/v1/chat/completions", AiClient.endpoint(" https://api.openai.com/v1/ ", "chat/completions").toString())
        assertEquals("https://x.dev/v1/models", AiClient.endpoint("x.dev/v1/chat/completions", "models").toString())
        assertEquals("http://192.168.1.4:11434/v1/models", AiClient.endpoint("http://192.168.1.4:11434/v1", "models").toString())
        assertThrows(IOException::class.java) { AiClient.endpoint("http://example.com/v1", "models") }
        assertThrows(IOException::class.java) { AiClient.endpoint("http://10.example.com/v1", "models") }
        assertThrows(IOException::class.java) { AiClient.endpoint("", "models") }
        assertFalse(AiClient.isLocal("172.32.0.1"))
    }

    @Test fun `remembers a style for each app`() {
        val c = AiConfig(enabled = true, url = "x", model = "y")
        assertEquals("clean", c.styleFor("a")?.id)
        val d = c.next("a")
        assertEquals("formal", d.styleFor("a")?.id)
        assertEquals("clean", d.styleFor("b")?.id)
        var e = c
        repeat(Styles.builtIn.size) { e = e.next("a") }
        assertEquals(null, e.styleFor("a"))
        assertEquals("clean", e.next("a").styleFor("a")?.id)
    }

    @Test fun `strips what models add around the text`() {
        assertEquals("Hi", Prompts.unwrap("<think>hm\nwell</think>\n<dictation>\nHi\n</dictation>"))
    }

    @Test fun `is ready only with what the chosen place needs`() {
        val online = AiConfig(enabled = true, where = Where.Online, url = "x", model = "y")
        assertTrue(online.ready(emptySet()))
        assertFalse(online.copy(enabled = false).ready(emptySet()))
        assertFalse(online.copy(url = "").ready(emptySet()))
        val m = LocalModels.all.first()
        val phone = online.copy(where = Where.Phone, localModel = m.id)
        assertFalse(phone.ready(emptySet()))
        assertTrue(phone.ready(setOf(m.file)))
        assertFalse(phone.copy(localModel = "").ready(setOf(m.file)))
    }

    @Test fun `tells the language of a short text`() {
        val said = mapOf(
            "me and him was going to the store" to Tongue.English, "ये फाइल कहा हे" to Tongue.Hindi,
            "bhai aaj nahi aa paunga bacha bimar hai" to Tongue.Hinglish, "oye no voy a poder ir hoy, el niño esta malo" to Tongue.Spanish,
            "oi nao vou consegui ir hoje, minha filha ta doente" to Tongue.Portuguese, "salu je peut pas venir se soir" to Tongue.French,
            "kanst du mir bite die datei schiken" to Tongue.German, "я сегодня не смогу" to Tongue.Russian, "ok" to null, "" to null, "123 😀" to null,
        )
        for ((text, tongue) in said) assertEquals(text, tongue, Tongue.of(text))
    }

    @Test fun `keeps the language unless asked to translate`() {
        val q = Prompts.improve("salu je peut pas venir", Prompts.FIX)
        assertTrue("Answer in French" in q.user && q.examples.all { "French" in it.first })
        assertFalse("Answer in" in Prompts.improve("salu je peut pas venir", Styles.builtIn.first { it.id == "english" }).user)
        assertFalse("Answer in" in Prompts.change("the meeting is at five", "translate to German").user)
        assertTrue("Answer in English" in Prompts.change("the meeting is at five", "make it shorter").user)
    }

    /** One real round trip over a socket. */
    @Test fun `talks to an OpenAI-compatible server`() {
        val server = ServerSocket(0)
        var request = ""
        thread {
            repeat(2) { round ->
                server.accept().use { s ->
                    val i = s.getInputStream().bufferedReader()
                    val head = generateSequence { i.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val n = head.first { it.startsWith("Content-Length", true) }.substringAfter(':').trim().toInt()
                    val body = CharArray(n).also { var at = 0; while (at < n) at += i.read(it, at, n - at) }
                    if (round == 0) request = (head + String(body)).joinToString("\n")
                    val answer = if (round == 0) """{"choices":[{"message":{"content":"Hello, Sam."}}]}""" else """{"error":{"message":"bad"}}"""
                    s.getOutputStream().write("HTTP/1.1 ${if (round == 0) "200 OK" else "401 No"}\r\nContent-Length: ${answer.length}\r\nConnection: close\r\n\r\n$answer".toByteArray())
                }
            }
        }
        val config = AiConfig(enabled = true, url = "http://127.0.0.1:${server.localPort}/v1", model = "tiny")
        val client = AiClient { "k3y" }
        assertEquals("Hello, Sam.", runBlocking { client.complete(config, "system", Prompts.dictation("hello sam")) })
        assertTrue(request, request.startsWith("POST /v1/chat/completions") && "Bearer k3y" in request && "\"model\":\"tiny\"" in request)
        assertEquals(R.string.error_ai_key, assertThrows(Problem::class.java) { runBlocking { client.complete(config, "s", "u") } }.id)
        server.close()
    }
}
