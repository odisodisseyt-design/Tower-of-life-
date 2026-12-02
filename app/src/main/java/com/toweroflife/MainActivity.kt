package com.toweroflife

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import com.toweroflife.game.GameState
import com.toweroflife.game.GameStorage
import com.toweroflife.game.Player
import com.toweroflife.game.WorldFlag
import com.toweroflife.game.WorldSeed
import com.google.gson.Gson

private val Night = Color(0xFF0B1018)
private val Deep = Color(0xFF111B28)
private val Card = Color(0xFF182536)
private val CardLight = Color(0xFF213247)
private val Gold = Color(0xFFE2BD78)
private val GoldDim = Color(0xFF9C7A45)
private val Paper = Color(0xFFF0E8D8)
private val Quiet = Color(0xFF9EADBE)
private val Green = Color(0xFF8DAE91)

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val storage=GameStorage(this)
  var initial=storage.load("main")
  if(initial==null) {
   val old=getSharedPreferences("tower_save",MODE_PRIVATE)
   val oldName=old.getString("name","") ?: ""
   val oldClass=old.getString("class","") ?: ""
   initial=GameState(player=Player(name=oldName.ifBlank{"Путник"},className=oldClass.ifBlank{"Искатель"}),inventory=WorldSeed.starterItems)
   if(oldName.isNotBlank()) initial=initial.copy(flags=listOf(WorldFlag("character_created","1")))
   storage.save(initial)
  }
  setContent {
   MaterialTheme(colorScheme=darkColorScheme(primary=Gold,secondary=Green,background=Night,surface=Card,onPrimary=Night,onBackground=Paper,onSurface=Paper)) {
    GameShell(storage,initial!!,export={json->
     val send=Intent(Intent.ACTION_SEND).apply { type="application/json";putExtra(Intent.EXTRA_SUBJECT,"Сохранение — Башня жизни");putExtra(Intent.EXTRA_TEXT,json) }
     startActivity(Intent.createChooser(send,"Экспорт сохранения"))
    },openUrl={url->startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))})
   }
  }
 }
}

private data class ReleaseInfo(val tag:String,val title:String,val notes:String,val page:String,val apk:String)

