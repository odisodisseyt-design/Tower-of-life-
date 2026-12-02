package com.toweroflife

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import com.google.gson.Gson
import com.toweroflife.game.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private data class AppRelease(val tag:String,val title:String,val notes:String,val page:String,val apk:String)
private fun compareVersions(left:String,right:String):Int {
 fun parts(value:String)=value.trim().removePrefix("v").removePrefix("V").substringBefore("-").split(".").map { it.toIntOrNull()?:0 }
 val a=parts(left);val b=parts(right)
 for(i in 0 until maxOf(a.size,b.size)) { val diff=(a.getOrElse(i){0}).compareTo(b.getOrElse(i){0});if(diff!=0)return diff }
 return 0
}

@Composable
fun GameShell(storage:GameStorage,initial:GameState,export:(String)->Unit,openUrl:(String)->Unit) {
 var state by remember { mutableStateOf(initial) }
 val context=LocalContext.current
 val aiProvider=remember { AiProvider(context) }
 val aiPrefs=remember { context.getSharedPreferences("ai_provider_settings",0) }
 val coroutineScope= rememberCoroutineScope()
 var aiEndpoint by remember { mutableStateOf(aiPrefs.getString("endpoint","https://api.openai.com/v1/chat/completions") ?: "https://api.openai.com/v1/chat/completions") }
 var aiModel by remember { mutableStateOf(aiPrefs.getString("model","") ?: "") }
 var aiKeyInput by remember { mutableStateOf("") }
 var aiBusy by remember { mutableStateOf(false) }
 var aiStatus by remember { mutableStateOf("ИИ не влияет на механику и не обязателен для игры.") }
 var saveId by remember { mutableStateOf(initial.saveId) }
 var tab by remember { mutableStateOf(if(state.flags.any{it.key=="character_created"})"home" else "create") }
 var notice by remember { mutableStateOf("Твой путь только начинается.") }
 var command by remember { mutableStateOf("") }
 val importLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  uri?.let { selected ->
   val json=runCatching { context.contentResolver.openInputStream(selected)?.bufferedReader()?.use { it.readText() } }.getOrNull()
   val importedId="imported_"+UUID.randomUUID().toString()
   if(json!=null && storage.importJson(importedId,json)) {
    storage.load(importedId)?.let { loaded -> state=loaded;saveId=loaded.saveId;context.getSharedPreferences("tower_save",0).edit().putString("last_slot",saveId).apply();tab=if(loaded.flags.any{it.key=="character_created"})"home" else "create";notice="Резервная копия успешно импортирована." }
   } else notice="Не удалось импортировать файл: формат или данные сохранения повреждены."
  }
 }

 var name by remember { mutableStateOf(state.player.name.takeUnless{it=="Путник"}?:"") }
 var gender by remember { mutableStateOf("Мужской") }
 var age by remember { mutableStateOf("25") }
 var appearance by remember { mutableStateOf("") }
 var bio by remember { mutableStateOf("") }
 var profession by remember { mutableStateOf("") }
 var clazz by remember { mutableStateOf("Искатель") }
 var releases by remember { mutableStateOf<List<AppRelease>>(emptyList()) }
 val installedVersion = BuildConfig.VERSION_NAME
 var releaseStatus by remember { mutableStateOf("Проверка ещё не выполнялась.") }
 var checking by remember { mutableStateOf(false) }
 var refresh by remember { mutableIntStateOf(0) }
 LaunchedEffect(refresh) {
  if(refresh>0) {
   checking=true; releaseStatus="Запрос к GitHub…"
   val response=withContext(Dispatchers.IO) { runCatching {
    val connection=URL("https://api.github.com/repos/odisodisseyt-design/Tower-of-life-/releases?per_page=10").openConnection() as HttpURLConnection
    connection.requestMethod="GET";connection.setRequestProperty("Accept","application/vnd.github+json");connection.setRequestProperty("User-Agent","Tower-of-Life-Android")
    connection.connectTimeout=10000;connection.readTimeout=10000
    if(connection.responseCode !in 200..299) error("HTTP "+connection.responseCode)
    val array=JSONArray(connection.inputStream.bufferedReader().use{it.readText()})
    buildList { for(i in 0 until array.length()) {
     val item=array.getJSONObject(i);val assets=item.optJSONArray("assets")?:JSONArray();var apk=""
     for(j in 0 until assets.length()) { val asset=assets.getJSONObject(j);if(asset.optString("name").endsWith(".apk",true)){apk=asset.optString("browser_download_url");break} }
     add(AppRelease(item.optString("tag_name"),item.optString("name"),item.optString("body"),item.optString("html_url"),apk))
    } }
   } }
   releases=response.getOrNull()?.filter { it.tag.isNotBlank() }?.sortedWith { a,b -> compareVersions(b.tag,a.tag) } ?: emptyList()
   val latest = releases.firstOrNull()
   releaseStatus=when {
    response.isFailure -> "Не удалось получить релизы GitHub: "+(response.exceptionOrNull()?.message?:"неизвестная ошибка")
    latest==null -> "Опубликованных релизов пока нет. Сборки Actions не считаются релизами."
    compareVersions(latest.tag,installedVersion)<=0 -> "Последний релиз: "+latest.tag+". Установлена актуальная версия "+installedVersion+"."
    else -> "Последний релиз: "+latest.tag+". Доступно обновление (установлена "+installedVersion+")."
   }
   checking=false
  }
 }
 fun rememberActiveSave(id:String) { context.getSharedPreferences("tower_save",0).edit().putString("last_slot",id).apply() }
 fun act(action:GameAction) {
  val result=GameEngine.perform(state,action)
  notice=result.message
  if(result.success) { state=result.state;storage.save(state,state.player.name);rememberActiveSave(state.saveId) }
 }
 fun sendCommand() {
  val parsed=GameCommandParser.parse(command,state)
  command=""
  if(parsed.action!=null) act(parsed.action)
  else if(parsed.response!=null) notice=parsed.response
 }
 Column(Modifier.fillMaxSize().background(Color(0xFF0B1018))) {
  if(tab!="create") {
   Column(Modifier.fillMaxWidth().background(Color(0xFF111B28)).padding(16.dp)) {
    Text("TOWER OF LIFE",color=Color(0xFFE2BD78),fontWeight=FontWeight.Black,letterSpacing=2.sp)
    Text("ЭЙДАР · ПЕРВЫЙ ЭТАЖ",color=Color(0xFF9EADBE),fontSize=10.sp)
   }
  }
  Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
   when(tab) {
    "create" -> {
     Text("ПЕРЕД ПОРОГОМ",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
     Text("Одна жизнь.\nСто этажей.",color=Color(0xFFF0E8D8),fontSize=36.sp,lineHeight=40.sp,fontWeight=FontWeight.Black)
     Text("Ты обычный человек. Башня — единственный шанс изменить свою жизнь.",color=Color(0xFF9EADBE))
     GameCard {
      GameField(name,{name=it},"Имя")
      GameField(age,{age=it},"Возраст")
      Text("Пол",color=Color(0xFF9EADBE),fontSize=11.sp)
      Row { listOf("Мужской","Женский").forEach { Choice(it,gender==it){gender=it} } }
      GameField(appearance,{appearance=it},"Внешность",2)
      GameField(bio,{bio=it},"Биография",3)
      GameField(profession,{profession=it},"Профессия и опыт",2)
      Text("Начальный класс",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      listOf("Искатель","Боец","Следопыт","Ремесленник","Ученик рун","Целитель").chunked(2).forEach { row->Row { row.forEach { Choice(it,clazz==it){clazz=it} } } }
      Spacer(Modifier.height(12.dp))
      GameButton("ПЕРЕСТУПИТЬ ПОРОГ",enabled=name.isNotBlank()&&(age.toIntOrNull()?:0) in 16..90) {
       state=GameState(saveId=saveId,player=Player(name=name.trim(),gender=gender,age=age.toIntOrNull()?:25,appearance=appearance,biography=bio,profession=profession,className=clazz),inventory=WorldSeed.starterItems,flags=listOf(WorldFlag("character_created","1")),journal=listOf(JournalEntry("start","Система активирована","Ты переступаешь порог Башни и оказываешься на первом этаже — в мире Эйдар. Впереди видны стены Равенхольма. Слева темнеет лес. На дороге — следы свежей повозки.",System.currentTimeMillis())))
       storage.save(state,state.player.name);rememberActiveSave(state.saveId);notice="Система активирована.";tab="home"
      }
     }
     Text("Никакого предварительного испытания. Старт сразу на Эйдаре.",color=Color(0xFF9EADBE),fontSize=12.sp)
    }
    "home" -> {
     val p=state.player
     val loc=state.locations.firstOrNull{it.id==p.locationId}
     Text("ПЕРВЫЙ ЭТАЖ · ЭЙДАР",color=Color(0xFFE2BD78),fontSize=10.sp,letterSpacing=2.sp)
     Text(loc?.name?:"",color=Color(0xFFF0E8D8),fontSize=30.sp,fontWeight=FontWeight.Bold)
     Text(loc?.region?:"",color=Color(0xFF9EADBE))
     GameCard {
      Text(loc?.description?:"",color=Color(0xFFF0E8D8),fontSize=14.sp)
      Text("День первый · "+String.format("%02d:%02d",(state.worldMinutes/60)%24,state.worldMinutes%60),color=Color(0xFF9EADBE),fontSize=11.sp)
     }
     Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Stat("УРОВЕНЬ",p.level.toString(),Modifier.weight(1f));Stat("МОНЕТЫ",p.gold.toString(),Modifier.weight(1f));Stat("ОПЫТ",p.experience.toString()+"/"+(p.level*100),Modifier.weight(1f)) }
     GameCard {
      Text("СОСТОЯНИЕ ПЕРСОНАЖА",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      Need("Голод",p.hunger);Need("Жажда",p.thirst);Need("Усталость",p.fatigue)
      Text(p.name+" · "+p.className,color=Color(0xFF9EADBE),fontSize=12.sp)
      Text("Самочувствие: "+when { !p.alive -> "погиб"; p.hunger>=90||p.thirst>=90||p.fatigue>=95 -> "истощение"; p.fatigue>=70 -> "сильная усталость"; p.hunger>=70||p.thirst>=70 -> "нуждается в припасах"; else -> "стабильное" },color=Color(0xFFB7C7D8),fontSize=12.sp)
     }
     Column(Modifier.fillMaxWidth().padding(top=10.dp,bottom=6.dp)) {
      Text("ПРОИСХОДЯЩЕЕ",color=Color(0xFFE2BD78),fontSize=10.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold)
      if(state.journal.isEmpty()) Text(notice,color=Color(0xFFF0E8D8),fontSize=16.sp,lineHeight=25.sp,modifier=Modifier.padding(vertical=12.dp))
      else state.journal.takeLast(4).forEach { entry ->
       Column(Modifier.fillMaxWidth().padding(vertical=9.dp)) {
        Text(entry.title.uppercase(),color=Color(0xFFE2BD78),fontSize=9.sp,letterSpacing=1.2.sp,fontWeight=FontWeight.Bold)
        Text(entry.text,color=Color(0xFFE7E0D3),fontSize=15.sp,lineHeight=24.sp,modifier=Modifier.padding(top=4.dp))
       }
       HorizontalDivider(color=Color(0xFF29394B))
      }
      if(notice.isNotBlank() && state.journal.lastOrNull()?.text!=notice)
       Text(notice,color=Color(0xFF9EADBE),fontSize=12.sp,modifier=Modifier.padding(top=6.dp))
     }
     val currentEnemy=state.enemy
     if(currentEnemy!=null) {
      GameCard {
       Text("ОПАСНОСТЬ: "+currentEnemy.name,color=Color(0xFFE58E79),fontWeight=FontWeight.Bold)
       Text("Здоровье: "+currentEnemy.health+"/"+currentEnemy.maxHealth,color=Color(0xFF9EADBE))
       GameButton("АТАКОВАТЬ"){act(GameAction.Attack())}
       GameButton("СИЛЬНЫЙ УДАР"){act(GameAction.Attack("heavy"))}
       GameButton("ОТСТУПИТЬ"){act(GameAction.Flee)}
      }
     } else {
      Text("ДОСТУПНЫЕ ПУТИ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      loc?.exits.orEmpty().forEach { id->val dest=state.locations.firstOrNull{it.id==id}?:return@forEach;GameActionRow(dest.name,dest.description){act(GameAction.Move(id))} }
      if(p.locationId=="forest_edge"&&!state.flags.any{it.key=="herbs"})GameActionRow("Собрать лунную мяту","Три пучка лекарственной травы"){act(GameAction.Pickup("moon_mint"))}
      if(state.flags.any{it.key=="loot_"+p.locationId}&&!state.flags.any{it.key=="collected_"+p.locationId})GameActionRow("Осмотреть останки","Собрать пригодные материалы с поверженного существа"){act(GameAction.Pickup("loot"))}
      if(loc?.safe==true)GameButton("ОТДОХНУТЬ"){act(GameAction.Rest)}
      GameButton("ПОДОЖДАТЬ 30 МИНУТ"){act(GameAction.Wait)}
     }
     if(state.gameOver)GameCard{Text("ИСТОРИЯ ОКОНЧЕНА",color=Color(0xFFE58E79),fontWeight=FontWeight.Black);Text("Смерть окончательна. Сохранение не удалено.",color=Color(0xFF9EADBE))}
    }
    "map" -> {
     Text("КАРТА ЭЙДАРА",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
     Text("Известные места",color=Color(0xFFF0E8D8),fontSize=28.sp,fontWeight=FontWeight.Bold)
     val loc=state.locations.firstOrNull{it.id==state.player.locationId}
     GameCard{Text("ТЫ ЗДЕСЬ: "+(loc?.name?:""),color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)}
     Text("ДОСТУПНЫЕ ПУТИ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
     if(state.enemy==null)loc?.exits.orEmpty().forEach{id->val l=state.locations.firstOrNull{it.id==id}?:return@forEach;GameActionRow(l.name,l.description+" Опасность "+l.danger+"/5"){act(GameAction.Move(id))}}
     Text("ОТКРЫТЫЕ ЛОКАЦИИ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
     state.discovered.forEach{id->state.locations.firstOrNull{it.id==id}?.let{Text("• "+it.name+" — "+it.region,color=Color(0xFF9EADBE))}}
     Text("В Эйдаре пять материков: Астерион, Ноктар, Кхар-Дум, Сарра и Вейр.",color=Color(0xFF9EADBE))
     Text("ФРАКЦИИ РАВЕНХОЛЬМА",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
     state.factions.forEach { faction -> Text(faction.name+" — "+faction.description,color=Color(0xFF9EADBE),fontSize=11.sp,modifier=Modifier.padding(vertical=3.dp)) }
    }
    "town" -> {
     Text("ЖИТЕЛИ И ЗАДАНИЯ",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
     state.npcs.filter{it.locationId==state.player.locationId}.forEach{npc->GameActionRow(npc.name+" · "+npc.role,npc.description+" Отношение: "+npc.relation+" · Фракция: "+npc.factionId){act(GameAction.Talk(npc.id))}}
     state.quests.forEach{q->
      GameCard {
       Text(q.title,color=Color(0xFFF0E8D8),fontWeight=FontWeight.Bold)
       Text(q.description,color=Color(0xFF9EADBE),fontSize=12.sp)
       Text("Статус: "+when(q.status){"active"->"В работе";"completed"->"Завершено";else->"Доступно"},color=Color(0xFFE2BD78),fontSize=11.sp)
       val giver=state.npcs.firstOrNull{it.id==q.giverId}
       if(q.status=="available"&&giver?.locationId==state.player.locationId)GameButton("ВЗЯТЬ ЗАДАНИЕ"){act(GameAction.AcceptQuest(q.id))}
       if(q.status=="active")GameButton("СДАТЬ ЗАДАНИЕ"){act(GameAction.CompleteQuest(q.id))}
      }
     }
    }
    "character" -> {
     val p=state.player
     Text(p.name,color=Color(0xFFF0E8D8),fontSize=30.sp,fontWeight=FontWeight.Bold)
     Text(p.gender+" · "+p.age+" лет · "+p.className,color=Color(0xFFE2BD78))
     GameCard {
      if(p.appearance.isNotBlank())Text("Внешность: "+p.appearance,color=Color(0xFFF0E8D8))
      if(p.profession.isNotBlank())Text("Профессия: "+p.profession,color=Color(0xFFF0E8D8))
      if(p.biography.isNotBlank())Text(p.biography,color=Color(0xFF9EADBE))
     }
     GameCard {
      Text("ХАРАКТЕРИСТИКИ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      listOf("Сила" to p.stats.strength,"Ловкость" to p.stats.agility,"Выносливость" to p.stats.vitality,"Интеллект" to p.stats.intelligence,"Восприятие" to p.stats.perception,"Воля" to p.stats.willpower).forEach{(n,v)->Text(n+": "+v,color=Color(0xFFF0E8D8))}
      Text("Свободные очки: "+p.unspentPoints,color=Color(0xFFE2BD78))
      if(p.unspentPoints>0)listOf("strength" to "Сила","agility" to "Ловкость","vitality" to "Выносливость","intelligence" to "Интеллект","perception" to "Восприятие","willpower" to "Воля").forEach{(id,n)->TextButton(onClick={act(GameAction.Allocate(id))}){Text("+1 "+n,color=Color(0xFFE2BD78))}}
      Text("Опыт: "+p.experience+" / "+(p.level*100),color=Color(0xFF9EADBE))
     }
     GameCard {
      Text("СОСТОЯНИЕ ТЕЛА",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      p.body.parts.forEach { part ->
       Text(part.name+" · состояние "+part.condition+"% · боль "+part.pain+(if(part.bleeding>0)" · кровотечение" else "")+(if(part.fracture>0)" · перелом" else ""),color=if(part.condition<60||part.bleeding>0)Color(0xFFE58E79)else Color(0xFFF0E8D8),fontSize=12.sp)
      }
      if(p.body.injuries.isEmpty())Text("Заметных травм нет.",color=Color(0xFF8DAE91),fontSize=12.sp)
      else p.body.injuries.takeLast(5).forEach { injury -> Text(injury.kind+" — "+injury.description,color=Color(0xFFE58E79),fontSize=11.sp) }
     }
     GameCard {
      Text("НАВЫКИ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      if(p.skills.isEmpty())Text("Пока нет освоенных навыков. Они развиваются по мере действий.",color=Color(0xFF9EADBE),fontSize=12.sp)
      p.skills.forEach { skill -> Text(skill.name+" · ранг "+skill.rank+" · опыт "+skill.experience+" · применений "+skill.uses,color=Color(0xFFF0E8D8),fontSize=12.sp) }
     }
    }
    "inventory" -> {
     val w=state.inventory.sumOf{it.weight*it.quantity};val v=state.inventory.sumOf{it.volume*it.quantity}
     Text("ИНВЕНТАРЬ",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
     GameCard{Text("Вес "+String.format("%.1f",w)+" / 18 кг · Объём "+String.format("%.1f",v)+" / 22 л",color=Color(0xFFF0E8D8));Text("Монеты: "+state.player.gold,color=Color(0xFFE2BD78))}
     state.inventory.forEach{item->
      GameCard {
       Text(item.name+" ×"+item.quantity,color=Color(0xFFF0E8D8),fontWeight=FontWeight.Bold)
       Text(item.description,color=Color(0xFF9EADBE),fontSize=12.sp)
       if(item.equipped)Text("ЭКИПИРОВАНО",color=Color(0xFF8DAE91),fontSize=10.sp)
       if(item.category=="weapon"||item.category=="armor")GameButton("ЭКИПИРОВАТЬ"){act(GameAction.Equip(item.id))}
       if(item.edible||item.healing>0)GameButton("ИСПОЛЬЗОВАТЬ"){act(GameAction.Use(item.id))}
       if(state.player.locationId=="market_square")GameButton("ПРОДАТЬ"){act(GameAction.Sell(item.id))}
      }
     }
     if(state.player.locationId=="forge"||state.player.locationId=="inn")GameButton("ИЗГОТОВИТЬ БИНТ"){act(GameAction.Craft("bandage"))}
     if(state.player.locationId=="market_square") {
      Text("ТОВАРЫ НА РЫНКЕ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      (WorldSeed.starterItems+WorldSeed.marketItems).filter{it.id=="bread"||it.id=="water"||it.id=="cloth"||it.id=="bandage"||it.id=="torch"||it.id=="rope"}.forEach{item->GameActionRow(item.name,item.value.toString()+" монеты"){act(GameAction.Buy(item.id))}}
     }
    }
    "journal" -> {
     Text("ХРОНИКА ПУТИ",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
     Text("События сохраняются вместе с твоей историей.",color=Color(0xFF9EADBE),fontSize=13.sp,modifier=Modifier.padding(bottom=12.dp))
     if(state.journal.isEmpty()) Text("Здесь пока тихо. Первые записи появятся после действий в мире.",color=Color(0xFFE7E0D3),fontSize=15.sp)
     state.journal.asReversed().forEach { e ->
      Column(Modifier.fillMaxWidth().padding(vertical=10.dp)) {
       Text(java.text.SimpleDateFormat("dd MMM · HH:mm",java.util.Locale.getDefault()).format(java.util.Date(e.timestamp)),color=Color(0xFF78899D),fontSize=10.sp)
       Text(e.title,color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=3.dp))
       Text(e.text,color=Color(0xFFE7E0D3),fontSize=14.sp,lineHeight=22.sp,modifier=Modifier.padding(top=4.dp))
      }
      HorizontalDivider(color=Color(0xFF29394B))
     }
    }
    "settings" -> {
     Text("СОХРАНЕНИЯ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
     Text("Автосохранение после каждого действия. Слотов: "+storage.slots().size,color=Color(0xFF9EADBE))
     GameButton("СОЗДАТЬ НОВОЕ СОХРАНЕНИЕ") {
      saveId=UUID.randomUUID().toString()
      state=GameState(saveId=saveId,inventory=WorldSeed.starterItems)
      storage.save(state,"Новое сохранение");rememberActiveSave(saveId)
      name="";appearance="";bio="";profession="";age="25";clazz="Искатель";gender="Мужской";tab="create"
     }
     storage.slots().forEach { slot ->
      GameCard {
       Text(slot.name,color=Color(0xFFF0E8D8),fontWeight=FontWeight.Bold)
       Text("Обновлено: "+java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault()).format(java.util.Date(slot.updatedAt)),color=Color(0xFF9EADBE),fontSize=10.sp)
       GameButton("ЗАГРУЗИТЬ") { storage.load(slot.id)?.let { loaded -> state=loaded;saveId=loaded.saveId;rememberActiveSave(saveId);tab=if(loaded.flags.any{it.key=="character_created"})"home" else "create";notice="Сохранение загружено." } }
       if(slot.id!=state.saveId) TextButton(onClick={storage.delete(slot.id)}) { Text("Удалить слот",color=Color(0xFFE58E79)) }
      }
     }
     GameButton("ЭКСПОРТИРОВАТЬ СОХРАНЕНИЕ"){export(Gson().toJson(state))}
     GameButton("ИМПОРТИРОВАТЬ СОХРАНЕНИЕ"){importLauncher.launch(arrayOf("application/json","text/plain"))}
     Text("Сохранение хранится локально в SQLite. Экспорт создаёт резервную копию JSON.",color=Color(0xFF9EADBE),fontSize=12.sp)
     Text("ПОВЕСТВОВАНИЕ С ИИ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
     Text("Необязательный сетевой рассказчик. Игровые правила, проверки и результаты всегда определяет движок. Без ключа игра работает как обычно.",color=Color(0xFF9EADBE),fontSize=12.sp)
     GameCard {
      GameField(aiEndpoint,{aiEndpoint=it},"OpenAI-compatible endpoint")
      GameField(aiModel,{aiModel=it},"Название модели")
      OutlinedTextField(value=aiKeyInput,onValueChange={aiKeyInput=it},label={Text("API-ключ (ввод скрыт)")},modifier=Modifier.fillMaxWidth().padding(vertical=3.dp),singleLine=true,visualTransformation=PasswordVisualTransformation())
      Text(if(aiProvider.hasApiKey())"Ключ сохранён в Android Keystore (зашифрован)." else "API-ключ не сохранён.",color=Color(0xFF9EADBE),fontSize=11.sp)
      GameButton("СОХРАНИТЬ НАСТРОЙКИ И КЛЮЧ",enabled=!aiBusy && aiEndpoint.isNotBlank() && aiModel.isNotBlank()) {
       val endpoint=aiEndpoint.trim()
       val valid=runCatching { val u=java.net.URI(endpoint);u.scheme=="https" || (u.scheme=="http" && (u.host=="10.0.2.2" || u.host=="localhost" || u.host=="127.0.0.1")) }.getOrDefault(false)
       if(!valid) aiStatus="Нужен HTTPS endpoint. HTTP разрешён только для localhost/эмулятора."
       else if(aiKeyInput.isNotBlank()) {
        runCatching { aiProvider.saveApiKey(aiKeyInput.trim()); aiKeyInput="" }
         .onSuccess { aiPrefs.edit().putString("endpoint",endpoint).putString("model",aiModel.trim()).apply();aiStatus="Настройки и ключ сохранены." }
         .onFailure { aiStatus="Не удалось безопасно сохранить ключ." }
       } else {
        aiPrefs.edit().putString("endpoint",endpoint).putString("model",aiModel.trim()).apply()
        aiStatus=if(aiProvider.hasApiKey())"Настройки сохранены." else "Настройки сохранены. Добавь API-ключ для проверки."
       }
      }
      GameButton("ПРОВЕРИТЬ ПОДКЛЮЧЕНИЕ",enabled=!aiBusy && aiProvider.hasApiKey() && aiModel.isNotBlank()) {
       val endpoint=aiEndpoint.trim()
       val valid=runCatching { val u=java.net.URI(endpoint);u.scheme=="https" || (u.scheme=="http" && (u.host=="10.0.2.2" || u.host=="localhost" || u.host=="127.0.0.1")) }.getOrDefault(false)
       if(!valid) aiStatus="Некорректный endpoint: используй HTTPS или localhost."
       else {
        aiBusy=true;aiStatus="Проверяем соединение…"
        aiPrefs.edit().putString("endpoint",endpoint).putString("model",aiModel.trim()).apply()
        coroutineScope.launch {
         val result=withContext(Dispatchers.IO) { aiProvider.narrate(AiProviderSettings(endpoint,aiModel.trim()),state,"Проверка соединения. Ответь одной короткой фразой, не меняя игровой мир.") }
         aiStatus=when(result){is AiNarrationResult.Success->"Соединение успешно. Ответ: "+result.text.take(180);is AiNarrationResult.Failure->result.reason}
         aiBusy=false
        }
       }
      }
      GameButton("УДАЛИТЬ СОХРАНЁННЫЙ КЛЮЧ",enabled=!aiBusy && aiProvider.hasApiKey()) { aiProvider.clearApiKey();aiKeyInput="";aiStatus="Ключ удалён." }
      Text(aiStatus,color=Color(0xFF9EADBE),fontSize=12.sp)
     }
     Text("ОБНОВЛЕНИЯ ПРИЛОЖЕНИЯ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
     GameButton(if(checking)"ПРОВЕРКА…" else "ПРОВЕРИТЬ GITHUB RELEASES",enabled=!checking){refresh++}
     Text("Установленная версия: "+installedVersion,color=Color(0xFF9EADBE),fontSize=12.sp)
     Text(releaseStatus,color=if(releases.firstOrNull()?.let{compareVersions(it.tag,installedVersion)<=0}==true)Color(0xFF8DAE91) else Color(0xFFE2BD78),fontSize=12.sp)
     releases.take(1).forEach { release ->
      val updateAvailable=compareVersions(release.tag,installedVersion)>0
      GameCard {
       Text(release.tag+" · "+release.title,color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
       if(release.notes.isNotBlank())Text(release.notes.take(400),color=Color(0xFF9EADBE),fontSize=11.sp)
       if(updateAvailable) GameButton(if(release.apk.isNotBlank())"СКАЧАТЬ ОБНОВЛЕНИЕ" else "ОТКРЫТЬ РЕЛИЗ") { openUrl(if(release.apk.isNotBlank())release.apk else release.page) }
       else Text("Установлена актуальная версия",color=Color(0xFF8DAE91),fontWeight=FontWeight.Bold,fontSize=12.sp)
      }
     }
     GameButton("ОТКРЫТЬ ВСЕ РЕЛИЗЫ"){openUrl("https://github.com/odisodisseyt-design/Tower-of-life-/releases")}
    }
   }
  }
  if(tab!="create" && tab!="settings") Surface(color=Color(0xFF111B28),tonalElevation=8.dp) {
   Row(Modifier.fillMaxWidth().padding(horizontal=12.dp, vertical=8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
    OutlinedTextField(value=command,onValueChange={command=it},modifier=Modifier.weight(1f),placeholder={Text("Что будешь делать?")},singleLine=true,shape=RoundedCornerShape(18.dp),colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color(0xFFF0E8D8),unfocusedTextColor=Color(0xFFF0E8D8),focusedBorderColor=Color(0xFFE2BD78),unfocusedBorderColor=Color(0xFF46566A)))
    Spacer(Modifier.width(8.dp))
    Button(onClick={sendCommand()},enabled=command.isNotBlank(),shape=RoundedCornerShape(16.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFE2BD78),contentColor=Color(0xFF0B1018))) { Text("➤") }
   }
  }
  if(tab!="create") NavigationBar(containerColor=Color(0xFF111B28)) {
   listOf("home" to "Дом","map" to "Карта","town" to "Люди","character" to "Герой","inventory" to "Вещи","journal" to "Журнал","settings" to "Ещё").forEach{(id,label)->NavigationBarItem(selected=tab==id,onClick={tab=id},icon={Text(when(id){"home"->"⌂";"map"->"⌖";"town"->"♙";"character"->"◈";"inventory"->"◇";"journal"->"≡";else->"⚙"})},label={Text(label,fontSize=9.sp)},colors=NavigationBarItemDefaults.colors(selectedIconColor=Color(0xFFE2BD78),selectedTextColor=Color(0xFFE2BD78),indicatorColor=Color(0xFF213247),unselectedIconColor=Color(0xFF9EADBE),unselectedTextColor=Color(0xFF9EADBE)))}
  }
 }
}

@Composable private fun GameCard(content:@Composable ColumnScope.()->Unit) {
 Card(colors=CardDefaults.cardColors(containerColor=Color(0xFF182536)),shape=RoundedCornerShape(15.dp),modifier=Modifier.fillMaxWidth().padding(vertical=5.dp)) { Column(Modifier.padding(14.dp),content=content) }
}
@Composable private fun GameField(value:String,onChange:(String)->Unit,label:String,lines:Int=1) {
 OutlinedTextField(value=value,onValueChange=onChange,label={Text(label)},modifier=Modifier.fillMaxWidth().padding(vertical=3.dp),minLines=lines,singleLine=lines==1)
}
@Composable private fun Choice(text:String,selected:Boolean,onClick:()->Unit) {
 FilterChip(selected=selected,onClick=onClick,label={Text(text,fontSize=11.sp)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Color(0xFF3B3428),selectedLabelColor=Color(0xFFE2BD78)))
}
@Composable private fun GameButton(text:String,enabled:Boolean=true,onClick:()->Unit) {
 Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().padding(vertical=3.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFE2BD78),contentColor=Color(0xFF0B1018))) { Text(text,fontSize=11.sp,fontWeight=FontWeight.Bold) }
}
@Composable private fun GameActionRow(title:String,subtitle:String,onClick:()->Unit) {
 Column(Modifier.fillMaxWidth().padding(vertical=4.dp).background(Color(0xFF182536),RoundedCornerShape(12.dp)).clickable{onClick()}.padding(13.dp)) { Text(title,color=Color(0xFFF0E8D8),fontWeight=FontWeight.Bold);Text(subtitle,color=Color(0xFF9EADBE),fontSize=11.sp) }
}
@Composable private fun Stat(label:String,value:String,modifier:Modifier=Modifier) { Column(modifier.padding(4.dp).background(Color(0xFF182536),RoundedCornerShape(10.dp)).padding(10.dp)){Text(label,color=Color(0xFF9EADBE),fontSize=8.sp);Text(value,color=Color(0xFFF0E8D8),fontWeight=FontWeight.Bold,fontSize=13.sp)} }
@Composable private fun Need(label:String,value:Int) { Text(label+" · "+value+"%",color=Color(0xFF9EADBE),fontSize=11.sp);LinearProgressIndicator(progress={value/100f},modifier=Modifier.fillMaxWidth().height(5.dp),color=if(value>75)Color(0xFFE58E79)else Color(0xFFE2BD78),trackColor=Color(0xFF213247)) }
