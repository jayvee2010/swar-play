package com.swarplay.practice

import com.swarplay.core.MiniJson
import java.net.URL
import javax.net.ssl.HttpsURLConnection

enum class Word(val en: String, val hi: String, val initialEn: String, val initialHi: String) {
    SCISSORS("Scissors","कैंची","Sci…","कैं…"),
    BOOK("Book","किताब","B…","कि…")
}

data class CluePack(val source: String, val scissorsEn: String, val scissorsHi: String,
                    val bookEn: String, val bookHi: String) {
    fun hint(word: Word, hi: Boolean) = when(word) {
        Word.SCISSORS -> if (hi) scissorsHi else scissorsEn
        Word.BOOK -> if (hi) bookHi else bookEn
    }

    companion object {
        val builtin = CluePack("builtin","You use these to cut paper.","इससे कागज़ काटते हैं।",
            "You turn the pages to read.","इसके पन्ने पलटते हैं।")
        private val fields = setOf("source","scissorsEn","scissorsHi","bookEn","bookHi")
        private val forbidden = Regex("scissor|book|कैंच|किताब|पुस्तक|medicin|therapy|medical|treatment|dosage|swipe|click|password|दवा|इलाज|चिकित्सा|पासवर्ड|स्वाइप",RegexOption.IGNORE_CASE)

        fun parse(raw: String): CluePack? = runCatching {
            require(raw.length in 1..2048 && raw.count { it == ':' } == 5 &&
                raw.none { it in "[]\\" } && raw.count { it == '{' } == 1)
            val obj = MiniJson.parse(raw) as Map<*,*>
            require(obj.keys == fields && obj.values.toSet().size == fields.size)
            val source = obj["source"] as String
            require(source == "generated" || source == "cached")
            fun clue(key: String): String {
                val s = obj[key] as String
                val hi = key.endsWith("Hi")
                require(s.length in 3..120 && s == s.trim() && s.split(Regex(" +")).size in 2..12)
                require(!forbidden.containsMatchIn(s) && s.any { it.isLetter() })
                require(s.all { c -> c in " ,." || if (hi) c in '\u0900'..'\u0965'
                    else c in 'a'..'z' || c in 'A'..'Z' || c == '\'' })
                return s
            }
            CluePack(source,clue("scissorsEn"),clue("scissorsHi"),clue("bookEn"),clue("bookHi"))
        }.getOrNull()
    }
}

/** No credentials, prompts, user identifiers, selected word or session state cross this boundary. */
class ClueDownload {
    @Volatile private var active: HttpsURLConnection? = null
    @Volatile private var cancelled = false
    fun cancel() {
        cancelled = true
        active?.disconnect()
    }
    fun fetch(origin: String): String? = runCatching {
        val url = URL(origin + "/v1/card-packs/home")
        require(url.protocol == "https" && url.userInfo == null && url.host.isNotEmpty())
        val connection = url.openConnection() as HttpsURLConnection
        active = connection
        try {
            check(!cancelled)
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4000
            connection.readTimeout = 15000
            connection.useCaches = false
            connection.setRequestProperty("Accept","application/json")
            require(connection.responseCode == 200 &&
                connection.contentType?.substringBefore(';') == "application/json")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { input ->
                val buf = CharArray(2049)
                var n = 0
                while (n < buf.size && !cancelled) {
                    val count = input.read(buf,n,buf.size-n)
                    if (count < 0) break
                    n += count
                }
                check(!cancelled && n <= 2048)
                String(buf,0,n)
            }
        } finally {
            active = null
            connection.disconnect()
        }
    }.getOrNull()
}