@Composable
private fun TowerApp(savedName:String,savedClass:String,savedLog:String,onSave:(String,String,String)->Unit,openUrl:(String)->Unit) {
 var page by remember { mutableStateOf(if(savedName.isBlank()) "create" else "home") }
 var name by remember { mutableStateOf(savedName) }
 var profession by remember { mutableStateOf("") }
 var clazz by remember { mutableStateOf(savedClass.ifBlank { "Искатель" }) }
 var log by remember { mutableStateOf(savedLog) }
 var releases by remember { mutableStateOf<List<ReleaseInfo>>(emptyList()) }
 var releaseState by remember { mutableStateOf("Нажмите, чтобы проверить опубликованные версии.") }
 var checking by remember { mutableStateOf(false) }
 var checked by remember { mutableStateOf(false) }
 var refresh by remember { mutableIntStateOf(0) }
 val scroll= rememberScrollState()
 fun addLine(label:String,result:String) { log=(log+"\n\n— "+label+" —\n"+result).trim(); onSave(name,clazz,log) }

 LaunchedEffect(refresh) {
  if(refresh>0) {
   checking=true; releaseState="Связываемся с GitHub…"
   val result=withContext(Dispatchers.IO) {
    runCatching {
     val conn=URL("https://api.github.com/repos/odisodisseyt-design/Tower-of-life-/releases?per_page=10").openConnection() as HttpURLConnection
     conn.requestMethod="GET"; conn.setRequestProperty("Accept","application/vnd.github+json"); conn.setRequestProperty("User-Agent","Tower-of-Life-Android")
     conn.connectTimeout=10000; conn.readTimeout=10000
     val code=conn.responseCode
     if(code !in 200..299) error("GitHub вернул HTTP $code")
     val array=JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
     buildList {
      for(i in 0 until array.length()) {
       val item=array.getJSONObject(i); val assets=item.optJSONArray("assets") ?: JSONArray()
       var apk=""
       for(j in 0 until assets.length()) {
        val asset=assets.getJSONObject(j)
        if(asset.optString("name").endsWith(".apk",true)) { apk=asset.optString("browser_download_url"); break }
       }
       add(ReleaseInfo(item.optString("tag_name"),item.optString("name",item.optString("tag_name")),item.optString("body"),item.optString("html_url"),apk))
      }
     }
    }
   }
   releases=result.getOrNull() ?: emptyList()
   releaseState=when {
    result.isFailure -> "Не удалось получить список релизов. Проверьте интернет и повторите попытку.\n"+(result.exceptionOrNull()?.message ?: "")
    releases.isEmpty() -> "Пока нет опубликованных релизов. Сборки GitHub Actions не являются релизами — разработчик должен опубликовать APK в разделе Releases."
    else -> "Найдено релизов: ${releases.size}"
   }
   checked=true; checking=false
  }
 }

 Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1C2A3A),Night)))) {
  Column(Modifier.fillMaxSize()) {
   if(page!="create") TopBar(onSettings={page="settings"},onHome={page="home"})
   Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal=18.dp)) {
    when(page) {
     "create" -> CreateScreen(name, {name=it},profession,{profession=it},clazz,{clazz=it}) {
      if(name.isBlank()) name="Путник"
      log="Ты стоишь перед одним из входов Башни. За спиной осталась прежняя жизнь.\n\nСтоит переступить порог — и привычный мир исчезает. Воздух становится холоднее. Перед глазами вспыхивают незнакомые символы.\n\nСИСТЕМА АКТИВИРОВАНА\nОбъект: $name\nКласс: $clazz\nМир: Эйдар · Первый этаж\n\nТы приходишь в себя на каменной дороге неподалёку от Равенхольма. Впереди видны стены города, над крышами поднимается дым. Слева темнеет лес. На дороге — следы свежей повозки."
      onSave(name,clazz,log); page="home"
     }
     "home" -> HomeScreen(name,clazz,log,onExplore={page="world"},onStatus={page="character"},onAction={a,r->addLine(a,r)})
     "world" -> WorldScreen(log,onAction={a,r->addLine(a,r)})
     "character" -> CharacterScreen(name,clazz,profession,log,onNew={page="create"})
     "settings" -> SettingsScreen(releaseState,checking,checked,releases,onCheck={refresh++},openUrl=openUrl)
    }
    Spacer(Modifier.height(20.dp))
   }
   if(page!="create") BottomBar(page,onNavigate={page=it})
  }
 }
}

@Composable
private fun TopBar(onSettings:()->Unit,onHome:()->Unit) {
 Row(Modifier.fillMaxWidth().background(Color(0xCC0B1018)).padding(horizontal=20.dp, vertical=13.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
  Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.clickable{onHome()}) {
   Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Gold,GoldDim))),contentAlignment=Alignment.Center) { Icon(Icons.Default.ChangeHistory,null,tint=Night) }
   Spacer(Modifier.width(10.dp))
   Column { Text("TOWER OF LIFE",fontSize=12.sp,fontWeight=FontWeight.Black,letterSpacing=2.2.sp,color=Gold); Text("ХРОНИКИ ЭЙДАРА",fontSize=9.sp,letterSpacing=1.6.sp,color=Quiet) }
  }
  IconButton(onClick=onSettings) { Icon(Icons.Default.Tune,"Настройки",tint=Quiet) }
 }
}

@Composable
private fun BottomBar(page:String,onNavigate:(String)->Unit) {
 NavigationBar(containerColor=Color(0xFF0D1520),contentColor=Gold,tonalElevation=0.dp) {
  listOf(Triple("home","Главная",Icons.Default.Home),Triple("world","Мир",Icons.Default.Explore),Triple("character","Герой",Icons.Default.Person),Triple("settings","Ещё",Icons.Default.Settings)).forEach { (key,label,icon) ->
   NavigationBarItem(selected=page==key,onClick={onNavigate(key)},icon={Icon(icon,null)},label={Text(label,fontSize=10.sp)},colors=NavigationBarItemDefaults.colors(selectedIconColor=Gold,selectedTextColor=Gold,indicatorColor=CardLight,unselectedIconColor=Quiet,unselectedTextColor=Quiet))
  }
 }
}

