package live.mehiz.mpvkt.danmaku

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import live.mehiz.mpvkt.network.PorcelainHttpClient
import live.mehiz.mpvkt.preferences.PorcelainPreferences
import java.io.File
import java.io.FileInputStream
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

data class DandanMatchResult(
  val episodeId: Long,
  val animeTitle: String,
  val episodeTitle: String,
)

data class DandanBestMatchResult(
  val episodeId: Long,
  val animeTitle: String,
  val episodeTitle: String,
  val comments: List<DanmakuItem>,
  val comparedCount: Int,
)

class DandanplayApi(
  private val json: Json,
  private val serverProvider: () -> String,
) {
  companion object {
    private const val TAG = "DandanplayApi"
    private const val HASH_SAMPLE_BYTES = 16 * 1024 * 1024
    private const val CHUNK_BYTES = 64 * 1024
    private const val MAX_COMPARE_CANDIDATES = 4
    private const val USER_AGENT = "PorcelainMPV-Android/0.2 (mpv-danmaku)"

    private val BRACKET_TAG_TAIL = Regex("""\s*【[^】]*】.*$""")
    private val FROM_SOURCE_TAIL = Regex("""\s+from\s+[\w_.\-]+\s*$""", RegexOption.IGNORE_CASE)
    private val ASCII_PAREN_TAIL = Regex("""\s*\([^)]*\)\s*$""")
    private val CJK_PAREN_TAIL = Regex("""\s*（[^）]*）\s*$""")
    private val PUNCT_TAIL = Regex("""[!！。.]+$""")
    private val SEASON_NUM_CN = Regex("""第\s*(\d+)\s*[季部期]""")
    private val SEASON_HAN_CN = Regex("""第([一二三四五六七八九十]+)[季部期]""")
    private val SEASON_EN = Regex("""(?i)(?:season\s*|\bs)(\d+)\b""")
  }

  private val baseUrl: String
    get() = PorcelainPreferences.normalizeDanmakuServerUrl(serverProvider())
      ?: PorcelainPreferences.DEFAULT_DANMAKU_API

  private val defaultHeaders: Map<String, String>
    get() = mapOf("User-Agent" to USER_AGENT)

  suspend fun testConnection(serverOverride: String? = null): Result<DanmakuServerTestResult> {
    val target = if (serverOverride != null) {
      PorcelainPreferences.normalizeDanmakuServerUrl(serverOverride)
        ?: return Result.failure(IllegalArgumentException("地址格式无效"))
    } else {
      baseUrl
    }
    val encoded = URLEncoder.encode("你的名字", "UTF-8")
    val startMs = System.currentTimeMillis()
    val resp = PorcelainHttpClient.request(
      method = "GET",
      url = "$target/api/v2/search/anime?keyword=$encoded",
      headers = defaultHeaders,
      retries = 0,
    )
    val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
    if (!resp.isSuccessful) {
      val msg = when (resp.code) {
        401, 403 -> "鉴权失败 HTTP ${resp.code}"
        in 400..599 -> "HTTP ${resp.code}"
        else -> resp.error ?: "连接失败"
      }
      return Result.failure(IllegalStateException(msg))
    }
    val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
      ?: return Result.failure(IllegalStateException("响应格式无效"))
    val animes = root["animes"] as? JsonArray
      ?: return Result.failure(IllegalStateException("接口不兼容"))
    return Result.success(
      DanmakuServerTestResult(
        serverUrl = target,
        elapsedMs = elapsedMs,
        animeCount = animes.size,
      ),
    )
  }

  /**
   * Computes Dandanplay's standard MD5 hash of the first 16 MiB in 64 KiB chunks.
   * Returns null if file is unreadable or shorter than 16 MiB.
   */
  suspend fun computeVideoHash(context: Context, uri: Uri?, filePath: String?): String? = withContext(Dispatchers.IO) {
    runCatching {
      val input = when {
        !filePath.isNullOrBlank() && File(filePath).let { it.exists() && it.canRead() } ->
          FileInputStream(filePath)
        uri != null -> context.contentResolver.openInputStream(uri)
        else -> null
      } ?: return@withContext null

      input.use { stream ->
        val md = MessageDigest.getInstance("MD5")
        val buf = ByteArray(CHUNK_BYTES)
        var remaining = HASH_SAMPLE_BYTES
        while (remaining > 0) {
          val toRead = min(buf.size, remaining)
          val n = stream.read(buf, 0, toRead)
          if (n <= 0) return@withContext null // Shorter than 16 MiB -> fall back to filename search
          md.update(buf, 0, n)
          remaining -= n
        }
        md.digest().joinToString("") { "%02x".format(it) }
      }
    }.getOrNull()
  }

  suspend fun matchAllByHash(fileName: String, fileHash: String): Result<List<DandanMatchResult>> {
    val body = buildJsonObject {
      put("fileName", fileName)
      put("fileHash", fileHash)
      put("matchMode", "hashAndFileName")
    }.toString()

    val resp = PorcelainHttpClient.request(
      method = "POST",
      url = "$baseUrl/api/v2/match",
      headers = defaultHeaders,
      jsonBody = body,
      retries = 1,
    )
    if (!resp.isSuccessful) {
      return Result.failure(IllegalStateException(resp.error ?: "匹配失败 HTTP ${resp.code}"))
    }
    val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
      ?: return Result.success(emptyList())
    val isMatched = root["isMatched"]?.jsonPrimitive?.booleanOrNull == true
    val matches = root["matches"] as? JsonArray
    if (!isMatched || matches.isNullOrEmpty()) return Result.success(emptyList())
    val out = ArrayList<DandanMatchResult>(matches.size)
    for (el in matches) {
      val obj = el as? JsonObject ?: continue
      val epId = obj["episodeId"]?.jsonPrimitive?.longOrNull ?: continue
      val animeTitle = obj["animeTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
      val episodeTitle = obj["episodeTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
      out.add(DandanMatchResult(epId, animeTitle, episodeTitle))
    }
    return Result.success(out)
  }

  suspend fun searchAnime(keyword: String): Result<List<DanmakuSearchAnime>> {
    val trimmed = keyword.trim()
    if (trimmed.isEmpty()) return Result.success(emptyList())
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    val resp = PorcelainHttpClient.request(
      method = "GET",
      url = "$baseUrl/api/v2/search/anime?keyword=$encoded",
      headers = defaultHeaders,
      retries = 1,
    )
    if (!resp.isSuccessful) {
      return Result.failure(IllegalStateException(resp.error ?: "搜索失败 HTTP ${resp.code}"))
    }
    val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
      ?: return Result.success(emptyList())
    val arr = root["animes"] as? JsonArray ?: return Result.success(emptyList())
    val out = ArrayList<DanmakuSearchAnime>(arr.size)
    for (el in arr) {
      val obj = el as? JsonObject ?: continue
      val bangumiId = obj["bangumiId"]?.jsonPrimitive?.contentOrNull
        ?: obj["animeId"]?.jsonPrimitive?.contentOrNull
        ?: continue
      val title = obj["animeTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
      if (title.isBlank()) continue
      out.add(
        DanmakuSearchAnime(
          bangumiId = bangumiId,
          animeTitle = title,
          type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty(),
          typeDescription = obj["typeDescription"]?.jsonPrimitive?.contentOrNull.orEmpty(),
          episodeCount = obj["episodeCount"]?.jsonPrimitive?.intOrNull ?: 0,
        ),
      )
    }
    return Result.success(out)
  }

  suspend fun getEpisodes(bangumiId: String): Result<List<DanmakuSearchEpisode>> {
    val resp = PorcelainHttpClient.request(
      method = "GET",
      url = "$baseUrl/api/v2/bangumi/$bangumiId",
      headers = defaultHeaders,
      retries = 1,
    )
    if (!resp.isSuccessful) {
      return Result.failure(IllegalStateException(resp.error ?: "获取剧集失败 HTTP ${resp.code}"))
    }
    val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
      ?: return Result.success(emptyList())
    val bangumi = root["bangumi"] as? JsonObject ?: return Result.success(emptyList())
    val eps = bangumi["episodes"] as? JsonArray ?: return Result.success(emptyList())
    val out = ArrayList<DanmakuSearchEpisode>(eps.size)
    for (el in eps) {
      val obj = el as? JsonObject ?: continue
      val epId = obj["episodeId"]?.jsonPrimitive?.longOrNull ?: continue
      val epNum = obj["episodeNumber"]?.jsonPrimitive?.contentOrNull.orEmpty()
      val epTitle = obj["episodeTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
      out.add(DanmakuSearchEpisode(epId, epNum, epTitle))
    }
    return Result.success(out)
  }

  suspend fun fetchComments(episodeId: Long, chConvert: Int): Result<List<DanmakuItem>> {
    val safeConvert = chConvert.coerceIn(0, 2)
    val resp = PorcelainHttpClient.request(
      method = "GET",
      url = "$baseUrl/api/v2/comment/$episodeId?withRelated=true&chConvert=$safeConvert",
      headers = defaultHeaders,
      retries = 1,
    )
    if (!resp.isSuccessful) {
      return Result.failure(IllegalStateException(resp.error ?: "拉取失败 HTTP ${resp.code}"))
    }
    return withContext(Dispatchers.Default) {
      DanmakuXmlParser.parseDandanplayCommentsResult(resp.body, json)
    }
  }

  /**
   * Fetches comments for up to [MAX_COMPARE_CANDIDATES] deduplicated candidate episodes in parallel
   * and returns the one with the highest non-empty comment count (preserving candidate priority on tie).
   */
  suspend fun pickBestByDanmakuCount(
    candidates: List<DandanMatchResult>,
    chConvert: Int,
  ): DandanBestMatchResult? {
    val unique = candidates.distinctBy { it.episodeId }.take(MAX_COMPARE_CANDIDATES)
    if (unique.isEmpty()) return null
    if (unique.size == 1) {
      val only = unique[0]
      val list = fetchComments(only.episodeId, chConvert).getOrNull().orEmpty()
      if (list.isEmpty()) return null
      return DandanBestMatchResult(only.episodeId, only.animeTitle, only.episodeTitle, list, 1)
    }

    val fetched = coroutineScope {
      unique.map { cand ->
        async(Dispatchers.IO) {
          cand to fetchComments(cand.episodeId, chConvert).getOrNull().orEmpty()
        }
      }.awaitAll()
    }

    val summary = fetched.joinToString(", ") { (c, list) -> "${c.episodeId}=${list.size}" }
    Log.i(TAG, "多源弹幕量择优: $summary")

    val best = fetched
      .filter { (_, list) -> list.isNotEmpty() }
      .maxByOrNull { (_, list) -> list.size }
      ?: return null

    Log.i(TAG, "选中弹幕最多源: episodeId=${best.first.episodeId} (${best.second.size} 条) · ${best.first.animeTitle}")
    return DandanBestMatchResult(
      episodeId = best.first.episodeId,
      animeTitle = best.first.animeTitle,
      episodeTitle = best.first.episodeTitle,
      comments = best.second,
      comparedCount = unique.size,
    )
  }

  /**
   * Searches by title, keeps all compatible anime sources (tvseries / web / 动漫 / 番剧 / etc.,
   * with fallback to all results), resolves matching episodes across up to [MAX_COMPARE_CANDIDATES]
   * top candidates in parallel, and picks the source with the most danmaku.
   */
  suspend fun matchByTitleBest(
    title: String,
    season: Int?,
    episode: Double?,
    chConvert: Int,
  ): Result<DandanBestMatchResult?> {
    val animes = searchAnime(title).getOrElse { return Result.failure(it) }
    if (animes.isEmpty()) return Result.success(null)

    val wantOva = title.contains("OVA", ignoreCase = true) || title.contains("OAD", ignoreCase = true)
    val isMovieQuery = (episode == null)

    var filtered = animes.filter { anime ->
      val kind = classifyCandidateKind(anime)
      when {
        wantOva -> kind == "ova"
        isMovieQuery -> kind == "movie" || anime.episodeCount == 1
        else -> kind == "series"
      }
    }
    if (filtered.isEmpty() && wantOva) {
      filtered = animes.filter { classifyCandidateKind(it) == "series" }
    }
    if (filtered.isEmpty()) {
      filtered = animes
    }

    val effSeason = season ?: extractExplicitSeason(title) ?: 1
    val cleanQuery = cleanCandidateTitle(title)
    var targetBase = cleanQuery
    if (effSeason > 1 && extractExplicitSeason(targetBase) == null) {
      targetBase = "$targetBase 第${toChineseNum(effSeason)}季"
    }
    val queryHasExplicitSeason = extractExplicitSeason(targetBase) != null

    val scored = filtered.mapIndexed { idx, anime ->
      val cleanCand = cleanCandidateTitle(anime.animeTitle)
      val candSeason = extractExplicitSeason(cleanCand)
      val compareTarget = if (effSeason == 1 && candSeason == 1 && !queryHasExplicitSeason) {
        "$cleanQuery 第一季"
      } else {
        targetBase
      }
      var score = jaroWinkler(compareTarget.lowercase(), cleanCand.lowercase())
      if (candSeason != null && candSeason != effSeason) {
        score -= 0.25
      }
      Triple(anime, score, idx)
    }

    val bestScore = scored.maxOfOrNull { it.second } ?: return Result.success(null)
    if (bestScore < 0.55) return Result.success(null)

    val threshold = if (bestScore >= 0.72) max(0.72, bestScore - 0.06) else (bestScore - 0.03)
    val selected = scored
      .sortedWith(compareByDescending<Triple<DanmakuSearchAnime, Double, Int>> { it.second }.thenBy { it.third })
      .filter { it.second >= threshold }
      .distinctBy { it.first.bangumiId }
      .take(MAX_COMPARE_CANDIDATES)

    val resolved = coroutineScope {
      selected.map { (anime, _, _) ->
        async(Dispatchers.IO) {
          val eps = getEpisodes(anime.bangumiId).getOrNull().orEmpty()
          val matchedEp = if (episode != null) {
            eps.firstOrNull { ep ->
              val num = ep.episodeNumber.toDoubleOrNull()
              num != null && kotlin.math.abs(num - episode) < 1e-4
            }
          } else if (eps.size == 1) {
            eps.first()
          } else {
            null
          }
          matchedEp?.let { DandanMatchResult(it.episodeId, anime.animeTitle, it.episodeTitle) }
        }
      }.awaitAll().filterNotNull()
    }

    if (resolved.isEmpty()) return Result.success(null)
    return Result.success(pickBestByDanmakuCount(resolved, chConvert))
  }

  private fun classifyCandidateKind(anime: DanmakuSearchAnime): String {
    val t = anime.type.lowercase()
    val desc = anime.typeDescription.lowercase()
    val raw = anime.animeTitle
    val rawLow = raw.lowercase()
    if (t == "ova" || t == "oad" || desc.contains("ova") || desc.contains("oad")
      || rawLow.contains("【ova】") || rawLow.contains("【oad】")
    ) {
      return "ova"
    }
    if (t == "movie" || t == "jpmovie" || t == "电影" || t == "剧场版"
      || desc.contains("剧场版") || desc.contains("電影") || desc.contains("电影")
      || raw.contains("【剧场版】") || raw.contains("【电影】") || raw.contains("【電影】")
    ) {
      return "movie"
    }
    return "series"
  }

  private fun cleanCandidateTitle(raw: String): String {
    var s = raw.trim()
      .replace(BRACKET_TAG_TAIL, "")
      .replace(FROM_SOURCE_TAIL, "")
    repeat(3) {
      val prev = s
      s = s.replace(ASCII_PAREN_TAIL, "")
        .replace(CJK_PAREN_TAIL, "")
      if (s == prev) return@repeat
    }
    return s.trim().replace(PUNCT_TAIL, "").trim()
  }

  private fun extractExplicitSeason(s: String): Int? {
    SEASON_NUM_CN.find(s)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    SEASON_HAN_CN.find(s)?.groupValues?.getOrNull(1)?.let { cn ->
      chineseToInt(cn)?.let { return it }
    }
    SEASON_EN.find(s)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    return null
  }

  private fun chineseToInt(cn: String): Int? = when (cn) {
    "一" -> 1; "二" -> 2; "三" -> 3; "四" -> 4; "五" -> 5
    "六" -> 6; "七" -> 7; "八" -> 8; "九" -> 9; "十" -> 10
    else -> null
  }

  private fun toChineseNum(n: Int): String = when (n) {
    1 -> "一"
    2 -> "二"
    3 -> "三"
    4 -> "四"
    5 -> "五"
    6 -> "六"
    7 -> "七"
    8 -> "八"
    9 -> "九"
    else -> n.toString()
  }

  private fun jaroWinkler(s1: String, s2: String): Double {
    if (s1 == s2) return 1.0
    if (s1.isEmpty() || s2.isEmpty()) return 0.0
    val matchDist = max(s1.length, s2.length) / 2 - 1
    val s1Matches = BooleanArray(s1.length)
    val s2Matches = BooleanArray(s2.length)
    var matches = 0
    for (i in s1.indices) {
      val start = max(0, i - matchDist)
      val end = min(i + matchDist + 1, s2.length)
      for (j in start until end) {
        if (s2Matches[j] || s1[i] != s2[j]) continue
        s1Matches[i] = true
        s2Matches[j] = true
        matches++
        break
      }
    }
    if (matches == 0) return 0.0
    var transpositions = 0
    var k = 0
    for (i in s1.indices) {
      if (!s1Matches[i]) continue
      while (!s2Matches[k]) k++
      if (s1[i] != s2[k]) transpositions++
      k++
    }
    val m = matches.toDouble()
    val jaro = (m / s1.length + m / s2.length + (m - transpositions / 2.0) / m) / 3.0
    var prefix = 0
    for (i in 0 until min(4, min(s1.length, s2.length))) {
      if (s1[i] == s2[i]) prefix++ else break
    }
    return jaro + prefix * 0.1 * (1.0 - jaro)
  }
}
