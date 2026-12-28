package live.mehiz.mpvkt.preferences

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import live.mehiz.mpvkt.preferences.preference.PreferenceStore
import live.mehiz.mpvkt.preferences.preference.getEnum

enum class MobileShaderPreset(
  val id: String,
  val title: String,
  val badge: String?,
  val shaderFiles: List<String>,
) {
  None(
    id = "none",
    title = "原画",
    badge = null,
    shaderFiles = emptyList(),
  ),
  QcomSgeds(
    id = "qcom",
    title = "轻锐化",
    badge = "Q",
    shaderFiles = listOf("QCOM_SGEDS_ms_RT.glsl"),
  ),
  Anime4kFast(
    id = "a4k_fast",
    title = "Anime4K 轻量",
    badge = "A4K",
    shaderFiles = listOf("Anime4K_Restore_CNN_M.glsl", "Anime4K_Upscale_CNN_x2_M.glsl"),
  ),
  Anime4kClear(
    id = "a4k_clear",
    title = "Anime4K 清晰",
    badge = "A4K+",
    shaderFiles = listOf("Anime4K_Restore_CNN_L.glsl", "Anime4K_Upscale_CNN_x2_M.glsl"),
  ),
  Anime4kDenoise(
    id = "a4k_denoise",
    title = "Anime4K 降噪",
    badge = "FIX",
    shaderFiles = listOf(
      "Anime4K_Denoise_Bilateral_Mode.glsl",
      "Anime4K_Restore_CNN_M.glsl",
      "Anime4K_Upscale_CNN_x2_M.glsl",
    ),
  ),
}

enum class ChapterSkipMode(val title: String, val shortLabel: String) {
  Prompt("询问", "询问"),
  Auto("自动", "自动"),
  Off("关闭", "关"),
}

enum class BangumiSyncMode(val title: String, val shortLabel: String) {
  Prompt("询问", "询问"),
  Auto("自动", "自动"),
  Off("关闭", "关"),
}

@Inject
@SingleIn(AppScope::class)
class PorcelainPreferences(preferenceStore: PreferenceStore) {
  // M1: Mobile shaders & chapter skip
  val shaderPreset = preferenceStore.getEnum("porcelain_shader_preset", MobileShaderPreset.Anime4kFast)
  val shaderDeband = preferenceStore.getBoolean("porcelain_shader_deband", false)

  val chapterSkipMode = preferenceStore.getEnum("porcelain_chapter_skip_mode", ChapterSkipMode.Prompt)
  val skipOp = preferenceStore.getBoolean("porcelain_skip_op", true)
  val skipEd = preferenceStore.getBoolean("porcelain_skip_ed", true)
  val skipPreview = preferenceStore.getBoolean("porcelain_skip_preview", false)
  val skipOpNames = preferenceStore.getString("porcelain_skip_op_names", DEFAULT_OP_CHAPTER_NAMES)
  val skipEdNames = preferenceStore.getString("porcelain_skip_ed_names", DEFAULT_ED_CHAPTER_NAMES)
  // Legacy keys kept solely for one-time migration into skipOpNames / skipEdNames
  val customOpNames = preferenceStore.getString("porcelain_skip_custom_op", "")
  val customEdNames = preferenceStore.getString("porcelain_skip_custom_ed", "")