@Composable
private fun CreateScreen(name:String,onName:(String)->Unit,profession:String,onProfession:(String)->Unit,clazz:String,onClass:(String)->Unit,onEnter:()->Unit) {
 Spacer(Modifier.height(30.dp))
 Text("ПЕРЕД ПОРОГОМ",color=Gold,fontSize=11.sp,letterSpacing=3.sp,fontWeight=FontWeight.Bold)
 Spacer(Modifier.height(12.dp))
 Text("Одна жизнь.\nСто этажей.",fontSize=38.sp,lineHeight=43.sp,fontWeight=FontWeight.Black,color=Paper)
 Text("И никто не знает, что ждёт наверху.",fontSize=15.sp,color=Quiet)
 Spacer(Modifier.height(26.dp))
 PanelCard {
  Text("КТО ВОЙДЁТ В БАШНЮ?",color=Gold,fontSize=12.sp,letterSpacing=1.5.sp,fontWeight=FontWeight.Bold)
  Spacer(Modifier.height(14.dp))
  OutlinedTextField(value=name,onValueChange=onName,label={Text("Имя")},modifier=Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(13.dp))
  Spacer(Modifier.height(10.dp))
  OutlinedTextField(value=profession,onValueChange=onProfession,label={Text("Профессия и прошлый опыт")},modifier=Modifier.fillMaxWidth(),minLines=2,shape=RoundedCornerShape(13.dp))
  Spacer(Modifier.height(16.dp))
  Text("НАЧАЛЬНЫЙ КЛАСС",color=Quiet,fontSize=11.sp,letterSpacing=1.4.sp)
  val classes=listOf("Искатель","Боец","Следопыт","Ремесленник","Ученик рун","Целитель")
  classes.chunked(2).forEach { row ->
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    row.forEach { option ->
     val selected=clazz==option
     Box(Modifier.weight(1f).padding(vertical=4.dp).clip(RoundedCornerShape(10.dp)).background(if(selected) Color(0xFF3B3428) else Deep).border(1.dp,if(selected) Gold else Color(0xFF314155),RoundedCornerShape(10.dp)).clickable{onClass(option)}.padding(12.dp)) {
      Text(option,color=if(selected) Gold else Paper,fontSize=13.sp,fontWeight=if(selected) FontWeight.Bold else FontWeight.Normal)
     }
    }
   }
  }
  Spacer(Modifier.height(20.dp))
  GoldButton("ПЕРЕСТУПИТЬ ПОРОГ",onEnter)
 }
 Text("Без предварительного испытания. Ты сразу окажешься на первом этаже — в настоящем мире.",color=Quiet,fontSize=12.sp,lineHeight=18.sp,modifier=Modifier.padding(top=14.dp))
}

