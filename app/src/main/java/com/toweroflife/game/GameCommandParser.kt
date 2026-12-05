package com.toweroflife.game

data class ParsedCommand(val action: GameAction? = null, val response: String? = null)

object GameCommandParser {
    private fun matchesPhrase(query: String, phrase: String): Boolean {
        val normalized = phrase.lowercase().trim()
        if (normalized.isBlank()) return false
        if (query.contains(normalized)) return true
        val queryWords = query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 4 }
        val phraseWords = normalized.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 4 }
        return phraseWords.isNotEmpty() && phraseWords.all { word ->
            val stem = word.take(minOf(5, word.length))
            queryWords.any { it.startsWith(stem) }
        }
    }

    fun parse(input: String, state: GameState): ParsedCommand {
        val q = input.trim().lowercase()
        if (q.isBlank()) return ParsedCommand()
        if (state.gameOver) return ParsedCommand(response = "Эта история завершена.")
        val here = state.locations.firstOrNull { it.id == state.player.locationId }
        val destination = here?.exits.orEmpty().mapNotNull { id ->
            state.locations.firstOrNull { it.id == id }
        }.firstOrNull { place ->
            matchesPhrase(q, place.name) || matchesPhrase(q, place.name.substringBefore(" "))
        }
        val npc = state.npcs.firstOrNull {
            it.locationId == state.player.locationId &&
                (matchesPhrase(q, it.name) || matchesPhrase(q, it.role))
        }
        val quest = state.quests.firstOrNull {
            matchesPhrase(q, it.title) || q.contains(it.id.lowercase())
        }
        val item = (state.inventory + WorldSeed.starterItems + WorldSeed.marketItems + WorldSeed.outsideMarketItems)
            .distinctBy { it.id }.firstOrNull {
                matchesPhrase(q, it.name) || q.contains(it.id.lowercase())
            }
        return when {
            (q.contains("работ") || q.contains("смен")) && state.player.locationId=="earth_work" ->
                ParsedCommand(GameAction.WorkShift)

            (q.contains("транспорт") || q.contains("автобус") || q.contains("метро") ||
                q.contains("поехать к башне") || q.contains("до входа в башню")) &&
                state.player.locationId=="earth_transport" ->
                ParsedCommand(GameAction.TravelToTower)

            q.contains("войти в башню") || q.contains("войти в портал") ->
                if(state.player.locationId=="earth_tower_entrance") ParsedCommand(GameAction.EnterTower)
                else ParsedCommand(response="Сначала нужно добраться до внешнего входа в Башню.")
            q.contains("выйти из башни") || q.contains("покинуть башню") ->
                if(state.player.locationId=="tower_exit") ParsedCommand(GameAction.ExitTower)
                else ParsedCommand(response="Выход доступен только из специальной безопасной зоны Башни.")

            q.contains("изуч") && (q.contains("щит") || q.contains("защит")) ->
                ParsedCommand(GameAction.LearnSpell("arcane_ward"))
            q.contains("изуч") && (q.contains("леч") || q.contains("исцел") || q.contains("цел")) ->
                ParsedCommand(GameAction.LearnSpell("arcane_mend"))
            q.contains("изуч") && (q.contains("искр") || q.contains("маг") || q.contains("заклин")) ->
                ParsedCommand(GameAction.LearnSpell("arcane_bolt"))
            (q.contains("щит") || q.contains("защит")) && state.enemy != null ->
                ParsedCommand(GameAction.CastSpell("arcane_ward"))
            (q.contains("леч") || q.contains("исцел") || q.contains("восстанов")) && "arcane_mend" in state.player.knownSpells ->
                ParsedCommand(GameAction.CastSpell("arcane_mend"))
            (q.contains("заклин") || q.contains("магическ") || q.contains("искр")) && state.enemy != null ->
                ParsedCommand(GameAction.CastSpell("arcane_bolt"))
            q.contains("атак") || q.contains("удар") || q.contains("напад") || q.contains("бью") || q.contains("рублю") || q.contains("колю") || q.contains("пинаю") ->
                if (state.enemy != null) ParsedCommand(GameAction.Attack(
                    when { q.contains("сильн") || q.contains("тяж") -> "heavy"; q.contains("быстр") -> "quick"; else -> "careful" }
                )) else ParsedCommand(response = "Сейчас рядом нет противника.")
            q.contains("отступ") || q.contains("сбежать") || q.contains("бежать") || q.contains("убег") ->
                if (state.enemy != null) ParsedCommand(GameAction.Flee) else ParsedCommand(response = "Отступать сейчас не от кого.")
            q.contains("отдох") || q.contains("поспать") || q == "спать" || q.contains("лечь спать") ->
                ParsedCommand(GameAction.Rest)
            q.contains("подожд") || q.contains("ждать") || q.contains("пропустить время") ->
                ParsedCommand(GameAction.Wait)
            q.contains("осмотреться") || q.contains("что вокруг") || q == "осмотр" || q == "оглядеться" ->
                ParsedCommand(response = here?.description ?: "Осмотреться не удалось.")
            q.contains("поговор") || q.contains("говор") || q.contains("спрос") || q.contains("диалог") ->
                if (npc != null) ParsedCommand(GameAction.Talk(npc.id))
                else ParsedCommand(response = "Назови имя собеседника или его занятие. Сейчас рядом: " +
                    state.npcs.filter { it.locationId == state.player.locationId }.joinToString { it.name }.ifBlank { "никого нет" } + ".")
            (q.contains("иди") || q.contains("пойду") || q.contains("путь") || q.contains("направ") ||
                q.contains("перей") || q.contains("отправ") || q.contains("двиг")) && destination != null ->
                ParsedCommand(GameAction.Move(destination.id))
            q.contains("собрат") || q.contains("собер") || q.contains("подобрат") || q.contains("сорват") ->
                if (state.player.locationId == "forest_edge" && !state.flags.any { it.key == "herbs" })
                    ParsedCommand(GameAction.Pickup("moon_mint"))
                else if (state.flags.any { it.key == "loot_" + state.player.locationId })
                    ParsedCommand(GameAction.Pickup("loot"))
                else ParsedCommand(response = "Здесь сейчас нечего собирать.")
            q.contains("останки") || q.contains("добыт") || q.contains("раздел") ->
                ParsedCommand(GameAction.Pickup("loot"))
            q.contains("экипир") || q.contains("надеть") || q.contains("вооруж") ->
                if (item != null && (item.category == "weapon" || item.category == "armor"))
                    ParsedCommand(GameAction.Equip(item.id))
                else ParsedCommand(response = "Укажи оружие или броню из инвентаря.")
            q.contains("использ") || q.contains("выпить") || q.contains("съесть") || q.contains("примен") ->
                if (item != null && state.inventory.any { it.id == item.id }) ParsedCommand(GameAction.Use(item.id))
                else ParsedCommand(response = "Не нашёл этот предмет в инвентаре.")
            q.contains("взять задание") || q.contains("принять задание") ->
                if (quest != null) ParsedCommand(GameAction.AcceptQuest(quest.id))
                else ParsedCommand(response = "Назови задание, которое хочешь принять.")
            q.contains("сдать задание") || q.contains("завершить задание") ->
                if (quest != null) ParsedCommand(GameAction.CompleteQuest(quest.id))
                else ParsedCommand(response = "Назови задание, которое хочешь сдать.")
            q.startsWith("купить ") ->
                if (item != null) ParsedCommand(GameAction.Buy(item.id))
                else ParsedCommand(response = "Не удалось определить товар. Посмотри ассортимент на рынке.")
            q.startsWith("продать ") ->
                if (item != null && state.inventory.any { it.id == item.id }) ParsedCommand(GameAction.Sell(item.id))
                else ParsedCommand(response = "Этого предмета нет в инвентаре.")
            q.contains("распредел") || q.contains("повысить характеристику") -> {
                val stat = when {
                    q.contains("сил") -> "strength"
                    q.contains("ловк") -> "agility"
                    q.contains("выносл") -> "vitality"
                    q.contains("интел") -> "intelligence"
                    q.contains("восприят") -> "perception"
                    q.contains("вол") -> "willpower"
                    else -> null
                }
                if (stat != null) ParsedCommand(GameAction.Allocate(stat))
                else ParsedCommand(response = "Укажи характеристику: сила, ловкость, выносливость, интеллект, восприятие или воля.")
            }
            else -> ParsedCommand(response = "Я пока не понял действие. Можно описать перемещение, разговор, осмотр, отдых, бой, сбор, использование предмета или работу с заданием.")
        }
    }
}