  // M2: Native 120Hz Danmaku engine & style
  val danmakuEnabled = preferenceStore.getBoolean("porcelain_dm_enabled", true)
  val danmakuAutoLoad = preferenceStore.getBoolean("porcelain_dm_auto_load", true)
  val danmakuApiServer = preferenceStore.getString("porcelain_dm_api_server", DEFAULT_DANMAKU_API)
  val danmakuApiSavedServers = preferenceStore.getString("porcelain_dm_api_saved_servers", "")
  val danmakuFontSize = preferenceStore.getInt("porcelain_dm_font_size", 36)
  val danmakuOpacity = preferenceStore.getFloat("porcelain_dm_opacity", 0.78f)
  val danmakuDisplayArea = preferenceStore.getFloat("porcelain_dm_display_area", 0.72f)
  val danmakuScrollSeconds = preferenceStore.getInt("porcelain_dm_scroll_seconds", 12)
  val danmakuOutline = preferenceStore.getFloat("porcelain_dm_outline", 1.0f)
  val danmakuShadow = preferenceStore.getFloat("porcelain_dm_shadow", 1.0f)
  val danmakuMaxOnScreen = preferenceStore.getInt("porcelain_dm_max_screen", 0)
  val danmakuBold = preferenceStore.getBoolean("porcelain_dm_bold", true)
  val danmakuBlockTop = preferenceStore.getBoolean("porcelain_dm_block_top", false)
  val danmakuBlockBottom = preferenceStore.getBoolean("porcelain_dm_block_bottom", false)
  val danmakuBlockScroll = preferenceStore.getBoolean("porcelain_dm_block_scroll", false)
  val danmakuBlockColor = preferenceStore.getBoolean("porcelain_dm_block_color", false)
  val danmakuMergeDuplicates = preferenceStore.getBoolean("porcelain_dm_merge_dup", true)
  val danmakuChConvert = preferenceStore.getInt("porcelain_dm_ch_convert", 1)
  val danmakuFontChoice = preferenceStore.getString("porcelain_dm_font", "system")
  val danmakuCustomFontPath = preferenceStore.getString("porcelain_dm_custom_font_path", "")
  val danmakuCustomFontName = preferenceStore.getString("porcelain_dm_custom_font_name", "")

  // M2: Bangumi progress sync
  val bangumiAccessToken = preferenceStore.getString("porcelain_bgm_token", "")
  val bangumiUsername = preferenceStore.getString("porcelain_bgm_username", "")
  val bangumiNickname = preferenceStore.getString("porcelain_bgm_nickname", "")
  val bangumiSyncMode = preferenceStore.getEnum("porcelain_bgm_sync_mode", BangumiSyncMode.Prompt)
  val bangumiPromptTimeoutSec = preferenceStore.getInt("porcelain_bgm_prompt_timeout_sec", DEFAULT_BANGUMI_PROMPT_TIMEOUT_SEC)
  val bangumiRemainingSec = preferenceStore.getInt("porcelain_bgm_remaining_sec", DEFAULT_BANGUMI_REMAINING_SEC)
  val bangumiApiServer = preferenceStore.getString("porcelain_bgm_api_server", DEFAULT_BANGUMI_API)

  fun resolveBangumiApiBaseUrl(): String =
    normalizeMirrorUrl(bangumiApiServer.get()) ?: DEFAULT_BANGUMI_API

  fun resolveDanmakuApiBaseUrl(): String =
    normalizeDanmakuServerUrl(danmakuApiServer.get()) ?: DEFAULT_DANMAKU_API

  fun getSavedDanmakuServers(): List<String> = parseSavedDanmakuServers(danmakuApiSavedServers.get())

  fun addSavedDanmakuServer(raw: String): String? {
    val norm = normalizeDanmakuServerUrl(raw) ?: return null
    if (!isSameDanmakuServer(norm, DEFAULT_DANMAKU_API)) {
      val existing = getSavedDanmakuServers().filterNot { isSameDanmakuServer(it, norm) }
      val updated = (listOf(norm) + existing).take(12)
      danmakuApiSavedServers.set(updated.joinToString("\n"))
    }
    return norm
  }

  fun removeSavedDanmakuServer(raw: String): Boolean {
    val norm = normalizeDanmakuServerUrl(raw) ?: return false
    if (isSameDanmakuServer(norm, DEFAULT_DANMAKU_API)) return false
    val existing = getSavedDanmakuServers()
    val updated = existing.filterNot { isSameDanmakuServer(it, norm) }
    if (updated.size == existing.size) return false
    danmakuApiSavedServers.set(updated.joinToString("\n"))
    if (isSameDanmakuServer(danmakuApiServer.get(), norm)) {
      danmakuApiServer.set(DEFAULT_DANMAKU_API)
    }
    return true
  }

