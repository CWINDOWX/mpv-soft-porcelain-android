package live.mehiz.mpvkt.danmaku

import kotlinx.serialization.Serializable

object DanmakuMode {
  const val SCROLL = 1
  const val BOTTOM = 4
  const val TOP = 5
}

data class DanmakuItem(
  val timeSec: Float,
  val mode: Int,
  val colorRgb: Int,
  val text: String,
  val repeatCount: Int = 1,
) {
  val displayText: String
    get() = if (repeatCount > 1) "$text ×$repeatCount" else text
}

enum class DanmakuFontOption(val id: String, val label: String) {
  System("system", "系统默认"),
  Serif("serif", "衬线体"),
  Mono("mono", "等宽体"),
  Custom("custom", "自定义"),
  ;

  companion object {
    fun fromId(id: String): DanmakuFontOption = entries.firstOrNull { it.id == id } ?: System
  }
}

enum class DanmakuChConvert(val code: Int, val label: String) {
  Original(0, "原文"),
  Simplified(1, "简体"),
  Traditional(2, "繁体"),
  ;

  companion object {
    fun fromCode(code: Int): DanmakuChConvert = entries.firstOrNull { it.code == code } ?: Simplified
  }
}

data class DanmakuStyleConfig(
  val fontSize: Int = 36,
  val opacity: Float = 0.78f,
  val displayArea: Float = 0.72f,
  val scrollSeconds: Int = 12,
  val outline: Float = 1.0f,
  val shadow: Float = 1.0f,
  val maxOnScreen: Int = 0, // 0 = unlimited
  val bold: Boolean = true,
  val blockTop: Boolean = false,
  val blockBottom: Boolean = false,
  val blockScroll: Boolean = false,
  val blockColor: Boolean = false,
  val mergeDuplicates: Boolean = true,
  val chConvert: Int = 1,
  val fontChoice: String = "system",
)

data class DanmakuSourceInfo(
  val sourceType: String, // "dandanplay" | "local_xml"
  val animeTitle: String,
  val episodeTitle: String,
  val episodeId: Long? = null,
  val totalCount: Int = 0,
)

data class DanmakuSearchAnime(
  val bangumiId: String,
  val animeTitle: String,
  val type: String,
  val typeDescription: String,
  val episodeCount: Int,
)

data class DanmakuSearchEpisode(
  val episodeId: Long,
  val episodeNumber: String,
  val episodeTitle: String,
)

@Serializable
data class DanmakuHistoryEntry(
  val episodeId: Long,
  val animeTitle: String = "",
  val episodeTitle: String = "",
  val updatedAt: Long = 0L,
  val apiServer: String = "",
)

data class DanmakuServerTestResult(
  val serverUrl: String,
  val elapsedMs: Long,
  val animeCount: Int,
)
