package com.toweroflife.game

import org.junit.Assert.*
import org.junit.Test

class GameEngineTest {
 private fun fresh():GameState=GameState(player=Player(),inventory=WorldSeed.starterItems)

 @Test fun outsideWorldPublishesOneDeterministicBulletinAtDayRollover() {
  val start=GameState(player=Player(locationId="earth_apartment"),locations=WorldSeed.locations,worldMinutes=480)
  val initialNews=start.worldNews.size
  var state=start
  repeat(31) { state=GameEngine.perform(state,GameAction.Wait).state }
  assertEquals(1410L,state.worldMinutes)
  assertEquals(initialNews,state.worldNews.size)
  state=GameEngine.perform(state,GameAction.Wait).state
  assertEquals(1440L,state.worldMinutes)
  assertEquals(initialNews+1,state.worldNews.size)
  assertEquals("daily_perimeter_1",state.worldNews.last().id)
  assertEquals("confirmed",state.worldNews.last().reliability)
  state=GameEngine.perform(state,GameAction.Wait).state
  assertEquals(initialNews+1,state.worldNews.size)
 }

 @Test fun confirmedPerimeterEventTemporarilyBlocksTowerEntry() {
  val start=GameState(player=Player(locationId="earth_tower_entrance"),locations=WorldSeed.locations,worldMinutes=1430)
  val restricted=GameEngine.perform(start,GameAction.Wait).state
  assertTrue(restricted.flags.any{it.key=="tower_entry_restricted"&&it.value=="1"})
  val denied=GameEngine.perform(restricted,GameAction.EnterTower)
  assertFalse(denied.success)
  assertEquals("earth_tower_entrance",denied.state.player.locationId)
  assertEquals(restricted.player.gold,denied.state.player.gold)

  var nextDay=restricted
  repeat(47) { nextDay=GameEngine.perform(nextDay,GameAction.Wait).state }
  nextDay=GameEngine.perform(nextDay,GameAction.Wait).state
  assertEquals(2900L,nextDay.worldMinutes)
  assertFalse(nextDay.flags.any{it.key=="tower_entry_restricted"})
  assertTrue(GameEngine.perform(nextDay,GameAction.EnterTower).success)
 }

 @Test fun outsideWorldNewsAdvancesWhilePlayerIsInsideTower() {
  val start=GameState(player=Player(locationId="road_ravenholm"),locations=WorldSeed.locations,worldMinutes=1430)
  val advanced=GameEngine.perform(start,GameAction.Wait).state
  assertEquals("road_ravenholm",advanced.player.locationId)
  assertEquals("daily_perimeter_1",advanced.worldNews.last().id)
 }
 @Test fun outsideShopChecksMoneyAndStacksMatchingGoods() {
  val start=GameState(player=Player(locationId="earth_market",gold=100),locations=WorldSeed.locations)
  val bought=GameEngine.perform(start,GameAction.Buy("bottled_water",2))
  assertTrue(bought.success)
  assertEquals(90,bought.state.player.gold)
  assertEquals(2,bought.state.inventory.single{it.id=="bottled_water"}.quantity)
  val poor=start.copy(player=start.player.copy(gold=2))
  val denied=GameEngine.perform(poor,GameAction.Buy("sandwich"))
  assertFalse(denied.success)
  assertEquals(2,denied.state.player.gold)
 }
 @Test fun outsideSupplyEventChangesPersistedShopStockAndPurchases() {
  val start=GameState(player=Player(locationId="earth_market",gold=100),locations=WorldSeed.locations,worldMinutes=4310)
  val disrupted=GameEngine.perform(start,GameAction.Wait).state
  assertTrue(disrupted.flags.any{it.key=="outside_supply_disruption"&&it.value=="1"})
  assertEquals("daily_materials_3",disrupted.worldNews.last().id)
  assertEquals(0,GameEngine.outsideMarketStock(disrupted,"sandwich"))
  assertEquals(1,GameEngine.outsideMarketStock(disrupted,"bottled_water"))
  val denied=GameEngine.perform(disrupted,GameAction.Buy("sandwich"))
  assertFalse(denied.success)
  assertEquals(100,denied.state.player.gold)
  val bought=GameEngine.perform(disrupted,GameAction.Buy("bottled_water"))
  assertTrue(bought.success)
  assertEquals(0,GameEngine.outsideMarketStock(bought.state,"bottled_water"))
  assertEquals(0,GameEngine.outsideMarketStock(bought.state,"sandwich"))
 }