@Composable
private fun HomeScreen(name:String,clazz:String,log:String,onExplore:()->Unit,onStatus:()->Unit,onAction:(String,String)->Unit) {
 Spacer(Modifier.height(15.dp))
 Row(verticalAlignment=Alignment.CenterVertically) {
  Column(Modifier.weight(1f)) {
   Text("ПЕРВЫЙ ЭТАЖ · ЭЙДАР",color=Gold,fontSize=10.sp,letterSpacing=2.3.sp,fontWeight=FontWeight.Bold)
   Text("Равенхольм",fontSize=31.sp,fontWeight=FontWeight.Bold,color=Paper)
   Text("Приграничье Империи Арден",fontSize=13.sp,color=Quiet)
  }
  Box(Modifier.size(54.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF65533A),Color(0xFF27384A)))).border(1.dp,GoldDim,CircleShape),contentAlignment=Alignment.Center) { Icon(Icons.Default.Place,null,tint=Gold,modifier=Modifier.size(29.dp)) }
 }
 Spacer(Modifier.height(16.dp))
 Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Color(0xFF33485A),Color(0xFF182638),Color(0xFF101722))))) {
  Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
   Text("МИР, КОТОРЫЙ ПОМНИТ СЛИШКОМ МНОГОЕ",color=Gold,fontSize=9.sp,letterSpacing=1.6.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(6.dp))
   Text("За стенами города\nначинается неизвестность.",color=Paper,fontSize=22.sp,lineHeight=26.sp,fontWeight=FontWeight.Bold)
   Text("Лес · Торговая дорога · Старые руины",color=Quiet,fontSize=11.sp)
  }
  Icon(Icons.Default.Landscape,null,tint=Color(0x335E7892),modifier=Modifier.align(Alignment.TopEnd).padding(16.dp).size(90.dp))
 }
 Spacer(Modifier.height(17.dp))
 Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
  MiniStat("УРОВЕНЬ","1",Modifier.weight(1f))
  MiniStat("КЛАСС",clazz,Modifier.weight(1.2f))
  MiniStat("СОСТОЯНИЕ","Здоров",Modifier.weight(1.2f))
 }
 Spacer(Modifier.height(20.dp))
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
  Text("ТВОЯ ИСТОРИЯ",color=Gold,fontSize=12.sp,letterSpacing=1.8.sp,fontWeight=FontWeight.Bold)
  Text("ПЕРСОНАЖ: $name",color=Quiet,fontSize=10.sp)
 }
 Spacer(Modifier.height(9.dp))
 PanelCard { Text(log.ifBlank{"Твоя история только начинается."},fontSize=14.sp,lineHeight=22.sp,color=Paper) }
 Spacer(Modifier.height(20.dp))
 Text("КУДА ОТПРАВИШЬСЯ?",color=Gold,fontSize=12.sp,letterSpacing=1.8.sp,fontWeight=FontWeight.Bold)
 Spacer(Modifier.height(9.dp))
 ActionTile("Городские ворота","Стража, торговцы и первые знакомства",Icons.Default.Castle){onAction("Направиться к городским воротам","Ты подходишь к воротам Равенхольма. Двое стражников внимательно осматривают путников. Один замечает твою непривычную одежду: «Эй. Издалека? Назови имя и цель визита».")}
 ActionTile("Следы на дороге","Свежая повозка и странные отпечатки",Icons.Default.DirectionsWalk){onAction("Осмотреть дорогу и следы повозки","Следы свежие, но рядом видны глубокие отпечатки когтей. Что-то крупное шло параллельно повозке, стараясь держаться за обочиной. На грязи блестит тёмная капля.")}
 ActionTile("Кромка леса","Тишина, которая кажется неправильной",Icons.Default.Park){onAction("Свернуть к лесу","Лес начинается за полем. Под кронами заметно движение. Ветер приносит запах влажной земли и чего-то прелого. Это место не кажется безопасным.")}
 Spacer(Modifier.height(10.dp))
 OutlinedButton(onClick=onExplore,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Gold)) { Icon(Icons.Default.Map,null); Spacer(Modifier.width(8.dp)); Text("ОТКРЫТЬ ОБЗОР МИРА") }
}

@Composable
private fun WorldScreen(log:String,onAction:(String,String)->Unit) {
 Spacer(Modifier.height(18.dp))
 Text("АТЛАС ПЕРВОГО ЭТАЖА",color=Gold,fontSize=10.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold)
 Text("Эйдар",fontSize=34.sp,fontWeight=FontWeight.Bold,color=Paper)
 Text("Пять материков. Ты пока знаешь лишь малую часть одного из них.",color=Quiet,fontSize=13.sp)
 Spacer(Modifier.height(18.dp))
 listOf(
  Triple("Астерион","Земли цивилизаций, торговые пути и политические интриги.",Icons.Default.AccountBalance),
  Triple("Ноктар","Древние леса, разумная флора, духи и хищники.",Icons.Default.Forest),
  Triple("Кхар-Дум","Горы, вулканы, подземные города и кузницы.",Icons.Default.Terrain),
  Triple("Сарра","Пустынные королевства, оазисы и погребённые города.",Icons.Default.WbSunny),
  Triple("Вейр","Малоизвестный материк, неизвестные формы жизни и руины.",Icons.Default.Visibility)
 ).forEachIndexed { index,item ->
  PanelCard {
   Row(verticalAlignment=Alignment.CenterVertically) {
    Icon(item.third,null,tint=Gold,modifier=Modifier.size(28.dp))
    Spacer(Modifier.width(12.dp))
    Column { Text(item.first,color=Paper,fontSize=18.sp,fontWeight=FontWeight.Bold); Text(item.second,color=Quiet,fontSize=12.sp,lineHeight=17.sp) }
   }
  }
  Spacer(Modifier.height(9.dp))
 }
 PanelCard {
  Text("БЛИЖАЙШАЯ ОБЛАСТЬ",color=Gold,fontSize=10.sp,letterSpacing=1.5.sp,fontWeight=FontWeight.Bold)
  Text("Равенхольм",color=Paper,fontSize=20.sp,fontWeight=FontWeight.Bold)
  Text("Небольшой многорасовый город на границе Империи Арден. Здесь есть рынок, таверны, гильдия искателей, кузница, храм и гарнизон.",color=Quiet,fontSize=13.sp,lineHeight=19.sp)
  Spacer(Modifier.height(12.dp))
  GoldButton("ИССЛЕДОВАТЬ ОКРЕСТНОСТИ", onClick = { onAction("Изучить окрестности Равенхольма","Ты отмечаешь на карте городские ворота, тракт, лесную кромку и старую дорогу к руинам. Подробная карта будет открываться по мере исследования.") })
 }
}

