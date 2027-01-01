package `in`.sharadraj.localboli.ai

/**
 * A language a text may be in, with a corrected and a polished sentence. Small models follow the language of their
 * examples more than any instruction, and would otherwise answer a Spanish text in English.
 */
internal enum class Tongue(val title: String, val fixed: Pair<String, String>, val polished: Pair<String, String>, common: String = "") {
    English(
        "English", "wat time dose the shop close tommorow" to "What time does the shop close tomorrow?",
        "send me the report by tonight or the boss gets mad" to "Please send me the report by tonight, as the boss is waiting for it.",
        "the and you is are to of it that for have not with this i me my we was were will your can what",
    ),
    Hindi(
        "Hindi, in Devanagari letters", "यार मे आज लेट हो जाउगा खाना खा लेना" to "यार, मैं आज लेट हो जाऊँगा, खाना खा लेना।",
        "कल मीटिंग हे या नही मुझे बता देना" to "कृपया मुझे बता दीजिए कि कल मीटिंग है या नहीं।",
    ),
    Hinglish(
        "Hinglish, which is Hindi in Latin letters", "mai aaj late ho jaunga khana kha lena" to "Main aaj late ho jaunga, khana kha lena.",
        "kal meeting hai ya nahi bata dena" to "Kripya bata dijiye ki kal meeting hai ya nahi.",
        "hai nahi kya ka ki ko main mai mein tum aap bhai yaar aaj kal mujhe kar raha rahi hoon hu ho se bhi aur toh",
    ),
    Spanish(
        "Spanish", "hola no se si puedo ir mañana te aviso" to "Hola, no sé si puedo ir mañana, te aviso.",
        "mándame el informe hoy que el jefe se enfada" to "Por favor, envíame el informe hoy, ya que el jefe lo está esperando.",
        "el los las que y es está esta un una por para con no te me mi voy hoy mañana pero muy en la lo se del",
    ),
    Portuguese(
        "Portuguese", "oi amanha nao sei se posso ir te aviso" to "Oi, amanhã não sei se posso ir, te aviso.",
        "me manda o relatório hoje senão o chefe fica bravo" to "Por favor, envie-me o relatório hoje, pois o chefe está esperando por ele.",
        "o os as que e é está um uma por para com não nao te me meu minha vou hoje amanhã mas muito em do da você vc oi",
    ),
    French(
        "French", "je sais pas si je peut venir demain je te dit" to "Je ne sais pas si je peux venir demain, je te dis.",
        "envoie le rapport ce soir sinon le chef va râler" to "Merci de m'envoyer le rapport ce soir, car le responsable l'attend.",
        "le les et est un une pour avec pas ne je tu il nous vous ce mon ma demain mais très dans la que de du suis ai",
    ),
    German(
        "German", "ich weis nicht ob ich morgen komen kann" to "Ich weiß nicht, ob ich morgen kommen kann.",
        "schick mir den bericht heute noch sonst wird der chef sauer" to "Bitte schicken Sie mir den Bericht noch heute, da der Chef darauf wartet.",
        "der die das und ist ein eine nicht ich du wir mir mich für mit zu auf heute morgen aber noch wird kann den es von",
    ),
    Russian(
        "Russian", "превет ты где щас" to "Привет, ты где сейчас?",
        "скинь отчёт до вечера а то шеф злится" to "Пришлите, пожалуйста, отчёт до вечера: руководитель его ждёт.",
    );

    private val words = common.split(' ').toSet()

    companion object {
        /** Null when it cannot tell. */
        fun of(text: String): Tongue? {
            val letters = text.filter(Char::isLetter)
            if (letters.count { it in '\u0900'..'\u097F' } > letters.length / 3) return Hindi
            if (letters.count { it in '\u0400'..'\u04FF' } > letters.length / 2) return Russian
            val said = text.lowercase().split(Regex("[^\\p{L}]+"))
            val hits = entries.map { t -> t to said.count { it.isNotEmpty() && it in t.words } }.sortedByDescending { it.second }
            return hits[0].first.takeIf { hits[0].second > hits[1].second }
        }
    }
}
