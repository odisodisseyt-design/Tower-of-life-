package com.toweroflife.game

import kotlin.math.max
import kotlin.math.min

sealed class GameAction {
 data class Move(val id:String):GameAction()
 data object EnterTower:GameAction()
 data object ExitTower:GameAction()
 data object WorkShift:GameAction()
 data object TravelToTower:GameAction()
 data class Talk(val id:String):GameAction()
 data class AdjustRelation(val id:String,val delta:Int):GameAction()
 data class AcceptQuest(val id:String):GameAction()
 data class CompleteQuest(val id:String):GameAction()
 data class Pickup(val id:String):GameAction()
 data class Use(val id:String):GameAction()
 data class Equip(val id:String):GameAction()
 data class Buy(val id:String,val amount:Int=1):GameAction()
 data class Sell(val id:String,val amount:Int=1):GameAction()
 data class Craft(val recipe:String):GameAction()
 data class Attack(val style:String="careful"):GameAction()
 data class LearnSpell(val id:String):GameAction()
 data class CastSpell(val id:String):GameAction()
 data object Flee:GameAction()
 data object Rest:GameAction()
 data class Allocate(val stat:String):GameAction()
 data object Wait:GameAction()
}
data class ActionResult(val state:GameState,val message:String,val success:Boolean=true)

