package com.toweroflife.game

import org.junit.Assert.*
import org.junit.Test

class GameEngineTest {
 private fun fresh():GameState=GameState(player=Player(),inventory=WorldSeed.starterItems)
 @Test fun movementRequiresConnectedExit() {
  val s=fresh()
  val denied=GameEngine.perform(s,GameAction.Move("old_ruins"))
  assertFalse(denied.success)
  assertEquals("road_ravenholm",denied.state.player.locationId)
  val allowed=GameEngine.perform(s,GameAction.Move("ravenholm_gate"))
  assertTrue(allowed.success)
  assertEquals("ravenholm_gate",allowed.state.player.locationId)
 }
 @Test fun questCannotBeAcceptedFromAnotherLocation() {
  val r=GameEngine.perform(fresh(),GameAction.AcceptQuest("cart"))
  assertFalse(r.success)
  val atGuild=fresh().copy(player=fresh().player.copy(locationId="guild_hall"))
  assertTrue(GameEngine.perform(atGuild,GameAction.AcceptQuest("cart")).success)
 }
 @Test fun combatIsDeterministicAndAwardsRewardsOnce() {
  val s=fresh().copy(enemy=Enemy("test","Тестовый зверь",1,1,1,0,20,5))
  val a=GameEngine.perform(s,GameAction.Attack())
  val b=GameEngine.perform(s,GameAction.Attack())
  assertEquals(a.state.player.experience,b.state.player.experience)
  assertEquals(a.state.player.gold,b.state.player.gold)
  assertNull(a.state.enemy)
  assertTrue(a.state.flags.any{it.key=="beast_defeated"})
 }
 @Test fun deadCharacterCannotActAgain() {
  val s=fresh().copy(player=fresh().player.copy(health=1),enemy=Enemy("test","Враг",50,50,100,0,0,0))
  val dead=GameEngine.perform(s,GameAction.Attack())
  assertTrue(dead.state.gameOver)
  assertFalse(dead.state.player.alive)
  val after=GameEngine.perform(dead.state,GameAction.Move("ravenholm_gate"))
  assertFalse(after.success)
  assertEquals(dead.state,after.state)
 }
 @Test fun inventoryConsumesFoodAndWater() {
  val s=fresh().copy(player=fresh().player.copy(hunger=70,thirst=80))
  val bread=GameEngine.perform(s,GameAction.Use("bread"))
  assertTrue(bread.state.player.hunger<70)
  val water=GameEngine.perform(bread.state,GameAction.Use("water"))
  assertTrue(water.state.player.thirst<80)
 }
 @Test fun npcMovesAccordingToDailySchedule() {\n  val s=GameState(player=Player(locationId="inn"),worldMinutes=18*60L)\n  val next=GameEngine.perform(s,GameAction.Wait).state\n  assertEquals("inn",next.npcs.first{it.id=="sera"}.locationId)\n  assertEquals("inn",next.npcs.first{it.id=="ren"}.locationId)\n }\n @Test fun questCannotBeTurnedInAwayFromItsGiver() {\n  val atGuild=GameState(player=Player(locationId="guild_hall"),flags=listOf(WorldFlag("cart_clue","1"),WorldFlag("beast_defeated","1")),quests=WorldSeed.quests.map{if(it.id=="cart")it.copy(status="active")else it})\n  val away=GameEngine.perform(atGuild.copy(player=atGuild.player.copy(locationId="road_ravenholm")),GameAction.CompleteQuest("cart"))\n  assertFalse(away.success)\n  val returned=GameEngine.perform(atGuild,GameAction.CompleteQuest("cart"))\n  assertTrue(returned.success)\n }\n @Test fun craftedBandageConsumesMaterialsAndHeals() {\n  val s=fresh().copy(player=fresh().player.copy(locationId="forge",health=60),inventory=listOf(Item("cloth","Полотно","Ткань","material",quantity=1),Item("moon_mint","Лунная мята","Трава","material",quantity=3)))\n  val crafted=GameEngine.perform(s,GameAction.Craft("bandage"))\n  assertTrue(crafted.success)\n  assertEquals(2,crafted.state.inventory.first{it.id=="moon_mint"}.quantity)\n  assertFalse(crafted.state.inventory.any{it.id=="cloth"})\n  val healed=GameEngine.perform(crafted.state,GameAction.Use("bandage"))\n  assertEquals(75,healed.state.player.health)\n }\n @Test fun statPointsCannotBeSpentWhenEmpty() {
  val r=GameEngine.perform(fresh(),GameAction.Allocate("strength"))
  assertFalse(r.success)
  val earned=fresh().copy(player=fresh().player.copy(unspentPoints=1))
  val upgraded=GameEngine.perform(earned,GameAction.Allocate("strength"))
  assertEquals(6,upgraded.state.player.stats.strength)
  assertEquals(0,upgraded.state.player.unspentPoints)
 }
}
