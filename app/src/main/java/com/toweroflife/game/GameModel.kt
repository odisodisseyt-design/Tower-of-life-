package com.toweroflife.game

data class Stats(
    val strength: Int = 5, val agility: Int = 5, val vitality: Int = 5,
    val intelligence: Int = 5, val perception: Int = 5, val willpower: Int = 5
)
data class SkillProgress(val id:String,val name:String,val uses:Int=0,val experience:Int=0,val rank:Int=1)
data class BodyPartState(val id:String,val name:String,val condition:Int=100,val pain:Int=0,val bleeding:Int=0,val fracture:Int=0,val infection:Int=0)
data class BodyInjury(val id:String,val partId:String,val kind:String,val severity:Int,val description:String,val bleedingPerHour:Int=0,val treated:Boolean=false)
data class BodyState(
    val parts:List<BodyPartState> = listOf(
        BodyPartState("head","Голова"),BodyPartState("torso","Торс"),BodyPartState("left_arm","Левая рука"),
        BodyPartState("right_arm","Правая рука"),BodyPartState("left_leg","Левая нога"),BodyPartState("right_leg","Правая нога")
    ), val injuries:List<BodyInjury> = emptyList()
)
data class Player(
    val id:String="player", val name:String="Путник", val gender:String="Не выбран", val age:Int=25,
    val appearance:String="", val biography:String="", val profession:String="", val className:String="Искатель",
    val level:Int=1, val experience:Int=0, val unspentPoints:Int=0, val stats:Stats=Stats(),
    val skills:List<SkillProgress> = emptyList(), val knownSpells:List<String> = emptyList(), val wardPoints:Int=0, val body:BodyState = BodyState(),
    val locationId:String="road_ravenholm", val health:Int=100, val maxHealth:Int=100,
    val hunger:Int=0, val thirst:Int=0, val fatigue:Int=0, val mana:Int=35, val maxMana:Int=35, val gold:Int=12, val alive:Boolean=true
)
data class Item(
    val id:String, val name:String, val description:String, val category:String, val rarity:String="Обычный",
    val weight:Double=0.1, val volume:Double=0.1, val quantity:Int=1, val value:Int=1,
    val attack:Int=0, val defense:Int=0, val equipped:Boolean=false, val edible:Boolean=false, val healing:Int=0
)
data class Location(val id:String,val name:String,val region:String,val description:String,val exits:List<String>,val danger:Int=0,val safe:Boolean=false,val services:List<String> = emptyList())
data class NpcNeeds(val hunger:Int=0,val thirst:Int=0,val fatigue:Int=0,val safety:Int=0,val social:Int=0)
data class Npc(val id:String,val name:String,val role:String,val locationId:String,val description:String,val greeting:String,val relation:Int=0,val schedule:Map<String,String> = emptyMap(),val factionId:String="independent",val status:String?=null,val currentGoalId:String?=null,val planActionIds:List<String> = emptyList(),val needs:NpcNeeds=NpcNeeds())
data class Faction(val id:String,val name:String,val description:String,val playerReputation:Int=0)
data class Quest(val id:String,val title:String,val description:String,val giverId:String,val status:String="available",val objective:String,val rewardGold:Int,val rewardExp:Int)
data class Enemy(val id:String,val name:String,val health:Int,val maxHealth:Int,val attack:Int,val defense:Int,val exp:Int,val gold:Int,val lootItemId:String?=null,val remains:String="")
data class JournalEntry(val id:String,val title:String,val text:String,val timestamp:Long)
data class WorldBulletin(val id:String,val title:String,val text:String,val source:String,val reliability:String="confirmed")
data class WorldFlag(val key:String,val value:String)
data class GameState(
    val saveId:String="main", val player:Player=Player(), val inventory:List<Item> = emptyList(),
    val locations:List<Location> = WorldSeed.locations, val npcs:List<Npc> = WorldSeed.npcs,
    val quests:List<Quest> = WorldSeed.quests, val factions:List<Faction> = WorldSeed.factions, val journal:List<JournalEntry> = emptyList(),
    val flags:List<WorldFlag> = emptyList(), val discovered:List<String> = listOf("road_ravenholm"), val worldNews:List<WorldBulletin> = WorldSeed.outsideNews,
    val enemy:Enemy?=null, val turn:Long=0, val worldMinutes:Long=480, val gameOver:Boolean=false
)
object WorldSeed {
    val locations=listOf(
        Location("road_ravenholm","Старая дорога","Окрестности Равенхольма","Каменная дорога между холмами. В грязи видны следы повозки и глубокие отпечатки когтей.",listOf("ravenholm_gate","forest_edge","old_quarry"),1),
        Location("ravenholm_gate","Ворота Равенхольма","Империя Арден","Каменные стены приграничного города. Стража внимательно следит за незнакомцами.",listOf("road_ravenholm","market_square","guild_hall","tower_exit"),0,true,services=listOf("shelter","social")),
        Location("tower_exit","Зона выхода","Порог Башни","Защищённая буферная площадка у выхода. Здесь можно покинуть Башню и вернуться во внешний мир.",listOf("ravenholm_gate"),0,true,services=listOf("shelter")),
        Location("market_square","Рыночная площадь","Равенхольм","Шумный рынок. Пахнет хлебом, дымом и пряностями.",listOf("ravenholm_gate","inn","forge","apothecary","temple","healer_house"),services=listOf("food","water","shelter","social")),
        Location("inn","Таверна «Медный ворон»","Равенхольм","Низкие балки потемнели от дыма. Здесь можно поесть, отдохнуть и услышать слухи.",listOf("market_square"),0,true,services=listOf("food","water","rest","shelter","social")),
        Location("guild_hall","Гильдия искателей","Равенхольм","Доска объявлений, карты окрестностей и столы для переговоров.",listOf("ravenholm_gate"),0,true,services=listOf("shelter","social")),
        Location("administration","Администрация","Равенхольм","Небольшое каменное здание, где ведут записи о жителях, торговле и происшествиях.",listOf("ravenholm_gate"),0,true,services=listOf("shelter","social")),
        Location("barracks","Казармы гарнизона","Равенхольм","Военный двор, оружейная и комнаты стражников. Здесь всегда пахнет кожей и оружейным маслом.",listOf("ravenholm_gate"),0,true,services=listOf("shelter","social")),
        Location("temple","Храм Семи Светочей","Равенхольм","Старый храм, где помогают путникам и хранят местные летописи.",listOf("market_square"),0,true,services=listOf("shelter","social")),
        Location("healer_house","Дом лекаря","Равенхольм","Чистая комната с травяными настоями и перевязочными материалами.",listOf("market_square","inn"),0,true,services=listOf("rest","shelter")),
        Location("forge","Кузница","Равенхольм","Жар горна освещает инструменты и заготовки.",listOf("market_square")),
        Location("apothecary","Алхимическая лавка","Равенхольм","Полки заставлены склянками, травами и порошками.",listOf("market_square")),
        Location("forest_edge","Кромка приграничного леса","Окрестности","Под кронами сумрачно даже днём. Между деревьями кто-то движется.",listOf("road_ravenholm","deep_forest"),2),
        Location("deep_forest","Приграничный лес","Астерион","Старые деревья стоят так тесно, что почти скрывают небо.",listOf("forest_edge","old_ruins"),3),
        Location("old_quarry","Заброшенный карьер","Окрестности","В отвесных стенах видны старые выработки и следы недавнего лагеря.",listOf("road_ravenholm","old_ruins"),2),
        Location("old_ruins","Старые руины","Окрестности","Обломки древних стен покрыты знаками, которых нет на современных картах.",listOf("deep_forest","old_quarry"),4),
        Location("earth_apartment","Съёмная квартира","Земля · современный мир","Небольшая съёмная квартира. За окном шумит обычный город. На столе лежат документы, телефон и ключи.",listOf("earth_street"),0,true,services=listOf("rest","shelter")),
        Location("earth_street","Городская улица","Земля · современный мир","Обычная городская улица: транспорт, прохожие, магазины и рекламные экраны. На остановке обсуждают новости о Башне.",listOf("earth_apartment","earth_market","earth_work","earth_transport","earth_tower_entrance"),0,true,services=listOf("shelter","social")),
        Location("earth_market","Магазин у дома","Земля · современный мир","Небольшой продуктовый магазин. Здесь можно купить еду и воду перед поездкой.",listOf("earth_street"),0,true,services=listOf("food","water","shelter","social")),
        Location("earth_work","Рабочее место","Земля · современный мир","Офис, где проходит обычная часть жизни героя. Здесь можно будет выполнять работу и получать оплату.",listOf("earth_street"),0,true,services=listOf("shelter","social")),
        Location("earth_transport","Транспортный узел","Земля · современный мир","Остановка и станция городского транспорта. Отсюда расходятся маршруты по городу.",listOf("earth_street"),0,true,services=listOf("shelter","social")),
        Location("earth_tower_entrance","Вход в Башню","Земля · современный мир","Огромная аномальная конструкция возвышается над ограждённой площадью. Сотрудники служб контролируют доступ, вокруг дежурят журналисты и искатели.",listOf("earth_street"),0,true,services=listOf("shelter","social"))
    )
    val outsideStarterItems=listOf(
        Item("smartphone","Смартфон","Личный телефон с доступом к обычной связи и новостям.","tool",weight=.2,volume=.08,value=0),
        Item("identity_card","Документы","Документы, удостоверяющие личность героя.","misc",weight=.05,volume=.02,value=0),
        Item("wallet","Кошелёк","Кошелёк с банковскими картами и наличными.","misc",weight=.1,volume=.05,value=0),
        Item("casual_clothes","Повседневная одежда","Обычная одежда, в которой герой пришёл к Башне.","misc",weight=1.2,volume=1.5,value=0)
    )
    val outsideNews=listOf(
        WorldBulletin("perimeter","Контроль доступа","Вокруг городского входа в Башню действует временный периметр. Посетителей направляют через контрольный пункт; доступ может меняться по распоряжению служб.","Городская служба безопасности","confirmed"),
        WorldBulletin("commission","Комиссия собирает свидетельства","Специалисты опрашивают вернувшихся и сопоставляют их рассказы. Подтверждённых сведений о верхних этажах по-прежнему недостаточно.","Официальный пресс-релиз","confirmed"),
        WorldBulletin("materials","Необычные материалы на рынке","В сети появляются объявления о продаже материалов неизвестного происхождения. Подлинность большинства предложений пока не проверена.","Мониторинг объявлений","rumor"),
        WorldBulletin("routes","Карта безопасных маршрутов","Анонимные каналы обещают готовые безопасные маршруты внутри Башни. Ни один официальный источник не подтвердил достоверность этих карт.","Непроверенные публикации","rumor")
    )
    val npcs=listOf(
        Npc("marek","Марек","Старший стражник","ravenholm_gate","Седой ветеран с выцветшим плащом.","«Стой. Не припоминаю тебя. Откуда пришёл?»", schedule=mapOf("morning" to "ravenholm_gate","afternoon" to "ravenholm_gate","evening" to "ravenholm_gate"),factionId="arden_guard"),
        Npc("elin","Элин","Торговка","market_square","Практичная женщина за прилавком.","«Смотри, не трогай то, за что не собираешься платить». ",schedule=mapOf("morning" to "market_square","afternoon" to "market_square","evening" to "inn"),factionId="merchants"),
        Npc("bram","Брам","Хозяин таверны","inn","Широкоплечий мужчина с добродушным лицом.","«Сначала еда, потом разговоры». ",schedule=mapOf("morning" to "inn","afternoon" to "inn","evening" to "inn"),factionId="merchants"),
        Npc("sera","Сера Вальд","Распорядитель гильдии","guild_hall","Собранная женщина со шрамом на подбородке.","«Ищешь работу? Начни с доски объявлений». ",schedule=mapOf("morning" to "guild_hall","afternoon" to "guild_hall","evening" to "inn"),factionId="seekers_guild"),
        Npc("doran","Доран","Кузнец","forge","Дварф с обожжёнными руками.","«Покажи инструмент. По разговору металл не чинят». ",schedule=mapOf("morning" to "forge","afternoon" to "forge","evening" to "inn"),factionId="craftsmen"),
        Npc("vessa","Весса","Алхимик","apothecary","Эльфийка с чернильными пятнами на пальцах.","«Не нюхай открытые склянки». ",schedule=mapOf("morning" to "apothecary","afternoon" to "apothecary","evening" to "inn"),factionId="craftsmen"),
        Npc("iona","Иона","Лекарь","inn","Спокойная женщина с внимательным взглядом.","«Сядь. Покажи, где болит». ",schedule=mapOf("morning" to "inn","afternoon" to "inn","evening" to "inn"),factionId="independent"),
        Npc("ren","Рен","Следопыт","guild_hall","Молчаливый молодой человек с луком.","«На старой дороге сегодня были свежие следы». ",schedule=mapOf("morning" to "guild_hall","afternoon" to "forest_edge","evening" to "inn"),factionId="seekers_guild"),
        Npc("oren","Отец Орен","Жрец","temple","Пожилой служитель с тихим голосом и добрыми глазами.","«Башня испытывает не только силу. Иногда важнее то, что человек несёт внутри». ",schedule=mapOf("morning" to "temple","afternoon" to "temple","evening" to "temple"),factionId="independent"),
        Npc("elara","Элара","Городской писарь","administration","Молодая женщина с аккуратно собранными волосами и стопкой бумаг.","«Если хочешь, чтобы город тебя признал, придётся начать с записи». ",schedule=mapOf("morning" to "administration","afternoon" to "administration","evening" to "inn"),factionId="arden_guard"),
        Npc("hald","Хальд","Капитан гарнизона","barracks","Высокий мужчина с выправкой ветерана и тяжёлым взглядом.","«В городе порядок держится не сам по себе. Чем могу помочь?». ",schedule=mapOf("morning" to "barracks","afternoon" to "barracks","evening" to "barracks"),factionId="arden_guard"),
        Npc("mira","Мира","Лекарь","healer_house","Опытная целительница, привыкшая работать быстро и без лишних вопросов.","«Сначала осмотр. Потом решим, насколько всё плохо». ",schedule=mapOf("morning" to "healer_house","afternoon" to "healer_house","evening" to "inn"),factionId="independent"),
        Npc("irina_earth","Ирина","Продавец магазина","earth_market","Работница небольшого продуктового магазина. Следит за новостями о Башне, но сама туда идти не собирается.","«Вода и еда — пожалуйста. А вот насчёт Башни лучше спроси у тех, кто там уже был».",schedule=mapOf("morning" to "earth_market","afternoon" to "earth_market","evening" to "earth_street"),factionId="earth_retail"),
        Npc("pavel_earth","Павел","Руководитель смены","earth_work","Невысокий мужчина с планшетом и привычкой смотреть на часы. Для него Башня пока лишь причина постоянных опозданий сотрудников.","«Если пришёл работать — переодевайся. Четыре часа минимум».",schedule=mapOf("morning" to "earth_work","afternoon" to "earth_work","evening" to "earth_transport"),factionId="earth_employer"),
        Npc("alina_earth","Алина","Журналистка","earth_tower_entrance","Молодая журналистка с микрофоном и камерой. Собирает свидетельства очевидцев, но отделяет проверенные факты от слухов.","«Вы собираетесь войти? Тогда запомните: официально никто не знает, что находится наверху».",schedule=mapOf("morning" to "earth_tower_entrance","afternoon" to "earth_street","evening" to "earth_market"),factionId="earth_press")
    )
    val factions=listOf(
        Faction("arden_guard","Гарнизон Ардена","Стража Равенхольма поддерживает порядок и защищает дорогу."),
        Faction("seekers_guild","Гильдия искателей","Организация исследователей, охотников и наёмных проводников."),
        Faction("merchants","Торговый круг","Купцы и владельцы лавок, заинтересованные в безопасности маршрутов."),
        Faction("craftsmen","Ремесленная артель","Кузнецы, алхимики и мастера города."),
        Faction("earth_retail","Розничная торговля","Небольшие магазины и торговые точки района."),
        Faction("earth_employer","Работодатель","Обычное место работы героя и его коллеги."),
        Faction("earth_press","Городские СМИ","Журналисты, собирающие и проверяющие сведения о Башне.")
    )
    val quests=listOf(
        Quest("cart","Пропавшая повозка","Выясни, что случилось с торговой повозкой на старой дороге.","sera",objective="cart",rewardGold=18,rewardExp=35),
        Quest("herbs","Травы для Вессы","Принеси три пучка лунной мяты из леса.","vessa",objective="herbs",rewardGold=10,rewardExp=20),
        Quest("threat","Неспокойная дорога","Помоги разобраться с угрозой на старой дороге.","marek",objective="beast",rewardGold=15,rewardExp=30)
    )
    val starterItems=listOf(
        Item("knife","Складной нож","Обычный складной нож. Лучше пустых рук.","weapon",weight=.35,volume=.2,value=3,attack=3),
        Item("cloak","Дорожный плащ","Плотный плащ от ветра и дождя.","armor",weight=.8,volume=1.1,value=5,defense=1),
        Item("bread","Ржаной хлеб","Плотный хлеб, утоляющий голод.","food",weight=.3,volume=.25,value=2,edible=true,quantity=2),
        Item("water","Фляга воды","Фляга чистой воды.","drink",weight=.7,volume=.6,value=2,edible=true)
    )
    val outsideMarketItems=listOf(
        Item("sandwich","Сэндвич","Готовая еда из магазина. Утоляет голод.","food",weight=.25,volume=.2,value=8,edible=true),
        Item("bottled_water","Бутылка воды","Пол-литра питьевой воды в пластиковой бутылке.","drink",weight=.55,volume=.55,value=5,edible=true),
        Item("power_bank","Внешний аккумулятор","Компактный аккумулятор для смартфона.","tool",weight=.25,volume=.15,value=25),
        Item("first_aid_kit","Аптечка","Небольшая аптечка первой помощи.","medical",weight=.4,volume=.3,value=35,healing=12)
    )
    val marketItems=listOf(
        Item("cloth","Полотно","Кусок чистой ткани для перевязок.","material",weight=.2,volume=.2,value=4),
        Item("bandage","Бинт","Чистая повязка для обработки ран.","medical",weight=.1,volume=.1,value=8,healing=15),
        Item("torch","Факел","Простой факел с запасом горения.","tool",weight=.5,volume=.4,value=3),
        Item("rope","Пеньковая верёвка","Крепкая верёвка длиной около десяти метров.","tool",weight=1.0,volume=.8,value=6)
    )
}
