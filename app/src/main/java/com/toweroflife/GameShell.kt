package com.toweroflife

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.collect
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
 val savedProviderId=aiPrefs.getString("provider_id","openai") ?: "openai"
 val savedProvider=AiProviderCatalog.byId(savedProviderId)
 var aiProviderId by remember { mutableStateOf(savedProviderId) }
 var aiEndpoint by remember { mutableStateOf(aiPrefs.getString("endpoint",savedProvider.endpoint) ?: savedProvider.endpoint) }
 // Never use OpenAI's model as the fallback for a different provider.
 var aiModel by remember { mutableStateOf(AiProviderCatalog.modelFor(savedProviderId,aiPrefs.getString("model",null))) }
 var aiKeyInput by remember { mutableStateOf("") }
 var providerMenuExpanded by remember { mutableStateOf(false) }
 var aiDetectionStatus by remember { mutableStateOf("Вставь ключ: приложение определит провайдера, если формат ключа это позволяет.") }
 var aiBusy by remember { mutableStateOf(false) }
 var aiNarrating by remember { mutableStateOf(false) }
 var aiStreamingText by remember { mutableStateOf("") }
 var followJournal by remember { mutableStateOf(true) }
 val journalScrollState=rememberScrollState()
 var autoScrolling by remember { mutableStateOf(false) }
 var showLatestButton by remember { mutableStateOf(false) }
 var aiNarrationError by remember { mutableStateOf("") }
 var activeConversationNpcId by remember { mutableStateOf<String?>(null) }
 var conversationHistory by remember { mutableStateOf<List<String>>(emptyList()) }
 var aiStatus by remember { mutableStateOf("ИИ — мастер игры. Без подключённого ИИ игровой ход недоступен.") }
 var saveId by remember { mutableStateOf(initial.saveId) }
 var tab by remember { mutableStateOf(if(state.flags.any{it.key=="character_created"})"home" else "create") }
 LaunchedEffect(journalScrollState) {
  snapshotFlow { Triple(journalScrollState.isScrollInProgress,journalScrollState.value,journalScrollState.maxValue) }.collect { (scrolling,value,maxValue) ->
   if(scrolling && !autoScrolling) {
    val atBottom=maxValue-value<=96
    followJournal=atBottom
    showLatestButton=!atBottom
   } else if(!scrolling && maxValue-value<=96) {
    followJournal=true
    showLatestButton=false
   }
  }
 }
 LaunchedEffect(aiStreamingText,state.journal.size,tab) {
  if(tab=="home" && followJournal) {
   withFrameNanos { }
   autoScrolling=true
   try { journalScrollState.scrollTo(journalScrollState.maxValue) }
   finally { autoScrolling=false }
  }
 }
 var notice by remember { mutableStateOf("Твой путь только начинается.") }
 var command by remember { mutableStateOf("") }
 val importLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  uri?.let { selected ->
   val json=runCatching { context.contentResolver.openInputStream(selected)?.bufferedReader()?.use { it.readText() } }.getOrNull()
   val importedId="imported_"+UUID.randomUUID().toString()
   if(json!=null && storage.importJson(importedId,json)) {
    storage.load(importedId)?.let { loaded -> state=loaded;saveId=loaded.saveId;activeConversationNpcId=null;conversationHistory=emptyList();context.getSharedPreferences("tower_save",0).edit().putString("last_slot",saveId).apply();tab=if(loaded.flags.any{it.key=="character_created"})"home" else "create";notice="Резервная копия успешно импортирована." }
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
 fun actionDescription(action:GameAction):String = when(action) {
  is GameAction.Move -> "Перейти в "+(state.locations.firstOrNull{it.id==action.id}?.name?:action.id)
  GameAction.EnterTower -> "Войти в Башню"
  GameAction.ExitTower -> "Покинуть Башню"
  GameAction.WorkShift -> "Отработать смену"
  GameAction.TravelToTower -> "Доехать до входа в Башню"
  is GameAction.Talk -> "Поговорить с "+(state.npcs.firstOrNull{it.id==action.id}?.name?:action.id)
  is GameAction.AdjustRelation -> "Взаимодействовать с "+(state.npcs.firstOrNull{it.id==action.id}?.name?:action.id)
  is GameAction.Attack -> "Атаковать противника"
  is GameAction.LearnSpell -> "Изучить заклинание"
  is GameAction.CastSpell -> "Применить заклинание"
  GameAction.Flee -> "Отступить от противника"
  GameAction.Rest -> "Отдохнуть"
  GameAction.Wait -> "Подождать"
  is GameAction.Pickup -> "Подобрать предметы"
  is GameAction.Use -> "Использовать предмет"
  is GameAction.Equip -> "Экипировать предмет"
  is GameAction.AcceptQuest -> "Принять задание"
  is GameAction.CompleteQuest -> "Завершить задание"
  is GameAction.Buy -> "Купить предмет"
  is GameAction.Sell -> "Продать предмет"
  is GameAction.Craft -> "Изготовить предмет"
  is GameAction.Allocate -> "Распределить характеристику"
 }
 fun requestAiNarration(
  targetState:GameState,
  playerAction:String,
  verifiedOutcome:String,
  npcId:String?=null,
  history:List<String> = emptyList()
 ) {
  if(!aiProvider.hasApiKey() || aiModel.isBlank() || aiEndpoint.isBlank()) return
  tab="home"
  aiNarrating=true
  aiStreamingText=""
  followJournal=true
  coroutineScope.launch {
   val result=withContext(Dispatchers.IO) {
    aiProvider.narrate(AiProviderSettings(aiEndpoint.trim(),aiModel.trim()),targetState,playerAction,verifiedOutcome,npcId,history) { chunk -> aiStreamingText += chunk }
   }
   if(result is AiNarrationResult.Success) {
    aiNarrationError=""
    if(state.saveId==targetState.saveId &&
     state.turn==targetState.turn &&
     state.journal.lastOrNull()?.id==targetState.journal.lastOrNull()?.id) {
     val title=npcId?.let{id->"Разговор: "+(targetState.npcs.firstOrNull{it.id==id}?.name?: "собеседник")} ?: "Повествование"
     val entry=JournalEntry("ai_"+UUID.randomUUID().toString(),title,result.text,System.currentTimeMillis())
     val updated=targetState.copy(journal=(targetState.journal+entry).takeLast(300))
     state=updated
     storage.save(updated,updated.player.name)
     rememberActiveSave(updated.saveId)
     if(npcId!=null) conversationHistory=history+"NPC: "+result.text
    }
   } else if(result is AiNarrationResult.TurnSuccess) {
    aiNarrationError=""
    if(state.saveId==targetState.saveId &&
     state.turn==targetState.turn &&
     state.journal.lastOrNull()?.id==targetState.journal.lastOrNull()?.id) {
     when(val validation=AiTurnValidator.apply(targetState,result.proposal)) {
      is AiProposalResult.Accepted -> {
       state=validation.state
       storage.save(validation.state,validation.state.player.name)
       rememberActiveSave(validation.state.saveId)
       notice=when(result.proposal.outcome) {
        "clarification" -> result.proposal.clarification ?: "Мастеру нужно уточнение."
        "failure" -> result.proposal.narrative
        else -> result.proposal.narrative
       }
      }
      is AiProposalResult.Rejected -> {
       aiNarrationError="Ход отклонён проверкой мира: "+validation.reason+" Повтори действие или уточни его."
      }
     }
    } else {
     aiNarrationError="Ответ устарел: состояние игры уже изменилось. Повтори действие."
    }
   } else if(result is AiNarrationResult.Failure) {
    aiNarrationError=result.reason+" Ход не выполнен: проверь подключение и повтори действие."
   }
   aiNarrating=false
   aiStreamingText=""
  }
 }
 fun act(action:GameAction,rawInput:String?=null) {
  if(aiNarrating) return
  val result=GameEngine.perform(state,action)
  notice=result.message
  if(result.success) {
   state=result.state
   storage.save(state,state.player.name)
   rememberActiveSave(state.saveId)
   val npcId=(action as? GameAction.Talk)?.id
   if(npcId!=null && aiProvider.hasApiKey() && aiModel.isNotBlank()) {
    activeConversationNpcId=npcId
    conversationHistory=listOf("NPC: "+result.message)
   } else if(npcId==null) {
    activeConversationNpcId=null
    conversationHistory=emptyList()
   }
   requestAiNarration(state,rawInput?:actionDescription(action),result.message,npcId,if(npcId!=null)conversationHistory else emptyList())
  }
 }
 fun sendCommand() {
  val raw=command.trim()
  command=""
  if(raw.isBlank() || aiNarrating) return
  if(!aiProvider.hasApiKey() || aiModel.isBlank() || aiEndpoint.isBlank()) {
   notice="Башня существует только через ИИ. Сначала подключи провайдера и сохрани API-ключ в разделе «Ещё → Настройки ИИ»."
   tab="settings"
   return
  }
  val endConversation=raw.lowercase() in listOf("уйти","пока","до свидания","закончить разговор","завершить разговор","отойти")
  val speakerId=activeConversationNpcId
  if(speakerId!=null && endConversation) {
   activeConversationNpcId=null
   conversationHistory=emptyList()
   notice="Ты завершаешь разговор."
   return
  }
  if(speakerId!=null) {
   val history=conversationHistory+"Игрок: "+raw
   conversationHistory=history
   val npc=state.npcs.firstOrNull{it.id==speakerId}
   requestAiNarration(state,"Ответь на реплику игрока: "+raw,
    "Игрок продолжает разговор с "+(npc?.name?:"NPC")+". Это живая ролевая беседа. Учитывай характер и историю.",speakerId,history)
   return
  }
  // Deterministic known commands are handled by the engine before free-form narration.
  val parsed=GameCommandParser.parse(raw,state)
  if(parsed.action!=null) {
   act(parsed.action,raw)
   return
  }
  if(parsed.response!=null && parsed.response.isNotBlank() && !parsed.response.startsWith("Я пока не понял действие.")) {
   notice=parsed.response
   return
  }
  requestAiNarration(state,raw,
   "Свободный ход игрока. Самостоятельно интерпретируй намерение, окружение и правдоподобные последствия в рамках известного мира. Не требуй формулировок из меню и не отвечай списком поддерживаемых команд.")
 }
 Column(Modifier.fillMaxSize().background(Color(0xFF0B1018))) {
  if(tab!="create" && tab!="home") {
   Column(Modifier.fillMaxWidth().background(Color(0xFF111B20)).padding(horizontal=18.dp, vertical=13.dp)) {
    Text(if(state.player.locationId.startsWith("earth_"))"ВНЕШНИЙ МИР · ЗЕМЛЯ" else "БАШНЯ · ЭЙДАР",color=Color(0xFFE2BD78),fontWeight=FontWeight.Black,letterSpacing=2.sp)
    Text(state.locations.firstOrNull{it.id==state.player.locationId}?.name.orEmpty(),color=Color(0xFF9EADBE),fontSize=10.sp)
   }
  }
  Column(Modifier.weight(1f).verticalScroll(journalScrollState).padding(if(tab=="home")0.dp else 16.dp)) {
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
      GameButton("НАЧАТЬ СВОЮ ИСТОРИЮ",enabled=name.isNotBlank()&&(age.toIntOrNull()?:0) in 16..90) {
       state=GameState(saveId=saveId,player=Player(name=name.trim(),gender=gender,age=age.toIntOrNull()?:25,appearance=appearance,biography=bio,profession=profession,className=clazz,locationId="earth_apartment"),inventory=WorldSeed.outsideStarterItems,discovered=listOf("earth_apartment"),flags=listOf(WorldFlag("character_created","1")),journal=listOf(JournalEntry("start","Обычная жизнь","Ты начинаешь не в Башне, а в собственной съёмной квартире. За окном — современный город, где люди продолжают жить обычной жизнью, хотя появление Башни уже изменило новости, разговоры и планы тысяч людей. Сегодня ты можешь заняться своими делами или отправиться к одному из входов.",System.currentTimeMillis())))
       storage.save(state,state.player.name);rememberActiveSave(state.saveId);notice="Система активирована.";tab="home"
      }
     }
     Text("Сначала — обычный мир. В Башню ты войдёшь самостоятельно, когда будешь готов.",color=Color(0xFF9EADBE),fontSize=12.sp)
    }
    "home" -> {
     val p=state.player
     val loc=state.locations.firstOrNull{it.id==p.locationId}
     val time=String.format("%02d:%02d",(state.worldMinutes/60)%24,state.worldMinutes%60)
     Box(Modifier.fillMaxWidth().height(300.dp)) {
      Canvas(Modifier.fillMaxSize()) {
       drawRect(Brush.verticalGradient(listOf(Color(0xFF172A35),Color(0xFF53665F),Color(0xFF192B2A),Color(0xFF0A1518))))
       drawCircle(Brush.radialGradient(listOf(Color(0x88E6C99B),Color(0x00E6C99B)),center=Offset(size.width*.72f,size.height*.38f),radius=size.width*.42f),radius=size.width*.42f,center=Offset(size.width*.72f,size.height*.38f))
       val far=Path().apply{moveTo(0f,size.height*.62f);lineTo(size.width*.16f,size.height*.38f);lineTo(size.width*.29f,size.height*.55f);lineTo(size.width*.48f,size.height*.31f);lineTo(size.width*.68f,size.height*.54f);lineTo(size.width*.84f,size.height*.36f);lineTo(size.width,size.height*.57f);lineTo(size.width,size.height);lineTo(0f,size.height);close()}
       drawPath(far,Color(0xFF344C49))
       val near=Path().apply{moveTo(0f,size.height*.77f);lineTo(size.width*.2f,size.height*.58f);lineTo(size.width*.36f,size.height*.7f);lineTo(size.width*.55f,size.height*.52f);lineTo(size.width*.76f,size.height*.7f);lineTo(size.width,size.height*.56f);lineTo(size.width,size.height);lineTo(0f,size.height);close()}
       drawPath(near,Color(0xFF1D3833))
       for(i in 0..9) {
        val x=size.width*(i/9f)
        val base=size.height*(.91f-((i%3)*.035f))
        val h=size.height*(.22f+((i%4)*.035f))
        val tree=Path().apply{moveTo(x,base-h);lineTo(x-h*.32f,base-h*.42f);lineTo(x-h*.14f,base-h*.42f);lineTo(x-h*.42f,base);lineTo(x+h*.42f,base);lineTo(x+h*.14f,base-h*.42f);lineTo(x+h*.32f,base-h*.42f);close()}
        drawPath(tree,if(i%2==0)Color(0xFF102722) else Color(0xFF17312B))
       }
       drawRect(Brush.verticalGradient(listOf(Color(0x55071013),Color.Transparent,Color(0xCC0A1115))))
      }
      Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal=20.dp, vertical=18.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
       Column {
        Text(if(p.locationId.startsWith("earth_"))"⌂  ВНЕШНИЙ МИР" else "ᛟ  БАШНЯ",color=Color(0xFFE7D1AC),fontWeight=FontWeight.Black,letterSpacing=3.sp,fontSize=15.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
         Text(if(p.locationId.startsWith("earth_"))"СОВРЕМЕННАЯ ЗЕМЛЯ" else "ЭЙДАР · ПЕРВЫЙ ЭТАЖ",color=Color(0xFFD4B989),fontSize=9.sp,letterSpacing=1.2.sp)
         if(!p.locationId.startsWith("earth_")) Text("01 / 100",color=Color(0xFFD4B989),fontSize=9.sp,letterSpacing=1.2.sp)
        }
       }
       TextButton(onClick={tab="journal"},contentPadding=PaddingValues(horizontal=10.dp,vertical=5.dp)) {
        Text("▤  ЖУРНАЛ",color=Color(0xFFE7D1AC),fontSize=9.sp,letterSpacing=1.sp)
       }
      }
      Column(Modifier.align(Alignment.BottomStart).padding(start=22.dp,end=22.dp,bottom=20.dp)) {
       Text(loc?.region?.uppercase()?: "НЕИЗВЕДАННЫЕ ЗЕМЛИ",color=Color(0xFFE2C99E),fontSize=9.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold)
       Text(loc?.name?: "Эйдар",color=Color(0xFFF3EEE3),fontSize=32.sp,fontWeight=FontWeight.Medium,lineHeight=36.sp)
       Text((if(p.locationId.startsWith("earth_"))"ДЕНЬ ПЕРВЫЙ" else "ДЕНЬ ПЕРВЫЙ")+"  ·  $time",color=Color(0xFFD5C6A8),fontSize=9.sp,letterSpacing=1.5.sp)
      }
     }
     Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF142125),Color(0xFF0B1216)))).padding(horizontal=17.dp, vertical=16.dp)) {
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
       Text("ХРОНИКА СОБЫТИЙ",color=Color(0xFFE2BD78),fontSize=10.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold)
       Text("ХОД "+state.turn.toString().padStart(2,'0'),color=Color(0xFF899994),fontSize=9.sp,letterSpacing=1.sp)
      }
      Row(Modifier.fillMaxWidth().padding(top=10.dp,bottom=12.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
       Stat("УРОВЕНЬ",p.level.toString(),Modifier.weight(1f))
       Stat("МАНА",p.mana.toString()+"/"+p.maxMana,Modifier.weight(1f))
       Stat("МОНЕТЫ",p.gold.toString(),Modifier.weight(1f))
       Stat("ОПЫТ",p.experience.toString()+"/"+(p.level*100),Modifier.weight(1f))
      }
      state.journal.takeLast(5).forEach { entry ->
       Column(Modifier.fillMaxWidth().padding(vertical=9.dp)) {
        Text(entry.title.uppercase(),color=Color(0xFFC9A977),fontSize=8.sp,letterSpacing=1.5.sp,fontWeight=FontWeight.Bold)
        Text(entry.text,color=Color(0xFFE6E2D9),fontSize=14.sp,lineHeight=22.sp,modifier=Modifier.padding(top=5.dp))
       }
       HorizontalDivider(color=Color(0xFF34413F))
      }
      if(aiStreamingText.isNotBlank()) {
       Column(Modifier.fillMaxWidth().padding(vertical=10.dp).background(Color(0xFF182A27),RoundedCornerShape(14.dp)).border(1.dp,Color(0x557EAA91),RoundedCornerShape(14.dp)).padding(13.dp)) {
        Text(if(activeConversationNpcId!=null) "СОБЕСЕДНИК ОТВЕЧАЕТ" else "МАСТЕР РАССКАЗЫВАЕТ",color=Color(0xFFD9BD8F),fontSize=9.sp,letterSpacing=1.4.sp,fontWeight=FontWeight.Bold)
        Text(aiStreamingText,color=Color(0xFFE6E2D9),fontSize=14.sp,lineHeight=22.sp,modifier=Modifier.padding(top=6.dp))
        if(aiNarrating) Text("Печатает…",color=Color(0xFF9EADBE),fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
       }
      } else if(aiNarrating) Text("✧  Мастер готовит ответ…",color=Color(0xFFD9BD8F),fontSize=11.sp,modifier=Modifier.padding(vertical=8.dp))
      if(showLatestButton) TextButton(onClick={
       followJournal=true
       showLatestButton=false
       coroutineScope.launch {
        autoScrolling=true
        try { journalScrollState.animateScrollTo(journalScrollState.maxValue) }
        finally { autoScrolling=false;followJournal=true;showLatestButton=false }
       }
      }) { Text("К ПОСЛЕДНЕМУ СООБЩЕНИЮ",color=Color(0xFFE2BD78),fontSize=10.sp) }
      if(aiNarrationError.isNotBlank()) Text(aiNarrationError,color=Color(0xFFE0A18E),fontSize=10.sp,lineHeight=14.sp,modifier=Modifier.padding(vertical=6.dp))
      if(activeConversationNpcId!=null) {
       Text("СОБЕСЕДНИК: "+(state.npcs.firstOrNull{it.id==activeConversationNpcId}?.name?:"NPC"),color=Color(0xFFD9BD8F),fontSize=10.sp,letterSpacing=1.sp)
       TextButton(onClick={activeConversationNpcId=null;conversationHistory=emptyList();notice="Ты завершаешь разговор."}) { Text("ЗАВЕРШИТЬ РАЗГОВОР",color=Color(0xFFBDA77F),fontSize=10.sp) }
      }
      GameCard {
       Text("НОВОСТИ ВНЕШНЕГО МИРА",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold,letterSpacing=1.sp)
       if(state.worldNews.isEmpty()) Text("Пока нет новых сообщений.",color=Color(0xFF9EADBE),fontSize=12.sp)
       state.worldNews.take(4).forEach { bulletin ->
        Text(bulletin.title,color=Color(0xFFF0E8D8),fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=9.dp))
        Text(bulletin.text,color=Color(0xFF9EADBE),fontSize=12.sp,lineHeight=17.sp)
        Text((if(bulletin.reliability=="confirmed")"ПОДТВЕРЖДЕНО" else "НЕПРОВЕРЕННЫЙ СЛУХ")+" · "+bulletin.source,color=if(bulletin.reliability=="confirmed")Color(0xFF8DAE91) else Color(0xFFE0B17A),fontSize=9.sp,modifier=Modifier.padding(top=3.dp))
       }
      }
      Text("БЫСТРЫЕ ДЕЙСТВИЯ",color=Color(0xFFE2BD78),fontSize=9.sp,letterSpacing=1.5.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=8.dp,bottom=5.dp))
      Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
       OutlinedButton(onClick={command="осмотреться";sendCommand()},shape=RoundedCornerShape(18.dp),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0x66D5BD96)),contentPadding=PaddingValues(horizontal=12.dp,vertical=5.dp)) { Text("Осмотреться",color=Color(0xFFD9C8A8),fontSize=10.sp) }
       val nearbyNpc=state.npcs.firstOrNull{it.locationId==p.locationId}
       if(nearbyNpc!=null) OutlinedButton(onClick={act(GameAction.Talk(nearbyNpc.id))},shape=RoundedCornerShape(18.dp),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0x66D5BD96)),contentPadding=PaddingValues(horizontal=12.dp,vertical=5.dp)) { Text("Поговорить · "+nearbyNpc.name,color=Color(0xFFD9C8A8),fontSize=10.sp) }
       if(p.locationId=="earth_transport") OutlinedButton(onClick={act(GameAction.TravelToTower)},shape=RoundedCornerShape(18.dp),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0x66D5BD96)),contentPadding=PaddingValues(horizontal=12.dp,vertical=5.dp)) { Text("До входа · 5",color=Color(0xFFD9C8A8),fontSize=10.sp) }
      }
      if(state.enemy!=null) {
       val enemy=state.enemy!!
       GameCard {
        Text("ОПАСНОСТЬ · "+enemy.name.uppercase(),color=Color(0xFFE58E79),fontWeight=FontWeight.Bold)
        Text("Состояние противника: "+enemy.health+"/"+enemy.maxHealth,color=Color(0xFFB8C5C0),fontSize=11.sp)
        GameButton("АТАКОВАТЬ"){act(GameAction.Attack())}
        GameButton("СИЛЬНЫЙ УДАР"){act(GameAction.Attack("heavy"))}
        if("arcane_bolt" in p.knownSpells)GameButton("ИСКРА · 8 МАНЫ",enabled=p.mana>=8){act(GameAction.CastSpell("arcane_bolt"))}
        if("arcane_ward" in p.knownSpells)GameButton("РУННЫЙ ЩИТ · 6 МАНЫ",enabled=p.mana>=6){act(GameAction.CastSpell("arcane_ward"))}
        if("arcane_mend" in p.knownSpells)GameButton("МАЛОЕ ИСЦЕЛЕНИЕ · 10 МАНЫ",enabled=p.mana>=10 && p.health<p.maxHealth && state.enemy==null){act(GameAction.CastSpell("arcane_mend"))}
        GameButton("ОТСТУПИТЬ"){act(GameAction.Flee)}
       }
      } else {
       loc?.exits.orEmpty().forEach { id ->
        val dest=state.locations.firstOrNull{it.id==id}?:return@forEach
        GameActionRow(dest.name,dest.description+" · опасность "+dest.danger+"/5"){act(GameAction.Move(id))}
       }
       if(p.locationId=="forest_edge"&&!state.flags.any{it.key=="herbs"})GameActionRow("Собрать лунную мяту","Три пучка лекарственной травы"){act(GameAction.Pickup("moon_mint"))}
       if(state.flags.any{it.key=="loot_"+p.locationId}&&!state.flags.any{it.key=="collected_"+p.locationId})GameActionRow("Осмотреть останки","Собрать пригодные материалы"){act(GameAction.Pickup("loot"))}
       if(loc?.safe==true)GameButton("ОТДОХНУТЬ"){act(GameAction.Rest)}
       GameButton("ПОДОЖДАТЬ 30 МИНУТ"){act(GameAction.Wait)}
      }
      if(state.gameOver)GameCard{Text("ИСТОРИЯ ОКОНЧЕНА",color=Color(0xFFE58E79),fontWeight=FontWeight.Black);Text("Смерть окончательна. Сохранение не удалено.",color=Color(0xFF9EADBE))}
     }
    }
    "map" -> {
     Text(if(state.player.locationId.startsWith("earth_"))"КАРТА ВНЕШНЕГО МИРА" else "КАРТА ЭЙДАРА",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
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
    "skills" -> {
     Text("СПОСОБНОСТИ",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
     Text("Навыки, выросшие из твоих действий",color=Color(0xFFF0E8D8),fontSize=25.sp,fontWeight=FontWeight.Medium)
     if(state.player.skills.isEmpty()) GameCard { Text("Потенциал пока не раскрыт.",color=Color(0xFFE7E0D3));Text("Навыки развиваются через применение, обучение и особые условия.",color=Color(0xFF9EADBE),fontSize=12.sp) }
     state.player.skills.forEach { skill -> GameCard {
      Text(skill.name,color=Color(0xFFF0E8D8),fontWeight=FontWeight.Bold)
      Text("Ранг "+skill.rank+" · опыт "+skill.experience+" · применений "+skill.uses,color=Color(0xFF9EADBE),fontSize=11.sp)
      LinearProgressIndicator(progress={(skill.experience%100)/100f},modifier=Modifier.fillMaxWidth().padding(top=8.dp).height(4.dp),color=Color(0xFFD5B783),trackColor=Color(0xFF263B3A))
     } }
    }
    "more" -> {
     Text("СИСТЕМА БАШНИ",color=Color(0xFFE2BD78),fontSize=11.sp,letterSpacing=2.sp)
     Text("Путеводитель",color=Color(0xFFF0E8D8),fontSize=28.sp,fontWeight=FontWeight.Medium)
     listOf("map" to "Карта Эйдара","town" to "Жители и задания","journal" to "Журнал путешествия","settings" to "Настройки и сохранения").forEach { (id,label) ->
      GameActionRow(label,"Открыть раздел"){tab=id}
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
       if(state.player.locationId=="market_square"||state.player.locationId=="earth_market")GameButton("ПРОДАТЬ"){act(GameAction.Sell(item.id))}
      }
     }
     if(state.player.locationId=="forge"||state.player.locationId=="inn")GameButton("ИЗГОТОВИТЬ БИНТ"){act(GameAction.Craft("bandage"))}
     if(state.player.locationId=="market_square") {
      Text("ТОВАРЫ НА РЫНКЕ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      (WorldSeed.starterItems+WorldSeed.marketItems).filter{it.id=="bread"||it.id=="water"||it.id=="cloth"||it.id=="bandage"||it.id=="torch"||it.id=="rope"}.forEach{item->GameActionRow(item.name,item.value.toString()+" монеты"){act(GameAction.Buy(item.id))}}
     }
     if(state.player.locationId=="earth_market") {
      Text("МАГАЗИН У ДОМА",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      if(state.flags.any{it.key=="outside_supply_disruption"}) Text("Перебои с поставками: часть товаров временно отсутствует.",color=Color(0xFFE58E79),fontSize=12.sp)
      WorldSeed.outsideMarketItems.forEach{item->
       val stock=GameEngine.outsideMarketStock(state,item.id)
       if(stock>0) GameActionRow(item.name,item.value.toString()+" монет · В наличии: "+stock){act(GameAction.Buy(item.id))}
       else Text(item.name+" · Нет в наличии",color=Color(0xFF9EADBE),fontSize=13.sp,modifier=Modifier.padding(vertical=7.dp))
      }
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
       GameButton("ЗАГРУЗИТЬ") { storage.load(slot.id)?.let { loaded -> state=loaded;saveId=loaded.saveId;activeConversationNpcId=null;conversationHistory=emptyList();rememberActiveSave(saveId);tab=if(loaded.flags.any{it.key=="character_created"})"home" else "create";notice="Сохранение загружено." } }
       if(slot.id!=state.saveId) TextButton(onClick={storage.delete(slot.id)}) { Text("Удалить слот",color=Color(0xFFE58E79)) }
      }
     }
     GameButton("ЭКСПОРТИРОВАТЬ СОХРАНЕНИЕ"){export(Gson().toJson(state))}
     GameButton("ИМПОРТИРОВАТЬ СОХРАНЕНИЕ"){importLauncher.launch(arrayOf("application/json","text/plain"))}
     Text("Сохранение хранится локально в SQLite. Экспорт создаёт резервную копию JSON.",color=Color(0xFF9EADBE),fontSize=12.sp)
     Text("ПОВЕСТВОВАНИЕ С ИИ",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
     Text("Необязательный сетевой рассказчик. Игровые правила, проверки и результаты всегда определяет движок. Без ключа игра работает как обычно.",color=Color(0xFF9EADBE),fontSize=12.sp)
     GameCard {
      Text("ПРОВАЙДЕР",color=Color(0xFFE2BD78),fontWeight=FontWeight.Bold)
      Text("Автоопределение работает по уникальным префиксам. Если формат ключа общий, выбери сервис вручную — ключ никуда не отправляется для определения.",color=Color(0xFF9EADBE),fontSize=12.sp)
      Box {
       OutlinedButton(onClick={providerMenuExpanded=true},modifier=Modifier.fillMaxWidth()) {
        Text(AiProviderCatalog.byId(aiProviderId).name+"  ▾",color=Color(0xFFE7E0D3))
       }
       DropdownMenu(expanded=providerMenuExpanded,onDismissRequest={providerMenuExpanded=false},modifier=Modifier.heightIn(max=360.dp)) {
        AiProviderCatalog.presets.forEach { preset ->
         DropdownMenuItem(text={Text(preset.name)},onClick={
          aiProviderId=preset.id
          aiEndpoint=preset.endpoint
          // Reset model on every provider switch; custom endpoint requires manual model entry.
          aiModel=preset.suggestedModel
          aiDetectionStatus=if(preset.note.isBlank()) "Выбран провайдер: "+preset.name else preset.note
          providerMenuExpanded=false
         })
        }
       }
      }
      Text(aiDetectionStatus,color=Color(0xFF9EADBE),fontSize=11.sp,modifier=Modifier.padding(top=4.dp))
      GameField(aiEndpoint,{aiEndpoint=it},"API endpoint")
      GameField(aiModel,{aiModel=it},"Модель")
      OutlinedTextField(value=aiKeyInput,onValueChange={value->
       aiKeyInput=value
       val detected=AiProviderCatalog.detect(value)
       if(detected!=null) {
        aiModel=AiProviderCatalog.modelAfterKeyDetection(aiProviderId,aiModel,detected.id)
        aiProviderId=detected.id
        aiEndpoint=detected.endpoint
        aiDetectionStatus="Автоматически определён провайдер: "+detected.name+". Выбранная модель сохранена; при необходимости проверь её совместимость."
       } else if(value.isNotBlank()) {
        aiDetectionStatus="Не удалось надёжно определить сервис по формату ключа. Выбери провайдера вручную."
       } else {
        aiDetectionStatus="Вставь ключ: приложение определит провайдера, если формат ключа это позволяет."
       }
      },label={Text("API-ключ (ввод скрыт)")},modifier=Modifier.fillMaxWidth().padding(vertical=3.dp),singleLine=true,visualTransformation=PasswordVisualTransformation())
      Text(if(aiProvider.hasApiKey())"Ключ сохранён в Android Keystore (зашифрован)." else "API-ключ не сохранён.",color=Color(0xFF9EADBE),fontSize=11.sp)
      GameButton("СОХРАНИТЬ НАСТРОЙКИ И КЛЮЧ",enabled=!aiBusy && aiEndpoint.isNotBlank() && aiModel.isNotBlank()) {
       val endpoint=aiEndpoint.trim()
       val valid=runCatching { val u=java.net.URI(endpoint);u.scheme=="https" || (u.scheme=="http" && (u.host=="10.0.2.2" || u.host=="localhost" || u.host=="127.0.0.1")) }.getOrDefault(false)
       if(!valid) aiStatus="Нужен HTTPS endpoint. HTTP разрешён только для localhost/эмулятора."
       else if(aiKeyInput.isNotBlank()) {
        runCatching { aiProvider.saveApiKey(aiKeyInput.trim()); aiKeyInput="" }
         .onSuccess { aiPrefs.edit().putString("provider_id",aiProviderId).putString("endpoint",endpoint).putString("model",aiModel.trim()).apply();aiStatus="Настройки и ключ сохранены." }
         .onFailure { aiStatus="Не удалось безопасно сохранить ключ." }
       } else {
        aiPrefs.edit().putString("provider_id",aiProviderId).putString("endpoint",endpoint).putString("model",aiModel.trim()).apply()
        aiStatus=if(aiProvider.hasApiKey())"Настройки сохранены." else "Настройки сохранены. Добавь API-ключ для проверки."
       }
      }
      GameButton("ПРОВЕРИТЬ ПОДКЛЮЧЕНИЕ",enabled=!aiBusy && aiProvider.hasApiKey() && aiModel.isNotBlank()) {
       val endpoint=aiEndpoint.trim()
       val valid=runCatching { val u=java.net.URI(endpoint);u.scheme=="https" || (u.scheme=="http" && (u.host=="10.0.2.2" || u.host=="localhost" || u.host=="127.0.0.1")) }.getOrDefault(false)
       if(!valid) aiStatus="Некорректный endpoint: используй HTTPS или localhost."
       else {
        aiBusy=true;aiStatus="Проверяем соединение…"
        aiPrefs.edit().putString("provider_id",aiProviderId).putString("endpoint",endpoint).putString("model",aiModel.trim()).apply()
        coroutineScope.launch {
         val result=withContext(Dispatchers.IO) { aiProvider.narrate(AiProviderSettings(endpoint,aiModel.trim()),state,"Проверка соединения. Ответь одной короткой фразой, не меняя игровой мир.") }
         aiStatus=when(result){is AiNarrationResult.Success->"Соединение успешно. Ответ: "+result.text.take(180);is AiNarrationResult.TurnSuccess->"Соединение успешно. Структурированный ответ мастера получен.";is AiNarrationResult.Failure->result.reason}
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
  if(tab=="home") Surface(color=Color(0xFF101A1D),tonalElevation=8.dp) {
   Row(Modifier.fillMaxWidth().padding(horizontal=12.dp, vertical=8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
    OutlinedTextField(value=command,onValueChange={command=it},modifier=Modifier.weight(1f),placeholder={Text(if(activeConversationNpcId!=null)"Ответить собеседнику…" else "Что будешь делать?")},singleLine=true,shape=RoundedCornerShape(18.dp),colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color(0xFFF0E8D8),unfocusedTextColor=Color(0xFFF0E8D8),focusedBorderColor=Color(0xFFE2BD78),unfocusedBorderColor=Color(0xFF46566A)))
    Spacer(Modifier.width(8.dp))
    Button(onClick={sendCommand()},enabled=command.isNotBlank()&&!aiNarrating,shape=RoundedCornerShape(16.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFE2BD78),contentColor=Color(0xFF0B1018))) { Text("➤") }
   }
  }
  if(tab!="create") NavigationBar(containerColor=Color(0xFF0A1115),contentColor=Color(0xFFE2BD78)) {
   listOf("home" to "Игра","character" to "Герой","inventory" to "Вещи","skills" to "Навыки","more" to "Ещё").forEach{(id,label)->
    NavigationBarItem(selected=tab==id || (id=="more" && tab in listOf("map","town","journal","settings")),onClick={tab=id},
     icon={Text(when(id){"home"->"⌂";"character"->"◉";"inventory"->"▣";"skills"->"✧";else->"☰"},fontSize=18.sp)},
     label={Text(label,fontSize=9.sp)},
     colors=NavigationBarItemDefaults.colors(selectedIconColor=Color(0xFFE2BD78),selectedTextColor=Color(0xFFE2BD78),indicatorColor=Color(0xFF29352F),unselectedIconColor=Color(0xFF82918B),unselectedTextColor=Color(0xFF82918B)))
   }
  }
 }
}

@Composable private fun GameCard(content:@Composable ColumnScope.()->Unit) {
 Card(colors=CardDefaults.cardColors(containerColor=Color(0xFF152321)),shape=RoundedCornerShape(17.dp),
  border=androidx.compose.foundation.BorderStroke(1.dp,Color(0x33C6A878)),
  modifier=Modifier.fillMaxWidth().padding(vertical=6.dp)) {
  Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(5.dp),content=content)
 }
}
@Composable private fun GameField(value:String,onChange:(String)->Unit,label:String,lines:Int=1) {
 OutlinedTextField(value=value,onValueChange=onChange,label={Text(label)},modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),
  minLines=lines,singleLine=lines==1,shape=RoundedCornerShape(14.dp),
  colors=OutlinedTextFieldDefaults.colors(
   focusedTextColor=Color(0xFFF0E8D8),unfocusedTextColor=Color(0xFFF0E8D8),
   focusedBorderColor=Color(0xFFD8B982),unfocusedBorderColor=Color(0xFF40514C),
   focusedLabelColor=Color(0xFFD8B982),unfocusedLabelColor=Color(0xFF9EADBE),
   cursorColor=Color(0xFFE2BD78),focusedContainerColor=Color(0xFF101A1C),unfocusedContainerColor=Color(0xFF101A1C)
  )
 )
}
@Composable private fun Choice(text:String,selected:Boolean,onClick:()->Unit) {
 FilterChip(selected=selected,onClick=onClick,label={Text(text,fontSize=11.sp)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Color(0xFF3B3428),selectedLabelColor=Color(0xFFE2BD78)))
}
@Composable private fun GameButton(text:String,enabled:Boolean=true,onClick:()->Unit) {
 Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),
  shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFD8B982),contentColor=Color(0xFF101817),disabledContainerColor=Color(0xFF4A514A),disabledContentColor=Color(0xFF9EADBE)),
  elevation=ButtonDefaults.buttonElevation(defaultElevation=2.dp,pressedElevation=0.dp)) {
  Text(text,fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=.4.sp)
 }
}
@Composable private fun GameActionRow(title:String,subtitle:String,onClick:()->Unit) {
 Column(Modifier.fillMaxWidth().padding(vertical=5.dp).background(Color(0xFF142220),RoundedCornerShape(14.dp))
  .border(1.dp,Color(0x2FC6A878),RoundedCornerShape(14.dp)).clickable{onClick()}.padding(14.dp)) {
  Text(title,color=Color(0xFFF0E8D8),fontWeight=FontWeight.SemiBold,fontSize=14.sp)
  Text(subtitle,color=Color(0xFFA8B5AD),fontSize=11.sp,lineHeight=16.sp,modifier=Modifier.padding(top=3.dp))
 }
}
@Composable private fun Stat(label:String,value:String,modifier:Modifier=Modifier) { Column(modifier.padding(4.dp).background(Color(0xFF182536),RoundedCornerShape(10.dp)).padding(10.dp)){Text(label,color=Color(0xFF9EADBE),fontSize=8.sp);Text(value,color=Color(0xFFF0E8D8),fontWeight=FontWeight.Bold,fontSize=13.sp)} }
@Composable private fun Need(label:String,value:Int) { Text(label+" · "+value+"%",color=Color(0xFF9EADBE),fontSize=11.sp);LinearProgressIndicator(progress={value/100f},modifier=Modifier.fillMaxWidth().height(5.dp),color=if(value>75)Color(0xFFE58E79)else Color(0xFFE2BD78),trackColor=Color(0xFF213247)) }
