package com.toweroflife.game

/**
 * Typed proposal returned by the AI game master.
 *
 * The model never writes GameState directly. Every field is optional and is
 * validated against the current save before an immutable replacement is made.
 */
data class AiTurnProposal(
    val narrative: String = "",
    val outcome: String = "uncertain",
    val clarification: String? = null,
    val playerHealthDelta: Int = 0,
    val enemyHealthDelta: Int = 0,
    val locationId: String? = null,
    val goldDelta: Int = 0,
    val inventory: List<AiInventoryDelta> = emptyList(),
    val npcRelations: List<AiNpcRelationDelta> = emptyList(),
    val npcConditions: List<AiNpcConditionDelta> = emptyList(),
    val questChanges: List<AiQuestDelta> = emptyList(),
    val worldFacts: List<AiWorldFact> = emptyList(),
    val memoryNotes: List<String> = emptyList()
)

data class AiInventoryDelta(val itemId: String, val quantityDelta: Int)
data class AiNpcRelationDelta(val npcId: String, val delta: Int)
data class AiNpcConditionDelta(val npcId: String, val status: String)
data class AiQuestDelta(val questId: String, val status: String)
data class AiWorldFact(val key: String, val value: String)

/** A rejected proposal is discarded as a whole; partial mutation is forbidden. */
sealed class AiProposalResult {
    data class Accepted(val state: GameState) : AiProposalResult()
    data class Rejected(val reason: String) : AiProposalResult()
}

object AiTurnValidator {
    private const val MAX_GOLD_DELTA = 500
    private const val MAX_STACK_DELTA = 20
    private const val MAX_MEMORY_NOTES = 8

    private fun levelUp(player: Player): Player {
        var experience = player.experience
        var level = player.level
        var points = player.unspentPoints
        while (experience >= level * 100) {
            experience -= level * 100
            level += 1
            points += 2
        }
        if (level == player.level) return player
        val maxHealth = 100 + (level - 1) * 5 + (player.stats.vitality - 5) * 5
        val maxMana = 35 + (level - 1) * 3 + (player.stats.intelligence - 5) * 2 + (player.stats.willpower - 5)
        val levelGain = level - player.level
        return player.copy(
            experience = experience,
            level = level,
            unspentPoints = points,
            maxHealth = maxHealth,
            health = (player.health + 5 * levelGain).coerceAtMost(maxHealth),
            maxMana = maxMana,
            mana = (player.mana + 3 * levelGain).coerceAtMost(maxMana)
        )
    }

