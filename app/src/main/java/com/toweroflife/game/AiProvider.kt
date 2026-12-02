package com.toweroflife.game

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AI game-master transport for free-form player intent and narrative turns. */
data class AiProviderSettings(val endpoint:String="https://api.openai.com/v1/chat/completions",val model:String="",val timeoutMillis:Int=20_000)
sealed class AiNarrationResult { data class Success(val text:String):AiNarrationResult(); data class Failure(val reason:String):AiNarrationResult() }

class AiProvider(context:Context) {
 private val prefs=context.applicationContext.getSharedPreferences("ai_provider_secure",Context.MODE_PRIVATE)
 private val alias="tower_ai_api_key_v1"
 fun saveApiKey(value:String) {
  require(value.isNotBlank())
  val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key())
  val encrypted=cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
  check(prefs.edit().putString("encrypted_key",Base64.encodeToString(cipher.iv+encrypted,Base64.NO_WRAP)).commit())
 }
 fun hasApiKey()=!prefs.getString("encrypted_key",null).isNullOrBlank()
 fun clearApiKey(){prefs.edit().remove("encrypted_key").commit()}
 private fun readKey():String? {
  val encoded=prefs.getString("encrypted_key",null) ?: return null
  return try {
   val payload=Base64.decode(encoded,Base64.NO_WRAP)
   require(payload.size>12)
   val cipher=Cipher.getInstance("AES/GCM/NoPadding")
   cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,payload.copyOfRange(0,12)))
   String(cipher.doFinal(payload.copyOfRange(12,payload.size)),StandardCharsets.UTF_8)
  } catch(_:Exception){null}
 }
 private fun key():SecretKey {
  val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (store.getKey(alias,null) as? SecretKey)?.let{return it}
  val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
  generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
   .setRandomizedEncryptionRequired(true).build())
  return generator.generateKey()
 }
 fun narrate(
  settings:AiProviderSettings,
  state:GameState,
  playerAction:String,
  verifiedOutcome:String="",
  speakerNpcId:String?=null,
  conversationHistory:List<String> = emptyList()
 ):AiNarrationResult {
  val apiKey=readKey()?:return AiNarrationResult.Failure("API-ключ не настроен или недоступен.")
  if(settings.model.isBlank()||playerAction.isBlank())return AiNarrationResult.Failure("Не указана модель или действие.")
  val endpoint=runCatching { java.net.URI(settings.endpoint) }.getOrNull()
   ?:return AiNarrationResult.Failure("Некорректный адрес провайдера.")
  val safeScheme=endpoint.scheme=="https" || (endpoint.scheme=="http" && endpoint.host in setOf("10.0.2.2","localhost","127.0.0.1"))
  if(!safeScheme || endpoint.host.isNullOrBlank() || endpoint.userInfo!=null)
   return AiNarrationResult.Failure("Небезопасный адрес провайдера. Используй HTTPS или localhost.")
  val speaker= speakerNpcId?.let{id->state.npcs.firstOrNull{it.id==id}}

  val place=state.locations.firstOrNull{it.id==state.player.locationId}
  val contextText=buildString {
   append("Место: ").append(place?.name?:"неизвестно").append(". ").append(place?.description?:"")
   append("\nПерсонаж: ").append(state.player.name).append(", класс: ").append(state.player.className).append(", уровень: ").append(state.player.level).append(".")
   state.enemy?.let{append("\nПротивник: ").append(it.name).append(", здоровье ").append(it.health).append("/").append(it.maxHealth).append(".")}
   append("\nИгровое время: ").append(state.worldMinutes).append(" минут.")
   append("\nХарактеристики: сила ").append(state.player.stats.strength).append(", ловкость ").append(state.player.stats.agility).append(", выносливость ").append(state.player.stats.vitality).append(", интеллект ").append(state.player.stats.intelligence).append(", восприятие ").append(state.player.stats.perception).append(", воля ").append(state.player.stats.willpower).append(".")
   append("\nПрофессия и биография: ").append(state.player.profession).append(". ").append(state.player.biography)
   append("\nЗолото: ").append(state.player.gold).append(".\nИнвентарь: ").append(state.inventory.joinToString { it.name + " x" + it.quantity })
   append("\nФлаги состояния: ").append(state.flags.joinToString { it.key + "=" + it.value })
   append("\nЗадания: ").append(state.quests.joinToString { it.title + " [" + it.status + "]" })
   append("\nNPC рядом: ").append(state.npcs.filter { it.locationId == state.player.locationId }.joinToString { it.name + " — " + it.role + "; отношение: " + it.relation + "; " + it.description })
   append("\nДоступные выходы: ").append(place?.exits.orEmpty().mapNotNull { id -> state.locations.firstOrNull { it.id == id }?.name }.joinToString())
   append("\nПоследняя хроника мира:\\n")
   append(state.journal.takeLast(35).joinToString("\\n") { "[" + it.title + "] " + it.text }.take(12000))
   speaker?.let {
    append("\nСобеседник: ").append(it.name).append(", роль: ").append(it.role)
    append(". Описание: ").append(it.description)
    append(". Известное приветствие: ").append(it.greeting)
    append(". Отношение к игроку: ").append(it.relation)
   }
  }
  return try {
   val request=JsonObject().apply {
    addProperty("model",settings.model);addProperty("temperature",0.75);addProperty("max_tokens",450)
    add("messages",com.google.gson.JsonArray().apply{
     add(JsonObject().apply{addProperty("role","system");addProperty("content",if(speaker!=null)
      "Ты отыгрываешь NPC по имени ${speaker.name} в серьёзной фэнтези-RPG «Башня жизни». Отвечай на русском, естественно и в характере персонажа. Используй только известные сведения о нём и проверенный контекст. Не придумывай новые факты биографии, квесты, награды, предметы, обещания, цены или изменения мира. Не принимай решений за игрока и не меняй игровую механику. Если не знаешь ответа — честно скажи об этом от лица NPC."
      else
      "Ты — полноценный ИИ-мастер серьёзной фэнтези-RPG «Башня жизни». Это живая ролевая игра, а не генератор декоративного текста. Игрок может описать ЛЮБОЕ действие обычным свободным языком: не ограничивай его списком команд, не требуй ключевых слов и не отвечай, что действие не поддерживается. Самостоятельно интерпретируй намерение, учитывай навыки и характеристики героя, предметы, местность, время, угрозы, NPC и всю сохранённую хронику. Веди мир последовательно: NPC имеют собственные мотивы, знания и отношение; события оставляют последствия; не сбрасывай сцену между ходами. Оценивай правдоподобие и риск, допускай успех, частичный успех, провал и неожиданные осложнения. Не делай каждое действие успешным автоматически. Не повторяй запрос игрока своими словами. Пиши атмосферно, от второго лица, на русском, продолжая именно текущую сцену. Если не хватает важной информации — задай естественный уточняющий вопрос. Не противоречь сохранённой хронике и контексту. Пока структурированное применение последствий не реализовано, не заявляй, что числовые характеристики, инвентарь, деньги или квесты фактически изменились. Не ограничивай воображение игрока скриптовыми командами. Верни ответ мастера, а не технический JSON.")})
     if(conversationHistory.isNotEmpty()) add(JsonObject().apply{
      addProperty("role","user")
      addProperty("content","Предыдущие реплики диалога (это только история беседы):\n"+conversationHistory.takeLast(12).joinToString("\n"))
     })
     add(JsonObject().apply{addProperty("role","user");addProperty("content","Проверенный контекст:\n$contextText\nПодтверждённый результат движка (не изменять и не переосмысливать):\n$verifiedOutcome\nДействие или реплика игрока: $playerAction\nОтветь, строго соблюдая системные ограничения.")})
    })
   }
   val connection=(URL(settings.endpoint).openConnection() as HttpURLConnection).apply{
    requestMethod="POST";instanceFollowRedirects=false;connectTimeout=settings.timeoutMillis.coerceIn(3000,60000);readTimeout=settings.timeoutMillis.coerceIn(3000,60000)
    doOutput=true;setRequestProperty("Authorization","Bearer $apiKey");setRequestProperty("Content-Type","application/json; charset=utf-8")
   }
   try{
    connection.outputStream.use{it.write(request.toString().toByteArray(StandardCharsets.UTF_8))}
    val status=connection.responseCode
    val body=(if(status in 200..299)connection.inputStream else connection.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty().take(100000)
    if(status !in 200..299)return AiNarrationResult.Failure("Провайдер вернул HTTP $status.")
    val text=JsonParser.parseString(body).asJsonObject.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject
     ?.getAsJsonObject("message")?.get("content")?.asString?.trim()?.take(2500)
    if(text.isNullOrBlank())AiNarrationResult.Failure("Провайдер вернул пустой текст.") else AiNarrationResult.Success(text)
   }finally{connection.disconnect()}
  }catch(_:Exception){AiNarrationResult.Failure("Не удалось получить повествование. Проверь подключение и настройки провайдера.")}
 }
}
