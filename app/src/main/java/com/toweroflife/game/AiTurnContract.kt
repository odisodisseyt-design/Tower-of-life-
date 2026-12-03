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
        return player.copy(
            experience = experience,
            level = level,
            unspentPoints = points,
            maxHealth = 100 + (level - 1) * 5,
            health = (player.health + 5).coerceAtMost(100 + (level - 1) * 5)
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

        var player = state.player
        var inventory = state.inventory
        var npcs = state.npcs
        var quests = state.quests
        var flags = state.flags

        if (proposal.locationId != null) {
            val current = state.locations.firstOrNull { it.id == player.locationId }
                ?: return AiProposalResult.Rejected("Текущее место не найдено.")
            val destination = state.locations.firstOrNull { it.id == proposal.locationId }
                ?: return AiProposalResult.Rejected("Неизвестная локация.")
            if (destination.id != current.id && destination.id !in current.exits)
                return AiProposalResult.Rejected("Переход не подтверждён картой мира.")
            if (state.enemy != null && destination.id != current.id)
                return AiProposalResult.Rejected("Нельзя менять локацию во время боя.")
            player = player.copy(locationId = destination.id)
        }

        val positiveInventory = proposal.inventory.filter { it.quantityDelta > 0 }
        val negativeInventory = proposal.inventory.filter { it.quantityDelta < 0 }
        if (positiveInventory.isNotEmpty()) {
            if (player.locationId != "market_square" || negativeInventory.isNotEmpty())
                return AiProposalResult.Rejected("Предметы можно купить только на рынке; нельзя получать их из воздуха.")
            val cost = positiveInventory.sumOf { change ->
                val item = WorldSeed.marketItems.firstOrNull { it.id == change.itemId }
                    ?: return AiProposalResult.Rejected("Этот предмет нельзя купить в текущем каталоге.")
                item.value * change.quantityDelta
            }
            if (proposal.goldDelta != -cost)
                return AiProposalResult.Rejected("Покупка должна списывать точную стоимость предметов.")
        } else if (proposal.goldDelta > 0) {
            if (player.locationId != "market_square" || negativeInventory.isEmpty())
                return AiProposalResult.Rejected("Золото нельзя создавать без подтверждённой продажи на рынке.")
            val proceeds = negativeInventory.sumOf { change ->
                val item = state.inventory.firstOrNull { it.id == change.itemId }
                    ?: return AiProposalResult.Rejected("Нельзя продать отсутствующий предмет.")
                (item.value * -change.quantityDelta) / 2
            }
            if (proposal.goldDelta != proceeds)
                return AiProposalResult.Rejected("Выручка от продажи не совпадает с ценой предметов.")
        } else if (proposal.goldDelta < 0 && positiveInventory.isEmpty()) {
            return AiProposalResult.Rejected("Списание золота без покупки не подтверждено.")
        }

        if (proposal.playerHealthDelta > 0) {
            val healingAvailable = negativeInventory.sumOf { change ->
                val item = state.inventory.firstOrNull { it.id == change.itemId }
                    ?: return@sumOf 0
                item.healing * minOf(-change.quantityDelta, item.quantity)
            }
            if (proposal.playerHealthDelta > healingAvailable)
                return AiProposalResult.Rejected("Восстановление здоровья требует расходуемого лечебного предмета или действия движка.")
        }

        val newGold = player.gold + proposal.goldDelta
        if (newGold < 0) return AiProposalResult.Rejected("Недостаточно золота.")
        val newHealth = (player.health + proposal.playerHealthDelta).coerceIn(0, player.maxHealth)
        player = player.copy(gold = newGold, health = newHealth, alive = player.alive && newHealth > 0)
        var enemy = state.enemy
        if (proposal.enemyHealthDelta != 0) {
            val currentEnemy = enemy ?: return AiProposalResult.Rejected("Нет противника для изменения здоровья.")
            val remainingHealth = (currentEnemy.health + proposal.enemyHealthDelta).coerceIn(0, currentEnemy.maxHealth)
            if (remainingHealth == 0) {
                player = levelUp(player.copy(experience = player.experience + currentEnemy.exp, gold = player.gold + currentEnemy.gold))
                flags = flags.filterNot { it.key == "defeated_" + player.locationId } +
                    WorldFlag("defeated_" + player.locationId, "1")
                if (currentEnemy.id == "beast") {
                    flags = flags.filterNot { it.key == "beast_defeated" } + WorldFlag("beast_defeated", "1")
                }
                if (currentEnemy.lootItemId != null) {
                    flags = flags.filterNot { it.key == "loot_" + player.locationId } +
                        WorldFlag("loot_" + player.locationId, "1")
                }
                enemy = null
            } else {
                enemy = currentEnemy.copy(health = remainingHealth)
            }
        }

        for (change in proposal.inventory) {
            if (change.itemId.isBlank() || change.quantityDelta == 0 ||
                change.quantityDelta !in -MAX_STACK_DELTA..MAX_STACK_DELTA)
                return AiProposalResult.Rejected("Некорректное изменение инвентаря.")
            val existing = inventory.firstOrNull { it.id == change.itemId }
            if (change.quantityDelta < 0 && (existing == null || existing.quantity < -change.quantityDelta))
                return AiProposalResult.Rejected("Предмет отсутствует или его недостаточно.")
            if (change.quantityDelta > 0) {
                val template = WorldSeed.marketItems.firstOrNull { it.id == change.itemId }
                    ?: return AiProposalResult.Rejected("ИИ не может создавать предметы или выдавать добычу без подтверждённого источника.")
                if (existing == null) inventory = inventory + template.copy(quantity = change.quantityDelta)
                else inventory = inventory.map { if (it.id == change.itemId) it.copy(quantity = it.quantity + change.quantityDelta) else it }
            } else {
                inventory = if (existing!!.quantity == -change.quantityDelta) inventory - existing
                    else inventory.map { if (it.id == change.itemId) it.copy(quantity = it.quantity + change.quantityDelta) else it }
            }
        }
        if (inventory.size > 20 || inventory.sumOf { it.weight * it.quantity } > 18.0 ||
            inventory.sumOf { it.volume * it.quantity } > 22.0)
            return AiProposalResult.Rejected("Изменения превышают вместимость инвентаря.")

        for (change in proposal.npcRelations) {
            if (change.delta !in -10..10) return AiProposalResult.Rejected("Недопустимое изменение отношения NPC.")
            val npc = npcs.firstOrNull { it.id == change.npcId }
                ?: return AiProposalResult.Rejected("Неизвестный NPC.")
            if (npc.locationId != player.locationId)
                return AiProposalResult.Rejected("Нельзя менять отношение с персонажем, которого нет рядом.")
            if (npc.status == "dead" || npc.status == "unconscious")
                return AiProposalResult.Rejected("Этот персонаж сейчас не может взаимодействовать.")
            npcs = npcs.map { if (it.id == change.npcId) it.copy(relation = (it.relation + change.delta).coerceIn(-100, 100)) else it }
        }

        if (proposal.npcConditions.isNotEmpty())
            return AiProposalResult.Rejected("ИИ не может самостоятельно менять состояние NPC. Это делает только подтверждённая механика мира.");
        for (change in proposal.npcConditions) {
            if (change.status !in setOf("dead", "unconscious", "injured", "healthy"))
                return AiProposalResult.Rejected("Недопустимое состояние NPC.")
            val npc = npcs.firstOrNull { it.id == change.npcId }
                ?: return AiProposalResult.Rejected("Неизвестный NPC.")
            if (npc.status == "dead" && change.status != "dead")
                return AiProposalResult.Rejected("Нельзя самовольно возвращать погибшего NPC к жизни.")
            npcs = npcs.map { if (it.id == change.npcId) it.copy(status = change.status) else it }
        }

        var questRewardGold = 0
        var questRewardExperience = 0
        for (change in proposal.questChanges) {
            if (change.status !in setOf("available", "active", "completed", "failed"))
                return AiProposalResult.Rejected("Недопустимый статус задания.")
            if (quests.none { it.id == change.questId }) return AiProposalResult.Rejected("Неизвестное задание.")
            val old = quests.first { it.id == change.questId }
            val allowed = when (old.status) {
                "available" -> setOf("available", "active")
                "active" -> setOf("active", "completed", "failed")
                else -> setOf(old.status)
            }
            if (change.status !in allowed) return AiProposalResult.Rejected("Недопустимый переход статуса задания.")
            if (change.status == "completed" && old.status != "completed") {
                val giver = npcs.firstOrNull { it.id == old.giverId }
                val ready = when (old.objective) {
                    "cart" -> flags.any { it.key == "cart_clue" && it.value == "1" } && flags.any { it.key == "beast_defeated" && it.value == "1" }
                    "beast" -> flags.any { it.key == "beast_defeated" && it.value == "1" }
                    "herbs" -> flags.any { it.key == "herbs" && it.value == "1" }
                    else -> false
                }
                if (giver == null || giver.locationId != player.locationId || giver.status == "dead" || !ready)
                    return AiProposalResult.Rejected("Условия завершения задания не подтверждены.")
                questRewardGold += old.rewardGold
                questRewardExperience += old.rewardExp
            }
            quests = quests.map { if (it.id == change.questId) it.copy(status = change.status) else it }
        }
        if (questRewardGold > 0 || questRewardExperience > 0) {
            player = levelUp(player.copy(
                gold = player.gold + questRewardGold,
                experience = player.experience + questRewardExperience
            ))
        }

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
        val journal = if (proposal.narrative.isBlank()) state.journal else
            (state.journal + JournalEntry("ai_" + java.util.UUID.randomUUID(), "Ход мастера", proposal.narrative, now)).takeLast(300)
        val memoryEntries = notes.mapIndexed { index, note ->
            JournalEntry("memory_" + now + "_" + index, "Память мира", note, now)
        }
        val updated = state.copy(
            player = player, inventory = inventory, npcs = npcs, quests = quests, flags = flags, enemy = enemy, gameOver = state.gameOver || !player.alive,
            discovered = (state.discovered + listOfNotNull(proposal.locationId)).distinct(),
            journal = (journal + memoryEntries).takeLast(300),
            turn = state.turn + 1
        )
        return AiProposalResult.Accepted(updated)
    }
}