@Composable
private fun CharacterScreen(name:String,clazz:String,profession:String,log:String,onNew:()->Unit) {
 Spacer(Modifier.height(20.dp))
 Text("ЛИЧНОЕ ДЕЛО",color=Gold,fontSize=10.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold)
 Text(name.ifBlank{"Путник"},fontSize=32.sp,fontWeight=FontWeight.Bold,color=Paper)
 Text(clazz+" · Уровень 1",color=Quiet,fontSize=14.sp)
 Spacer(Modifier.height(18.dp))
 PanelCard {
  Text("ПРОИСХОЖДЕНИЕ",color=Gold,fontSize=10.sp,letterSpacing=1.4.sp,fontWeight=FontWeight.Bold)
  Text(profession.ifBlank{"Прошлая жизнь ещё не записана."},color=Paper,fontSize=15.sp)
 }
 Spacer(Modifier.height(10.dp))
 PanelCard {
  Text("СОСТОЯНИЕ",color=Gold,fontSize=10.sp,letterSpacing=1.4.sp,fontWeight=FontWeight.Bold)
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text("Здоровье",color=Quiet); Text("Без ран",color=Green) }
  HorizontalDivider(color=Color(0xFF35465A),modifier=Modifier.padding(vertical=10.dp))
  listOf("Уровень опыта" to "1","Класс" to clazz,"Местонахождение" to "Равенхольм, окрестности","Состояние" to "Жив").forEach { (a,b) -> Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=Arrangement.SpaceBetween) { Text(a,color=Quiet,fontSize=13.sp); Text(b,color=Paper,fontSize=13.sp) } }
 }
 Spacer(Modifier.height(10.dp))
 PanelCard {
  Text("СИСТЕМА",color=Gold,fontSize=10.sp,letterSpacing=1.4.sp,fontWeight=FontWeight.Bold)
  Text("Полноценные характеристики, навыки, инвентарь и развитие будут добавляться поэтапно. Сейчас это интерфейсный прототип.",color=Quiet,fontSize=13.sp,lineHeight=19.sp)
 }
 Spacer(Modifier.height(12.dp))
 OutlinedButton(onClick=onNew,modifier=Modifier.fillMaxWidth()) { Text("Создать другого персонажа") }
}

