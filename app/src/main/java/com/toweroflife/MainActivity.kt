package com.toweroflife

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL

private val Ink = Color(0xFF10131B)
private val Panel = Color(0xFF1B2230)
private val Gold = Color(0xFFD8B46A)
private val Muted = Color(0xFFABB3C2)

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val prefs = getSharedPreferences("tower_save", MODE_PRIVATE)
  setContent {
   MaterialTheme(colorScheme = darkColorScheme(primary=Gold, background=Ink, surface=Panel, onPrimary=Ink, onBackground=Color(0xFFF3F0E8), onSurface=Color(0xFFF3F0E8))) {
    TowerApp(prefs.getString("name","") ?: "", prefs.getString("class","") ?: "", prefs.getString("log","") ?: "") { n,c,l ->
     prefs.edit().putString("name",n).putString("class",c).putString("log",l).apply()
    }
   }
  }
 }
}

@Composable
private fun TowerApp(savedName:String, savedClass:String, savedLog:String, onSave:(String,String,String)->Unit) {
 var page by remember { mutableStateOf(if(savedName.isNotBlank()) "game" else "start") }
 var name by remember { mutableStateOf(savedName) }
 var profession by remember { mutableStateOf("Обычная жизнь") }
 var clazz by remember { mutableStateOf(savedClass.ifBlank { "Искатель" }) }
 var log by remember { mutableStateOf(savedLog) }
 var updateInfo by remember { mutableStateOf("Проверка ещё не выполнялась") }
 var checking by remember { mutableStateOf(false) }
 val scroll = rememberScrollState()
 fun addLine(text:String) { log=(log+"\n\n"+text).trim(); onSave(name,clazz,log) }

 Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF202B3A),Ink)))) {
  Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp)) {
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
    Text("TOWER OF LIFE",color=Gold,fontSize=12.sp,fontWeight=FontWeight.Bold,letterSpacing=3.sp)
    TextButton(onClick={page="settings"}) { Text("Настройки",color=Muted) }
   }
   Spacer(Modifier.height(18.dp))
   when(page) {
    "start" -> {
     Text("БАШНЯ",fontSize=42.sp,fontWeight=FontWeight.Black,color=Gold)
     Text("Жизнь начинается за порогом привычного.",color=Muted,fontSize=16.sp)
     Spacer(Modifier.height(28.dp))
     CardBlock {
      Text("Перед входом",color=Gold,fontWeight=FontWeight.Bold,fontSize=20.sp)
      Spacer(Modifier.height(12.dp))
      OutlinedTextField(value=name,onValueChange={name=it},label={Text("Имя персонажа")},singleLine=true)
      Spacer(Modifier.height(10.dp))
      OutlinedTextField(value=profession,onValueChange={profession=it},label={Text("Профессия и прошлый опыт")})
      Spacer(Modifier.height(14.dp))
      Text("Начальный класс",color=Muted)
      listOf("Искатель","Боец","Следопыт","Ремесленник","Ученик рун","Целитель").forEach { option ->
       Row(Modifier.fillMaxWidth().clickable { clazz=option }.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
        RadioButton(selected=clazz==option,onClick={clazz=option}); Text(option)
       }
      }
      Button(onClick={
       if(name.isBlank()) name="Путник"
       log="Ты стоишь перед одним из входов Башни. За спиной осталась прежняя жизнь.\n\nСтоит переступить порог — и привычный мир исчезает. Воздух становится холоднее. Перед глазами вспыхивают незнакомые символы.\n\nСИСТЕМА АКТИВИРОВАНА\nОбъект: "+name+"\nКласс: "+clazz+"\nМир: Эйдар · Первый этаж\n\nТы приходишь в себя на каменной дороге неподалёку от Равенхольма. Впереди видны стены города, над крышами поднимается дым. Слева темнеет лес. На дороге — следы свежей повозки."
       onSave(name,clazz,log); page="game"
      },modifier=Modifier.fillMaxWidth()) { Text("ВОЙТИ В БАШНЮ") }
     }
     Text("Никакого испытания. Первый шаг — сразу в настоящий мир.",color=Muted,fontSize=12.sp)
    }
    "game" -> {
     Text("ЭЙДАР",color=Gold,fontSize=13.sp,letterSpacing=4.sp,fontWeight=FontWeight.Bold)
     Text("Равенхольм и окрестности",fontSize=27.sp,fontWeight=FontWeight.Bold)
     Text("Уровень 1 · Первый этаж",color=Muted)
     Spacer(Modifier.height(16.dp))
     CardBlock { Text(log.ifBlank { "Здесь пока тихо..." },lineHeight=24.sp) }
     Spacer(Modifier.height(18.dp))
     Text("Что будешь делать?",color=Gold,fontWeight=FontWeight.Bold)
     val actions=listOf(
      "Направиться к городским воротам" to "Ты подходишь к воротам Равенхольма. Двое стражников внимательно осматривают путников. Один замечает твою непривычную одежду: «Эй. Издалека? Назови имя и цель визита».",
      "Осмотреть дорогу и следы повозки" to "Следы свежие, но рядом видны глубокие отпечатки когтей. Что-то крупное шло параллельно повозке, стараясь держаться за обочиной. На грязи блестит тёмная капля.",
      "Свернуть к лесу" to "Лес начинается за полем. Под кронами заметно движение. Ветер приносит запах влажной земли и чего-то прелого. Это место не кажется безопасным.",
      "Проверить Систему" to "СИСТЕМА\nПерсонаж: "+name+"\nКласс: "+clazz+"\nУровень: 1\nСостояние: здоров\nОпыт: 0\n\nХарактеристики и навыки будут развёрнуты в следующих версиях.",
      "Отдохнуть и осмотреть вещи" to "Ты отходишь в сторону и проверяешь то, что взял с собой. Пока всё на месте. Здесь нет причин торопиться — но и расслабляться не стоит."
     )
     actions.forEach { (label,result) ->
      OutlinedButton(onClick={addLine("— "+label+" —\n"+result)},modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)) { Text(label) }
     }
     Spacer(Modifier.height(12.dp))
     OutlinedButton(onClick={page="start"},modifier=Modifier.fillMaxWidth()) { Text("Начать нового персонажа") }
    }
    "settings" -> {
     Text("Настройки и обновления",fontSize=27.sp,fontWeight=FontWeight.Bold)
     Spacer(Modifier.height(16.dp))
     CardBlock {
      Text("Обновление приложения",color=Gold,fontWeight=FontWeight.Bold)
      Text("Установленная версия: 0.1.0",color=Muted)
      Text(updateInfo,color=Muted)
      Button(enabled=!checking,onClick={checking=true; updateInfo="Проверяем GitHub Releases…"}) { Text(if(checking) "Проверка…" else "Проверить обновления") }
      LaunchedEffect(checking) {
       if(checking) {
        updateInfo=withContext(Dispatchers.IO) {
         runCatching {
          val conn=URL("https://api.github.com/repos/odisodisseyt-design/Tower-of-life-/releases/latest").openConnection()
          conn.connectTimeout=7000; conn.readTimeout=7000
          val body=conn.getInputStream().bufferedReader().use { it.readText() }
          val release=JSONObject(body)
          "Последний релиз: "+release.optString("tag_name","неизвестно")+". APK станет доступен после публикации релиза."
         }.getOrElse { "Не удалось проверить релизы. Проверь подключение к интернету." }
        }
        checking=false
       }
      }
     }
     Spacer(Modifier.height(12.dp))
     CardBlock {
      Text("Обновление игрового мира",color=Gold,fontWeight=FontWeight.Bold)
      Text("Контент будет загружаться отдельно от APK. Сохранения персонажа не перезаписываются.",color=Muted)
      Text("Пакеты мира: структура и manifest подготовлены; загрузчик контента появится на следующем этапе.",color=Muted)
     }
     TextButton(onClick={page=if(name.isBlank()) "start" else "game"}) { Text("Назад") }
    }
   }
   Spacer(Modifier.height(28.dp))
   Text("ПРОТОТИП 0.1.0 · Локальная игра · Сохранение на устройстве",color=Color(0xFF778397),fontSize=11.sp)
  }
 }
}

@Composable
private fun CardBlock(content:@Composable ColumnScope.()->Unit) {
 Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(18.dp)) {
  Column(Modifier.fillMaxWidth().padding(18.dp),content=content)
 }
}
