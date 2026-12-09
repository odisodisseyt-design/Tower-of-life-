package com.toweroflife.game

import org.junit.Assert.*
import org.junit.Test

class GameCommandParserTest {
    private fun state(location: String = "road_ravenholm") =
        GameState(player = Player(locationId = location), inventory = WorldSeed.starterItems)

    @Test fun recognizesModernWorldEntryExitAndWorkCommands() {
        val outside = state("earth_tower_entrance")
        assertEquals(GameAction.EnterTower, GameCommandParser.parse("Войти в Башню", outside).action)
        assertNull(GameCommandParser.parse("Войти в Башню", state("earth_street")).action)
        val buffer = state("tower_exit")
        assertEquals(GameAction.ExitTower, GameCommandParser.parse("Выйти из Башни", buffer).action)
        assertEquals(GameAction.WorkShift, GameCommandParser.parse("Отработать смену", state("earth_work")).action)
        assertNull(GameCommandParser.parse("Отработать смену", state("earth_street")).action)
        assertEquals(GameAction.TravelToTower, GameCommandParser.parse("Поехать к Башне", state("earth_transport")).action)
        assertNull(GameCommandParser.parse("Поехать к Башне", state("earth_street")).action)
    }

    @Test fun recognizesConnectedDestinationAndDoesNotInventRoutes() {
        val s = state()
        assertEquals(GameAction.Move("ravenholm_gate"), GameCommandParser.parse("Пойду к воротам", s).action)
        val invalid = GameCommandParser.parse("Отправлюсь в столицу", s)
        assertNull(invalid.action)
        assertNotNull(invalid.response)
    }

    @Test fun recognizesNpcByNameAndRoleOnlyWhenPresent() {
        val s = state("ravenholm_gate")
        assertEquals(GameAction.Talk("marek"), GameCommandParser.parse("Поговорить со старшим стражником", s).action)
        val away = GameCommandParser.parse("Поговорить с Мареком", state("inn"))
        assertNull(away.action)
        assertTrue(away.response!!.contains("рядом"))
    }

    @Test fun attackRequiresAnActiveEnemyAndRecognizesStyles() {
        val s = state().copy(enemy = Enemy("wolf", "Волк", 20, 20, 5, 1, 5, 2))
        assertEquals(GameAction.Attack("heavy"), GameCommandParser.parse("Сильный удар", s).action)
        assertEquals(GameAction.Attack("quick"), GameCommandParser.parse("Быстро атаковать", s).action)
        assertEquals(GameAction.Attack("careful"), GameCommandParser.parse("Бью волка", s).action)
        assertEquals(GameAction.Attack("heavy"), GameCommandParser.parse("Рублю врага тяжёлым ударом", s).action)
        assertNull(GameCommandParser.parse("Атаковать", state()).action)
    }

    @Test fun recognizesRestWaitAndLook() {
        val s = state()
        assertEquals(GameAction.Rest, GameCommandParser.parse("Хочу поспать", s).action)
        assertEquals(GameAction.Wait, GameCommandParser.parse("Подождать", s).action)
        assertTrue(GameCommandParser.parse("Осмотреться", s).response!!.contains("Каменная дорога"))
    }

    @Test fun itemActionsOnlyTargetOwnedItems() {
        val s = state("market_square")
        assertEquals(GameAction.Use("bread"), GameCommandParser.parse("Съесть ржаной хлеб", s).action)
        assertEquals(GameAction.Equip("knife"), GameCommandParser.parse("Экипировать складной нож", s).action)
        val missing = GameCommandParser.parse("Использовать зелье лечения", s)
        assertNull(missing.action)
        assertTrue(missing.response!!.contains("инвентаре"))
    }

    @Test fun recognizesQuestAndStatActions() {
        val s = state("guild_hall").copy(player = Player(locationId = "guild_hall", unspentPoints = 1))
        assertEquals(GameAction.AcceptQuest("cart"), GameCommandParser.parse("Взять задание cart", s).action)
        assertEquals(GameAction.Allocate("strength"), GameCommandParser.parse("Распределить очко в силу", s).action)
    }

    @Test fun recognizesRuneStudyAndCastingCommands() {
        val safe = state("ravenholm_gate")
        assertEquals(GameAction.LearnSpell("arcane_bolt"), GameCommandParser.parse("Изучить искру", safe).action)
        val combat = safe.copy(enemy = Enemy("wolf", "Волк", 20, 20, 5, 1, 5, 2))
        assertEquals(GameAction.CastSpell("arcane_bolt"), GameCommandParser.parse("Применить искру", combat).action)
        assertEquals(GameAction.LearnSpell("arcane_ward"), GameCommandParser.parse("Изучить рунный щит", safe).action)
        assertEquals(GameAction.CastSpell("arcane_ward"), GameCommandParser.parse("Применить защитный щит", combat).action)
        assertEquals(GameAction.LearnSpell("arcane_mend"), GameCommandParser.parse("Изучить малое исцеление", safe).action)
        val healer = safe.copy(player = safe.player.copy(knownSpells = listOf("arcane_mend")))
        assertEquals(GameAction.CastSpell("arcane_mend"), GameCommandParser.parse("Применить исцеление", healer).action)
    }

    @Test fun deadGameDoesNotParseNewActions() {
        val s = state().copy(gameOver = true)
        val parsed = GameCommandParser.parse("Пойду к воротам", s)
        assertNull(parsed.action)
        assertEquals("Эта история завершена.", parsed.response)
    }
}
