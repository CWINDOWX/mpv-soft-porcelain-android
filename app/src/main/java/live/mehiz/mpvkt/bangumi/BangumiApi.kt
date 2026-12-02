package live.mehiz.mpvkt.bangumi

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import live.mehiz.mpvkt.network.PorcelainHttpClient
import java.net.URLEncoder
import kotlin.math.abs

@Serializable
data class BangumiUser(
  val username: String,
  val nickname: String,
)

@Serializable
data class BangumiSubject(
  val id: Int,
  val name: String,
  val nameCn: String,
  val date: String = "",
  val eps: Int = 0,
) {
  val displayName: String get() = nameCn.ifBlank { name }
}

@Serializable
data class BangumiEpisode(
  val id: Int,
  val ep: Double? = null,
  val sort: Double? = null,
  val nameCn: String = "",
  val name: String = "",
) {
  val displayTitle: String get() = nameCn.ifBlank { name }.trim()
}

@Serializable
data class BangumiFolderBinding(
  val subjectId: Int,
  val subjectName: String,
  val isManual: Boolean = true,
  val updatedAt: Long = 0L,
)

@Serializable
data class BangumiEpisodesCacheEntry(
  val updatedAtSec: Long,
  val episodes: List<BangumiEpisode>,
  val complete: Boolean = true,
)

data class BangumiEpisodesFetchResult(
  val episodes: List<BangumiEpisode>,
  val complete: Boolean,
)

data class BangumiConnectionTestResult(
  val elapsedMs: Long,
  val authChecked: Boolean,
)