    fun apply(state: GameState, proposal: AiTurnProposal): AiProposalResult {
        if (proposal.narrative.length > 6000) return AiProposalResult.Rejected("Слишком длинное повествование.")
        if (proposal.outcome !in setOf("success", "partial", "failure", "clarification", "uncertain"))
            return AiProposalResult.Rejected("Неизвестный исход хода.")
        if (proposal.outcome in setOf("failure", "clarification") &&
            (proposal.playerHealthDelta != 0 || proposal.enemyHealthDelta != 0 ||
             proposal.locationId != null || proposal.goldDelta != 0 || proposal.inventory.isNotEmpty() ||
             proposal.npcRelations.isNotEmpty() || proposal.npcConditions.isNotEmpty() || proposal.questChanges.isNotEmpty() || proposal.worldFacts.isNotEmpty()))
            return AiProposalResult.Rejected("Неудачный или уточняющий ход не может менять состояние мира.")
        if ((proposal.clarification?.length ?: 0) > 800)
            return AiProposalResult.Rejected("Слишком длинный уточняющий вопрос.")
        // AI output is descriptive only: health is changed exclusively by deterministic engine actions.
        // This prevents invented attacks, arbitrary kills, and damage unrelated to player capabilities.
        if (proposal.playerHealthDelta < 0 || proposal.enemyHealthDelta != 0)
            return AiProposalResult.Rejected("ИИ не может самостоятельно менять здоровье. Урон и лечение рассчитывает игровой движок.")
        if (proposal.npcConditions.isNotEmpty())
            return AiProposalResult.Rejected("Состояния NPC изменяются только детерминированными событиями игрового движка.")
        if (proposal.goldDelta !in -MAX_GOLD_DELTA..MAX_GOLD_DELTA)
            return AiProposalResult.Rejected("Недопустимое изменение золота.")
        if (proposal.inventory.size > 12 || proposal.npcRelations.size > 12 || proposal.npcConditions.size > 12 ||
            proposal.questChanges.size > 12 || proposal.worldFacts.size > 20 ||
            proposal.memoryNotes.size > MAX_MEMORY_NOTES)
            return AiProposalResult.Rejected("Слишком много изменений за один ход.")
        if (proposal.inventory.map { it.itemId }.distinct().size != proposal.inventory.size ||
            proposal.npcRelations.map { it.npcId }.distinct().size != proposal.npcRelations.size ||
            proposal.npcConditions.map { it.npcId }.distinct().size != proposal.npcConditions.size ||
            proposal.questChanges.map { it.questId }.distinct().size != proposal.questChanges.size ||
            proposal.worldFacts.map { it.key }.distinct().size != proposal.worldFacts.size)
            return AiProposalResult.Rejected("Повторяющиеся изменения в одном ходе запрещены.")

        if (proposal.npcRelations.isNotEmpty() &&
            (proposal.narrative.isBlank() || proposal.outcome !in setOf("success", "partial") || proposal.locationId != null))
            return AiProposalResult.Rejected("Изменение отношения требует описанного успешного взаимодействия без перемещения.")

        // AI-proposed movement must use the deterministic engine so it costs time,
        // advances NPC schedules, discovers locations and triggers real encounters.
        var baseState = state
        if (proposal.locationId != null) {
            val destination = state.locations.firstOrNull { it.id == proposal.locationId }
                ?: return AiProposalResult.Rejected("Неизвестная локация.")
            if (destination.id != state.player.locationId) {
                val moveResult = when {
                    state.player.locationId == "earth_tower_entrance" && destination.id == "road_ravenholm" ->
                        GameEngine.perform(state, GameAction.EnterTower)
                    state.player.locationId == "tower_exit" && destination.region.startsWith("Земля") ->
                        GameEngine.perform(state, GameAction.ExitTower)
                    else -> GameEngine.perform(state, GameAction.Move(destination.id))
                }
                if (!moveResult.success)
                    return AiProposalResult.Rejected("Перемещение отклонено движком: " + moveResult.message)
                if (moveResult.state.player.locationId != destination.id)
                    return AiProposalResult.Rejected("Движок не подтвердил запрошенный переход.")
                baseState = moveResult.state
                if (baseState.enemy != null &&
                    (proposal.goldDelta != 0 || proposal.inventory.isNotEmpty() ||
                     proposal.npcRelations.isNotEmpty() || proposal.questChanges.isNotEmpty() ||
                     proposal.worldFacts.isNotEmpty()))
                    return AiProposalResult.Rejected("После начала столкновения другие изменения хода запрещены.")
            }
        }

        // Quest transitions are never applied by editing quest records directly.
        // Route acceptance and completion through the same engine actions used by the UI.
        var questState = baseState
        for (change in proposal.questChanges) {
            val current = questState.quests.firstOrNull { it.id == change.questId }
                ?: return AiProposalResult.Rejected("Неизвестное задание.")
            if (change.status == current.status) continue
            val action = when {
                current.status == "available" && change.status == "active" -> GameAction.AcceptQuest(change.questId)
                current.status == "active" && change.status == "completed" -> GameAction.CompleteQuest(change.questId)
                else -> return AiProposalResult.Rejected("Недопустимый переход статуса задания.")
            }
            val questResult = GameEngine.perform(questState, action)
            if (!questResult.success)
                return AiProposalResult.Rejected("Изменение задания отклонено движком: " + questResult.message)
            questState = questResult.state
        }
        baseState = questState

        var actionState = baseState
        for (change in proposal.inventory) {
            if (change.itemId.isBlank() || change.quantityDelta == 0 ||
                change.quantityDelta !in -MAX_STACK_DELTA..MAX_STACK_DELTA)
                return AiProposalResult.Rejected("Некорректное изменение инвентаря.")

            val beforeQuantity = actionState.inventory.firstOrNull { it.id == change.itemId }?.quantity ?: 0
            val action = when {
                change.quantityDelta > 0 && actionState.player.locationId in setOf("market_square", "earth_market") ->
                    GameAction.Buy(change.itemId, change.quantityDelta)
                change.quantityDelta > 0 && change.itemId == "moon_mint" ->
                    GameAction.Pickup("moon_mint")
                change.quantityDelta > 0 ->
                    GameAction.Pickup("loot")
                proposal.goldDelta > 0 ->
                    GameAction.Sell(change.itemId, -change.quantityDelta)
                proposal.playerHealthDelta > 0 ||
                    actionState.inventory.firstOrNull { it.id == change.itemId }?.let { it.edible || it.healing > 0 } == true ->
                    GameAction.Use(change.itemId)
                else ->
                    return AiProposalResult.Rejected("Предмет нельзя удалить без подтверждённой продажи или использования.")
            }
            val result = GameEngine.perform(actionState, action)
            if (!result.success)
                return AiProposalResult.Rejected("Операция с предметом отклонена движком: " + result.message)

            val afterQuantity = result.state.inventory.firstOrNull { it.id == change.itemId }?.quantity ?: 0
            if (afterQuantity - beforeQuantity != change.quantityDelta)
                return AiProposalResult.Rejected("Игровой движок не подтвердил указанное количество предмета.")
            actionState = result.state
        }

        val actualGoldDelta = actionState.player.gold - baseState.player.gold
        if (actualGoldDelta != proposal.goldDelta)
            return AiProposalResult.Rejected("Изменение золота не совпадает с результатом торговли в игровом движке.")
        val actualHealthDelta = actionState.player.health - baseState.player.health
        if (actualHealthDelta != proposal.playerHealthDelta)
            return AiProposalResult.Rejected("Изменение здоровья не совпадает с результатом использования предмета.")
        if ((proposal.goldDelta < 0 && proposal.inventory.none { it.quantityDelta > 0 }) ||
            (proposal.goldDelta > 0 && proposal.inventory.none { it.quantityDelta < 0 }))
            return AiProposalResult.Rejected("Изменение золота должно подтверждаться покупкой или продажей.")

        baseState = actionState
        var npcs = baseState.npcs
        var flags = baseState.flags

        for (change in proposal.npcRelations) {
            if (change.delta !in -10..10) return AiProposalResult.Rejected("Недопустимое изменение отношения NPC.")
            val npc = npcs.firstOrNull { it.id == change.npcId }
                ?: return AiProposalResult.Rejected("Неизвестный NPC.")
            if (npc.locationId != baseState.player.locationId)
                return AiProposalResult.Rejected("Нельзя менять отношение с персонажем, которого нет рядом.")
            if (npc.status == "dead" || npc.status == "unconscious")
                return AiProposalResult.Rejected("Этот персонаж сейчас не может взаимодействовать.")
            npcs = npcs.map { if (it.id == change.npcId) it.copy(relation = (it.relation + change.delta).coerceIn(-100, 100)) else it }
        }

        // NPC condition changes are reserved for deterministic world mechanics.


        for (fact in proposal.worldFacts) {
            if (!fact.key.matches(Regex("ai_[a-zA-Z0-9_.-]{1,60}")) || fact.value.length > 300)
                return AiProposalResult.Rejected("Недопустимый факт мира.")
            val destroyedLocation = Regex("ai_location_([a-zA-Z0-9_-]+)_destroyed").matchEntire(fact.key)
            if (destroyedLocation != null)
                return AiProposalResult.Rejected("ИИ не может объявлять локации уничтоженными без рассчитанного движком события.")
            flags = flags.filterNot { it.key == fact.key } + WorldFlag(fact.key, fact.value)

        }

        val now = System.currentTimeMillis()
        val notes = proposal.memoryNotes.map { it.trim() }.filter { it.isNotEmpty() && it.length <= 300 }
        val journal = if (proposal.narrative.isBlank()) baseState.journal else
            (baseState.journal + JournalEntry("ai_" + java.util.UUID.randomUUID(), "Ход мастера", proposal.narrative, now)).takeLast(300)
        val memoryEntries = notes.mapIndexed { index, note ->
            JournalEntry("memory_" + now + "_" + index, "Память мира", note, now)
        }
        val updated = baseState.copy(
            npcs = npcs, flags = flags,
            discovered = (baseState.discovered + listOfNotNull(proposal.locationId)).distinct(),
            journal = (journal + memoryEntries).takeLast(300),
            turn = if (baseState.turn > state.turn) baseState.turn else baseState.turn + 1
        )
        return AiProposalResult.Accepted(updated)
    }
}
