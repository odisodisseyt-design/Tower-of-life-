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
sealed class AiNarrationResult { data class Success(val text:String):AiNarrationResult(); data class TurnSuccess(val proposal:AiTurnProposal):AiNarrationResult(); data class Failure(val reason:String):AiNarrationResult() }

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
  conversationHistory:List<String> = emptyList(),
  onNarrativeChunk:(String)->Unit = {}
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
   when (state.player.locationId) {
    "market_square" -> append("\nКаталог покупки в этой торговой точке (ID, цена): ").append((WorldSeed.starterItems + WorldSeed.marketItems).joinToString { it.id + " — " + it.name + ", " + it.value })
    "earth_market" -> append("\nКаталог покупки во внешнем магазине (ID, цена): ").append(WorldSeed.outsideMarketItems.joinToString { it.id + " — " + it.name + ", " + it.value })
   }
   if (state.player.locationId == "forest_edge" && state.flags.none { it.key == "herbs" && it.value == "1" })
    append("\nДоступный сбор: moon_mint — 3 пучка лунной мяты (только здесь, один раз).")
   val lootId = when (state.player.locationId) {
    "forest_edge" -> "claw_fragment"
    "deep_forest" -> "thorn_fang"
    "old_quarry" -> "stone_core"
    "old_ruins" -> "rune_shard"
    else -> null
   }
   if (lootId != null && state.flags.any { it.key == "loot_" + state.player.locationId && it.value == "1" } &&
       state.flags.none { it.key == "collected_" + state.player.locationId && it.value == "1" })
    append("\nПодтверждённая добыча доступна для сбора: ").append(lootId).append(".")
   append("\nФлаги состояния: ").append(state.flags.joinToString { it.key + "=" + it.value })
   append("\nЗадания: ").append(state.quests.joinToString { it.title + " [" + it.status + "]" })
   append("\nНовости внешнего мира (confirmed — подтверждено; rumor — слух): ").append(state.worldNews.joinToString { "["+it.reliability+"] "+it.title+" — "+it.text+" Источник: "+it.source })
   append("\nNPC рядом: ").append(state.npcs.filter { it.locationId == state.player.locationId }.joinToString { it.name + " — " + it.role + "; состояние: " + (it.status ?: "здоров") + "; отношение: " + it.relation + "; " + it.description })
   append("\nВсе известные NPC (ID, локация, состояние): ").append(state.npcs.joinToString { it.id + " — " + it.name + " @ " + it.locationId + " [" + (it.status ?: "здоров") + "]" })
   append("\nРазрушенные места: ").append(state.flags.filter { it.key.startsWith("ai_location_") && it.key.endsWith("_destroyed") && it.value == "1" }.joinToString { it.key.removePrefix("ai_location_").removeSuffix("_destroyed") })
   append("\nТекущая локация ID: ").append(place?.id ?: state.player.locationId)
   append("\nПрямые выходы (перемещаться можно только в эти соседние локации; формат ID — название): ").append(formatReachableExits(place?.exits.orEmpty(), state.locations.associate { it.id to it.name }))
   append("\nПоследняя хроника мира:\\n")
   append(selectJournalContext(state.journal, speaker?.name).joinToString("\\n") { "[" + it.title + "] " + it.text }.take(16000))
   speaker?.let {
    append("\nСобеседник: ").append(it.name).append(", роль: ").append(it.role)
    append(". Описание: ").append(it.description)
    append(". Известное приветствие: ").append(it.greeting)
    append(". Отношение к игроку: ").append(it.relation)
   }
  }
  return try {
   val request=JsonObject().apply {
    addProperty("model",settings.model);addProperty("temperature",0.75);addProperty("max_tokens",1200);addProperty("stream",true)
    add("messages",com.google.gson.JsonArray().apply{
     add(JsonObject().apply{addProperty("role","system");addProperty("content",if(speaker!=null)
      "Ты отыгрываешь NPC по имени ${speaker.name} в серьёзной фэнтези-RPG «Башня жизни». Отвечай на русском, естественно и в характере персонажа. Используй только известные сведения о нём и проверенный контекст. Учитывай старые записи с заголовком «Разговор: ${speaker.name}», если они присутствуют в личной истории; не приписывай персонажу воспоминания о событиях, которых там нет. Не придумывай новые факты биографии, квесты, награды, предметы, обещания, цены или изменения мира. Не принимай решений за игрока и не меняй игровую механику. Если не знаешь ответа — честно скажи об этом от лица NPC."
      else
      """Ты — ведущий и арбитр серьёзной фэнтези-RPG «Башня жизни». Ты честно симулируешь причинно-следственный мир, а не исполняешь желания игрока и не подыгрываешь ему. Игрок описывает любые действия свободным языком; свобода описания НЕ означает гарантированный успех. Сначала определи, что физически происходит, затем проверь возможность, ресурсы, время, расстояние, знания персонажа, сопротивление цели и масштаб последствий.

ЖЁСТКИЕ ПРАВИЛА ПРАВДОПОДОБИЯ:
1) Не создавай предметы, оружие, боеприпасы, деньги, союзников, заклинания, транспорт, способности, погоду, катастрофы или объекты только потому, что игрок их назвал. Предмет существует и доступен только если он есть в инвентаре/контексте или его получение правдоподобно описано и подтверждено миром. Нельзя внезапно достать пистолет, РПГ, взрывчатку или артефакт из пустых рук.
2) Нельзя объявить действие совершённым одной фразой. Для сложного или невозможного действия укажи причину отказа либо реалистичную попытку с последствиями. Учитывай физику, масштаб, подготовку, навыки, наличие материалов и цену действия.
3) Масштаб последствий обязан соответствовать масштабу воздействия. Если событие уничтожает город, находящиеся в зоне поражения обычные люди и стражники не могут пережить его невредимыми без объяснения. Учитывай укрытия, расстояние, защиту и реальную возможность спасения.
4) Смерть и поражение не требуют специальной команды игрока. Если повреждения, удушье, кровопотеря, огонь, обрушение или иное воздействие смертельны, персонаж или враг погибает либо становится недееспособным автоматически. Не оставляй противника живым после очевидно смертельного воздействия.
5) Не вводи произвольную неуязвимость, спасение в последний момент, телепортацию, восстановление здоровья или иммунитет. Исключение допустимо только при заранее установленной причине в каноне мира и контексте.
6) Не меняй задним числом масштаб, силу или результат уже описанного события. Последствия — разрушения, пожары, погибшие, раненые, паника, реакция NPC и недоступность мест — сохраняются в последующих сценах.
7) Различай намерение, попытку и результат. «Я вызываю метеоритный дождь» — намерение, а не факт. Проверь наличие способности, знаний, энергии, условий и соответствующего масштаба силы. Если их нет, действие не происходит; опиши провал или уточни способ.
8) Не выдавай игроку несуществующие знания и не придумывай факты о мире. Если контекст не подтверждает предмет, способность или событие, считай это неизвестным, а не существующим.
9) Для перемещения используй только точный ID из списка прямых выходов текущей локации. Указывай не более одного такого перехода за ход. Не придумывай ID, не используй название вместо ID и не телепортируйся; если игрок не перемещается или путь не указан в прямых выходах, locationId должен быть null.

Игрок может влиять на мир, но не переписывать его произвольным текстом. NPC имеют собственные мотивы, знания, ограничения и память. Проверяй непротиворечивость с хроникой, инвентарём, картой, характеристиками и текущей сценой. Записи журнала с заголовком «Заметка ИИ · требует подтверждения» — непроверенные заметки модели, а не факты мира; не считай их доказательством и сверяй с подтверждёнными событиями. Не делай каждое действие успешным автоматически. Не повторяй запрос игрока. Пиши атмосферно, от второго лица, на русском, продолжая текущую сцену. Если критически не хватает данных — задай уточняющий вопрос. Никогда не заявляй об изменении числовых характеристик, инвентаря, денег или заданий, если соответствующее изменение не передано в структурированных полях и не прошло проверку движка. Верни ТОЛЬКО один JSON-объект без Markdown и без текста до/после:
{"narrative":"Сцена от второго лица","outcome":"success|partial|failure|clarification","clarification":null,"playerHealthDelta":0,"enemyHealthDelta":0,"locationId":null,"goldDelta":0,"inventory":[],"npcRelations":[],"npcConditions":[],"questChanges":[],"worldFacts":[],"memoryNotes":[]}
Каждый массив используй даже если он пуст. inventory: объекты {"itemId":"существующий_id","quantityDelta":1}; npcRelations: {"npcId":"существующий_id","delta":1}; questChanges: {"questId":"существующий_id","status":"active"}; memoryNotes: строки. npcConditions всегда оставляй пустым: состояние NPC меняет только движок после проверенного события. worldFacts не используй для боевого урона, гибели NPC или уничтожения локаций. enemyHealthDelta всегда 0: урон врагам рассчитывает только детерминированная боевая механика. playerHealthDelta не может быть отрицательным; лечение допускается только при одновременном расходовании существующего лечебного предмета, иначе оставляй 0.
ИНВЕНТАРЬ И ЭКОНОМИКА: положительное quantityDelta разрешено только для покупки в указанном каталоге текущего магазина либо для предмета, который прямо обозначен в контексте как доступный для сбора. Для покупки укажи точный отрицательный goldDelta; цену и вместимость проверит движок. Отрицательное quantityDelta разрешено только для продажи в торговой точке с соответствующим положительным goldDelta или для использования существующего расходуемого предмета. Нельзя удалять предметы произвольно. Лечение должно точно совпадать с фактическим результатом использования предмета. Не пытайся собирать добычу, если контекст не подтверждает её доступность. Не выдумывай идентификаторы. Если действие невозможно — outcome=failure, все изменения нулевые и пустые. Если не хватает важной информации — outcome=clarification и задай вопрос в clarification. Не выдавай числовые последствия, которые не отражены в полях.""")})
     if(conversationHistory.isNotEmpty()) add(JsonObject().apply{
      addProperty("role","user")
      addProperty("content","Предыдущие реплики диалога (это только история беседы):\n"+conversationHistory.takeLast(12).joinToString("\n"))
     })
     add(JsonObject().apply{addProperty("role","user");addProperty("content","Проверенный контекст:\n$contextText\nПодтверждённый результат движка (не изменять и не переосмысливать):\n$verifiedOutcome\nДействие или реплика игрока: $playerAction\nОтветь, строго соблюдая системные ограничения.")})
    })
   }
   val connection=(URL(settings.endpoint).openConnection() as HttpURLConnection).apply{
    requestMethod="POST";instanceFollowRedirects=false;connectTimeout=settings.timeoutMillis.coerceIn(3000,60000);readTimeout=settings.timeoutMillis.coerceIn(3000,60000)
    doOutput=true;setRequestProperty("Authorization","Bearer $apiKey");setRequestProperty("Content-Type","application/json; charset=utf-8");setRequestProperty("Accept","text/event-stream")
   }
   try{
    connection.outputStream.use{it.write(request.toString().toByteArray(StandardCharsets.UTF_8))}
    val status=connection.responseCode
    if(status !in 200..299) {
     val body=connection.errorStream?.bufferedReader()?.use{it.readText()}.orEmpty().take(100000)
     val safeError=body.replace(apiKey,"[ключ скрыт]").replace(Regex("""(?i)(authorization|api[_-]?key|token)\s*[:=]\s*[^,\s"]+"""),"$1=[скрыто]")
     return AiNarrationResult.Failure(formatProviderHttpError(status,safeError,connection.getHeaderField("Retry-After")))
    }
    val streamed=StringBuilder()
    var delivered=0
    connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
     while(true) {
      val line=reader.readLine() ?: break
      if(!line.startsWith("data:")) continue
      val payload=line.removePrefix("data:").trim()
      if(payload=="[DONE]") break
      val delta=runCatching {
       JsonParser.parseString(payload).asJsonObject.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject
        ?.getAsJsonObject("delta")?.get("content")?.takeIf{it.isJsonPrimitive}?.asString
      }.getOrNull().orEmpty()
      if(delta.isNotEmpty()) {
       streamed.append(delta)
       if(speaker!=null) {
        onNarrativeChunk(delta)
       } else {
        val narrative=extractNarrativePrefix(streamed.toString())
        if(narrative!=null && narrative.length>delivered) {
         onNarrativeChunk(narrative.substring(delivered))
         delivered=narrative.length
        }
       }
      }
     }
    }
    val text=streamed.toString().trim()
    if(text.isNullOrBlank()) {
     AiNarrationResult.Failure("Провайдер вернул пустой ответ.")
    } else if (speaker != null) {
     AiNarrationResult.Success(text.take(2500))
    } else {
     val jsonText = text.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
     val proposal = runCatching {
      val root = JsonParser.parseString(jsonText).asJsonObject
      val requiredArrays = listOf("inventory", "npcRelations", "npcConditions", "questChanges", "worldFacts", "memoryNotes")
      require(root.has("narrative") && root.get("narrative").isJsonPrimitive)
      require(root.has("outcome") && root.get("outcome").isJsonPrimitive)
      requiredArrays.forEach { key -> require(root.has(key) && root.get(key).isJsonArray) }
      com.google.gson.Gson().fromJson(root, AiTurnProposal::class.java)
     }.getOrNull()
     if (proposal == null || proposal.narrative.isBlank()) AiNarrationResult.Failure("Мастер вернул некорректный структурированный ход. Ничего не изменено.")
     else AiNarrationResult.TurnSuccess(proposal)
    }
   }finally{connection.disconnect()}
  }catch(_:Exception){AiNarrationResult.Failure("Не удалось получить повествование. Проверь подключение и настройки провайдера.")}
 }
}