@Composable
private fun SettingsScreen(state:String,checking:Boolean,checked:Boolean,releases:List<ReleaseInfo>,onCheck:()->Unit,openUrl:(String)->Unit) {
 Spacer(Modifier.height(18.dp))
 Text("СИСТЕМА",color=Gold,fontSize=10.sp,letterSpacing=2.sp,fontWeight=FontWeight.Bold)
 Text("Настройки",fontSize=32.sp,fontWeight=FontWeight.Bold,color=Paper)
 Spacer(Modifier.height(16.dp))
 PanelCard {
  Text("ВЕРСИЯ ПРИЛОЖЕНИЯ",color=Gold,fontSize=10.sp,letterSpacing=1.5.sp,fontWeight=FontWeight.Bold)
  Text("Башня жизни · 0.2.0",color=Paper,fontSize=19.sp,fontWeight=FontWeight.Bold)
  Text("Проверка выполняется по списку GitHub Releases, а не через endpoint latest. Это позволяет корректно показать и пустой список релизов.",color=Quiet,fontSize=12.sp,lineHeight=18.sp)
  Spacer(Modifier.height(12.dp))
  GoldButton(if(checking) "ПРОВЕРКА…" else "ПРОВЕРИТЬ ОБНОВЛЕНИЯ", onClick=onCheck, enabled=!checking)
  Spacer(Modifier.height(10.dp))
  Text(state,color=if(checked && releases.isNotEmpty()) Green else Quiet,fontSize=12.sp,lineHeight=18.sp)
 }
 releases.forEach { release ->
  Spacer(Modifier.height(10.dp))
  PanelCard {
   Text(release.tag,color=Gold,fontSize=11.sp,fontWeight=FontWeight.Bold)
   Text(release.title,color=Paper,fontSize=17.sp,fontWeight=FontWeight.Bold)
   if(release.notes.isNotBlank()) Text(release.notes.take(500),color=Quiet,fontSize=12.sp,lineHeight=17.sp)
   Spacer(Modifier.height(10.dp))
   if(release.apk.isNotBlank()) GoldButton("СКАЧАТЬ APK", onClick = { openUrl(release.apk) })
   else OutlinedButton(onClick={openUrl(release.page)},modifier=Modifier.fillMaxWidth()) { Text("ОТКРЫТЬ РЕЛИЗ НА GITHUB") }
  }
 }
 Spacer(Modifier.height(10.dp))
 PanelCard {
  Text("ИГРОВОЙ МИР",color=Gold,fontSize=10.sp,letterSpacing=1.5.sp,fontWeight=FontWeight.Bold)
  Text("Сохранение персонажа хранится на устройстве. В дальнейшем игровые данные будут обновляться отдельно от APK.",color=Quiet,fontSize=13.sp,lineHeight=19.sp)
 }
 OutlinedButton(onClick={openUrl("https://github.com/odisodisseyt-design/Tower-of-life-/releases")},modifier=Modifier.fillMaxWidth()) { Text("ОТКРЫТЬ ВСЕ РЕЛИЗЫ НА GITHUB") }
}

@Composable
private fun MiniStat(label:String,value:String,modifier:Modifier=Modifier) {
 Column(modifier.clip(RoundedCornerShape(13.dp)).background(Card).padding(11.dp)) {
  Text(label,color=Quiet,fontSize=8.sp,letterSpacing=1.sp,fontWeight=FontWeight.Bold)
  Spacer(Modifier.height(4.dp)); Text(value,color=Paper,fontSize=13.sp,fontWeight=FontWeight.Bold,maxLines=1)
 }
}

@Composable
private fun ActionTile(title:String,subtitle:String,icon:androidx.compose.ui.graphics.vector.ImageVector,onClick:()->Unit) {
 Row(Modifier.fillMaxWidth().padding(vertical=4.dp).clip(RoundedCornerShape(13.dp)).background(Card).clickable{onClick()}.padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
  Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(CardLight),contentAlignment=Alignment.Center) { Icon(icon,null,tint=Gold) }
  Spacer(Modifier.width(12.dp))
  Column(Modifier.weight(1f)) { Text(title,color=Paper,fontSize=14.sp,fontWeight=FontWeight.Bold); Text(subtitle,color=Quiet,fontSize=11.sp) }
  Icon(Icons.Default.ChevronRight,null,tint=GoldDim)
 }
}

@Composable
private fun PanelCard(content:@Composable ColumnScope.()->Unit) {
 Card(colors=CardDefaults.cardColors(containerColor=Card),shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth()) {
  Column(Modifier.fillMaxWidth().padding(16.dp),content=content)
 }
}

@Composable
private fun GoldButton(text:String,onClick:()->Unit,enabled:Boolean=true) {
 Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().height(50.dp),shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Night,disabledContainerColor=GoldDim)) {
  Text(text,fontSize=12.sp,fontWeight=FontWeight.Black,letterSpacing=1.sp)
 }
}
