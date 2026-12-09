package com.toweroflife.game

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.Gson
import com.google.gson.JsonParser

data class SaveSlot(val id:String,val name:String,val updatedAt:Long)

class GameStorage(context:Context):SQLiteOpenHelper(context,"tower_of_life.db",null,1) {
 private val gson=Gson()
 override fun onCreate(db:SQLiteDatabase) {
  db.execSQL("CREATE TABLE saves (slot_id TEXT PRIMARY KEY NOT NULL, slot_name TEXT NOT NULL, updated_at INTEGER NOT NULL, payload TEXT NOT NULL)")
 }
 override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
  // Player data is never deleted. Future schema changes must use explicit migrations.
 }
 fun save(state:GameState,name:String="Сохранение"):Unit {
  val v=ContentValues().apply { put("slot_id",state.saveId);put("slot_name",name);put("updated_at",System.currentTimeMillis());put("payload",gson.toJson(state)) }
  writableDatabase.insertWithOnConflict("saves",null,v,SQLiteDatabase.CONFLICT_REPLACE)
 }
 private fun decodeSave(json:String):GameState {
  val root=JsonParser.parseString(json).asJsonObject
  val player=root.getAsJsonObject("player")
  if(player!=null) {
   if(!player.has("skills")||player.get("skills").isJsonNull) player.add("skills",JsonParser.parseString("[]"))
   if(!player.has("knownSpells")||player.get("knownSpells").isJsonNull) player.add("knownSpells",JsonParser.parseString("[]"))
   if(!player.has("mana")||player.get("mana").isJsonNull) player.addProperty("mana",35)
   if(!player.has("maxMana")||player.get("maxMana").isJsonNull) player.addProperty("maxMana",35)
   if(!player.has("body")||player.get("body").isJsonNull) player.add("body",JsonParser.parseString(gson.toJson(BodyState())))
  }
  if(!root.has("worldNews") || root.get("worldNews").isJsonNull) root.add("worldNews",JsonParser.parseString(gson.toJson(WorldSeed.outsideNews)))
  if(root.has("npcs") && root.get("npcs").isJsonArray) {
   root.getAsJsonArray("npcs").forEach { element ->
    if(element.isJsonObject) {
     val npc=element.asJsonObject
     if(!npc.has("currentGoalId")) npc.add("currentGoalId",com.google.gson.JsonNull.INSTANCE)
     if(!npc.has("planActionIds") || npc.get("planActionIds").isJsonNull) npc.add("planActionIds",JsonParser.parseString("[]"))
     if(!npc.has("needs") || npc.get("needs").isJsonNull) npc.add("needs",JsonParser.parseString(gson.toJson(NpcNeeds())))
    }
   }
  }
  if(root.has("locations") && root.get("locations").isJsonArray) {
   root.getAsJsonArray("locations").forEach { element ->
    if(element.isJsonObject) {
     val location=element.asJsonObject
     if(!location.has("services") || location.get("services").isJsonNull) location.add("services",JsonParser.parseString("[]"))
    }
   }
  }
  val savedLocations=if(root.has("locations") && root.get("locations").isJsonArray)
   runCatching { gson.fromJson<List<Location>>(root.getAsJsonArray("locations"), object:com.google.gson.reflect.TypeToken<List<Location>>(){}.type) }.getOrNull().orEmpty()
   else emptyList()
  val mergedLocations=WorldSeed.locations.map { seed ->
   val saved=savedLocations.firstOrNull{it.id==seed.id}
   if(saved==null) seed else saved.copy(exits=(saved.exits+seed.exits).distinct(),services=(saved.services+seed.services).distinct())
  } + savedLocations.filter { old -> WorldSeed.locations.none{it.id==old.id} }
  root.add("locations",JsonParser.parseString(gson.toJson(mergedLocations)))
  return gson.fromJson(root,GameState::class.java)
 }
 fun load(id:String):GameState? = readableDatabase.rawQuery("SELECT payload FROM saves WHERE slot_id=?",arrayOf(id)).use { c ->
  if(!c.moveToFirst())null else runCatching { decodeSave(c.getString(0)) }.getOrNull()
 }
 fun slots():List<SaveSlot> = readableDatabase.rawQuery("SELECT slot_id,slot_name,updated_at FROM saves ORDER BY updated_at DESC",null).use { c ->
  buildList { while(c.moveToNext())add(SaveSlot(c.getString(0),c.getString(1),c.getLong(2))) }
 }
 fun delete(id:String) { writableDatabase.delete("saves","slot_id=?",arrayOf(id)) }
 fun exportJson(id:String):String?=readableDatabase.rawQuery("SELECT payload FROM saves WHERE slot_id=?",arrayOf(id)).use { if(it.moveToFirst())it.getString(0) else null }
 fun importJson(id:String,json:String):Boolean=runCatching {
  require(json.length<=5_000_000)
  val parsed=decodeSave(json)
  require(parsed!=null)
  require(parsed.player.name.isNotBlank())
  require(parsed.locations.isNotEmpty())
  require(parsed.inventory.size<=500)
  require(parsed.journal.size<=10_000)
  save(parsed.copy(saveId=id),"Импортированное сохранение")
 }.isSuccess
}