 @Test fun outsideShopSaleRestocksGoodsAndNextSupplyCycleRestoresNormalStock() {
  val disrupted=GameEngine.perform(GameState(player=Player(locationId="earth_market",gold=100),locations=WorldSeed.locations,worldMinutes=4310),GameAction.Wait).state
  val withSandwich=disrupted.copy(inventory=listOf(WorldSeed.outsideMarketItems.first{it.id=="sandwich"}.copy(quantity=2)))
  val sold=GameEngine.perform(withSandwich,GameAction.Sell("sandwich",2))
  assertTrue(sold.success)
  assertEquals(2,GameEngine.outsideMarketStock(sold.state,"sandwich"))
  var nextDay=sold.state.copy(worldMinutes=5740)
  nextDay=GameEngine.perform(nextDay,GameAction.Wait).state
  assertFalse(nextDay.flags.any{it.key=="outside_supply_disruption"})
  assertEquals(8,GameEngine.outsideMarketStock(nextDay,"sandwich"))
 }
 @Test fun outsideWorkConsumesFourHoursAndPaysOnlyOncePerDay() {
  val start=GameState(player=Player(locationId="earth_work",gold=10),locations=WorldSeed.locations,worldMinutes=480)
  val first=GameEngine.perform(start,GameAction.WorkShift)
  assertTrue(first.success)
  assertEquals(70,first.state.player.gold)
  assertEquals(720L,first.state.worldMinutes)
  val second=GameEngine.perform(first.state,GameAction.WorkShift)
  assertFalse(second.success)
  assertEquals(70,second.state.player.gold)
  assertEquals(720L,second.state.worldMinutes)
 }
 @Test fun workShiftCannotBePerformedAwayFromWorkplace() {
  val start=GameState(player=Player(locationId="earth_street"),locations=WorldSeed.locations)
  assertFalse(GameEngine.perform(start,GameAction.WorkShift).success)
 }
 @Test fun playerStartsOutsideAndMustReachTheEntranceToEnterTower() {
  val outside=GameState(player=Player(locationId="earth_apartment"),locations=WorldSeed.locations,discovered=listOf("earth_apartment"))
  val denied=GameEngine.perform(outside,GameAction.EnterTower)
  assertFalse(denied.success)
  val atEntrance=GameEngine.perform(outside,GameAction.Move("earth_street"))
  val atGate=GameEngine.perform(atEntrance.state,GameAction.Move("earth_tower_entrance"))
  val entered=GameEngine.perform(atGate.state,GameAction.EnterTower)
  assertTrue(entered.success)
  assertEquals("road_ravenholm",entered.state.player.locationId)
  assertTrue(entered.state.flags.any{it.key=="tower_entered" && it.value=="1"})
 }
 @Test fun TowerCanOnlyBeLeftFromItsDedicatedSafeBufferZone() {
  val unsafe=GameState(player=Player(locationId="road_ravenholm"),locations=WorldSeed.locations)
  assertFalse(GameEngine.perform(unsafe,GameAction.ExitTower).success)
  val atExit=unsafe.copy(player=unsafe.player.copy(locationId="tower_exit"),flags=listOf(WorldFlag("outside_return_location","earth_tower_entrance")))
  val exited=GameEngine.perform(atExit,GameAction.ExitTower)
  assertTrue(exited.success)
  assertEquals("earth_tower_entrance",exited.state.player.locationId)
 }
 @Test fun movementRequiresConnectedExit() {
  val s=fresh()
  val denied=GameEngine.perform(s,GameAction.Move("old_ruins"))
  assertFalse(denied.success)
  assertEquals("road_ravenholm",denied.state.player.locationId)
  val allowed=GameEngine.perform(s,GameAction.Move("ravenholm_gate"))
  assertTrue(allowed.success)
  assertEquals("ravenholm_gate",allowed.state.player.locationId)
 }
 @Test fun movementIsBlockedDuringCombat() {
  val s=fresh().copy(enemy=Enemy("test","Враг",10,10,1,0,0,0))
  val r=GameEngine.perform(s,GameAction.Move("ravenholm_gate"))
  assertFalse(r.success)
  assertEquals("road_ravenholm",r.state.player.locationId)
 }
 @Test fun inventorySlotLimitIsEnforced() {
  val full=fresh().copy(player=fresh().player.copy(locationId="forest_edge"),inventory=(1..20).map{Item("slot_"+it,"Предмет","Описание","material")})
  val r=GameEngine.perform(full,GameAction.Pickup("moon_mint"))
  assertFalse(r.success)
  assertEquals(20,r.state.inventory.size)
 }
 @Test fun pickingUpAnExistingStackUsesOneInventorySlot() {
  val existing=Item("moon_mint","Лунная мята","Серебристая лекарственная трава.","material",weight=.05,volume=.04,quantity=2)
  val s=fresh().copy(player=fresh().player.copy(locationId="forest_edge"),inventory=listOf(existing))
  val result=GameEngine.perform(s,GameAction.Pickup("moon_mint"))
  assertTrue(result.success)
  assertEquals(1,result.state.inventory.size)
  assertEquals(5,result.state.inventory.single().quantity)
 }

