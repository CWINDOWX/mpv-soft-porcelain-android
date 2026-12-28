package live.mehiz.mpvkt.ui.player.manager

import dev.vivvvek.seeker.Segment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import live.mehiz.mpvkt.preferences.ChapterSkipMode
import live.mehiz.mpvkt.preferences.PorcelainPreferences
import java.util.Locale

enum class SkipChapterKind(val label: String) {
  OP("片头"),
  ED("片尾"),
  Preview("预告"),
}

data class DetectedSkipChapter(
  val index: Int,
  val kind: SkipChapterKind,
  val rawTitle: String,
  val startSec: Int,
  val endSec: Int,
  val isLast: Boolean,
)

data class UndoSkipInfo(
  val fromSec: Int,
  val label: String,
)

class ChapterSkipManager(
  private val playback: PlaybackState,
  private val preferences: PorcelainPreferences,
  private val scope: CoroutineScope,
) {
  val mode: StateFlow<ChapterSkipMode> = preferences.chapterSkipMode.stateIn(scope)
  val skipOp: StateFlow<Boolean> = preferences.skipOp.stateIn(scope)
  val skipEd: StateFlow<Boolean> = preferences.skipEd.stateIn(scope)
  val skipPreview: StateFlow<Boolean> = preferences.skipPreview.stateIn(scope)
  val opNames: StateFlow<String>
  val edNames: StateFlow<String>

  private val _detectedChapters = MutableStateFlow<List<DetectedSkipChapter>>(emptyList())
  val detectedChapters = _detectedChapters.asStateFlow()

  private val _activePrompt = MutableStateFlow<DetectedSkipChapter?>(null)
  val activePrompt = _activePrompt.asStateFlow()

  private val _undoBanner = MutableStateFlow<UndoSkipInfo?>(null)
  val undoBanner = _undoBanner.asStateFlow()

  private val handledIndices = mutableSetOf<Int>()
  private var undoClearJob: Job? = null

  init {
    migrateLegacyNames()
    opNames = preferences.skipOpNames.stateIn(scope)
    edNames = preferences.skipEdNames.stateIn(scope)

    combine(playback.chapters, playback.duration, opNames, edNames) { chapters, duration, opList, edList ->
      detectChapters(chapters, duration, opList, edList)
    }.onEach { detected ->
      _detectedChapters.value = detected
    }.launchIn(scope)

    val togglesFlow = combine(skipOp, skipEd, skipPreview) { opOn, edOn, previewOn ->
      Triple(opOn, edOn, previewOn)
    }
    combine(
      playback.position,
      _detectedChapters,
      mode,
      togglesFlow,
    ) { pos, detected, curMode, (opOn, edOn, previewOn) ->
      EvalState(pos, detected, curMode, opOn, edOn, previewOn)
    }.onEach { st ->
      evaluatePosition(st)
    }.launchIn(scope)
  }

  private data class EvalState(
    val positionSec: Int,
    val detected: List<DetectedSkipChapter>,
    val mode: ChapterSkipMode,
    val skipOp: Boolean,
    val skipEd: Boolean,
    val skipPreview: Boolean,
  )

  fun resetForNewFile() {
    handledIndices.clear()
    _activePrompt.value = null
    _undoBanner.value = null
    undoClearJob?.cancel()
  }

  fun setMode(newMode: ChapterSkipMode) {
    preferences.chapterSkipMode.set(newMode)
    if (newMode == ChapterSkipMode.Off) {
      _activePrompt.value = null
    }
  }

  fun setSkipOp(enabled: Boolean) = preferences.skipOp.set(enabled)
  fun setSkipEd(enabled: Boolean) = preferences.skipEd.set(enabled)
  fun setSkipPreview(enabled: Boolean) = preferences.skipPreview.set(enabled)

  private fun migrateLegacyNames() {
    if (!preferences.skipOpNames.isSet()) {
      val legacy = preferences.customOpNames.get().trim()
      val merged = if (legacy.isNotEmpty()) {
        PorcelainPreferences.normalizeCustomChapterNames("$legacy, ${PorcelainPreferences.DEFAULT_OP_CHAPTER_NAMES}")
      } else {
        PorcelainPreferences.DEFAULT_OP_CHAPTER_NAMES
      }
      preferences.skipOpNames.set(merged)
    }
    if (!preferences.skipEdNames.isSet()) {
      val legacy = preferences.customEdNames.get().trim()
      val merged = if (legacy.isNotEmpty()) {
        PorcelainPreferences.normalizeCustomChapterNames("$legacy, ${PorcelainPreferences.DEFAULT_ED_CHAPTER_NAMES}")
      } else {
        PorcelainPreferences.DEFAULT_ED_CHAPTER_NAMES
      }
      preferences.skipEdNames.set(merged)
    }
  }

  fun setChapterNames(opRaw: String, edRaw: String) {
    handledIndices.clear()
    preferences.skipOpNames.set(PorcelainPreferences.normalizeCustomChapterNames(opRaw))
    preferences.skipEdNames.set(PorcelainPreferences.normalizeCustomChapterNames(edRaw))
  }

  fun resetChapterNames() {
    handledIndices.clear()
    preferences.skipOpNames.set(PorcelainPreferences.DEFAULT_OP_CHAPTER_NAMES)
    preferences.skipEdNames.set(PorcelainPreferences.DEFAULT_ED_CHAPTER_NAMES)
  }

  fun skipActive() {
    val ch = _activePrompt.value ?: return
    executeSkip(ch, showUndo = false)
  }

  fun dismissActive() {
    val ch = _activePrompt.value ?: return
    handledIndices.add(ch.index)
    _activePrompt.value = null
  }

  fun undoLastSkip() {
    val info = _undoBanner.value ?: return
    undoClearJob?.cancel()
    _undoBanner.value = null
    playback.seekTo(info.fromSec, precise = true)
  }

  private fun executeSkip(chapter: DetectedSkipChapter, showUndo: Boolean) {
    val fromSec = playback.position.value
    handledIndices.add(chapter.index)
    _activePrompt.value = null
    val duration = playback.duration.value
    val target = if (chapter.isLast && duration > 2) {
      (duration - 2).coerceAtLeast(chapter.startSec)
    } else {
      chapter.endSec.coerceAtMost((duration - 1).coerceAtLeast(0))
    }
    playback.seekTo(target, precise = true)
    if (showUndo) {
      _undoBanner.value = UndoSkipInfo(fromSec = fromSec, label = chapter.kind.label)
      undoClearJob?.cancel()
      undoClearJob = scope.launch {
        delay(5000L)
        _undoBanner.value = null
      }
    }
  }

  private fun isKindEnabled(kind: SkipChapterKind, st: EvalState): Boolean = when (kind) {
    SkipChapterKind.OP -> st.skipOp
    SkipChapterKind.ED -> st.skipEd
    SkipChapterKind.Preview -> st.skipPreview
  }

  private fun evaluatePosition(st: EvalState) {
    if (st.mode == ChapterSkipMode.Off || st.detected.isEmpty()) {
      _activePrompt.value = null
      return
    }
    val current = st.detected.firstOrNull { ch ->
      isKindEnabled(ch.kind, st) &&
        st.positionSec >= ch.startSec &&
        st.positionSec < (ch.endSec - 2).coerceAtLeast(ch.startSec + 1)
    }
    if (current == null) {
      _activePrompt.value = null
      return
    }
    if (current.index in handledIndices) {
      if (_activePrompt.value?.index == current.index) _activePrompt.value = null
      return
    }
    when (st.mode) {
      ChapterSkipMode.Prompt -> _activePrompt.value = current
      ChapterSkipMode.Auto -> executeSkip(current, showUndo = true)
      ChapterSkipMode.Off -> _activePrompt.value = null
    }
  }

  companion object {
    private val nextEpRegex = Regex("""next\s+ep(isode)?""")
    private val whitespaceRegex = Regex("""\s+""")

    private class KeywordMatcher(
      private val substring: String?,
      private val regex: Regex?,
    ) {
      fun matches(lowTitle: String): Boolean =
        if (substring != null) lowTitle.contains(substring) else regex!!.containsMatchIn(lowTitle)
    }

    private fun compileMatchers(raw: String): List<KeywordMatcher> =
      PorcelainPreferences.parseCustomChapterNames(raw).mapNotNull { kw ->
        val k = kw.lowercase(Locale.ROOT)
        if (k.isEmpty()) return@mapNotNull null
        if (k.any { it.code >= 128 }) {
          KeywordMatcher(substring = k, regex = null)
        } else {
          val escaped = whitespaceRegex.split(k).filter { it.isNotEmpty() }.joinToString("""\s+""") { Regex.escape(it) }
          val pattern = when {
            k.length <= 3 -> """(?<![a-z])$escaped\d*(?![a-z])"""
            k == "credits" || k == "credit" -> """(?<![a-z])credits?(?![a-z])"""
            k == "ncop" || k == "nced" -> """(?<![a-z])$escaped"""
            else -> """(?<![a-z])$escaped(?![a-z])"""
          }
          KeywordMatcher(substring = null, regex = Regex(pattern))
        }
      }

    fun detectChapters(
      chapters: List<Segment>,
      durationSec: Int,
      opNames: String = PorcelainPreferences.DEFAULT_OP_CHAPTER_NAMES,
      edNames: String = PorcelainPreferences.DEFAULT_ED_CHAPTER_NAMES,
    ): List<DetectedSkipChapter> {
      if (chapters.isEmpty()) return emptyList()
      val opMatchers = compileMatchers(opNames)
      val edMatchers = compileMatchers(edNames)
      val out = mutableListOf<DetectedSkipChapter>()
      for (i in chapters.indices) {
        val seg = chapters[i]
        val start = seg.start.toInt().coerceAtLeast(0)
        val end = if (i + 1 < chapters.size) {
          chapters[i + 1].start.toInt()
        } else {
          durationSec
        }
        val segDur = end - start
        val kind = classifyTitle(seg.name, start, segDur, durationSec, opMatchers, edMatchers) ?: continue
        out.add(
          DetectedSkipChapter(
            index = i,
            kind = kind,
            rawTitle = seg.name,
            startSec = start,
            endSec = end,
            isLast = i == chapters.lastIndex,
          ),
        )
      }
      return out
    }

    private fun classifyTitle(
      title: String,
      startSec: Int,
      segDur: Int,
      durationSec: Int,
      opMatchers: List<KeywordMatcher>,
      edMatchers: List<KeywordMatcher>,
    ): SkipChapterKind? {
      val trimmed = title.trim()
      if (trimmed.isEmpty()) return null
      val low = trimmed.lowercase(Locale.ROOT)

      // Guard against ultra-short markers or main story segments
      if (segDur < 5 || segDur > 300) return null
      if (durationSec > 0 && segDur > durationSec * 0.50f) return null

      // Preview / Next Episode (latter half)
      if (segDur >= 10) {
        val isPreview = low.contains("preview") ||
          nextEpRegex.containsMatchIn(low) ||
          trimmed.contains("预告") ||
          trimmed.contains("預告") ||
          trimmed.contains("次回")
        if (isPreview && (durationSec <= 0 || startSec >= durationSec * 0.55f)) {
          return SkipChapterKind.Preview
        }
      }

      // Editable OP / ED keyword lists (position-aware priority)
      return if (durationSec > 0 && startSec >= durationSec * 0.55f) {
        when {
          edMatchers.any { it.matches(low) } -> SkipChapterKind.ED
          opMatchers.any { it.matches(low) } -> SkipChapterKind.OP
          else -> null
        }
      } else {
        when {
          opMatchers.any { it.matches(low) } -> SkipChapterKind.OP
          edMatchers.any { it.matches(low) } -> SkipChapterKind.ED
          else -> null
        }
      }
    }
  }
}
