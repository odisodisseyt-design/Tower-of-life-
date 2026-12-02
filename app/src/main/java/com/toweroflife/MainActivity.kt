package com.toweroflife

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.toweroflife.game.GameState
import com.toweroflife.game.GameStorage
import com.toweroflife.game.Player
import com.toweroflife.game.WorldFlag
import com.toweroflife.game.WorldSeed

private val Night=Color(0xFF0B1018)
private val Card=Color(0xFF182536)
private val Gold=Color(0xFFE2BD78)
private val Green=Color(0xFF8DAE91)
private val Paper=Color(0xFFF0E8D8)

class MainActivity:ComponentActivity() {
 override fun onCreate(savedInstanceState:Bundle?) {
  super.onCreate(savedInstanceState)
  val storage=GameStorage(this)
  val prefs=getSharedPreferences("tower_save",MODE_PRIVATE)
  val requestedSlot=prefs.getString("last_slot","main") ?: "main"
  var initial=storage.load(requestedSlot) ?: storage.load("main")
  if(initial==null) {
   val old=getSharedPreferences("tower_save",MODE_PRIVATE)
   val oldName=old.getString("name","") ?: ""
   val oldClass=old.getString("class","") ?: ""
   initial=GameState(
    player=Player(name=oldName.ifBlank{"Путник"},className=oldClass.ifBlank{"Искатель"}),
    inventory=WorldSeed.starterItems,
    flags=if(oldName.isNotBlank()) listOf(WorldFlag("character_created","1")) else emptyList()
   )
   storage.save(initial,oldName.ifBlank{"Новое сохранение"})
  }
  val loaded=initial
  prefs.edit().putString("last_slot",loaded!!.saveId).apply()
  setContent {
   MaterialTheme(colorScheme=darkColorScheme(primary=Gold,secondary=Green,background=Night,surface=Card,onPrimary=Night,onBackground=Paper,onSurface=Paper)) {
    GameShell(
     storage=storage,
     initial=loaded!!,
     export={json->
      val send=Intent(Intent.ACTION_SEND).apply {
       type="application/json"
       putExtra(Intent.EXTRA_SUBJECT,"Сохранение — Башня жизни")
       putExtra(Intent.EXTRA_TEXT,json)
      }
      startActivity(Intent.createChooser(send,"Экспорт сохранения"))
     },
     openUrl={url->startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}
    )
   }
  }
 }
}