object GameEngine {
 private const val MAX_WEIGHT=18.0
 private const val MAX_VOLUME=22.0
 fun perform(s:GameState,a:GameAction):ActionResult {
  if(!s.player.alive || s.gameOver) return ActionResult(s,"История завершена: персонаж погиб.",false)
  return when(a) {
   is GameAction.Move -> move(s,a.id)
   GameAction.EnterTower -> enterTower(s)
   GameAction.ExitTower -> exitTower(s)
   GameAction.WorkShift -> workShift(s)
   GameAction.TravelToTower -> travelToTower(s)
   is GameAction.Talk -> talk(s,a.id)
   is GameAction.AdjustRelation -> adjustRelation(s,a.id,a.delta)
   is GameAction.AcceptQuest -> accept(s,a.id)
   is GameAction.CompleteQuest -> complete(s,a.id)
   is GameAction.Pickup -> pickup(s,a.id)
   is GameAction.Use -> use(s,a.id)
   is GameAction.Equip -> equip(s,a.id)
   is GameAction.Buy -> trade(s,a.id,a.amount,true)
   is GameAction.Sell -> trade(s,a.id,a.amount,false)
   is GameAction.Craft -> craft(s,a.recipe)
   is GameAction.Attack -> attack(s,a.style)
   is GameAction.LearnSpell -> learnSpell(s,a.id)
   is GameAction.CastSpell -> castSpell(s,a.id)
   GameAction.Flee -> flee(s)
   GameAction.Rest -> rest(s)
   is GameAction.Allocate -> allocate(s,a.stat)
   GameAction.Wait -> tick(s,30)
  }
 }
 private fun flag(s:GameState,k:String)=s.flags.any{it.key==k}
 fun outsideMarketStock(s:GameState,id:String):Int {
  val stored=s.flags.firstOrNull{it.key=="outside_stock_"+id}?.value?.toIntOrNull()
  if(stored!=null)return stored.coerceAtLeast(0)
  if(!flag(s,"outside_supply_disruption"))return 8
  return when(id){"sandwich"->0;"bottled_water"->1;"power_bank"->0;"first_aid_kit"->1;else->0}
 }
 private fun fitsInventory(items:List<Item>):Boolean =
  items.size<=20 && items.sumOf{it.weight*it.quantity}<=MAX_WEIGHT && items.sumOf{it.volume*it.quantity}<=MAX_VOLUME
 private fun addToInventory(items:List<Item>,item:Item):List<Item> {
  val existing=items.firstOrNull{it.id==item.id}
  return if(existing==null)items+item else items.map{if(it.id==item.id)it.copy(quantity=it.quantity+item.quantity)else it}
 }
 private fun train(p:Player,id:String,name:String,xpGain:Int=10):Player {
  val current=p.skills.firstOrNull{it.id==id}?:SkillProgress(id,name)
  val next=current.copy(uses=current.uses+1,experience=current.experience+xpGain,rank=1+(current.experience+xpGain)/100)
  return p.copy(skills=if(p.skills.any{it.id==id})p.skills.map{if(it.id==id)next else it}else p.skills+next)
 }
 private fun wound(p:Player,damage:Int,turn:Long):Player {
  val partId=listOf("torso","left_arm","right_arm","left_leg","right_leg","head")[(turn%6).toInt()]
  val old=p.body.parts.firstOrNull{it.id==partId}?:BodyPartState(partId,partId)
  val bleed=if(damage>=10)1 else 0
  val updated=old.copy(condition=(old.condition-damage).coerceAtLeast(0),pain=(old.pain+damage).coerceAtMost(100),bleeding=(old.bleeding+bleed).coerceAtMost(10))
  val injury=BodyInjury("injury_"+turn+"_"+partId,partId,if(damage>=10)"Рваная рана" else "Ушиб",damage.coerceAtMost(100),"Повреждение: "+updated.name+".",bleed)
  return p.copy(body=p.body.copy(parts=p.body.parts.map{if(it.id==partId)updated else it},injuries=(p.body.injuries+injury).takeLast(100)))
 }
 private fun setFlag(s:GameState,k:String)=s.copy(flags=s.flags.filterNot{it.key==k}+WorldFlag(k,"1"))
 private fun log(s:GameState,title:String,text:String)=s.copy(journal=(s.journal+JournalEntry("event_"+(s.turn+1),title,text,System.currentTimeMillis())).takeLast(300),turn=s.turn+1)
 private fun enterTower(s:GameState):ActionResult {
  if(s.player.locationId!="earth_tower_entrance") return ActionResult(s,"Чтобы войти в Башню, нужно добраться до её внешнего входа.",false)
  if(flag(s,"tower_entry_restricted")) return ActionResult(s,"Вход временно закрыт городскими службами: на внешнем периметре проводится проверка. Попробуй вернуться после смены суток.",false)
  val alreadyInside=s.flags.any{it.key=="tower_entered" && it.value=="1"}
  val n=s.copy(
   player=s.player.copy(locationId="road_ravenholm"),
   discovered=(s.discovered+"road_ravenholm").distinct(),
   flags=s.flags.filterNot{it.key=="outside_return_location"||it.key=="tower_entered"}+
    WorldFlag("outside_return_location","earth_tower_entrance")+WorldFlag("tower_entered","1")
  )
  val entered=tick(n,10).state
  val message=if(alreadyInside) "Ты проходишь через знакомый вход и снова оказываешься на старой дороге Эйдара."
   else "За внешним порогом исчезает шум современного города. Перед тобой — старая дорога первого этажа Башни, ведущая к стенам Равенхольма."
  return ActionResult(log(entered,"Вход в Башню",message),message)
 }
 private fun exitTower(s:GameState):ActionResult {
  val here=s.locations.firstOrNull{it.id==s.player.locationId}
   ?: return ActionResult(s,"Текущее место не найдено.",false)
  if(here.region.startsWith("Земля")) return ActionResult(s,"Ты уже находишься во внешнем мире.",false)
  if(!here.safe || here.id!="tower_exit") return ActionResult(s,"Покинуть Башню можно только через специальную безопасную зону выхода.",false)
  val returnId=s.flags.firstOrNull{it.key=="outside_return_location"}?.value ?: "earth_tower_entrance"
  val destination=s.locations.firstOrNull{it.id==returnId && it.region.startsWith("Земля")}
   ?: return ActionResult(s,"Внешний выход сейчас недоступен. Ничего не изменилось.",false)
  val n=tick(s.copy(player=s.player.copy(locationId=destination.id),discovered=(s.discovered+destination.id).distinct()),10).state
  val message="Ты покидаешь Башню и возвращаешься во внешний мир: "+destination.name+". Время снаружи не остановилось."
  return ActionResult(log(n,"Возвращение во внешний мир",message),message)
 }
 private fun workShift(s:GameState):ActionResult {
  if(s.player.locationId!="earth_work") return ActionResult(s,"Работать можно только на своём рабочем месте.",false)
  val day=s.worldMinutes/1440
  val key="work_day_"+day
  if(flag(s,key)) return ActionResult(s,"Сегодня ты уже отработал смену. Следующая возможность будет после нового игрового дня.",false)
  val paid=60+(s.player.stats.intelligence-5).coerceAtLeast(0)*2
  val after=tick(s,240).state
  val earned=after.copy(player=after.player.copy(gold=after.player.gold+paid),flags=after.flags+WorldFlag(key,"1"))
  val message="Рабочая смена окончена. За четыре часа ты получил "+paid+" денежных единиц. Деньги добавлены к твоим средствам."
  return ActionResult(log(earned,"Рабочая смена",message),message)
 }
 private fun travelToTower(s:GameState):ActionResult {
  if(s.player.locationId!="earth_transport") return ActionResult(s,"До входа в Башню можно доехать только с городского транспортного узла.",false)
  val fare=5
  if(s.player.gold<fare) return ActionResult(s,"Для поездки до входа в Башню нужно ${fare} денежных единиц. Денег недостаточно.",false)
  val destination=s.locations.firstOrNull{it.id=="earth_tower_entrance"}
   ?: return ActionResult(s,"Маршрут до входа в Башню сейчас недоступен. Деньги не списаны.",false)
  val paid=s.copy(player=s.player.copy(locationId=destination.id,gold=s.player.gold-fare),discovered=(s.discovered+destination.id).distinct())
  val arrived=tick(paid,30).state
  val message="Ты оплачиваешь проезд (${fare} денежных единиц) и через полчаса прибываешь ко входу в Башню."
  return ActionResult(log(arrived,"Поездка к Башне",message),message)
 }
 private fun move(s:GameState,id:String):ActionResult {
  if(s.enemy!=null) return ActionResult(s,"Сначала нужно разобраться с противником или отступить.",false)
  val here=s.locations.firstOrNull{it.id==s.player.locationId} ?: return ActionResult(s,"Текущее место не найдено.",false)
  if(id !in here.exits) return ActionResult(s,"Отсюда нет такого пути.",false)
  if(flag(s,"ai_location_"+id+"_destroyed")) return ActionResult(s,"Этот путь ведёт к разрушенному месту. Прежнего прохода больше нет.",false)
  val to=s.locations.first{it.id==id}
  var n=tick(s.copy(player=train(s.player.copy(locationId=id),"exploration","Исследование",10+s.player.stats.perception/2),discovered=(s.discovered+id).distinct()),if(to.danger>0)20 else 10).state
  var msg="Ты прибываешь: "+to.name+". "+to.description
  if(id=="road_ravenholm"&&!flag(n,"cart_clue")) { msg+="\n\nУ обочины заметны следы колёс и глубокие отпечатки когтей."; n=setFlag(n,"cart_clue") }
  if(id=="forest_edge"&&!flag(n,"herbs")) msg+="\n\nУ влажных корней растёт серебристая лунная мята. Её можно собрать."
  val encounter=when(id) {
   "forest_edge" -> Enemy("stalker","Дорожный падальщик",32,32,8,2,22,6,"claw_fragment","Останки жилистого зверя с костяными наростами.")
   "deep_forest" -> Enemy("thorn_wolf","Шипастый волк",44,44,11,3,34,9,"thorn_fang","Тело хищника покрыто жёсткими шипами.")
   "old_quarry" -> Enemy("cave_crawler","Карьерный ползун",55,55,12,5,42,12,"stone_core","Панцирь существа расколот, внутри мерцает плотное ядро.")
   "old_ruins" -> Enemy("ruin_sentinel","Страж руин",72,72,15,8,60,20,"rune_shard","Разбитый каменный страж рассыпался на рунические обломки.")
   else -> null
  }
  if(to.danger>=2 && n.enemy==null && !flag(n,"defeated_"+id) && encounter!=null) {
   n=n.copy(enemy=encounter)
   msg+="\n\nИз укрытия выходит "+encounter.name+". Он перекрывает путь."
  }
  return ActionResult(log(n,"Переход: "+to.name,msg),msg)
 }
 private fun outsideShopkeeperDialogue(s:GameState):String {
  val stock=WorldSeed.outsideMarketItems.associate{it.id to outsideMarketStock(s,it.id)}
  val missing=WorldSeed.outsideMarketItems.filter{(stock[it.id]?:0)<=0}
  val available=WorldSeed.outsideMarketItems.filter{(stock[it.id]?:0)>0}
  val missingText=missing.joinToString(", "){it.name}
  val availableText=available.joinToString(", "){it.name+" — "+(stock[it.id]?:0)}
  return when {
   flag(s,"outside_supply_disruption") ->
    "«Поставка задержалась. Сейчас нет: ${if(missingText.isBlank())"ничего" else missingText}. Осталось: ${if(availableText.isBlank())"полки пусты" else availableText}. Пока не знаю, когда привезут следующую партию»."
   missing.isNotEmpty() ->
    "«Часть товара уже разобрали. Сейчас закончилось: $missingText. В наличии: ${if(availableText.isBlank())"ничего" else availableText}»."
   stock.values.any{it<8} ->
    "«Некоторые товары быстро разбирают. Сейчас на полках: $availableText»."
   else -> "«Сегодня поставка пришла полностью. Всё основное есть. Что тебе нужно?»"
  }
 }
 private fun talk(s:GameState,id:String):ActionResult {
  val npc=s.npcs.firstOrNull{it.id==id&&it.locationId==s.player.locationId} ?: return ActionResult(s,"Этого персонажа здесь нет.",false)
  if(npc.status=="dead") return ActionResult(s,"Этот персонаж погиб. Поговорить с ним невозможно.",false)
  if(npc.status=="unconscious") return ActionResult(s,"Этот персонаж без сознания и не может ответить.",false)
  var msg=if(id=="irina_earth") outsideShopkeeperDialogue(s) else npc.greeting
  if(id=="sera") msg+="\n\n«На доске есть дело о пропавшей повозке. Начни со старой дороги»."
  if(id=="vessa") msg+="\n\n«Мне нужны три пучка лунной мяты. Она растёт у кромки леса»."
  if(id=="marek") msg+="\n\n«Не ходи в лес неподготовленным. Там видели падальщиков»."
  val socialRank=s.player.skills.firstOrNull{it.id=="social"}?.rank?:1
  val relationGain=1+(socialRank-1).coerceAtMost(4)
  val n=log(s.copy(player=train(s.player,"social","Общение"),npcs=s.npcs.map{if(it.id==id)it.copy(relation=(it.relation+relationGain).coerceIn(-100,100))else it}),"Разговор: "+npc.name,msg)
  return ActionResult(n,msg)
 }
 private fun adjustRelation(s:GameState,id:String,delta:Int):ActionResult {
  if(delta !in -10..10 || delta==0) return ActionResult(s,"Недопустимое изменение отношения.",false)
  val npc=s.npcs.firstOrNull{it.id==id&&it.locationId==s.player.locationId}
   ?: return ActionResult(s,"Этого персонажа нет рядом.",false)
  if(npc.status=="dead" || npc.status=="unconscious")
   return ActionResult(s,"Этот персонаж сейчас не может взаимодействовать.",false)
  val relation=(npc.relation+delta).coerceIn(-100,100)
  val updated=s.copy(npcs=s.npcs.map{if(it.id==id)it.copy(relation=relation)else it})
  val message="Отношение "+npc.name+" изменилось на "+(relation-npc.relation)+"."
  return ActionResult(log(updated,"Социальное взаимодействие: "+npc.name,message),message)
 }
 private fun accept(s:GameState,id:String):ActionResult {
  val q=s.quests.firstOrNull{it.id==id&&it.status=="available"} ?: return ActionResult(s,"Задание недоступно.",false)
  if(s.npcs.firstOrNull{it.id==q.giverId}?.locationId!=s.player.locationId) return ActionResult(s,"Нужно лично поговорить с заказчиком.",false)
  val n=s.copy(quests=s.quests.map{if(it.id==id)it.copy(status="active")else it})
  return ActionResult(log(n,"Принято задание: "+q.title,q.description),"Задание принято: "+q.title)
 }
 private fun complete(s:GameState,id:String):ActionResult {
  val q=s.quests.firstOrNull{it.id==id&&it.status=="active"} ?: return ActionResult(s,"Активное задание не найдено.",false)
  val giver=s.npcs.firstOrNull{it.id==q.giverId}
  if(giver?.locationId!=s.player.locationId) return ActionResult(s,"Вернись к заказчику, чтобы сдать задание.",false)
  val ready=when(q.objective){"cart"->flag(s,"cart_clue")&&flag(s,"beast_defeated");"beast"->flag(s,"beast_defeated");"herbs"->flag(s,"herbs");else->false}
  if(!ready)return ActionResult(s,"Условия задания ещё не выполнены.",false)
  var n=s.copy(quests=s.quests.map{if(it.id==id)it.copy(status="completed")else it},player=s.player.copy(gold=s.player.gold+q.rewardGold,experience=s.player.experience+q.rewardExp))
  n=levelUp(n)
  return ActionResult(log(n,"Задание завершено: "+q.title,"Награда: "+q.rewardGold+" монет и "+q.rewardExp+" опыта."),"Задание завершено. Получено "+q.rewardGold+" монет и "+q.rewardExp+" опыта.")
 }
 private fun pickup(s:GameState,id:String):ActionResult {
  val item=when(id) {
   "moon_mint"->if(s.player.locationId=="forest_edge"&&!flag(s,"herbs"))Item("moon_mint","Лунная мята","Серебристая лекарственная трава.","material",weight=.05,volume=.04,quantity=3,value=3)else null
   "loot"->if(flag(s,"loot_"+s.player.locationId)&&!flag(s,"collected_"+s.player.locationId)) when(s.player.locationId) {
    "forest_edge"->Item("claw_fragment","Осколок когтя","Тёмный фрагмент когтя падальщика.","material",rarity="Необычный",weight=.1,volume=.05,value=8)
    "deep_forest"->Item("thorn_fang","Шипастый клык","Клык лесного хищника с минеральными наростами.","material",rarity="Необычный",weight=.15,volume=.08,value=12)
    "old_quarry"->Item("stone_core","Каменное ядро","Плотное ядро карьерного ползуна.","material",rarity="Редкий",weight=.8,volume=.4,value=20)
    "old_ruins"->Item("rune_shard","Рунический осколок","Фрагмент древней рунической конструкции.","material",rarity="Редкий",weight=.2,volume=.1,value=28)
    else->null
   } else null
   else->null
  } ?: return ActionResult(s,"Такого предмета здесь нет.",false)
  val nextInventory=addToInventory(s.inventory,item)
  if(!fitsInventory(nextInventory))return ActionResult(s,"Не хватает места: учитываются вес, объём и слоты.",false)
  var n=s.copy(inventory=nextInventory)
  n=setFlag(n,if(id=="moon_mint")"herbs" else "collected_"+s.player.locationId)
  return ActionResult(log(n,"Получен предмет: "+item.name,item.description),"Получено: "+item.name+" ×"+item.quantity)
 }
 private fun use(s:GameState,id:String):ActionResult {
  val i=s.inventory.firstOrNull{it.id==id}?:return ActionResult(s,"Предмет не найден.",false)
  if(!i.edible && i.healing<=0)return ActionResult(s,"Этот предмет нельзя использовать.",false)
  var p=when { i.healing>0 -> s.player.copy(health=min(s.player.maxHealth,s.player.health+i.healing)); i.category=="food" -> s.player.copy(hunger=max(0,s.player.hunger-35)); else -> s.player.copy(thirst=max(0,s.player.thirst-50)) }
  var treatmentMessage=""
  if(i.id=="bandage") {
   val wound=p.body.injuries.firstOrNull{!it.treated && it.bleedingPerHour>0}
   if(wound!=null) {
    p=p.copy(body=p.body.copy(
     injuries=p.body.injuries.map{if(it.id==wound.id)it.copy(treated=true)else it},
     parts=p.body.parts.map{if(it.id==wound.partId)it.copy(bleeding=0)else it}
    ))
    treatmentMessage=" Кровотечение остановлено: "+(p.body.parts.firstOrNull{it.id==wound.partId}?.name?:wound.partId)+"."
   }
  }
  val inv=if(i.quantity<=1)s.inventory-i else s.inventory.map{if(it.id==id)it.copy(quantity=it.quantity-1)else it}
  val message="Использовано: "+i.name+"."+treatmentMessage
  return ActionResult(log(s.copy(player=p,inventory=inv),"Использован предмет: "+i.name,"Потребности изменились."+treatmentMessage),message)
 }
 private fun equip(s:GameState,id:String):ActionResult {
  val i=s.inventory.firstOrNull{it.id==id}?:return ActionResult(s,"Предмет не найден.",false)
  if(i.category!="weapon"&&i.category!="armor")return ActionResult(s,"Этот предмет нельзя экипировать.",false)
  val inv=s.inventory.map{if(it.category==i.category)it.copy(equipped=it.id==id)else it}
  return ActionResult(log(s.copy(inventory=inv),"Экипировка", "Экипировано: "+i.name),"Экипировано: "+i.name)
 }
 private fun trade(s:GameState,id:String,amount:Int,buy:Boolean):ActionResult {
  val outsideShop=s.player.locationId=="earth_market"
  if(s.player.locationId!="market_square" && !outsideShop)return ActionResult(s,"Торговать можно только в подходящей торговой точке.",false)
  if(amount !in 1..10)return ActionResult(s,"Количество должно быть от 1 до 10.",false)
  val catalogue=if(outsideShop)WorldSeed.outsideMarketItems else WorldSeed.starterItems+WorldSeed.marketItems
  val item=(if(buy)catalogue else catalogue+s.inventory).firstOrNull{it.id==id}?:return ActionResult(s,"Товар не найден.",false)
  val cost=item.value*amount
  val stockKey="outside_stock_"+id
  if(buy) {
   if(outsideShop && outsideMarketStock(s,id)<amount)return ActionResult(s,"В магазине недостаточно товара: доступно "+outsideMarketStock(s,id)+".",false)
   if(s.player.gold<cost)return ActionResult(s,"Недостаточно монет.",false)
   val inv=addToInventory(s.inventory,item.copy(quantity=amount))
   if(!fitsInventory(inv))return ActionResult(s,"Покупка не помещается в инвентарь: учитываются слоты, вес и объём.",false)
   val flags=if(outsideShop)s.flags.filterNot{it.key==stockKey}+WorldFlag(stockKey,(outsideMarketStock(s,id)-amount).toString())else s.flags
   return ActionResult(log(s.copy(player=s.player.copy(gold=s.player.gold-cost),inventory=inv,flags=flags),"Покупка",item.name+" ×"+amount),"Куплено: "+item.name+" ×"+amount)
  }
  val old=s.inventory.firstOrNull{it.id==id}?:return ActionResult(s,"У тебя нет такого предмета.",false)
  if(old.quantity<amount)return ActionResult(s,"Недостаточное количество.",false)
  val inv=if(old.quantity==amount)s.inventory-old else s.inventory.map{if(it.id==id)it.copy(quantity=it.quantity-amount)else it}
  val flags=if(outsideShop && WorldSeed.outsideMarketItems.any{it.id==id})s.flags.filterNot{it.key==stockKey}+WorldFlag(stockKey,(outsideMarketStock(s,id)+amount).coerceAtMost(8).toString())else s.flags
  return ActionResult(log(s.copy(player=s.player.copy(gold=s.player.gold+cost/2),inventory=inv,flags=flags),"Продажа",item.name+" ×"+amount),"Продано: "+item.name)
 }
 private fun craft(s:GameState,recipe:String):ActionResult {
  if(s.player.locationId!="forge" && s.player.locationId!="inn") return ActionResult(s,"Для ремесла нужна кузница или подходящее рабочее место.",false)
  if(recipe!="bandage") return ActionResult(s,"Неизвестный рецепт.",false)
  val cloth=s.inventory.firstOrNull{it.id=="cloth"}
  val herb=s.inventory.firstOrNull{it.id=="moon_mint"}
  if((cloth?.quantity?:0)<1 || (herb?.quantity?:0)<1) return ActionResult(s,"Для бинта нужны полотно и лунная мята.",false)
  fun consume(items:List<Item>,id:String):List<Item> { val item=items.firstOrNull{it.id==id}?:return items;return if(item.quantity<=1)items-item else items.map{if(it.id==id)it.copy(quantity=it.quantity-1)else it} }
  val remaining=consume(consume(s.inventory,"cloth"),"moon_mint")
  val inventory=addToInventory(remaining,WorldSeed.marketItems.first{it.id=="bandage"})
  if(!fitsInventory(inventory))return ActionResult(s,"Для готового бинта не хватает места в инвентаре.",false)
  return ActionResult(log(s.copy(player=train(s.player,"crafting","Ремесло",10+s.player.stats.intelligence/2),inventory=inventory),"Изготовлен бинт","Ты изготовил бинт из полотна и лунной мяты."),"Изготовлен бинт. Его можно использовать для восстановления здоровья.")
 }
 private fun attack(s:GameState,style:String):ActionResult {
  val e=s.enemy?:return ActionResult(s,"Противника рядом нет.",false)
  val p=s.player
  val weapon=s.inventory.firstOrNull{it.equipped&&it.category=="weapon"}
  val armor=s.inventory.firstOrNull{it.equipped&&it.category=="armor"}
  val bonus=when(style) {
   "heavy" -> 4 + p.stats.strength / 10
   "quick" -> -1 + p.stats.agility / 5
   else -> 1
  }
  val combatRank=(p.skills.firstOrNull{it.id=="combat"}?.rank?:1)-1
  val dealt=max(1,p.stats.strength+(weapon?.attack?:0)+bonus+combatRank-e.defense)
  val remaining=e.health-dealt
  if(remaining<=0) {
   var n=s.copy(enemy=null,player=p.copy(experience=p.experience+e.exp,gold=p.gold+e.gold))
   n=setFlag(n,"beast_defeated");n=setFlag(n,"defeated_"+p.locationId);if(e.lootItemId!=null)n=setFlag(n,"loot_"+p.locationId);n=levelUp(n)
   return ActionResult(log(n,"Победа","Противник повержен. Получено "+e.exp+" опыта и "+e.gold+" монет."),"Ты наносишь "+dealt+" урона и побеждаешь. +"+e.exp+" опыта, +"+e.gold+" монет.")
  }
  val exposed=when(style){"heavy"->2;"quick"->-2;else->0}
  val raw=max(1,e.attack-p.stats.vitality/3-(armor?.defense?:0)+exposed)
  val taken=max(1,raw-p.wardPoints)
  val hp=max(0,p.health-taken)
  var n=s.copy(enemy=e.copy(health=remaining),player=wound(train(p.copy(health=hp,wardPoints=0),"combat","Бой"),taken,s.turn))
  if(hp==0)n=n.copy(player=n.player.copy(alive=false),gameOver=true)
  n=log(n,if(hp==0)"Смерть" else "Бой", "Ты наносишь "+dealt+" урона. Противник отвечает: "+taken+".")
  return ActionResult(n,if(hp==0)"Ты погиб. Смерть в Башне окончательна." else "Урон противнику: "+dealt+". Получено урона: "+taken+". Здоровье: "+hp)
 }
 private fun learnSpell(s:GameState,id:String):ActionResult {
  if(id !in setOf("arcane_bolt","arcane_ward","arcane_mend"))return ActionResult(s,"Такого заклинания пока не существует.",false)
  if(s.enemy!=null)return ActionResult(s,"Нельзя спокойно изучать руны во время боя.",false)
  if(s.locations.firstOrNull{it.id==s.player.locationId}?.safe!=true)return ActionResult(s,"Изучать руны можно только в безопасном месте.",false)
  if(id in s.player.knownSpells)return ActionResult(s,"Это заклинание уже изучено.",false)
  val shard=s.inventory.firstOrNull{it.id=="rune_shard"}?:return ActionResult(s,"Для расшифровки формулы нужен рунический осколок.",false)
  val inventory=if(shard.quantity<=1)s.inventory-shard else s.inventory.map{if(it.id=="rune_shard")it.copy(quantity=it.quantity-1)else it}
  val spellName=when(id){"arcane_bolt"->"Искра";"arcane_ward"->"Рунный щит";else->"Малое исцеление"}
  val player=train(s.player.copy(knownSpells=s.player.knownSpells+id),"magic","Магия",25)
  val n=log(s.copy(player=player,inventory=inventory),"Изучено заклинание","Ты расшифровал руническую формулу: «"+spellName+"».")
  return ActionResult(n,"Изучено заклинание «"+spellName+"».")
 }
 private fun castSpell(s:GameState,id:String):ActionResult {
  if(id !in s.player.knownSpells)return ActionResult(s,"Ты ещё не знаешь это заклинание.",false)
  if(id=="arcane_mend") {
   if(s.enemy!=null)return ActionResult(s,"Исцеление можно безопасно применять только вне боя.",false)
   val location=s.locations.firstOrNull{it.id==s.player.locationId}
   if(location?.safe!=true)return ActionResult(s,"Для исцеления нужна безопасная зона.",false)
   val cost=10
   if(s.player.mana<cost)return ActionResult(s,"Недостаточно маны: нужно "+cost+", доступно "+s.player.mana+".",false)
   if(s.player.health>=s.player.maxHealth)return ActionResult(s,"Здоровье уже полностью восстановлено.",false)
   val rank=s.player.skills.firstOrNull{it.id=="magic"}?.rank?:1
   val amount=10+s.player.stats.intelligence*2+rank*2
   val restored=minOf(amount,s.player.maxHealth-s.player.health)
   val player=train(s.player.copy(mana=s.player.mana-cost,health=s.player.health+restored),"magic","Магия",15)
   val n=log(s.copy(player=player),"Малое исцеление","Руническая формула восстанавливает "+restored+" здоровья.")
   return ActionResult(n,"Восстановлено "+restored+" здоровья. Потрачено "+cost+" маны.")
  }
  val enemy=s.enemy?:return ActionResult(s,"Для этого заклинания сейчас нет боевой цели.",false)
  if(id=="arcane_ward") {
   val cost=6
   if(s.player.mana<cost)return ActionResult(s,"Недостаточно маны: нужно "+cost+", доступно "+s.player.mana+".",false)
   val player=train(s.player.copy(mana=s.player.mana-cost,wardPoints=6),"magic","Магия",15)
   val armor=s.inventory.firstOrNull{it.equipped&&it.category=="armor"}
   val raw=max(1,enemy.attack-player.stats.vitality/3-(armor?.defense?:0))
   val taken=max(1,raw-player.wardPoints)
   val hp=max(0,player.health-taken)
   val wounded=wound(player.copy(health=hp,wardPoints=0,alive=hp>0),taken,s.turn)
   val n=log(s.copy(player=wounded,enemy=enemy,gameOver=hp==0),"Рунный щит","Щит поглощает "+(raw-taken)+" урона. Получено: "+taken+".")
   return ActionResult(n,if(hp==0)"Щит ослабил удар, но ты погиб." else "Рунный щит поглотил "+(raw-taken)+" урона. Получено: "+taken+".")
  }
  if(id!="arcane_bolt")return ActionResult(s,"Формула пока не поддерживается.",false)
  val cost=8
  if(s.player.mana<cost)return ActionResult(s,"Недостаточно маны: нужно "+cost+", доступно "+s.player.mana+".",false)
  val rank=s.player.skills.firstOrNull{it.id=="magic"}?.rank?:1
  val dealt=max(1,s.player.stats.intelligence+rank*2-enemy.defense)
  val remaining=enemy.health-dealt
  var player=train(s.player.copy(mana=s.player.mana-cost),"magic","Магия",15)
  if(remaining<=0) {
   var n=s.copy(enemy=null,player=player.copy(experience=player.experience+enemy.exp,gold=player.gold+enemy.gold))
   n=setFlag(n,"beast_defeated");n=setFlag(n,"defeated_"+player.locationId)
   if(enemy.lootItemId!=null)n=setFlag(n,"loot_"+player.locationId)
   n=levelUp(n)
   return ActionResult(log(n,"Победа магией","«Искра» наносит "+dealt+" урона. Противник повержен."),"«Искра» наносит "+dealt+" урона и побеждает противника. Получено "+enemy.exp+" опыта.")
  }
  val armor=s.inventory.firstOrNull{it.equipped&&it.category=="armor"}
  val raw=max(1,enemy.attack-player.stats.vitality/3-(armor?.defense?:0))
  val taken=max(1,raw-player.wardPoints)
  val hp=max(0,player.health-taken)
  player=wound(player.copy(health=hp,wardPoints=0),taken,s.turn)
  if(hp==0)player=player.copy(alive=false)
  val n=log(s.copy(player=player,enemy=enemy.copy(health=remaining),gameOver=hp==0),"Магия","«Искра» наносит "+dealt+" урона. Противник отвечает: "+taken+".")
  return ActionResult(n,if(hp==0)"Заклинание нанесло "+dealt+" урона, но ответный удар оказался смертельным." else "«Искра» наносит "+dealt+" урона. Получено "+taken+" урона.")
 }
 private fun flee(s:GameState):ActionResult {
  val e=s.enemy?:return ActionResult(s,"Бежать не от кого.",false)
  val chance=(s.player.stats.agility*5+s.player.stats.perception*2).coerceIn(5,85)
  val roll=((s.turn*37+s.player.stats.agility*11)%100).toInt()
  val currentLocation=s.locations.firstOrNull{it.id==s.player.locationId}
  val currentDanger=currentLocation?.danger?:return ActionResult(s,"Текущее место не найдено.",false)
  val exit=currentLocation.exits.firstOrNull{id->
   val destination=s.locations.firstOrNull{it.id==id}
   destination!=null && destination.danger<currentDanger
  }
  // Successful retreat must use a real, connected route to a less dangerous place.
  // Never teleport the player to a hard-coded fallback location.
  if(exit!=null && roll<chance) {
   val n=s.copy(enemy=null,player=s.player.copy(locationId=exit))
   return ActionResult(log(n,"Отступление","Ты сумел оторваться от противника и отступил: "+(s.locations.first{it.id==exit}.name)+"."),"Тебе удалось отступить.")
  }
  val armor=s.inventory.firstOrNull{it.equipped&&it.category=="armor"}
  val damage=max(1,e.attack-s.player.stats.vitality/3-(armor?.defense?:0))
  val hp=max(0,s.player.health-damage)
  var n=s.copy(player=wound(s.player.copy(health=hp),damage,s.turn),enemy=e)
  if(hp==0)n=n.copy(player=n.player.copy(alive=false),gameOver=true)
  return ActionResult(log(n,"Неудачное отступление","Получено "+damage+" урона."),"Отступление не удалось. Получено "+damage+" урона.")
 }
 private fun rest(s:GameState):ActionResult {
  val loc=s.locations.firstOrNull{it.id==s.player.locationId}
  if(loc?.safe!=true)return ActionResult(s,"Здесь слишком опасно для отдыха.",false)
  val hp=min(s.player.maxHealth,s.player.health+20)
  val mana=min(s.player.maxMana,s.player.mana+12+s.player.stats.willpower/2)
  val n=tick(s.copy(player=s.player.copy(health=hp,mana=mana,fatigue=max(0,s.player.fatigue-50))),480).state
  return ActionResult(log(n,"Отдых","Ты провёл несколько часов в безопасном месте."),"Ты отдохнул. Здоровье: "+hp+"/"+s.player.maxHealth)
 }
 private fun allocate(s:GameState,key:String):ActionResult {
  if(s.player.unspentPoints<=0)return ActionResult(s,"Нет свободных очков.",false)
  val st=s.player.stats
  val ns=when(key){"strength"->st.copy(strength=st.strength+1);"agility"->st.copy(agility=st.agility+1);"vitality"->st.copy(vitality=st.vitality+1);"intelligence"->st.copy(intelligence=st.intelligence+1);"perception"->st.copy(perception=st.perception+1);"willpower"->st.copy(willpower=st.willpower+1);else->return ActionResult(s,"Неизвестная характеристика.",false)}
  val vitalityGain=if(key=="vitality")5 else 0
  val manaGain=when(key){"intelligence"->2;"willpower"->1;else->0}
  val updatedPlayer=s.player.copy(stats=ns,unspentPoints=s.player.unspentPoints-1,maxHealth=s.player.maxHealth+vitalityGain,health=(s.player.health+vitalityGain).coerceAtMost(s.player.maxHealth+vitalityGain),maxMana=s.player.maxMana+manaGain,mana=(s.player.mana+manaGain).coerceAtMost(s.player.maxMana+manaGain))
  return ActionResult(s.copy(player=updatedPlayer),"Характеристика увеличена.")
 }
 private fun tick(s:GameState,minutes:Int):ActionResult {
  val p=s.player
  val survivalRank=p.skills.firstOrNull{it.id=="survival"}?.rank?:1
  val h=(p.hunger+max(1,minutes/(180+survivalRank*20))).coerceAtMost(100)
  val t=(p.thirst+max(1,minutes/(90+survivalRank*10))).coerceAtMost(100)
  val f=(p.fatigue+max(1,minutes/(60+p.stats.willpower*2))).coerceAtMost(100)
  val bleedingPerHour=p.body.injuries.filter{!it.treated}.sumOf{it.bleedingPerHour}
  val bleeding=(bleedingPerHour*(s.worldMinutes+minutes)/60-bleedingPerHour*s.worldMinutes/60).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
  val hp=if(h>=90||t>=90||f>=95)max(1,p.health-1-bleeding)else max(0,p.health-bleeding)
  val newTime=s.worldMinutes+minutes
  val npcs=NpcSimulation.advance(s.npcs,s.locations,s.worldMinutes,newTime)
  val updatedPlayer=train(p.copy(hunger=h,thirst=t,fatigue=f,health=hp,alive=p.alive&&hp>0),"survival","Выживание",(minutes/30).coerceAtLeast(1).coerceAtMost(10))
  // The outside world keeps moving while the player is away in the Tower.
  // Publish one deterministic bulletin when a new in-game day begins.
  val newDay=newTime/1440
  val oldDay=s.worldMinutes/1440
  val bulletin=if(newDay>oldDay && !s.flags.any{it.key=="world_news_day_"+newDay}) {
   val daily=when(((newDay-1)%3).toInt()) {
    0 -> WorldBulletin("daily_perimeter_$newDay","Вход в Башню временно закрыт","Городские службы на сутки приостановили допуск посетителей через городской вход: на внешнем периметре проводится внеплановая проверка. Уже находящихся внутри Башни это не касается; выход из Башни остаётся доступен.","Городская служба безопасности","confirmed")
    1 -> WorldBulletin("daily_interviews_$newDay","Журналисты ищут вернувшихся из Башни","Несколько редакций объявили сбор свидетельств людей, покинувших Башню. Публикации очевидцев могут противоречить друг другу и требуют проверки.","Городские СМИ","confirmed")
    else -> WorldBulletin("daily_materials_$newDay","Перебои с поставками в городские магазины","Из-за задержки грузового транспорта магазин у входа в Башню получил не всю партию товара. Часть продуктов и аптечек временно отсутствует; продавец ожидает восстановления поставок.","Городская торговая сеть","confirmed")
   }
   daily
  } else null
  val news=if(bulletin==null)s.worldNews else (s.worldNews+bulletin).takeLast(20)
  val flags=if(bulletin==null)s.flags else {
   val cleared=s.flags.filterNot{it.key=="tower_entry_restricted"||it.key=="outside_supply_disruption"||it.key.startsWith("outside_stock_")}
   val restriction=if(bulletin.id.startsWith("daily_perimeter_")) listOf(WorldFlag("tower_entry_restricted","1")) else emptyList()
   val supply=if(bulletin.id.startsWith("daily_materials_")) listOf(WorldFlag("outside_supply_disruption","1")) else emptyList()
   cleared+WorldFlag("world_news_day_"+newDay,"1")+restriction+supply
  }
  return ActionResult(s.copy(player=updatedPlayer,worldMinutes=newTime,npcs=npcs,worldNews=news,flags=flags,gameOver=s.gameOver||hp<=0),"Время прошло.")
 }
 private fun levelUp(s:GameState):GameState {
  var exp=s.player.experience;var level=s.player.level;var points=s.player.unspentPoints
  while(exp>=level*100){exp-=level*100;level++;points+=2}
  if(level==s.player.level) return s.copy(player=s.player.copy(experience=exp))
  val newMaxHealth=100+(level-1)*5+(s.player.stats.vitality-5)*5
  val levelGain=level-s.player.level
  val newMaxMana=35+(level-1)*3+(s.player.stats.intelligence-5)*2+(s.player.stats.willpower-5)
  return s.copy(player=s.player.copy(
   level=level,
   experience=exp,
   unspentPoints=points,
   maxHealth=newMaxHealth,
   health=min(newMaxHealth,s.player.health+5*levelGain),
   maxMana=newMaxMana,
   mana=min(newMaxMana,s.player.mana+3*levelGain)
  ))
 }
}
