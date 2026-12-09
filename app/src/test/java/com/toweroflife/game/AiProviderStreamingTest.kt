package com.toweroflife.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiProviderStreamingTest {
    @Test fun exposesNarrativeBeforeTheJsonResponseIsComplete() {
        val partial = """{"narrative":"Ты подходишь к воротам"""
        assertEquals("Ты подходишь к воротам", extractNarrativePrefix(partial))
    }

    @Test fun decodesJsonEscapesInNarrative() {
        val json = """{"outcome":"success","narrative":"Он сказал: \"стой\"\\nДверь закрылась: \\u0417\\u0430\\u043a\\u0440\\u044b\\u0442\\u043e"}"""
        assertEquals("Он сказал: \"стой\"\nДверь закрылась: Закрыто", extractNarrativePrefix(json))
    }

    @Test fun returnsNullUntilNarrativeFieldBegins() {
        assertNull(extractNarrativePrefix("""{"outcome":"success","narr"""))
    }

    @Test fun keepsAlreadyDecodedTextWhenTheNextEscapeIsIncomplete() {
        val partial = """{"narrative":"Часть текста""" + "\\"
        assertEquals("Часть текста", extractNarrativePrefix(partial))
    }
}
