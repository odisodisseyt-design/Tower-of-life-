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
 @Test fun statPointsCannotBeSpentWhenEmpty() {
  val r=GameEngine.perform(fresh(),GameAction.Allocate("strength"))
  assertFalse(r.success)
  val earned=fresh().copy(player=fresh().player.copy(unspentPoints=1))
  val upgraded=GameEngine.perform(earned,GameAction.Allocate("strength"))
  assertEquals(6,upgraded.state.player.stats.strength)
  assertEquals(0,upgraded.state.player.unspentPoints)
 }
}