  companion object {
    const val DEFAULT_BANGUMI_API = "https://api.bgm.tv"
    const val DEFAULT_DANMAKU_API = "https://danmaku-api.152468.xyz"
    const val DEFAULT_BANGUMI_PROMPT_TIMEOUT_SEC = 5
    const val DEFAULT_BANGUMI_REMAINING_SEC = 90
    const val DEFAULT_OP_CHAPTER_NAMES = "OP, Opening, Intro, Title Sequence, NCOP, 片头, 片頭, 主题曲, 主題曲, オープニング"
    const val DEFAULT_ED_CHAPTER_NAMES = "ED, Ending, Outro, Credits, Closing, NCED, 片尾, 职员表, 職員表, エンディング"

    private fun isLocalOrPrivateHost(hostWithPort: String): Boolean {
      val host = hostWithPort.lowercase().substringBefore(':')
      if (host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0" || host == "::1" || host == "[::1]") {
        return true
      }
      if (host.startsWith("10.") || host.startsWith("192.168.")) return true
      val m = Regex("^172\\.(\\d+)\\.\\d+\\.\\d+$").matchEntire(host)
      val second = m?.groupValues?.getOrNull(1)?.toIntOrNull()
      return second != null && second in 16..31
    }

    fun normalizeMirrorUrl(raw: String): String? {
      val trimmed = raw.trim().trimEnd('/')
      if (trimmed.isEmpty()) return null
      return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
      } else {
        "https://$trimmed"
      }
    }

    fun normalizeDanmakuServerUrl(raw: String): String? {
      var s = raw.trim().trim('"', '\'').trim()
      if (s.isEmpty() || s.any { it.isWhitespace() || it.code < 0x20 }) return null
      if (!s.startsWith("http://", ignoreCase = true) && !s.startsWith("https://", ignoreCase = true)) {
        val firstSeg = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = if (isLocalOrPrivateHost(firstSeg)) "http://$s" else "https://$s"
      }
      s = s.substringBefore('?').substringBefore('#').trimEnd('/')
      if (s.endsWith("/api/v2", ignoreCase = true)) {
        s = s.dropLast(7).trimEnd('/')
      }
      val schemeSep = s.indexOf("://")
      if (schemeSep <= 0) return null
      val scheme = s.substring(0, schemeSep).lowercase()
      if (scheme != "http" && scheme != "https") return null
      val rest = s.substring(schemeSep + 3)
      val host = rest.substringBefore('/')
      if (host.isEmpty() || host.any { !it.isLetterOrDigit() && it !in "-._:[]" }) return null
      if (!host.contains('.') && !host.contains(':') && !host.equals("localhost", ignoreCase = true)) return null
      return "$scheme://$rest"
    }

    fun isSameDanmakuServer(a: String?, b: String?): Boolean {
      val na = normalizeDanmakuServerUrl(a.orEmpty()) ?: DEFAULT_DANMAKU_API
      val nb = normalizeDanmakuServerUrl(b.orEmpty()) ?: DEFAULT_DANMAKU_API
      return na.equals(nb, ignoreCase = true)
    }

    fun parseSavedDanmakuServers(raw: String): List<String> {
      if (raw.isBlank()) return emptyList()
      val seen = HashSet<String>().apply { add(DEFAULT_DANMAKU_API.lowercase()) }
      val out = ArrayList<String>()
      raw.lineSequence().forEach { line ->
        val norm = normalizeDanmakuServerUrl(line)
        if (norm != null && seen.add(norm.lowercase())) {
          out.add(norm)
        }
      }
      return out
    }

    fun parseCustomChapterNames(raw: String): List<String> {
      if (raw.isBlank()) return emptyList()
      val seen = HashSet<String>()
      val out = ArrayList<String>()
      raw.split(',', '，', '、', ';', '；', '\r', '\n').forEach { part ->
        val kw = part.trim()
        if (kw.isNotEmpty() && seen.add(kw.lowercase())) {
          out.add(kw)
        }
      }
      return out
    }

    fun normalizeCustomChapterNames(raw: String): String =
      parseCustomChapterNames(raw).joinToString(", ")

    fun danmakuServerShortLabel(url: String?, compact: Boolean = false): String {
      val norm = normalizeDanmakuServerUrl(url.orEmpty()) ?: DEFAULT_DANMAKU_API
      if (compact && isSameDanmakuServer(norm, DEFAULT_DANMAKU_API)) return "默认中继"
      val stripped = norm.removePrefix("https://").removePrefix("http://")
      val limit = if (compact) 20 else 36
      return if (stripped.length > limit) stripped.take(limit - 1) + "…" else stripped
    }
  }
}