class BangumiApi(
  private val json: Json,
  private val baseUrlProvider: () -> String = { DEFAULT_API_BASE },
) {
  companion object {
    const val DEFAULT_API_BASE = "https://api.bgm.tv"
    private const val USER_AGENT = "PorcelainMPV-Android/0.2 (https://github.com/bangumi/api)"
    const val ACCESS_TOKEN_URL = "https://next.bgm.tv/demo/access-token"
  }

  private val apiBase: String
    get() = baseUrlProvider().trim().trimEnd('/').ifBlank { DEFAULT_API_BASE }

  private fun headers(token: String?): Map<String, String> = buildMap {
    put("User-Agent", USER_AGENT)
    if (!token.isNullOrBlank()) put("Authorization", "Bearer ${token.trim()}")
  }

  suspend fun testConnection(token: String? = null): Result<BangumiConnectionTestResult> {
    val cleanToken = token?.trim()?.takeIf { it.isNotEmpty() }
    val startMs = System.currentTimeMillis()
    val resp = PorcelainHttpClient.request(
      method = "GET",
      url = "$apiBase/v0/subjects/400602",
      headers = headers(null),
      retries = 0,
    )
    val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
    val validReadJson = resp.isSuccessful &&
      runCatching { json.parseToJsonElement(resp.body).jsonObject["id"] != null }.getOrDefault(false)
    if (!validReadJson) {
      if (resp.code == 0 || resp.code >= 500 || resp.code == 404) {
        val legacyResp = PorcelainHttpClient.request(
          method = "GET",
          url = "$apiBase/subject/400602/ep",
          headers = headers(null),
          retries = 0,
        )
        val validLegacy = legacyResp.isSuccessful &&
          runCatching { json.parseToJsonElement(legacyResp.body).jsonObject["id"] != null }.getOrDefault(false)
        if (validLegacy) {
          return Result.failure(
            IllegalStateException("仅旧版只读接口可用（v0 返回 ${extractError(resp.code, resp.body, resp.error)}），当前无法写入同步"),
          )
        }
      }
      val msg = if (resp.isSuccessful) {
        "目标地址未返回有效的 Bangumi API 数据"
      } else {
        extractError(resp.code, resp.body, resp.error)
      }
      return Result.failure(IllegalStateException(msg))
    }

    // Verify Authorization forwarding & token validity when logged in
    if (cleanToken != null) {
      val meResp = PorcelainHttpClient.request(
        method = "GET",
        url = "$apiBase/v0/me",
        headers = headers(cleanToken),
        retries = 0,
      )
      if (meResp.code == 401) {
        return Result.failure(IllegalStateException("只读接口正常，但 Token 无效或被镜像站剥离（HTTP 401）"))
      }
      val validUser = meResp.isSuccessful &&
        runCatching { !json.parseToJsonElement(meResp.body).jsonObject["username"]?.jsonPrimitive?.contentOrNull.isNullOrBlank() }
          .getOrDefault(false)
      if (!validUser) {
        return Result.failure(
          IllegalStateException("只读接口正常，但登录态检测失败（${extractError(meResp.code, meResp.body, meResp.error)}）"),
        )
      }
    }

    // Zero-mutation PUT probe on non-existent episode_id=0 to verify write-path support
    val writeResp = PorcelainHttpClient.request(
      method = "PUT",
      url = "$apiBase/v0/users/-/collections/-/episodes/0",
      headers = headers(cleanToken),
      jsonBody = """{"type":2}""",
      retries = 0,
    )
    val writeOk = if (cleanToken != null) {
      writeResp.code == 400 || writeResp.code == 404
    } else {
      writeResp.code == 400 || writeResp.code == 401 || writeResp.code == 404
    }
    if (!writeOk) {
      val errMsg = when {
        writeResp.code == 405 -> "只读接口正常，但该站点禁止 PUT 写入，无法同步进度（HTTP 405）"
        writeResp.code == 401 && cleanToken != null -> "只读接口正常，但写入接口鉴权失败（HTTP 401）"
        writeResp.code == 403 -> "只读接口正常，但写入请求被拒绝（HTTP 403）"
        else -> "只读接口正常，但写入同步接口异常（${extractError(writeResp.code, writeResp.body, writeResp.error)}）"
      }
      return Result.failure(IllegalStateException(errMsg))
    }

    return Result.success(BangumiConnectionTestResult(elapsedMs = elapsedMs, authChecked = cleanToken != null))
  }

  private fun extractError(code: Int, body: String, fallback: String?): String {
    if (code == 0) return fallback ?: "网络请求失败，请检查网络或代理"
    if (code == 401) return "Token 无效或已过期，请重新生成"
    if (code == 405) return "当前镜像站不支持写入同步（HTTP 405）"
    if (code in setOf(301, 302, 303, 307, 308)) return fallback ?: "服务器返回重定向（HTTP $code），请填写最终镜像地址"
    val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
    val msg = parsed?.get("description")?.jsonPrimitive?.contentOrNull
      ?: parsed?.get("message")?.jsonPrimitive?.contentOrNull
    if (code == 403) {
      return msg?.takeIf { it.isNotBlank() }?.let { "访问被拒绝（HTTP 403：$it）" }
        ?: "访问被拒绝（HTTP 403，可能被镜像站或防火墙拦截）"
    }
    return msg?.takeIf { it.isNotBlank() } ?: fallback ?: "HTTP $code"
  }

  suspend fun verifyToken(token: String): Result<BangumiUser> {
    val clean = token.trim()
    if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Access Token 不能为空"))
    val resp = PorcelainHttpClient.request(
      method = "GET",
      url = "$apiBase/v0/me",
      headers = headers(clean),
      retries = 1,
    )
    if (!resp.isSuccessful) {
      return Result.failure(IllegalStateException(extractError(resp.code, resp.body, resp.error)))
    }
    val obj = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
      ?: return Result.failure(IllegalStateException("返回数据格式异常"))
    val username = obj["username"]?.jsonPrimitive?.contentOrNull.orEmpty()
    if (username.isBlank()) return Result.failure(IllegalStateException("未能识别用户名"))
    val nickname = obj["nickname"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { username }
    return Result.success(BangumiUser(username = username, nickname = nickname))
  }

  suspend fun searchSubjects(keyword: String, token: String? = null): Result<List<BangumiSubject>> {
    val q = keyword.trim()
    if (q.isEmpty()) return Result.success(emptyList())
    val body = buildJsonObject {
      put("keyword", q)
      put(
        "filter",
        buildJsonObject {
          put("type", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(2)) })
        },
      )
    }.toString()

    var resp = PorcelainHttpClient.request(
      method = "POST",
      url = "$apiBase/v0/search/subjects?limit=12",
      headers = headers(token),
      jsonBody = body,
      retries = 1,
    )
    if (resp.code == 401 && !token.isNullOrBlank()) {
      resp = PorcelainHttpClient.request(
        method = "POST",
        url = "$apiBase/v0/search/subjects?limit=12",
        headers = headers(null),
        jsonBody = body,
        retries = 1,
      )
    }
    if (!resp.isSuccessful && (resp.code == 0 || resp.code >= 500 || resp.code == 404)) {
      val legacy = searchSubjectsLegacy(q, token)
      if (legacy != null) return Result.success(legacy)
    }
    if (!resp.isSuccessful) {
      return Result.failure(IllegalStateException(extractError(resp.code, resp.body, resp.error)))
    }
    val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
      ?: return Result.success(emptyList())
    val data = root["data"] as? JsonArray ?: return Result.success(emptyList())
    val out = ArrayList<BangumiSubject>(data.size)
    for (el in data) {
      val obj = el as? JsonObject ?: continue
      val id = obj["id"]?.jsonPrimitive?.intOrNull ?: continue
      val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
      val nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { name }
      val date = obj["date"]?.jsonPrimitive?.contentOrNull.orEmpty()
      val eps = obj["eps"]?.jsonPrimitive?.intOrNull ?: obj["total_episodes"]?.jsonPrimitive?.intOrNull ?: 0
      out.add(BangumiSubject(id = id, name = name, nameCn = nameCn, date = date, eps = eps))
    }
    return Result.success(out)
  }

  private suspend fun searchSubjectsLegacy(keyword: String, token: String?): List<BangumiSubject>? {
    val encoded = URLEncoder.encode(keyword, "UTF-8").replace("+", "%20")
    val url = "$apiBase/search/subject/$encoded?type=2&responseGroup=small&max_results=12"
    var resp = PorcelainHttpClient.request(method = "GET", url = url, headers = headers(token), retries = 1)
    if (resp.code == 401 && !token.isNullOrBlank()) {
      resp = PorcelainHttpClient.request(method = "GET", url = url, headers = headers(null), retries = 1)
    }
    if (!resp.isSuccessful) return null
    val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull() ?: return null
    val list = root["list"] as? JsonArray ?: return emptyList()
    val out = ArrayList<BangumiSubject>(list.size)
    for (el in list) {
      val obj = el as? JsonObject ?: continue
      val id = obj["id"]?.jsonPrimitive?.intOrNull ?: continue
      val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
      val nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { name }
      val date = obj["air_date"]?.jsonPrimitive?.contentOrNull.orEmpty()
      val eps = obj["eps_count"]?.jsonPrimitive?.intOrNull ?: obj["eps"]?.jsonPrimitive?.intOrNull ?: 0
      out.add(BangumiSubject(id = id, name = name, nameCn = nameCn, date = date, eps = eps))
    }
    return out
  }

  private suspend fun fetchEpisodesLegacy(subjectId: Int, token: String?): BangumiEpisodesFetchResult? {
    val url = "$apiBase/subject/$subjectId/ep"
    var resp = PorcelainHttpClient.request(method = "GET", url = url, headers = headers(token), retries = 1)
    if (resp.code == 401 && !token.isNullOrBlank()) {
      resp = PorcelainHttpClient.request(method = "GET", url = url, headers = headers(null), retries = 1)
    }
    if (!resp.isSuccessful) return null
    val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull() ?: return null
    val epsArr = root["eps"] as? JsonArray ?: return null
    val mainObjs = epsArr.mapNotNull { it as? JsonObject }
      .filter { (it["type"]?.jsonPrimitive?.intOrNull ?: -1) == 0 }
      .sortedWith(
        compareBy<JsonObject> { it["sort"]?.jsonPrimitive?.doubleOrNull ?: 0.0 }
          .thenBy { it["id"]?.jsonPrimitive?.intOrNull ?: 0 },
      )
    val all = mainObjs.mapIndexedNotNull { idx, obj ->
      val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapIndexedNotNull null
      BangumiEpisode(
        id = id,
        ep = obj["ep"]?.jsonPrimitive?.doubleOrNull ?: (idx + 1).toDouble(),
        sort = obj["sort"]?.jsonPrimitive?.doubleOrNull,
        nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
        name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
      )
    }
    return BangumiEpisodesFetchResult(episodes = all, complete = true)
  }

  suspend fun fetchEpisodes(subjectId: Int, token: String? = null): Result<BangumiEpisodesFetchResult> {
    val all = ArrayList<BangumiEpisode>()
    var offset = 0
    var effToken = token
    var complete = false
    for (page in 0 until 50) {
      var resp = PorcelainHttpClient.request(
        method = "GET",
        url = "$apiBase/v0/episodes?subject_id=$subjectId&type=0&limit=100&offset=$offset",
        headers = headers(effToken),
        retries = 1,
      )
      if (resp.code == 401 && !effToken.isNullOrBlank()) {
        effToken = null
        resp = PorcelainHttpClient.request(
          method = "GET",
          url = "$apiBase/v0/episodes?subject_id=$subjectId&type=0&limit=100&offset=$offset",
          headers = headers(null),
          retries = 1,
        )
      }
      if (offset == 0 && !resp.isSuccessful && (resp.code == 0 || resp.code >= 500 || resp.code == 404)) {
        val legacy = fetchEpisodesLegacy(subjectId, effToken)
        if (legacy != null) return Result.success(legacy)
      }
      if (!resp.isSuccessful) {
        return Result.failure(IllegalStateException(extractError(resp.code, resp.body, resp.error)))
      }
      val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
        ?: break
      val batch = root["data"] as? JsonArray ?: break
      for (el in batch) {
        val obj = el as? JsonObject ?: continue
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: continue
        all.add(
          BangumiEpisode(
            id = id,
            ep = obj["ep"]?.jsonPrimitive?.doubleOrNull,
            sort = obj["sort"]?.jsonPrimitive?.doubleOrNull,
            nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
          ),
        )
      }
      offset += batch.size
      val total = root["total"]?.jsonPrimitive?.intOrNull
      if (batch.isEmpty() || (total != null && offset >= total)) {
        complete = true
        break
      }
    }
    return Result.success(BangumiEpisodesFetchResult(episodes = all, complete = complete))
  }

  private fun isLegacySuccess(resp: live.mehiz.mpvkt.network.HttpResponse): Boolean {
    if (!resp.isSuccessful) return false
    if (resp.body.isBlank()) return true
    val obj = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull() ?: return true
    val code = obj["code"]?.jsonPrimitive?.intOrNull ?: return true
    return code in 200..299
  }

  private fun legacyBodyCode(resp: live.mehiz.mpvkt.network.HttpResponse): Int? =
    runCatching { json.parseToJsonElement(resp.body).jsonObject["code"]?.jsonPrimitive?.intOrNull }.getOrNull()

  private suspend fun ensureWatchingCollection(
    token: String,
    subjectId: Int,
  ): live.mehiz.mpvkt.network.HttpResponse {
    val v0Resp = PorcelainHttpClient.request(
      method = "POST",
      url = "$apiBase/v0/users/-/collections/$subjectId",
      headers = headers(token),
      jsonBody = """{"type":3}""",
      retries = 1,
    )
    if (v0Resp.code >= 500 || v0Resp.code == 404) {
      val legacyResp = PorcelainHttpClient.request(
        method = "POST",
        url = "$apiBase/collection/$subjectId/update",
        headers = headers(token),
        jsonBody = "status=do",
        contentType = "application/x-www-form-urlencoded",
        retries = 1,
      )
      if (isLegacySuccess(legacyResp)) return legacyResp
    }
    return v0Resp
  }

  private suspend fun markEpisodeV0OrLegacy(
    token: String,
    episodeId: Int,
  ): live.mehiz.mpvkt.network.HttpResponse {
    val v0Resp = PorcelainHttpClient.request(
      method = "PUT",
      url = "$apiBase/v0/users/-/collections/-/episodes/$episodeId",
      headers = headers(token),
      jsonBody = """{"type":2}""",
      retries = 1,
    )
    if (v0Resp.code >= 500 || v0Resp.code == 404) {
      val legacyResp = PorcelainHttpClient.request(
        method = "POST",
        url = "$apiBase/ep/$episodeId/status/watched",
        headers = headers(token),
        jsonBody = "",
        contentType = "",
        retries = 1,
      )
      if (isLegacySuccess(legacyResp)) return legacyResp
      if (legacyBodyCode(legacyResp) == 401) {
        return legacyResp.copy(code = 401)
      }
    }
    return v0Resp
  }

  suspend fun markEpisodeWatched(
    username: String,
    token: String,
    subjectId: Int,
    episodeId: Int,
  ): Result<Unit> {
    val encodedUser = URLEncoder.encode(username, "UTF-8")
    val colCheck = PorcelainHttpClient.request(
      method = "GET",
      url = "$apiBase/v0/users/$encodedUser/collections/$subjectId",
      headers = headers(token),
      retries = 1,
    )
    if (colCheck.code == 401) {
      return Result.failure(IllegalStateException(extractError(colCheck.code, colCheck.body, colCheck.error)))
    }
    var collectionReady = colCheck.isSuccessful
    if (colCheck.code == 404) {
      val postResp = ensureWatchingCollection(token, subjectId)
      if (postResp.code in setOf(401, 403, 405, 301, 302, 307, 308)) {
        return Result.failure(IllegalStateException(extractError(postResp.code, postResp.body, postResp.error)))
      }
      collectionReady = postResp.isSuccessful
    }

    var markResp = markEpisodeV0OrLegacy(token, episodeId)
    if (markResp.code == 400) {
      val errLower = extractError(markResp.code, markResp.body, markResp.error).lowercase()
      if (!collectionReady || errLower.contains("collection") || errLower.contains("subject")) {
        val postResp = ensureWatchingCollection(token, subjectId)
        if (postResp.isSuccessful) {
          markResp = markEpisodeV0OrLegacy(token, episodeId)
        } else if (postResp.code in setOf(401, 403, 405)) {
          return Result.failure(IllegalStateException(extractError(postResp.code, postResp.body, postResp.error)))
        }
      }
    }
    return if (markResp.isSuccessful) {
      Result.success(Unit)
    } else {
      Result.failure(IllegalStateException(extractError(markResp.code, markResp.body, markResp.error)))
    }
  }

  fun pickBestSubject(items: List<BangumiSubject>, season: Int?): BangumiSubject {
    val cnNums = mapOf(2 to "二", 3 to "三", 4 to "四", 5 to "五", 6 to "六")
    val sequelRe = Regex(
      """(第\s*[2-9二三四五六七八九]\s*[期季部]|[2-9]\s*期|Season\s*[2-9]|2nd|3rd|4th|\bII\b|\bIII\b)""",
      RegexOption.IGNORE_CASE,
    )
    val spinoffRe = Regex(
      """(～|迷你|小剧场|OVA|OAD|剧场版|总集篇|特典|PV|CM|番外)""",
      RegexOption.IGNORE_CASE,
    )

    return items.withIndex().maxByOrNull { (idx, item) ->
      val text = "${item.nameCn} ${item.name}"
      var score = 100 - idx * 3
      if (item.eps >= 8) score += 12 else if (item.eps == 0) score -= 15
      if (spinoffRe.containsMatchIn(text)) score -= 35

      if (season != null && season >= 2) {
        val cn = cnNums[season] ?: season.toString()
        val pat = Regex("""(第\s*($season|$cn)\s*[期季部]|$season\s*期|Season\s*$season)""", RegexOption.IGNORE_CASE)
        if (pat.containsMatchIn(text)) {
          score += 55
        } else if (!sequelRe.containsMatchIn(text)) {
          score -= 20
        }
      } else {
        if (sequelRe.containsMatchIn(text)) score -= 45 else score += 20
      }
      score
    }?.value ?: items.first()
  }

  fun findEpisodeInList(episodes: List<BangumiEpisode>, targetEp: Double): BangumiEpisode? {
    var sortMatch: BangumiEpisode? = null
    for (ep in episodes) {
      if (ep.ep != null && abs(ep.ep - targetEp) < 1e-4) return ep
      if (sortMatch == null && ep.sort != null && abs(ep.sort - targetEp) < 1e-4) sortMatch = ep
    }
    return sortMatch
  }
}
