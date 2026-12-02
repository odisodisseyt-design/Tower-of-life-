package com.toweroflife.game

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.Gson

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
 fun load(id:String):GameState? = readableDatabase.rawQuery("SELECT payload FROM saves WHERE slot_id=?",arrayOf(id)).use { c ->
  if(!c.moveToFirst())null else runCatching { gson.fromJson(c.getString(0),GameState::class.java) }.getOrNull()
 }
 fun slots():List<SaveSlot> = readableDatabase.rawQuery("SELECT slot_id,slot_name,updated_at FROM saves ORDER BY updated_at DESC",null).use { c ->
  buildList { while(c.moveToNext())add(SaveSlot(c.getString(0),c.getString(1),c.getLong(2))) }
 }
 fun delete(id:String) { writableDatabase.delete("saves","slot_id=?",arrayOf(id)) }
 fun exportJson(id:String):String?=readableDatabase.rawQuery("SELECT payload FROM saves WHERE slot_id=?",arrayOf(id)).use { if(it.moveToFirst())it.getString(0) else null }
 fun importJson(id:String,json:String):Boolean=runCatching {
  require(json.length<=5_000_000)
  val parsed=gson.fromJson(json,GameState::class.java)
  require(parsed!=null)
  require(parsed.player.name.isNotBlank())
  require(parsed.locations.isNotEmpty())
  require(parsed.inventory.size<=500)
  require(parsed.journal.size<=10_000)
  save(parsed.copy(saveId=id),"Импортированное сохранение")
 }.isSuccess
}