/** Safely extracts the currently complete prefix of the JSON narrative string while SSE chunks arrive. */
internal fun extractNarrativePrefix(json:String):String? {
 val key=Regex("""\"narrative\"\s*:\s*\"""").find(json) ?: return null
 val start=key.range.last+1
 val out=StringBuilder()
 var i=start
 while(i<json.length) {
  val c=json[i++]
  if(c=='"') return out.toString()
  if(c!='\\') { out.append(c); continue }
  if(i>=json.length) break
  when(val escaped=json[i++]) {
   '"' -> out.append('"')
   '\\' -> out.append('\\')
   '/' -> out.append('/')
   'b' -> out.append('\b')
   'f' -> out.append('\u000C')
   'n' -> out.append('\n')
   'r' -> out.append('\r')
   't' -> out.append('\t')
   'u' -> {
    if(i+4>json.length) break
    val code=json.substring(i,i+4).toIntOrNull(16) ?: break
    out.append(code.toChar()); i+=4
   }
   else -> break
  }
 }
 return out.toString()
}

/** Converts OpenAI-compatible provider errors into actionable, secret-safe diagnostics. */
internal fun formatProviderHttpError(status: Int, body: String, retryAfter: String? = null): String {
    val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
    val error = root?.getAsJsonObject("error")
    val message = error?.get("message")?.takeIf { it.isJsonPrimitive }?.asString
        ?: body.take(450).ifBlank { "нет подробностей от провайдера" }
    val metadata = error?.getAsJsonObject("metadata")
    val source = metadata?.get("limit_source")?.takeIf { it.isJsonPrimitive }?.asString
    return when {
        status == 402 && source == "openrouter_in_flight_budget" ->
            "OpenRouter временно исчерпал бюджет одновременных запросов. Подожди ${retryAfter ?: "несколько"} сек. и повтори. Подробности: $message"
        status == 402 && source == "openrouter_key_limit" ->
            "OpenRouter: исчерпан лимит расходов этого API-ключа. Измени лимит ключа. Подробности: $message"
        status == 402 ->
            "OpenRouter/провайдер отклонил оплату (HTTP 402): обычно закончились кредиты на аккаунте или лимит ключа. Проверь баланс, лимит ключа и стоимость выбранной модели. Подробности: $message"
        status == 401 -> "HTTP 401: ключ неверный, отключён или не передан. Проверь API-ключ. Подробности: $message"
        status == 403 -> "HTTP 403: доступ запрещён настройками аккаунта, модели или провайдера. Подробности: $message"
        status == 404 -> "HTTP 404: модель или API endpoint не найдены. Проверь точное имя модели и адрес API. Подробности: $message"
        status == 429 -> "HTTP 429: превышен лимит запросов. Подожди и повтори. Подробности: $message"
        else -> "Провайдер вернул HTTP $status: $message"
    }.take(1000)
}

 
/** Formats only the current location's verified, directly connected exits for the AI context. */
internal fun formatReachableExits(exits: List<String>, locationNames: Map<String, String>): String =
    exits.mapNotNull { id -> locationNames[id]?.let { "$id — $it" } }.joinToString("; ")

/** Keeps recent world events and older personal dialogue history available to each NPC. */
internal fun selectJournalContext(
    journal: List<JournalEntry>,
    speakerName: String?,
    recentLimit: Int = 35,
    personalLimit: Int = 12
): List<JournalEntry> {
    val recent = journal.takeLast(recentLimit)
    if (speakerName.isNullOrBlank() || personalLimit <= 0) return recent
    val personal = journal.filter { it.title == "Разговор: $speakerName" }.takeLast(personalLimit)
    val selectedIds = (recent + personal).map { it.id }.toSet()
    return journal.filter { it.id in selectedIds }
}
