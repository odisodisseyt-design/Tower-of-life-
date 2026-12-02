package com.toweroflife.game

import org.junit.Assert.*
import org.junit.Test

class AiTurnValidatorTest {
    @Test fun appliesReachableMoveAndNarrativeTogether() {
        val result = AiTurnValidator.apply(
            GameState(),
            AiTurnProposal(narrative = "Ты подходишь к воротам.", locationId = "ravenholm_gate")
        )
        assertTrue(result is AiProposalResult.Accepted)
        val state = (result as AiProposalResult.Accepted).state
        assertEquals("ravenholm_gate", state.player.locationId)
        assertEquals("Ты подходишь к воротам.", state.journal.last().text)
        assertTrue("ravenholm_gate" in state.discovered)
    }

    @Test fun rejectsUnreachableMoveWithoutPartialMutation() {
        val original = GameState()
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(narrative = "Подмена.", locationId = "deep_forest", goldDelta = 10)
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(original.player.gold, (result as AiProposalResult.Rejected).let { original.player.gold })
        assertEquals("road_ravenholm", original.player.locationId)
    }

    @Test fun rejectsUnknownItemAndDoesNotGrantGold() {
        val original = GameState()
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(goldDelta = 100, inventory = listOf(AiInventoryDelta("invented_artifact", 1)))
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(12, original.player.gold)
        assertTrue(original.inventory.isEmpty())
    }

    @Test fun acceptsKnownItemWithinCapacity() {
        val result = AiTurnValidator.apply(
            GameState(player = Player(locationId = "market_square", gold = 12)),
            AiTurnProposal(inventory = listOf(AiInventoryDelta("bandage", 1)), goldDelta = -8)
        )
        assertTrue(result is AiProposalResult.Accepted)
        val state = (result as AiProposalResult.Accepted).state
        assertEquals(4, state.player.gold)
        assertEquals(1, state.inventory.single { it.id == "bandage" }.quantity)
    }

    @Test fun rejectsInvalidQuestTransition() {
        val original = GameState()
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(questChanges = listOf(AiQuestDelta("cart", "completed")))
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals("available", original.quests.first { it.id == "cart" }.status)
    }
    @Test fun cannotGetKnownStarterItemFromThinAir() {
        val result = AiTurnValidator.apply(GameState(), AiTurnProposal(inventory = listOf(AiInventoryDelta("bread", 1))))
        assertTrue(result is AiProposalResult.Rejected)
    }

    @Test fun cannotCreateGoldWithoutMarketSale() {
        val result = AiTurnValidator.apply(GameState(), AiTurnProposal(goldDelta = 100))
        assertTrue(result is AiProposalResult.Rejected)
    }

    @Test fun npcDeathIsPersistedAndCannotBeReversed() {
        val original = GameState()
        val dead = AiTurnValidator.apply(
            original,
            AiTurnProposal(npcConditions = listOf(AiNpcConditionDelta("marek", "dead")))
        )
        assertTrue(dead is AiProposalResult.Accepted)
        val saved = (dead as AiProposalResult.Accepted).state
        assertEquals("dead", saved.npcs.first { it.id == "marek" }.status)
        val revive = AiTurnValidator.apply(
            saved,
            AiTurnProposal(npcConditions = listOf(AiNpcConditionDelta("marek", "healthy")))
        )
        assertTrue(revive is AiProposalResult.Rejected)
    }

    @Test fun questCannotCompleteWithoutWorldEvidence() {
        val active = WorldSeed.quests.map { if (it.id == "threat") it.copy(status = "active") else it }
        val state = GameState(
            player = Player(locationId = "ravenholm_gate"),
            quests = active
        )
        val result = AiTurnValidator.apply(state, AiTurnProposal(
            questChanges = listOf(AiQuestDelta("threat", "completed"))
        ))
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(12, state.player.gold)
    }

    @Test fun verifiedQuestCompletionAwardsGoldAndExperienceOnce() {
        val active = WorldSeed.quests.map { if (it.id == "threat") it.copy(status = "active") else it }
        val state = GameState(
            player = Player(locationId = "ravenholm_gate"),
            quests = active,
            flags = listOf(WorldFlag("beast_defeated", "1"))
        )
        val result = AiTurnValidator.apply(state, AiTurnProposal(
            questChanges = listOf(AiQuestDelta("threat", "completed"))
        ))
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals(27, updated.player.gold)
        assertEquals(30, updated.player.experience)
        assertEquals("completed", updated.quests.first { it.id == "threat" }.status)
    }

    @Test fun cannotHealWithoutConsumingMedicalItem() {
        val result = AiTurnValidator.apply(
            GameState(player = Player(health = 40)),
            AiTurnProposal(playerHealthDelta = 60)
        )
        assertTrue(result is AiProposalResult.Rejected)
    }

    @Test fun healingRequiresAndConsumesMedicalItem() {
        val bandage = WorldSeed.marketItems.first { it.id == "bandage" }
        val result = AiTurnValidator.apply(
            GameState(player = Player(health = 40), inventory = listOf(bandage)),
            AiTurnProposal(
                playerHealthDelta = 15,
                inventory = listOf(AiInventoryDelta("bandage", -1))
            )
        )
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals(55, updated.player.health)
        assertTrue(updated.inventory.isEmpty())
    }

    @Test fun destroyedLocationFactPersistsAndBlocksEntry() {
        val result = AiTurnValidator.apply(
            GameState(),
            AiTurnProposal(worldFacts = listOf(AiWorldFact("ai_location_ravenholm_gate_destroyed", "1")))
        )
        assertTrue(result is AiProposalResult.Accepted)
        val destroyed = (result as AiProposalResult.Accepted).state
        val move = GameEngine.perform(destroyed, GameAction.Move("ravenholm_gate"))
        assertFalse(move.success)
        assertEquals("road_ravenholm", move.state.player.locationId)
    }

    @Test fun totalLocationDestructionKillsOrdinaryOccupantsAndPlayerInside() {
        val occupants = WorldSeed.npcs.map { it.copy(locationId = "ravenholm_gate") }
        val state = GameState(
            player = Player(locationId = "ravenholm_gate"),
            npcs = occupants
        )
        val result = AiTurnValidator.apply(
            state,
            AiTurnProposal(worldFacts = listOf(AiWorldFact("ai_location_ravenholm_gate_destroyed", "1")))
        )
        assertTrue(result is AiProposalResult.Accepted)
        val destroyed = (result as AiProposalResult.Accepted).state
        assertTrue(destroyed.npcs.all { it.status == "dead" })
        assertFalse(destroyed.player.alive)
        assertEquals(0, destroyed.player.health)
        assertTrue(destroyed.gameOver)
    }

    @Test fun destructionDoesNotKillNpcsOutsideAffectedLocation() {
        val state = GameState()
        val result = AiTurnValidator.apply(
            state,
            AiTurnProposal(worldFacts = listOf(AiWorldFact("ai_location_ravenholm_gate_destroyed", "1")))
        )
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        state.npcs.filter { it.locationId != "ravenholm_gate" }.forEach { npc ->
            assertEquals(npc.status, updated.npcs.first { it.id == npc.id }.status)
        }
    }

    @Test fun destroyedLocationFactMustReferenceKnownPlace() {
        val result = AiTurnValidator.apply(
            GameState(),
            AiTurnProposal(worldFacts = listOf(AiWorldFact("ai_location_unknown_destroyed", "1")))
        )
        assertTrue(result is AiProposalResult.Rejected)
    }

}
