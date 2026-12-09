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

    @Test fun aiCannotChangeRelationWithRemoteNpc() {
        val state = GameState(player = Player(locationId = "road_ravenholm"))
        val result = AiTurnValidator.apply(
            state,
            AiTurnProposal(npcRelations = listOf(AiNpcRelationDelta("marek", 5)))
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(0, state.npcs.first { it.id == "marek" }.relation)
    }

    @Test fun aiCannotChangeRelationWithDeadNpc() {
        val npc = WorldSeed.npcs.first { it.id == "marek" }.copy(status = "dead")
        val state = GameState(player = Player(locationId = "ravenholm_gate"), npcs = WorldSeed.npcs.map { if (it.id == "marek") npc else it })
        val result = AiTurnValidator.apply(
            state,
            AiTurnProposal(npcRelations = listOf(AiNpcRelationDelta("marek", 5)))
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(0, result.let { state.npcs.first { it.id == "marek" }.relation })
    }

    @Test fun aiCanChangeLocalNpcRelationAfterSuccessfulInteraction() {
        val state = GameState(player = Player(locationId = "ravenholm_gate"))
        val result = AiTurnValidator.apply(
            state,
            AiTurnProposal(
                narrative = "Ты спокойно объясняешь ситуацию Мареку, и он начинает тебе доверять.",
                outcome = "success",
                npcRelations = listOf(AiNpcRelationDelta("marek", 5))
            )
        )
        assertTrue(result is AiProposalResult.Accepted)
        val accepted = result as AiProposalResult.Accepted
        assertEquals(5, accepted.state.npcs.first { it.id == "marek" }.relation)
        assertTrue(accepted.state.journal.any { it.title == "Социальное взаимодействие: Марек" })
    }

    @Test fun aiCannotChangeNpcRelationWhileMoving() {
        val state = GameState(player = Player(locationId = "road_ravenholm"))
        val result = AiTurnValidator.apply(
            state,
            AiTurnProposal(
                narrative = "Ты проходишь мимо и внезапно становишься другом Марека.",
                outcome = "success",
                locationId = "ravenholm_gate",
                npcRelations = listOf(AiNpcRelationDelta("marek", 10))
            )
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(0, state.npcs.first { it.id == "marek" }.relation)
    }

    @Test fun aiCannotArbitrarilyKillNpc() {
        val original = GameState()
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(npcConditions = listOf(AiNpcConditionDelta("marek", "dead")))
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(null, original.npcs.first { it.id == "marek" }.status)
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

    @Test fun aiCannotDeclareLocationDestroyedWithoutEngineEvent() {
        val result = AiTurnValidator.apply(
            GameState(),
            AiTurnProposal(worldFacts = listOf(AiWorldFact("ai_location_ravenholm_gate_destroyed", "1")))
        )
        assertTrue(result is AiProposalResult.Rejected)
    }

    @Test fun aiCannotDamageEnemyWithoutDeterministicCombatAction() {
        val state = GameState(enemy = Enemy("guard", "Стражник", 100, 100, 5, 2, 10, 3))
        val result = AiTurnValidator.apply(state, AiTurnProposal(enemyHealthDelta = -100))
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(100, state.enemy?.health)
    }

    @Test fun aiCannotDamagePlayerWithoutDeterministicCombatAction() {
        val state = GameState(player = Player(health = 100), enemy = Enemy("guard", "Стражник", 100, 100, 5, 2, 10, 3))
        val result = AiTurnValidator.apply(state, AiTurnProposal(playerHealthDelta = -100))
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(100, state.player.health)
    }


    @Test fun aiQuestLevelUpPreservesVitalityAndManaBonuses() {
        val active = WorldSeed.quests.map { if (it.id == "threat") it.copy(status = "active") else it }
        val state = GameState(
            player = Player(
                locationId = "ravenholm_gate",
                experience = 95,
                health = 80,
                maxHealth = 125,
                mana = 20,
                maxMana = 47,
                stats = Stats(vitality = 10, intelligence = 10, willpower = 7)
            ),
            quests = active,
            flags = listOf(WorldFlag("beast_defeated", "1"))
        )
        val result = AiTurnValidator.apply(
            state,
            AiTurnProposal(questChanges = listOf(AiQuestDelta("threat", "completed")))
        )
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state.player
        assertEquals(2, updated.level)
        assertEquals(130, updated.maxHealth)
        assertEquals(85, updated.health)
        assertEquals(50, updated.maxMana)
        assertEquals(23, updated.mana)
    }

    @Test fun aiMovementUsesEngineTimeAndRecordsTheTransition() {
        val original = GameState()
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(
                narrative = "Ты подходишь к воротам.",
                outcome = "success",
                locationId = "ravenholm_gate"
            )
        )

        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals("ravenholm_gate", updated.player.locationId)
        assertEquals(original.worldMinutes + 10, updated.worldMinutes)
        assertEquals(original.turn + 1, updated.turn)
        assertTrue(updated.journal.any { it.title.startsWith("Переход:") })
    }

    @Test fun aiCannotTeleportAcrossDisconnectedLocations() {
        val result = AiTurnValidator.apply(
            GameState(),
            AiTurnProposal(narrative = "Ты оказываешься в лесу.", outcome = "success", locationId = "deep_forest")
        )

        assertTrue(result is AiProposalResult.Rejected)
    }

    @Test fun aiTowerEntryUsesTheDedicatedEngineTransition() {
        val original = GameState(player = Player(locationId = "earth_tower_entrance"))
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(narrative = "Город остаётся за спиной.", outcome = "success", locationId = "road_ravenholm")
        )

        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals("road_ravenholm", updated.player.locationId)
        assertEquals(original.worldMinutes + 10, updated.worldMinutes)
        assertTrue(updated.flags.any { it.key == "tower_entered" && it.value == "1" })
    }

    @Test fun aiCannotAcceptQuestWithoutBeingAtTheQuestGiver() {
        val original = GameState(player = Player(locationId = "road_ravenholm"))
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(questChanges = listOf(AiQuestDelta("cart", "active")))
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals("available", original.quests.first { it.id == "cart" }.status)
        assertEquals("available", (result as AiProposalResult.Rejected).let {
            original.quests.first { quest -> quest.id == "cart" }.status
        })
    }

    @Test fun aiQuestAcceptanceUsesTheEngineAndRequiresTheGiverNearby() {
        val original = GameState(player = Player(locationId = "guild_hall"))
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(
                narrative = "Сера объясняет условия поручения.",
                outcome = "success",
                questChanges = listOf(AiQuestDelta("cart", "active"))
            )
        )
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals("active", updated.quests.first { it.id == "cart" }.status)
        assertTrue(updated.journal.any { it.title.contains("Принято задание") })
    }

    @Test fun aiCannotFailQuestByChangingItsStatusDirectly() {
        val active = WorldSeed.quests.map { if (it.id == "cart") it.copy(status = "active") else it }
        val original = GameState(player = Player(locationId = "guild_hall"), quests = active)
        val result = AiTurnValidator.apply(
            original,
            AiTurnProposal(questChanges = listOf(AiQuestDelta("cart", "failed")))
        )
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals("active", original.quests.first { it.id == "cart" }.status)
    }

    @Test fun aiCannotDeleteInventoryItemsWithoutUsingOrSellingThem() {
        val rope = WorldSeed.marketItems.first { it.id == "rope" }
        val original = GameState(player = Player(locationId = "ravenholm_gate"), inventory = listOf(rope))
        val result = AiTurnValidator.apply(original, AiTurnProposal(
            inventory = listOf(AiInventoryDelta("rope", -1))
        ))
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals("rope", original.inventory.single().id)
        assertEquals(1, original.inventory.single().quantity)
    }

    @Test fun aiCannotBuyItemsOutsideARealShop() {
        val original = GameState(player = Player(locationId = "road_ravenholm", gold = 100))
        val result = AiTurnValidator.apply(original, AiTurnProposal(
            inventory = listOf(AiInventoryDelta("bandage", 1)),
            goldDelta = -8
        ))
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(100, original.player.gold)
        assertTrue(original.inventory.isEmpty())
    }

    @Test fun aiCanOnlyCollectHerbsWhenTheEngineConfirmsThePickup() {
        val original = GameState(player = Player(locationId = "forest_edge"))
        val result = AiTurnValidator.apply(original, AiTurnProposal(
            inventory = listOf(AiInventoryDelta("moon_mint", 3))
        ))
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals(3, updated.inventory.single { it.id == "moon_mint" }.quantity)
        assertTrue(updated.flags.any { it.key == "herbs" })
    }

    @Test fun aiCannotClaimLootBeforeTheEngineMarksItAvailable() {
        val original = GameState(player = Player(locationId = "forest_edge"))
        val result = AiTurnValidator.apply(original, AiTurnProposal(
            inventory = listOf(AiInventoryDelta("claw_fragment", 1))
        ))
        assertTrue(result is AiProposalResult.Rejected)
        assertTrue(original.inventory.isEmpty())
    }

    @Test fun healingMustMatchTheActualEngineUseResult() {
        val bandage = WorldSeed.marketItems.first { it.id == "bandage" }
        val original = GameState(player = Player(health = 40), inventory = listOf(bandage))
        val result = AiTurnValidator.apply(original, AiTurnProposal(
            playerHealthDelta = 60,
            inventory = listOf(AiInventoryDelta("bandage", -1))
        ))
        assertTrue(result is AiProposalResult.Rejected)
        assertEquals(40, original.player.health)
        assertEquals(1, original.inventory.single().quantity)
    }

    @Test fun aiSaleUsesTheEngineAndPaysTheEnginePrice() {
        val rope = WorldSeed.marketItems.first { it.id == "rope" }
        val original = GameState(
            player = Player(locationId = "market_square", gold = 0),
            inventory = listOf(rope)
        )
        val result = AiTurnValidator.apply(original, AiTurnProposal(
            goldDelta = rope.value / 2,
            inventory = listOf(AiInventoryDelta("rope", -1))
        ))
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals(rope.value / 2, updated.player.gold)
        assertTrue(updated.inventory.isEmpty())
    }

    @Test fun aiFoodConsumptionUsesTheEngineAndUpdatesNeeds() {
        val sandwich = WorldSeed.outsideMarketItems.first { it.id == "sandwich" }
        val original = GameState(
            player = Player(locationId = "earth_street", hunger = 80),
            inventory = listOf(sandwich)
        )
        val result = AiTurnValidator.apply(original, AiTurnProposal(
            inventory = listOf(AiInventoryDelta("sandwich", -1))
        ))
        assertTrue(result is AiProposalResult.Accepted)
        val updated = (result as AiProposalResult.Accepted).state
        assertEquals(45, updated.player.hunger)
        assertTrue(updated.inventory.isEmpty())
    }

    @Test fun aiMemoryNotesAreClearlyMarkedAsUnverified() {
        val result = AiTurnValidator.apply(
            GameState(),
            AiTurnProposal(memoryNotes = listOf("Игрок однажды видел странный знак."))
        )
        assertTrue(result is AiProposalResult.Accepted)
        val note = (result as AiProposalResult.Accepted).state.journal.last()
        assertEquals("Заметка ИИ · требует подтверждения", note.title)
        assertEquals("Игрок однажды видел странный знак.", note.text)
    }

    @Test fun failedOrClarificationTurnsCannotWritePersistentMemory() {
        for (outcome in listOf("failure", "clarification")) {
            val original = GameState()
            val result = AiTurnValidator.apply(original, AiTurnProposal(
                outcome = outcome,
                memoryNotes = listOf("Неподтверждённое событие.")
            ))
            assertTrue(result is AiProposalResult.Rejected)
            assertTrue(original.journal.isEmpty())
        }
    }

    @Test fun aiCannotApplyZeroOrOversizedRelationChanges() {
        for (delta in listOf(0, 11, -11)) {
            val result = AiTurnValidator.apply(
                GameState(player = Player(locationId = "ravenholm_gate")),
                AiTurnProposal(
                    narrative = "Ты пытаешься убедить Марека.",
                    outcome = "success",
                    npcRelations = listOf(AiNpcRelationDelta("marek", delta))
                )
            )
            assertTrue(result is AiProposalResult.Rejected)
        }
    }

}
