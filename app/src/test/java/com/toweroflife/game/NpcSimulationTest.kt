package com.toweroflife.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NpcSimulationTest {
    @Test fun needsAccumulateDeterministicallyAcrossHalfHourTicks() {
        val npc = Npc(
            id = "test",
            name = "Тест",
            role = "Житель",
            locationId = "earth_street",
            description = "",
            greeting = ""
        )

        val advanced = NpcSimulation.advance(listOf(npc), WorldSeed.locations, 480, 540).single()

        assertEquals(2, advanced.needs.hunger)
        assertEquals(4, advanced.needs.thirst)
        assertEquals(2, advanced.needs.fatigue)
        assertEquals(0, advanced.needs.safety)
        assertEquals(2, advanced.needs.social)
    }

    @Test fun urgentNeedOverridesScheduleAndUsesAServiceAtCurrentLocation() {
        val npc = WorldSeed.npcs.first { it.id == "irina_earth" }.copy(
            needs = NpcNeeds(hunger = 80)
        )

        val advanced = NpcSimulation.advance(listOf(npc), WorldSeed.locations, 480, 510).single()

        assertEquals("earth_market", advanced.locationId)
        assertEquals(25, advanced.needs.hunger)
        assertEquals("need:hunger", advanced.currentGoalId)
        assertTrue(advanced.planActionIds.isEmpty())
    }

    @Test fun npcTravelsTowardNeedServiceOneConnectedStepAtATime() {
        val npc = WorldSeed.npcs.first { it.id == "pavel_earth" }.copy(
            needs = NpcNeeds(hunger = 80)
        )

        val advanced = NpcSimulation.advance(listOf(npc), WorldSeed.locations, 480, 510).single()

        assertEquals("earth_street", advanced.locationId)
        assertEquals("need:hunger", advanced.currentGoalId)
        assertEquals(
            listOf("move:earth_street->earth_market", "service:hunger:earth_market"),
            advanced.planActionIds
        )
        assertEquals(81, advanced.needs.hunger)
    }

    @Test fun socialNeedRoutesNpcTowardAnotherResidentAndIsSatisfiedThere() {
        val resident = Npc(
            id = "resident",
            name = "Житель",
            role = "Житель",
            locationId = "earth_market",
            description = "",
            greeting = ""
        )
        val lonely = Npc(
            id = "lonely",
            name = "Одинокий",
            role = "Житель",
            locationId = "earth_street",
            description = "",
            greeting = "",
            needs = NpcNeeds(social = 80)
        )

        val advanced = NpcSimulation.advance(listOf(lonely, resident), WorldSeed.locations, 480, 540)
        val moved = advanced.first { it.id == "lonely" }

        assertEquals("earth_market", moved.locationId)
        assertEquals(20, moved.needs.social)
        assertEquals("need:social", moved.currentGoalId)
    }

    @Test fun unreachableNeedServiceDoesNotTeleportNpc() {
        val isolated = Location(
            id = "isolated",
            name = "Изолированное место",
            region = "Тест",
            description = "",
            exits = emptyList()
        )
        val npc = Npc(
            id = "test",
            name = "Тест",
            role = "Житель",
            locationId = "isolated",
            description = "",
            greeting = "",
            needs = NpcNeeds(hunger = 90)
        )

        val advanced = NpcSimulation.advance(listOf(npc), listOf(isolated), 0, 30).single()

        assertEquals("isolated", advanced.locationId)
        assertEquals(91, advanced.needs.hunger)
        assertNull(advanced.currentGoalId)
    }
}
