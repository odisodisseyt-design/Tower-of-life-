package com.toweroflife.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProviderStreamingTest {
    @Test fun providesExactIdsForOnlyDirectlyReachableLocations() {
        val exits = formatReachableExits(
            listOf("ravenholm_gate", "market_square", "missing_location"),
            mapOf("ravenholm_gate" to "Ворота Равенхольма", "market_square" to "Рыночная площадь")
        )
        assertEquals("ravenholm_gate — Ворота Равенхольма; market_square — Рыночная площадь", exits)
    }

    @Test fun doesNotInventReachableExitsWhenNoneAreKnown() {
        assertEquals("", formatReachableExits(emptyList(), mapOf("ravenholm_gate" to "Ворота")))
    }

    @Test fun exposesNarrativeBeforeTheJsonResponseIsComplete() {
        val partial = """{"narrative":"Ты подходишь к воротам"""
        assertEquals("Ты подходишь к воротам", extractNarrativePrefix(partial))
    }

    @Test fun decodesJsonEscapesInNarrative() {
        val json = """{"outcome":"success","narrative":"Он сказал: \"стой\"\nДверь закрылась: \u0417\u0430\u043a\u0440\u044b\u0442\u043e"}"""
        assertEquals("Он сказал: \"стой\"\nДверь закрылась: Закрыто", extractNarrativePrefix(json))
    }

    @Test fun returnsNullUntilNarrativeFieldBegins() {
        assertNull(extractNarrativePrefix("""{"outcome":"success","narr"""))
    }

    @Test fun keepsAlreadyDecodedTextWhenTheNextEscapeIsIncomplete() {
        val partial = """{"narrative":"Часть текста""" + "\\"
        assertEquals("Часть текста", extractNarrativePrefix(partial))
    }
    @Test fun includesOlderPersonalNpcHistoryBeyondTheRecentJournalWindow() {
        val oldDialogue = JournalEntry("old-irina", "Разговор: Ирина", "Ирина помнит прежнюю встречу.", 1L)
        val recent = (1..40).map { index ->
            JournalEntry("event-$index", "Событие", "Событие $index", index.toLong() + 1L)
        }
        val selected = selectJournalContext(listOf(oldDialogue) + recent, "Ирина")
        assertTrue(selected.any { it.id == "old-irina" })
        assertTrue(selected.any { it.id == "event-40" })
        assertTrue(selected.indexOfFirst { it.id == "old-irina" } < selected.indexOfFirst { it.id == "event-40" })
    }

    @Test fun generalGameMasterContextKeepsOnlyRecentJournalEntries() {
        val journal = (1..40).map { index ->
            JournalEntry("event-$index", "Событие", "Событие $index", index.toLong())
        }
        val selected = selectJournalContext(journal, null)
        assertEquals(35, selected.size)
        assertEquals("event-6", selected.first().id)
        assertEquals("event-40", selected.last().id)
    }

}
