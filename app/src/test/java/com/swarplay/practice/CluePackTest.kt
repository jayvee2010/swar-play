package com.swarplay.practice

import org.junit.Assert.*
import org.junit.Test

class CluePackTest {
    private val valid = """{"source":"generated","scissorsEn":"Use these to cut paper.","scissorsHi":"इससे कागज़ काटते हैं।","bookEn":"Turn the pages to read.","bookHi":"इसके पन्ने पलटते हैं।"}"""

    @Test fun bothWordsAndLanguagesAreMappedLocally() {
        for (origin in listOf("generated","cached")) {
            val pack = CluePack.parse(valid.replace("generated",origin))!!
            assertEquals(origin,pack.source)
            assertEquals("Use these to cut paper.",pack.hint(Word.SCISSORS,false))
            assertEquals("इससे कागज़ काटते हैं।",pack.hint(Word.SCISSORS,true))
            assertEquals("Turn the pages to read.",pack.hint(Word.BOOK,false))
            assertEquals("इसके पन्ने पलटते हैं।",pack.hint(Word.BOOK,true))
        }
    }

    @Test fun brokenOrUntrustedPacksCannotReplaceBuiltins() {
        for (raw in listOf("", "[]", valid.repeat(30), valid.dropLast(1),
            valid.replace("generated","local"),valid.replace("bookEn","scissorsEn"),
            valid.replace("इससे","Scissors"), valid.replace("पन्ने","किताब"),
            valid.replace("paper","<html>"),valid.replace("paper","swipe"),
            valid.replace("paper","password"),valid.replace("paper","too ".repeat(14)),
            valid.replace("paper","scissors"),valid.replace("bookEn","apiKey"))) {
            assertNull(CluePack.parse(raw))
        }
    }
    @Test fun refusesNonHttpsAndEmbeddedCredentials() {
        for (endpoint in listOf("http://localhost","https://name:pass@example.org","")) {
            assertNull(ClueDownload().fetch(endpoint))
        }
    }
}