 @Test fun marketPurchaseCannotExceedInventorySlotLimit() {
  val full=fresh().copy(
   player=fresh().player.copy(locationId="market_square",gold=1000),
   inventory=(1..20).map{Item("slot_"+it,"Предмет","Описание","material")}
  )
  val result=GameEngine.perform(full,GameAction.Buy("bread"))
  assertFalse(result.success)
  assertEquals(1000,result.state.player.gold)
  assertEquals(20,result.state.inventory.size)
 }

 @Test fun marketPurchaseStacksMatchingItemsWithoutUsingAnotherSlot() {
  val bread=WorldSeed.starterItems.first{it.id=="bread"}
  val s=fresh().copy(player=fresh().player.copy(locationId="market_square",gold=100),inventory=listOf(bread.copy(quantity=2)))
  val result=GameEngine.perform(s,GameAction.Buy("bread",2))
  assertTrue(result.success)
  assertEquals(1,result.state.inventory.size)
  assertEquals(4,result.state.inventory.single().quantity)
 }

 @Test fun forestEncounterUsesLocationSpecificCreature() {
  val s=GameState(player=Player(locationId="forest_edge"))
  val r=GameEngine.perform(s,GameAction.Move("deep_forest"))
  assertEquals("Шипастый волк",r.state.enemy?.name)
 }
 @Test fun defeatedCreatureLeavesSalvageAtItsLocation() {
  val s=fresh().copy(player=fresh().player.copy(locationId="forest_edge"),enemy=Enemy("test","Зверь",1,1,1,0,10,2,"claw_fragment"))
  val win=GameEngine.perform(s,GameAction.Attack())
  assertTrue(win.state.flags.any{it.key=="loot_forest_edge"})
  val loot=GameEngine.perform(win.state,GameAction.Pickup("loot"))
  assertTrue(loot.success)
  assertTrue(loot.state.inventory.any{it.id=="claw_fragment"})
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
 @Test fun equippedWeaponAddsItsAttackValueToDamage() {
  val enemy=Enemy("test","Враг",100,100,1,0,0,0)
  val base=fresh().copy(enemy=enemy)
  val weapon=Item("test_sword","Меч","Тестовый меч","weapon",attack=7,equipped=true)
  val plain=GameEngine.perform(base,GameAction.Attack()).state.enemy!!.health
  val armed=GameEngine.perform(base.copy(inventory=base.inventory+weapon),GameAction.Attack()).state.enemy!!.health
  assertEquals(7,plain-armed)
 }

 @Test fun combatSkillRankImprovesSubsequentAttackDamage() {
  val enemy=Enemy("test","Враг",100,100,1,0,0,0)
  val base=fresh().copy(enemy=enemy)
  val novice=GameEngine.perform(base,GameAction.Attack()).state.enemy!!.health
  val trained=base.copy(player=base.player.copy(skills=listOf(SkillProgress("combat","Бой",uses=10,experience=100,rank=2))))
  val expert=GameEngine.perform(trained,GameAction.Attack()).state.enemy!!.health
  assertEquals(1,novice-expert)
 }

 @Test fun equippedArmorReducesDamageDuringCombat() {
  val base=fresh().copy(enemy=Enemy("test","Враг",100,100,20,0,0,0))
  val plain=GameEngine.perform(base,GameAction.Attack()).state.player.health
  val armor=Item("test_armor","Броня","Тестовая броня","armor",defense=6,equipped=true)
  val protected=GameEngine.perform(base.copy(inventory=base.inventory+armor),GameAction.Attack()).state.player.health
  assertEquals(6,protected-plain)
 }

 @Test fun attackStylesTradeDamageForExposure() {
  val base=fresh().copy(enemy=Enemy("test","Враг",100,100,12,0,0,0))
  val careful=GameEngine.perform(base,GameAction.Attack("careful")).state
  val heavy=GameEngine.perform(base,GameAction.Attack("heavy")).state
  val quick=GameEngine.perform(base,GameAction.Attack("quick")).state
  assertTrue(heavy.enemy!!.health < careful.enemy!!.health)
  assertTrue(quick.enemy!!.health > careful.enemy!!.health)
  assertTrue(heavy.player.health < careful.player.health)
  assertTrue(quick.player.health > careful.player.health)
 }
 @Test fun successfulFleeRequiresARealSaferConnectedExit() {
  val isolated=Location("isolated","Изолированное место","Тест","Нет безопасных выходов.",emptyList(),danger=3)
  val s=fresh().copy(
   player=fresh().player.copy(locationId="isolated",stats=Stats(agility=20,perception=20)),
   locations=listOf(isolated),
   enemy=Enemy("test","Враг",50,50,1,0,0,0)
  )
  // Even with the maximum escape chance, there is nowhere the character can retreat.
  val result=GameEngine.perform(s,GameAction.Flee)
  assertEquals("isolated",result.state.player.locationId)
  assertNotNull(result.state.enemy)
 }
 @Test fun successfulFleeUsesOnlyAnExistingConnectedSaferLocation() {
  val dangerous=Location("danger","Опасная зона","Тест","Опасно.",listOf("safe"),danger=3)
  val safe=Location("safe","Безопасная зона","Тест","Тихо.",emptyList(),danger=0)
  val s=fresh().copy(
   player=fresh().player.copy(locationId="danger",stats=Stats(agility=20,perception=20)),
   locations=listOf(dangerous,safe),
   enemy=Enemy("test","Враг",50,50,1,0,0,0),
   turn=0
  )
  val result=GameEngine.perform(s,GameAction.Flee)
  assertTrue(result.success)
  assertEquals("safe",result.state.player.locationId)
  assertNull(result.state.enemy)
 }
 @Test fun equippedArmorReducesDamageWhenRetreatFails() {
  val base=fresh().copy(
   player=fresh().player.copy(stats=Stats(agility=1,perception=1,vitality=5),health=100),
   enemy=Enemy("test","Враг",50,50,20,0,0,0),
   turn=0
  )
  val unarmored=GameEngine.perform(base,GameAction.Flee)
  val armored=GameEngine.perform(base.copy(inventory=base.inventory+Item("heavy_armor","Доспех","Тяжёлая броня","armor",defense=8,equipped=true)),GameAction.Flee)
  assertTrue(unarmored.message.contains("не удалось"))
  assertTrue(armored.message.contains("не удалось"))
  assertEquals(8,armored.state.player.health-unarmored.state.player.health)
  assertNotNull(armored.state.enemy)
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
 @Test fun npcMovesAccordingToDailySchedule() {
  val s=GameState(player=Player(locationId="inn"),worldMinutes=18*60L)
  val next=GameEngine.perform(s,GameAction.Wait).state
  assertEquals("ravenholm_gate",next.npcs.first{it.id=="sera"}.locationId)
  assertEquals("ravenholm_gate",next.npcs.first{it.id=="ren"}.locationId)
  assertEquals("schedule:inn",next.npcs.first{it.id=="sera"}.currentGoalId)
  assertTrue(next.npcs.first{it.id=="sera"}.planActionIds.isNotEmpty())
 }
 @Test fun questCannotBeTurnedInAwayFromItsGiver() {
  val atGuild=GameState(player=Player(locationId="guild_hall"),flags=listOf(WorldFlag("cart_clue","1"),WorldFlag("beast_defeated","1")),quests=WorldSeed.quests.map{if(it.id=="cart")it.copy(status="active")else it})
  val away=GameEngine.perform(atGuild.copy(player=atGuild.player.copy(locationId="road_ravenholm")),GameAction.CompleteQuest("cart"))
  assertFalse(away.success)
  val returned=GameEngine.perform(atGuild,GameAction.CompleteQuest("cart"))
  assertTrue(returned.success)
 }
 @Test fun craftedBandageConsumesMaterialsAndHeals() {
  val s=fresh().copy(player=fresh().player.copy(locationId="forge",health=60),inventory=listOf(Item("cloth","Полотно","Ткань","material",quantity=1),Item("moon_mint","Лунная мята","Трава","material",quantity=3)))
  val crafted=GameEngine.perform(s,GameAction.Craft("bandage"))
  assertTrue(crafted.success)
  assertEquals(2,crafted.state.inventory.first{it.id=="moon_mint"}.quantity)
  assertFalse(crafted.state.inventory.any{it.id=="cloth"})
  val healed=GameEngine.perform(crafted.state,GameAction.Use("bandage"))
  assertEquals(75,healed.state.player.health)
 }

 @Test fun bandageStopsAnUntreatedBleedingWoundAndPreventsFurtherLoss() {
  val injury=BodyInjury("bleed_test","torso","Рваная рана",30,"Глубокая рана",10)
  val body=BodyState(
   parts=BodyState().parts.map{if(it.id=="torso")it.copy(bleeding=2)else it},
   injuries=listOf(injury)
  )
  val wounded=fresh().copy(player=fresh().player.copy(health=70,body=body),inventory=listOf(WorldSeed.marketItems.first{it.id=="bandage"}))
  val treated=GameEngine.perform(wounded,GameAction.Use("bandage"))
  assertTrue(treated.success)
  assertTrue(treated.state.player.body.injuries.first().treated)
  assertEquals(0,treated.state.player.body.parts.first{it.id=="torso"}.bleeding)
  val afterTime=GameEngine.perform(treated.state,GameAction.Wait)
  assertEquals(treated.state.player.health,afterTime.state.player.health)
  assertTrue(afterTime.state.player.alive)
 }

 @Test fun needsAdvanceGraduallyWithTime() {
  val next=GameEngine.perform(fresh(),GameAction.Wait).state.player
  assertEquals(1,next.hunger)
  assertEquals(1,next.thirst)
  assertEquals(1,next.fatigue)
 }
 @Test fun herbsQuestProgressSurvivesCrafting() {
  val s=GameState(player=Player(locationId="apothecary"),flags=listOf(WorldFlag("herbs","1")),inventory=listOf(Item("moon_mint","Лунная мята","Трава","material",quantity=2)),quests=WorldSeed.quests.map{if(it.id=="herbs")it.copy(status="active")else it})
  val completed=GameEngine.perform(s,GameAction.CompleteQuest("herbs"))
  assertTrue(completed.success)
  assertEquals("completed",completed.state.quests.first{it.id=="herbs"}.status)
 }
 @Test fun statPointsCannotBeSpentWhenEmpty() {
  val r=GameEngine.perform(fresh(),GameAction.Allocate("strength"))
  assertFalse(r.success)
  val earned=fresh().copy(player=fresh().player.copy(unspentPoints=1))
  val upgraded=GameEngine.perform(earned,GameAction.Allocate("strength"))
  assertEquals(6,upgraded.state.player.stats.strength)
  assertEquals(0,upgraded.state.player.unspentPoints)
 }
 @Test fun intelligenceAcceleratesCraftingSkillExperience() {
  val materials=listOf(Item("cloth","Полотно","Ткань","material"),Item("moon_mint","Лунная мята","Трава","material",quantity=2))
  val base=fresh().copy(player=fresh().player.copy(locationId="forge"),inventory=materials)
  val ordinary=GameEngine.perform(base,GameAction.Craft("bandage")).state.player.skills.first{it.id=="crafting"}.experience
  val intelligent=base.copy(player=base.player.copy(stats=base.player.stats.copy(intelligence=15)))
  val accelerated=GameEngine.perform(intelligent,GameAction.Craft("bandage")).state.player.skills.first{it.id=="crafting"}.experience
  assertTrue(accelerated>ordinary)
 }

 @Test fun willpowerReducesFatigueAccumulationDuringLongRest() {
  val base=fresh().copy(player=fresh().player.copy(locationId="ravenholm_gate",fatigue=70))
  val ordinary=GameEngine.perform(base,GameAction.Rest).state.player.fatigue
  val resolute=base.copy(player=base.player.copy(stats=base.player.stats.copy(willpower=20)))
  val resistant=GameEngine.perform(resolute,GameAction.Rest).state.player.fatigue
  assertTrue(resistant<ordinary)
 }

 @Test fun allocatingVitalityIncreasesMaximumAndCurrentHealth() {
  val injured=fresh().copy(player=fresh().player.copy(health=70,unspentPoints=1))
  val upgraded=GameEngine.perform(injured,GameAction.Allocate("vitality")).state.player
  assertEquals(105,upgraded.maxHealth)
  assertEquals(75,upgraded.health)
  assertEquals(0,upgraded.unspentPoints)
 }

 @Test fun explorationAndCombatAdvanceRelevantSkillsAndTrackWounds() {
  val moved=GameEngine.perform(fresh(),GameAction.Move("ravenholm_gate")).state
  assertTrue(moved.player.skills.any{it.id=="exploration"&&it.uses==1})
  val combat=fresh().copy(enemy=Enemy("test","Враг",50,50,12,0,0,0))
  val attacked=GameEngine.perform(combat,GameAction.Attack()).state
  assertTrue(attacked.player.skills.any{it.id=="combat"&&it.uses==1})
  assertTrue(attacked.player.body.injuries.isNotEmpty())
  assertTrue(attacked.player.body.parts.any{it.condition<100})
 }

 @Test fun perceptionImprovesExplorationSkillExperience() {
  val base=fresh()
  val ordinary=GameEngine.perform(base,GameAction.Move("ravenholm_gate")).state.player.skills.first{it.id=="exploration"}.experience
  val perceptive=base.copy(player=base.player.copy(stats=base.player.stats.copy(perception=15)))
  val enhanced=GameEngine.perform(perceptive,GameAction.Move("ravenholm_gate")).state.player.skills.first{it.id=="exploration"}.experience
  assertTrue(enhanced>ordinary)
 }

 @Test fun socialSkillRankImprovesRelationshipGain() {
  val base=fresh().copy(player=fresh().player.copy(locationId="ravenholm_gate"))
  val novice=GameEngine.perform(base,GameAction.Talk("marek")).state.npcs.first{it.id=="marek"}.relation
  val trained=base.copy(player=base.player.copy(skills=listOf(SkillProgress("social","Общение",rank=3))))
  val expert=GameEngine.perform(trained,GameAction.Talk("marek")).state.npcs.first{it.id=="marek"}.relation
  assertEquals(2,expert-novice)
 }

 @Test fun survivalSkillRankReducesHungerAndThirstGrowth() {
  val base=fresh().copy(player=fresh().player.copy(locationId="ravenholm_gate",hunger=10,thirst=10))
  val novice=GameEngine.perform(base,GameAction.Rest).state.player
  val trained=base.copy(player=base.player.copy(skills=listOf(SkillProgress("survival","Выживание",rank=10))))
  val expert=GameEngine.perform(trained,GameAction.Rest).state.player
  assertTrue(expert.hunger<novice.hunger)
  assertTrue(expert.thirst<novice.thirst)
 }

 @Test fun talkingTrainsSocialSkill() {
  val s=fresh().copy(player=fresh().player.copy(locationId="ravenholm_gate"))
  val result=GameEngine.perform(s,GameAction.Talk("marek"))
  assertEquals(1,result.state.player.skills.first{it.id=="social"}.uses)
 }

 @Test fun dialogueCannotRaiseNpcRelationshipAboveMaximum() {
  val s=fresh().copy(
   player=fresh().player.copy(locationId="ravenholm_gate"),
   npcs=WorldSeed.npcs.map{if(it.id=="marek")it.copy(relation=100)else it}
  )
  val result=GameEngine.perform(s,GameAction.Talk("marek"))
  assertTrue(result.success)
  assertEquals(100,result.state.npcs.first{it.id=="marek"}.relation)
 }


 @Test fun runeShardUnlocksArcaneBoltAndIsConsumed() {
  val shard=Item("rune_shard","Рунический осколок","Фрагмент руны.","material")
  val state=fresh().copy(player=fresh().player.copy(locationId="ravenholm_gate"),inventory=fresh().inventory+shard)
  val learned=GameEngine.perform(state,GameAction.LearnSpell("arcane_bolt"))
  assertTrue(learned.success)
  assertTrue("arcane_bolt" in learned.state.player.knownSpells)
  assertFalse(learned.state.inventory.any{it.id=="rune_shard"})
  assertTrue(learned.state.player.skills.any{it.id=="magic"&&it.experience==25})
 }

 @Test fun runeStudyIsBlockedOutsideSafeZonesAndDuringCombat() {
  val shard=Item("rune_shard","Рунический осколок","Фрагмент руны.","material")
  val unsafe=fresh().copy(inventory=fresh().inventory+shard)
  val denied=GameEngine.perform(unsafe,GameAction.LearnSpell("arcane_bolt"))
  assertFalse(denied.success)
  assertFalse("arcane_bolt" in denied.state.player.knownSpells)
  assertTrue(denied.state.inventory.any{it.id=="rune_shard"})
 }

 @Test fun arcaneBoltConsumesManaAndDealsDeterministicDamage() {
  val state=fresh().copy(
   player=fresh().player.copy(knownSpells=listOf("arcane_bolt"),mana=20),
   enemy=Enemy("target","Цель",40,40,1,0,0,0)
  )
  val result=GameEngine.perform(state,GameAction.CastSpell("arcane_bolt"))
  assertTrue(result.success)
  assertEquals(33,result.state.enemy?.health)
  assertEquals(12,result.state.player.mana)
  assertEquals(1,result.state.player.skills.first{it.id=="magic"}.uses)
 }

 @Test fun unknownSpellCannotBeCastOrInvented() {
  val state=fresh().copy(enemy=Enemy("target","Цель",40,40,1,0,0,0))
  val result=GameEngine.perform(state,GameAction.CastSpell("meteor"))
  assertFalse(result.success)
  assertEquals(40,result.state.enemy?.health)
  assertEquals(35,result.state.player.mana)
 }

 @Test fun insufficientManaDoesNotConsumeTurnOrChangeCombat() {
  val state=fresh().copy(
   player=fresh().player.copy(knownSpells=listOf("arcane_bolt"),mana=7),
   enemy=Enemy("target","Цель",40,40,1,0,0,0)
  )
  val result=GameEngine.perform(state,GameAction.CastSpell("arcane_bolt"))
  assertFalse(result.success)
  assertEquals(40,result.state.enemy?.health)
  assertEquals(7,result.state.player.mana)
  assertEquals(0,result.state.turn)
 }

 @Test fun safeRestRestoresManaAndIntelligenceIncreasesManaCapacity() {
  val state=fresh().copy(player=fresh().player.copy(locationId="ravenholm_gate",mana=0,unspentPoints=1))
  val upgraded=GameEngine.perform(state,GameAction.Allocate("intelligence")).state.player
  assertEquals(37,upgraded.maxMana)
  val rested=GameEngine.perform(state.copy(player=upgraded.copy(mana=0)),GameAction.Rest).state.player
  assertTrue(rested.mana>0)
  assertTrue(rested.mana<=rested.maxMana)
 }

 @Test fun oldSaveModelsHaveSafeDefaults() {
  val player=Player()
  assertEquals(6,player.body.parts.size)
  assertTrue(player.body.injuries.isEmpty())
  assertTrue(player.skills.isEmpty())
 }

 @Test fun untreatedBleedingCanCausePermanentDeathOverTime() {
  val body=BodyState(injuries=listOf(BodyInjury("bleed","torso","Рана",30,"Глубокая рана",10)))
  val wounded=fresh().copy(player=fresh().player.copy(health=5,body=body))
  val result=GameEngine.perform(wounded,GameAction.Wait)
  assertEquals(0,result.state.player.health)
  assertFalse(result.state.player.alive)
  assertTrue(result.state.gameOver)
 }


 @Test fun fractionalBleedingAccumulatesAcrossHalfHourWaits() {
  val body=BodyState(injuries=listOf(BodyInjury("slow_bleed","torso","Небольшая рана",5,"Кровотечение",1)))
  val wounded=fresh().copy(player=fresh().player.copy(health=100,body=body))
  val first=GameEngine.perform(wounded,GameAction.Wait)
  assertEquals(100,first.state.player.health)
  val second=GameEngine.perform(first.state,GameAction.Wait)
  assertEquals(99,second.state.player.health)
  assertEquals(540L,second.state.worldMinutes)
 }


 @Test fun lethalAttackEndsCombatBeforeEnemyCanRetaliate() {
  val s=fresh().copy(
   player=fresh().player.copy(health=73),
   enemy=Enemy("fragile","Раненый противник",1,1,99,0,0,20)
  )
  val result=GameEngine.perform(s,GameAction.Attack("careful"))
  assertNull(result.state.enemy)
  assertEquals(73,result.state.player.health)
  assertTrue(result.state.player.alive)
  assertTrue(result.state.flags.any{it.key=="defeated_"+result.state.player.locationId})
 }

 @Test fun levelUpHealingOccursOnlyWhenExperienceActuallyRaisesLevel() {
  val s=fresh().copy(
   player=fresh().player.copy(health=73,experience=95),
   enemy=Enemy("fragile","Раненый противник",1,1,99,0,10,0)
  )
  val result=GameEngine.perform(s,GameAction.Attack("careful"))
  assertEquals(2,result.state.player.level)
  assertEquals(78,result.state.player.health)
  assertEquals(105,result.state.player.maxHealth)
 }


 @Test fun shopkeeperReportsActualSupplyDisruptionAndAvailableStock() {
  val state=GameState(
   player=Player(locationId="earth_market"),
   flags=listOf(
    WorldFlag("outside_supply_disruption","1"),
    WorldFlag("outside_stock_sandwich","0"),
    WorldFlag("outside_stock_bottled_water","1"),
    WorldFlag("outside_stock_power_bank","0"),
    WorldFlag("outside_stock_first_aid_kit","1")
   )
  )
  val result=GameEngine.perform(state,GameAction.Talk("irina_earth"))
  assertTrue(result.success)
  assertTrue(result.message.contains("Поставка задержалась"))
  assertTrue(result.message.contains("Сэндвич"))
  assertTrue(result.message.contains("Внешний аккумулятор"))
  assertTrue(result.message.contains("Бутылка воды — 1"))
  assertTrue(result.message.contains("Аптечка — 1"))
 }

 @Test fun shopkeeperDistinguishesPlayerDepletedStockFromSupplyDisruption() {
  val state=GameState(
   player=Player(locationId="earth_market"),
   flags=listOf(WorldFlag("outside_stock_sandwich","0"))
  )
  val result=GameEngine.perform(state,GameAction.Talk("irina_earth"))
  assertTrue(result.success)
  assertTrue(result.message.contains("Часть товара уже разобрали"))
  assertTrue(result.message.contains("Сэндвич"))
  assertFalse(result.message.contains("Поставка задержалась"))
 }

 @Test fun shopkeeperReportsRestoredShelvesAfterSupplyCycleEnds() {
  val state=GameState(player=Player(locationId="earth_market"))
  val result=GameEngine.perform(state,GameAction.Talk("irina_earth"))
  assertTrue(result.success)
  assertTrue(result.message.contains("поставка пришла полностью"))
  assertTrue(result.message.contains("Всё основное есть"))
 }

 @Test fun publicTransportToTowerChargesFareAndAdvancesSharedTime() {
  val start=GameState(player=Player(locationId="earth_transport",gold=12),locations=WorldSeed.locations,worldMinutes=600)
  val result=GameEngine.perform(start,GameAction.TravelToTower)
  assertTrue(result.success)
  assertEquals("earth_tower_entrance",result.state.player.locationId)
  assertEquals(7,result.state.player.gold)
  assertEquals(630L,result.state.worldMinutes)
  assertTrue(result.state.discovered.contains("earth_tower_entrance"))
 }

 @Test fun publicTransportRejectsInsufficientFareWithoutChangingState() {
  val start=GameState(player=Player(locationId="earth_transport",gold=4),locations=WorldSeed.locations,worldMinutes=600)
  val result=GameEngine.perform(start,GameAction.TravelToTower)
  assertFalse(result.success)
  assertEquals(start.player.locationId,result.state.player.locationId)
  assertEquals(4,result.state.player.gold)
  assertEquals(600L,result.state.worldMinutes)
 }

 @Test fun publicTransportCannotBeUsedAwayFromTransportHub() {
  val start=GameState(player=Player(locationId="earth_street",gold=20),locations=WorldSeed.locations)
  val result=GameEngine.perform(start,GameAction.TravelToTower)
  assertFalse(result.success)
  assertEquals("earth_street",result.state.player.locationId)
  assertEquals(20,result.state.player.gold)
 }

 @Test fun unconsciousNpcDoesNotTeleportAlongItsDailySchedule() {
  val start=GameState(
   player=Player(locationId="inn"),
   npcs=WorldSeed.npcs.map{if(it.id=="ren")it.copy(locationId="guild_hall",status="unconscious")else it},
   worldMinutes=18*60L
  )
  val next=GameEngine.perform(start,GameAction.Wait).state
  val ren=next.npcs.first{it.id=="ren"}
  assertEquals("guild_hall",ren.locationId)
  assertEquals("unconscious",ren.status)
 }

 @Test fun npcScheduleCannotMoveCharacterToUnknownLocation() {
  val start=GameState(
   player=Player(locationId="inn"),
   npcs=WorldSeed.npcs.map{if(it.id=="ren")it.copy(schedule=mapOf("evening" to "invented_location"))else it},
   worldMinutes=18*60L
  )
  val next=GameEngine.perform(start,GameAction.Wait).state
  assertEquals("guild_hall",next.npcs.first{it.id=="ren"}.locationId)
 }


 @Test fun modernWorldNpcsFollowDifferentSchedulesWhilePlayerIsInsideTower() {
  var state=GameState(
   player=Player(locationId="road_ravenholm"),
   worldMinutes=710L
  )
  state=GameEngine.perform(state,GameAction.Wait).state
  assertEquals("earth_market",state.npcs.first{it.id=="irina_earth"}.locationId)
  assertEquals("earth_work",state.npcs.first{it.id=="pavel_earth"}.locationId)
  assertEquals("earth_street",state.npcs.first{it.id=="alina_earth"}.locationId)

  repeat(12){state=GameEngine.perform(state,GameAction.Wait).state}
  assertEquals("earth_street",state.npcs.first{it.id=="irina_earth"}.locationId)
  val pavel=state.npcs.first{it.id=="pavel_earth"}
  assertEquals("earth_street",pavel.locationId)
  assertEquals("schedule:earth_transport",pavel.currentGoalId)
  assertEquals(listOf("move:earth_street->earth_transport"),pavel.planActionIds)
  assertEquals("earth_market",state.npcs.first{it.id=="alina_earth"}.locationId)
  assertEquals("road_ravenholm",state.player.locationId)
 }


 @Test fun npcUsesPlannedRouteAndMovesOneConnectedLocationPerTick() {
  val start=GameState(
   player=Player(locationId="road_ravenholm"),
   npcs=WorldSeed.npcs.map{if(it.id=="sera")it.copy(locationId="guild_hall")else it},
   worldMinutes=18*60L
  )
  val first=GameEngine.perform(start,GameAction.Wait).state
  val sera1=first.npcs.first{it.id=="sera"}
  assertEquals("ravenholm_gate",sera1.locationId)
  assertEquals("schedule:inn",sera1.currentGoalId)
  assertEquals(listOf("move:ravenholm_gate->market_square", "move:market_square->inn"),sera1.planActionIds)

  val second=GameEngine.perform(first,GameAction.Wait).state
  val sera2=second.npcs.first{it.id=="sera"}
  assertEquals("market_square",sera2.locationId)
  assertEquals("schedule:inn",sera2.currentGoalId)

  val third=GameEngine.perform(second,GameAction.Wait).state
  assertEquals("inn",third.npcs.first{it.id=="sera"}.locationId)
 }

 @Test fun npcPlannerDoesNotTeleportAcrossDisconnectedLocations() {
  val locations=WorldSeed.locations.map {
   if(it.id=="guild_hall") it.copy(exits=emptyList()) else it
  }
  val start=GameState(
   player=Player(locationId="road_ravenholm"),
   locations=locations,
   npcs=WorldSeed.npcs.map{if(it.id=="sera")it.copy(locationId="guild_hall")else it},
   worldMinutes=18*60L
  )
  val next=GameEngine.perform(start,GameAction.Wait).state
  val sera=next.npcs.first{it.id=="sera"}
  assertEquals("guild_hall",sera.locationId)
  assertNull(sera.currentGoalId)
 }

}
