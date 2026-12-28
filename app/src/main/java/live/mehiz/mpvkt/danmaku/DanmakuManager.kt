package live.mehiz.mpvkt.danmaku

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import live.mehiz.mpvkt.bangumi.BangumiLibraryStore
import live.mehiz.mpvkt.preferences.PorcelainPreferences
import live.mehiz.mpvkt.ui.home.SmartTitleParser
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

class DanmakuManager(
  private val context: Context,
  private val preferences: PorcelainPreferences,
  private val json: Json,
  private val scope: CoroutineScope,
) {
  companion object {
    private const val TAG = "DanmakuManager"
    private const val MAX_HISTORY_ENTRIES = 300
  }

  private val api = DandanplayApi(json) { preferences.resolveDanmakuApiBaseUrl() }
  private val storeDir = File(context.filesDir, "porcelain").apply { mkdirs() }
  private val historyFile = File(storeDir, "danmaku_history.json")
  private val loadGeneration = AtomicInteger(0)
  private val testGeneration = AtomicInteger(0)

  private var currentUri: Uri? = null
  private var currentFileName: String = ""
  private var currentFolderKey: String? = null
  private var currentFilePath: String? = null
  private var currentHistoryKey: String = ""
  private var rawComments: List<DanmakuItem> = emptyList()
  private var currentEpisodeId: Long? = null
  @Volatile private var pendingBangumiFallback: Triple<String, Int?, Double?>? = null

  private val _enabled = MutableStateFlow(preferences.danmakuEnabled.get())
  val enabled = _enabled.asStateFlow()

  private val _apiServer = MutableStateFlow(preferences.resolveDanmakuApiBaseUrl())
  val apiServer = _apiServer.asStateFlow()

  private val _savedApiServers = MutableStateFlow(preferences.getSavedDanmakuServers())
  val savedApiServers = _savedApiServers.asStateFlow()

  private val _serverTesting = MutableStateFlow(false)
  val serverTesting = _serverTesting.asStateFlow()

  private val _serverTestMessage = MutableStateFlow<String?>(null)
  val serverTestMessage = _serverTestMessage.asStateFlow()

  private val _serverTestIsError = MutableStateFlow(false)
  val serverTestIsError = _serverTestIsError.asStateFlow()

  private val _style = MutableStateFlow(loadStyleFromPrefs())
  val style = _style.asStateFlow()

  init {
    scope.launch {
      preferences.danmakuFontChoice.changes().collect { choice ->
        if (_style.value.fontChoice != choice) {
          _style.update { it.copy(fontChoice = choice) }
        }
      }
    }
    scope.launch {
      preferences.danmakuApiServer.changes().collect { raw ->
        _apiServer.value = PorcelainPreferences.normalizeDanmakuServerUrl(raw)
          ?: PorcelainPreferences.DEFAULT_DANMAKU_API
      }
    }
    scope.launch {
      preferences.danmakuApiSavedServers.changes().collect { raw ->
        _savedApiServers.value = PorcelainPreferences.parseSavedDanmakuServers(raw)
      }
    }
  }

  private val _comments = MutableStateFlow<List<DanmakuItem>>(emptyList())
  val comments = _comments.asStateFlow()

  private val _sourceInfo = MutableStateFlow<DanmakuSourceInfo?>(null)
  val sourceInfo = _sourceInfo.asStateFlow()

  private val _loading = MutableStateFlow(false)
  val loading = _loading.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage = _statusMessage.asStateFlow()

  private val _timeOffsetSec = MutableStateFlow(0f)
  val timeOffsetSec = _timeOffsetSec.asStateFlow()

  // Manual search sheet state
  private val _searchResults = MutableStateFlow<List<DanmakuSearchAnime>>(emptyList())
  val searchResults = _searchResults.asStateFlow()

  private val _selectedAnime = MutableStateFlow<Pair<DanmakuSearchAnime, List<DanmakuSearchEpisode>>?>(null)
  val selectedAnime = _selectedAnime.asStateFlow()

  private val _searching = MutableStateFlow(false)
  val searching = _searching.asStateFlow()

  private val _searchError = MutableStateFlow<String?>(null)
  val searchError = _searchError.asStateFlow()

  var onToast: (String) -> Unit = {}

  private fun loadStyleFromPrefs(): DanmakuStyleConfig = DanmakuStyleConfig(
    fontSize = preferences.danmakuFontSize.get().coerceIn(20, 60),
    opacity = preferences.danmakuOpacity.get().coerceIn(0.15f, 1.0f),
    displayArea = preferences.danmakuDisplayArea.get().coerceIn(0.20f, 1.0f),
    scrollSeconds = preferences.danmakuScrollSeconds.get().coerceIn(6, 20),
    outline = preferences.danmakuOutline.get().roundToInt().coerceIn(0, 4).toFloat(),
    shadow = preferences.danmakuShadow.get().roundToInt().coerceIn(0, 3).toFloat(),
    maxOnScreen = preferences.danmakuMaxOnScreen.get().let { if (it <= 0 || it >= 120) 0 else it.coerceIn(15, 119) },
    bold = preferences.danmakuBold.get(),
    blockTop = preferences.danmakuBlockTop.get(),
    blockBottom = preferences.danmakuBlockBottom.get(),
    blockScroll = preferences.danmakuBlockScroll.get(),
    blockColor = preferences.danmakuBlockColor.get(),
    mergeDuplicates = preferences.danmakuMergeDuplicates.get(),
    chConvert = preferences.danmakuChConvert.get().coerceIn(0, 2),
    fontChoice = preferences.danmakuFontChoice.get(),
  )

  private fun saveStyleToPrefs(cfg: DanmakuStyleConfig) {
    preferences.danmakuFontSize.set(cfg.fontSize)
    preferences.danmakuOpacity.set(cfg.opacity)
    preferences.danmakuDisplayArea.set(cfg.displayArea)
    preferences.danmakuScrollSeconds.set(cfg.scrollSeconds)
    preferences.danmakuOutline.set(cfg.outline)
    preferences.danmakuShadow.set(cfg.shadow)
    preferences.danmakuMaxOnScreen.set(cfg.maxOnScreen)
    preferences.danmakuBold.set(cfg.bold)
    preferences.danmakuBlockTop.set(cfg.blockTop)
    preferences.danmakuBlockBottom.set(cfg.blockBottom)
    preferences.danmakuBlockScroll.set(cfg.blockScroll)
    preferences.danmakuBlockColor.set(cfg.blockColor)
    preferences.danmakuMergeDuplicates.set(cfg.mergeDuplicates)
    preferences.danmakuChConvert.set(cfg.chConvert)
    preferences.danmakuFontChoice.set(cfg.fontChoice)
  }

  fun setEnabled(value: Boolean, showToast: Boolean = false) {
    _enabled.value = value
    preferences.danmakuEnabled.set(value)
    if (showToast) onToast(if (value) "弹幕：开" else "弹幕：关")
  }

  fun toggleEnabled(showToast: Boolean = true) = setEnabled(!_enabled.value, showToast)

  fun adjustTimeOffset(deltaSec: Float) {
    _timeOffsetSec.update { ((it + deltaSec) * 10f).toInt() / 10f }
  }

  fun resetTimeOffset() {
    _timeOffsetSec.value = 0f
  }

  fun updateStyle(transform: (DanmakuStyleConfig) -> DanmakuStyleConfig) {
    val prev = _style.value
    val next = transform(prev)
    _style.value = next
    saveStyleToPrefs(next)

    if (prev.mergeDuplicates != next.mergeDuplicates) {
      publishComments(rawComments, next.mergeDuplicates)
    }
    if (prev.chConvert != next.chConvert) {
      val epId = currentEpisodeId
      val info = _sourceInfo.value
      if (epId != null && info != null && info.sourceType == "dandanplay") {
        val gen = loadGeneration.get()
        scope.launch(Dispatchers.IO) {
          fetchAndActivateEpisode(gen, epId, info.animeTitle, info.episodeTitle, saveHistory = false)
        }
      }
    }
  }

  fun resetStyle() {
    updateStyle { DanmakuStyleConfig() }
  }

  fun resetForNewFile() {
    loadGeneration.incrementAndGet()
    currentUri = null
    currentFileName = ""
    currentFolderKey = null
    currentFilePath = null
    currentHistoryKey = ""
    rawComments = emptyList()
    currentEpisodeId = null
    pendingBangumiFallback = null
    _comments.value = emptyList()
    _sourceInfo.value = null
    _loading.value = false
    _statusMessage.value = null
    _timeOffsetSec.value = 0f
    _searchResults.value = emptyList()
    _selectedAnime.value = null
    _searchError.value = null
  }

  fun onVideoLoaded(uri: Uri?, fileName: String, folderKey: String? = null, filePath: String? = null) {
    currentUri = uri
    currentFileName = fileName
    currentFolderKey = folderKey
    currentFilePath = filePath
    startLoadForCurrentVideo(forceLoad = false, skipLocalXml = false)
  }

  fun switchApiServer(rawUrl: String, reloadCurrent: Boolean = true) {
    val norm = PorcelainPreferences.normalizeDanmakuServerUrl(rawUrl)
    if (norm == null) {
      _serverTestIsError.value = true
      _serverTestMessage.value = "地址格式无效"
      return
    }
    val changed = !PorcelainPreferences.isSameDanmakuServer(preferences.resolveDanmakuApiBaseUrl(), norm)
    preferences.addSavedDanmakuServer(norm)
    preferences.danmakuApiServer.set(norm)
    _apiServer.value = norm
    _savedApiServers.value = preferences.getSavedDanmakuServers()
    _searchResults.value = emptyList()
    _selectedAnime.value = null
    _searchError.value = null

    testApiServer(norm, prefix = if (changed) "已切换 · " else "")
    if (changed && reloadCurrent && currentFileName.isNotBlank()) {
      startLoadForCurrentVideo(forceLoad = true, skipLocalXml = true)
    }
  }

  fun removeSavedApiServer(url: String) {
    val wasActive = PorcelainPreferences.isSameDanmakuServer(preferences.resolveDanmakuApiBaseUrl(), url)
    if (!preferences.removeSavedDanmakuServer(url)) return
    val next = preferences.resolveDanmakuApiBaseUrl()
    _apiServer.value = next
    _savedApiServers.value = preferences.getSavedDanmakuServers()
    if (wasActive) {
      _searchResults.value = emptyList()
      _selectedAnime.value = null
      _searchError.value = null
      testApiServer(next, prefix = "已恢复默认 · ")
      if (currentFileName.isNotBlank()) {
        startLoadForCurrentVideo(forceLoad = true, skipLocalXml = true)
      }
    }
  }

  fun testApiServer(rawUrl: String? = null, prefix: String = "") {
    val testGen = testGeneration.incrementAndGet()
    val target = rawUrl ?: preferences.resolveDanmakuApiBaseUrl()
    _serverTesting.value = true
    _serverTestIsError.value = false
    _serverTestMessage.value = "${prefix}测试中…"
    scope.launch(Dispatchers.IO) {
      val res = api.testConnection(target)
      if (testGen != testGeneration.get()) return@launch
      _serverTesting.value = false
      res.fold(
        onSuccess = { info ->
          _serverTestIsError.value = false
          _serverTestMessage.value = "${prefix}连接正常 · ${info.elapsedMs} ms"
        },
        onFailure = { e ->
          _serverTestIsError.value = true
          _serverTestMessage.value = e.message ?: "连接失败"
        },
      )
    }
  }

  fun reloadWithCurrentApiServer() {
    if (currentFileName.isBlank()) return
    startLoadForCurrentVideo(forceLoad = true, skipLocalXml = true)
  }

  private fun startLoadForCurrentVideo(forceLoad: Boolean, skipLocalXml: Boolean) {
    val uri = currentUri
    val fileName = currentFileName
    val folderKey = currentFolderKey
    val filePath = currentFilePath
    val gen = loadGeneration.incrementAndGet()
    val resolvedKey = BangumiLibraryStore.videoCompositeKey(folderKey, fileName, uri?.toString())
    val activeServer = preferences.resolveDanmakuApiBaseUrl()
    currentHistoryKey = resolvedKey
    rawComments = emptyList()
    currentEpisodeId = null
    pendingBangumiFallback = null
    _comments.value = emptyList()
    _sourceInfo.value = null
    _timeOffsetSec.value = 0f
    _searchResults.value = emptyList()
    _selectedAnime.value = null
    _searchError.value = null

    if (!forceLoad && !preferences.danmakuAutoLoad.get()) {
      _loading.value = false
      _statusMessage.value = "自动匹配已关闭"
      return
    }

    _loading.value = true
    _statusMessage.value = "匹配弹幕中…"

    scope.launch(Dispatchers.IO) {
      // 1. Check sibling local .xml danmaku file first if filesystem path is readable
      if (!skipLocalXml) {
        val siblingXml = findSiblingXml(filePath)
        if (siblingXml != null) {
          val items = runCatching {
            FileInputStream(siblingXml).use { DanmakuXmlParser.parseBilibiliXml(it) }
          }.getOrDefault(emptyList())
          if (items.isNotEmpty() && gen == loadGeneration.get()) {
            activateLocalItems(gen, siblingXml.name, items)
            return@launch
          }
        }
      }

      // 2. Check persisted episode history scoped by both directory and active API server
      val historyMap = loadHistory()
      val scopedKey = serverScopedHistoryKey(resolvedKey, activeServer)
      val cached = historyMap[scopedKey]
        ?: if (PorcelainPreferences.isSameDanmakuServer(activeServer, PorcelainPreferences.DEFAULT_DANMAKU_API)) {
          val legacy = historyMap[resolvedKey]
            ?: if (BangumiLibraryStore.isDistinctLegacyFileName(fileName)) {
              historyMap[historyKey(fileName)]
            } else {
              null
            }
          legacy?.takeIf { PorcelainPreferences.isSameDanmakuServer(it.apiServer, activeServer) }
        } else {
          null
        }
      if (cached != null && gen == loadGeneration.get()) {
        val ok = fetchAndActivateEpisode(
          gen = gen,
          episodeId = cached.episodeId,
          animeTitle = cached.animeTitle,
          episodeTitle = cached.episodeTitle,
          saveHistory = false,
          requireNonEmpty = true,
        )
        if (ok) return@launch
      }

      // 3. Primary online match: search by parsed title across compatible sources & pick highest danmaku count
      val parsed = SmartTitleParser.parse(fileName)
      val epNum = parsed.episodeNumber?.toDoubleOrNull()
      val seasonNum = SmartTitleParser.extractSeason(fileName)
      val chConvert = _style.value.chConvert
      val hasUsableTitle = parsed.animeName.isNotBlank() && !parsed.animeName.all { it.isDigit() }
      if (hasUsableTitle && gen == loadGeneration.get()) {
        val bestTitle = api.matchByTitleBest(parsed.animeName, seasonNum, epNum, chConvert).getOrNull()
        if (bestTitle != null && activateBestMatch(gen, bestTitle)) return@launch
      }

      // 4. Fallback: hash match (first 16 MiB in 64 KiB chunks) + multi-match danmaku count comparison
      val hash = api.computeVideoHash(context, uri, filePath)
      if (gen != loadGeneration.get()) return@launch

      if (hash != null) {
        val cleanHintName = if (parsed.episodeNumber != null) {
          "${parsed.animeName} E${parsed.episodeNumber}"
        } else {
          parsed.animeName.ifBlank { fileName }
        }
        val hashMatches = api.matchAllByHash(cleanHintName, hash).getOrNull().orEmpty()
        if (hashMatches.isNotEmpty() && gen == loadGeneration.get()) {
          val bestHash = api.pickBestByDanmakuCount(hashMatches, chConvert)
          if (bestHash != null && activateBestMatch(gen, bestHash)) return@launch
        }
      }

      // 5. Consume stashed Bangumi Chinese title fallback if it arrived while steps 3-4 were running
      val stashed = pendingBangumiFallback
      if (stashed != null && gen == loadGeneration.get()) {
        pendingBangumiFallback = null
        val bestBgm = api.matchByTitleBest(stashed.first, stashed.second, stashed.third, chConvert).getOrNull()
        if (bestBgm != null && activateBestMatch(gen, bestBgm)) return@launch
      }

      if (gen == loadGeneration.get()) {
        _loading.value = false
        _statusMessage.value = "未匹配到弹幕"
      }
    }
  }

  /**
   * Called by BangumiManager when Bangumi resolves a Chinese anime title (e.g. for English/Romaji filenames)
   * and DanmakuManager has not loaded any danmaku yet.
   */
  fun onBangumiChineseTitleFallback(chineseTitle: String, season: Int?, episode: Double?) {
    if (!preferences.danmakuAutoLoad.get()) return
    if (chineseTitle.isBlank()) return
    if (_sourceInfo.value != null) return // Already matched!
    if (_loading.value) {
      pendingBangumiFallback = Triple(chineseTitle, season, episode)
      return
    }
    val gen = loadGeneration.get()
    scope.launch(Dispatchers.IO) {
      if (!preferences.danmakuAutoLoad.get() || _sourceInfo.value != null || gen != loadGeneration.get()) return@launch
      _loading.value = true
      _statusMessage.value = "匹配弹幕中…"
      val best = api.matchByTitleBest(chineseTitle, season, episode, _style.value.chConvert).getOrNull()
      if (best != null && _sourceInfo.value == null && activateBestMatch(gen, best)) return@launch
      if (gen == loadGeneration.get() && _sourceInfo.value == null) {
        _loading.value = false
        _statusMessage.value = "未匹配到弹幕"
      }
    }
  }

  fun searchManual(keyword: String) {
    val q = keyword.trim()
    if (q.isEmpty()) return
    _searching.value = true
    _searchError.value = null
    _selectedAnime.value = null
    scope.launch(Dispatchers.IO) {
      api.searchAnime(q)
        .onSuccess { list ->
          _searchResults.value = list
          if (list.isEmpty()) _searchError.value = "无结果"
        }
        .onFailure { e ->
          _searchResults.value = emptyList()
          _searchError.value = e.message ?: "搜索失败"
        }
      _searching.value = false
    }
  }

  fun openAnimeEpisodes(anime: DanmakuSearchAnime) {
    _searching.value = true
    _searchError.value = null
    scope.launch(Dispatchers.IO) {
      api.getEpisodes(anime.bangumiId)
        .onSuccess { eps ->
          _selectedAnime.value = anime to eps
          if (eps.isEmpty()) _searchError.value = "暂无剧集"
        }
        .onFailure { e ->
          _searchError.value = e.message ?: "获取剧集失败"
        }
      _searching.value = false
    }
  }

  fun clearSelectedAnime() {
    _selectedAnime.value = null
    _searchError.value = null
  }

  fun selectSearchEpisode(animeTitle: String, episode: DanmakuSearchEpisode) {
    // Bump generation so any in-flight auto-match or Bangumi fallback cannot overwrite manual selection
    val gen = loadGeneration.incrementAndGet()
    _loading.value = true
    _statusMessage.value = "加载中…"
    scope.launch(Dispatchers.IO) {
      val ok = fetchAndActivateEpisode(
        gen = gen,
        episodeId = episode.episodeId,
        animeTitle = animeTitle,
        episodeTitle = episode.episodeTitle.ifBlank { "第${episode.episodeNumber}话" },
        saveHistory = true,
      )
      if (ok && gen == loadGeneration.get() && !_enabled.value) {
        setEnabled(true, showToast = false)
      }
    }
  }

  fun loadLocalXmlUri(uri: Uri, label: String = "本地弹幕") {
    // Bump generation so any in-flight network auto-match cannot overwrite imported local XML
    val gen = loadGeneration.incrementAndGet()
    _loading.value = true
    _statusMessage.value = "解析中…"
    scope.launch(Dispatchers.IO) {
      val parsed = runCatching {
        context.contentResolver.openInputStream(uri)?.use { DanmakuXmlParser.parseBilibiliXml(it) }
          ?: emptyList()
      }.getOrElse { e ->
        Log.e(TAG, "Failed to parse local XML", e)
        emptyList()
      }
      if (gen != loadGeneration.get()) return@launch
      if (parsed.isEmpty()) {
        _loading.value = false
        _statusMessage.value = "文件无效"
        withContext(Dispatchers.Main) { onToast("解析失败") }
      } else {
        activateLocalItems(gen, label, parsed)
        if (gen == loadGeneration.get() && !_enabled.value) setEnabled(true, showToast = false)
      }
    }
  }

  private suspend fun activateBestMatch(gen: Int, best: DandanBestMatchResult): Boolean =
    activatePrefetchedEpisode(
      gen = gen,
      episodeId = best.episodeId,
      animeTitle = best.animeTitle,
      episodeTitle = best.episodeTitle,
      list = best.comments,
      saveHistory = true,
    )

  private suspend fun activatePrefetchedEpisode(
    gen: Int,
    episodeId: Long,
    animeTitle: String,
    episodeTitle: String,
    list: List<DanmakuItem>,
    saveHistory: Boolean,
  ): Boolean {
    if (gen != loadGeneration.get()) return false
    val activeServer = preferences.resolveDanmakuApiBaseUrl()
    pendingBangumiFallback = null
    rawComments = list
    currentEpisodeId = episodeId
    publishComments(list, _style.value.mergeDuplicates)
    _sourceInfo.value = DanmakuSourceInfo(
      sourceType = "dandanplay",
      animeTitle = animeTitle,
      episodeTitle = episodeTitle,
      episodeId = episodeId,
      totalCount = list.size,
    )
    _loading.value = false
    _statusMessage.value = if (list.isEmpty()) {
      "暂无弹幕"
    } else {
      "已加载 ${list.size} 条"
    }
    val baseKey = currentHistoryKey.ifBlank { historyKey(currentFileName) }
    if (saveHistory && list.isNotEmpty() && baseKey.isNotBlank()) {
      val scopedKey = serverScopedHistoryKey(baseKey, activeServer)
      saveHistoryEntry(
        scopedKey,
        DanmakuHistoryEntry(
          episodeId = episodeId,
          animeTitle = animeTitle,
          episodeTitle = episodeTitle,
          updatedAt = System.currentTimeMillis(),
          apiServer = activeServer,
        ),
      )
    }
    withContext(Dispatchers.Main) {
      if (list.isNotEmpty()) onToast("弹幕 ${list.size} 条")
    }
    return true
  }

  private suspend fun fetchAndActivateEpisode(
    gen: Int,
    episodeId: Long,
    animeTitle: String,
    episodeTitle: String,
    saveHistory: Boolean,
    requireNonEmpty: Boolean = false,
  ): Boolean {
    val res = api.fetchComments(episodeId, _style.value.chConvert)
    if (gen != loadGeneration.get()) return false
    return res.fold(
      onSuccess = { list ->
        if (requireNonEmpty && list.isEmpty()) return@fold false
        activatePrefetchedEpisode(gen, episodeId, animeTitle, episodeTitle, list, saveHistory)
      },
      onFailure = { e ->
        if (!requireNonEmpty) {
          _loading.value = false
          _statusMessage.value = e.message ?: "弹幕加载失败"
        }
        false
      },
    )
  }

  private suspend fun activateLocalItems(gen: Int, label: String, items: List<DanmakuItem>) {
    if (gen != loadGeneration.get()) return
    rawComments = items
    currentEpisodeId = null
    publishComments(items, _style.value.mergeDuplicates)
    _sourceInfo.value = DanmakuSourceInfo(
      sourceType = "local_xml",
      animeTitle = label,
      episodeTitle = "本地 XML",
      episodeId = null,
      totalCount = items.size,
    )
    _loading.value = false
    _statusMessage.value = "已加载 ${items.size} 条"
    withContext(Dispatchers.Main) {
      onToast("本地弹幕 ${items.size} 条")
    }
  }

  private fun publishComments(raw: List<DanmakuItem>, merge: Boolean) {
    _comments.value = if (merge) DanmakuXmlParser.mergeDuplicates(raw, 5f) else raw
  }

  private fun findSiblingXml(filePath: String?): File? {
    if (filePath.isNullOrBlank()) return null
    val videoFile = File(filePath)
    val parent = videoFile.parentFile ?: return null
    if (!parent.exists() || !parent.canRead()) return null
    val exact = File(parent, "${videoFile.nameWithoutExtension}.xml")
    if (exact.exists() && exact.isFile && exact.length() > 0L) return exact
    return null
  }

  private fun historyKey(name: String): String = name.trim().lowercase(Locale.ROOT)

  private fun serverScopedHistoryKey(baseKey: String, serverUrl: String): String {
    val normBase = baseKey.trim().lowercase(Locale.ROOT)
    val normServer = (PorcelainPreferences.normalizeDanmakuServerUrl(serverUrl)
      ?: PorcelainPreferences.DEFAULT_DANMAKU_API).lowercase(Locale.ROOT)
    return if (normServer == PorcelainPreferences.DEFAULT_DANMAKU_API.lowercase(Locale.ROOT)) {
      normBase
    } else {
      "$normBase@@$normServer"
    }
  }

  private fun loadHistory(): MutableMap<String, DanmakuHistoryEntry> = runCatching {
    if (!historyFile.exists()) return mutableMapOf()
    json.decodeFromString<Map<String, DanmakuHistoryEntry>>(historyFile.readText()).toMutableMap()
  }.getOrElse { mutableMapOf() }

  private fun saveHistoryEntry(key: String, entry: DanmakuHistoryEntry) {
    runCatching {
      val norm = key.trim().lowercase(Locale.ROOT)
      if (norm.isEmpty()) return@runCatching
      val map = loadHistory()
      map[norm] = entry
      val trimmed = if (map.size > MAX_HISTORY_ENTRIES) {
        map.entries.sortedByDescending { it.value.updatedAt }.take(MAX_HISTORY_ENTRIES).associate { it.toPair() }
      } else {
        map
      }
      historyFile.writeText(json.encodeToString(trimmed))
    }
  }
}
