package live.mehiz.mpvkt.ui.player.controls.components.sheets

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import live.mehiz.mpvkt.App
import live.mehiz.mpvkt.danmaku.DanmakuChConvert
import live.mehiz.mpvkt.danmaku.DanmakuFontOption
import live.mehiz.mpvkt.danmaku.DanmakuStyleConfig
import live.mehiz.mpvkt.preferences.preference.collectAsState
import live.mehiz.mpvkt.ui.theme.CustomFontManager
import live.mehiz.mpvkt.ui.theme.CustomFontSlot
import kotlin.math.roundToInt

private val DRAWER_LANDSCAPE_WIDTH = 332.dp

@Composable
fun DanmakuStylePanelOverlay(
  visible: Boolean,
  enabled: Boolean,
  style: DanmakuStyleConfig,
  onToggleEnabled: (Boolean) -> Unit,
  onUpdateStyle: ((DanmakuStyleConfig) -> DanmakuStyleConfig) -> Unit,
  onResetStyle: () -> Unit,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(enabled = visible, onBack = onDismissRequest)
  val cs = MaterialTheme.colorScheme
  val screenWidthDp = LocalConfiguration.current.screenWidthDp
  val isLandscapeWide = screenWidthDp >= 560

  var areaDragging by remember { mutableStateOf(false) }
  var areaHoldVisible by remember { mutableStateOf(false) }
  var areaHoldNonce by remember { mutableIntStateOf(0) }

  LaunchedEffect(visible) {
    if (!visible) {
      areaDragging = false
      areaHoldVisible = false
    }
  }

  LaunchedEffect(areaHoldNonce, areaDragging, visible) {
    if (!visible) {
      areaHoldVisible = false
      return@LaunchedEffect
    }
    if (!areaDragging && areaHoldVisible) {
      delay(750L)
      areaHoldVisible = false
    }
  }

  val areaGuideAlpha by animateFloatAsState(
    targetValue = if (visible && (areaDragging || areaHoldVisible)) 1f else 0f,
    animationSpec = tween(durationMillis = 160),
    label = "danmaku_area_guide_alpha",
  )

  val areaPct = (style.displayArea * 100f).roundToInt().coerceIn(20, 100)
  val opacityPct = (style.opacity * 100f).roundToInt().coerceIn(15, 100)
  val outlineInt = style.outline.roundToInt().coerceIn(0, 4)
  val shadowInt = style.shadow.roundToInt().coerceIn(0, 3)
  val densityInt = if (style.maxOnScreen <= 0 || style.maxOnScreen >= 120) 120 else style.maxOnScreen.coerceIn(15, 119)

  Box(modifier = modifier.fillMaxSize()) {
    // Live display-area dashed guide over the video while adjusting "显示区域"
    if (areaGuideAlpha > 0.01f) {
      DisplayAreaVideoGuide(
        displayArea = style.displayArea.coerceIn(0.20f, 1.0f),
        areaPct = areaPct,
        alpha = areaGuideAlpha,
        isLandscapeWide = isLandscapeWide,
      )
    }

    // Transparent dismiss scrim so video & danmaku preview stay clear
    if (visible) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Transparent)
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismissRequest,
          ),
      )
    }

    val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(durationMillis = 220, easing = FastOutSlowInEasing)
    AnimatedVisibility(
      visible = visible,
      enter = if (isLandscapeWide) {
        slideInHorizontally(animationSpec = slideSpec) { it } + fadeIn(tween(180))
      } else {
        slideInVertically(animationSpec = slideSpec) { it } + fadeIn(tween(180))
      },
      exit = if (isLandscapeWide) {
        slideOutHorizontally(animationSpec = slideSpec) { it } + fadeOut(tween(160))
      } else {
        slideOutVertically(animationSpec = slideSpec) { it } + fadeOut(tween(160))
      },
      modifier = Modifier.align(if (isLandscapeWide) Alignment.CenterEnd else Alignment.BottomCenter),
    ) {
      val drawerShape = if (isLandscapeWide) {
        RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
      } else {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
      }
      val cutoutSides = if (isLandscapeWide) {
        WindowInsetsSides.End + WindowInsetsSides.Vertical
      } else {
        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
      }

      Surface(
        modifier = Modifier
          .then(
            if (isLandscapeWide) {
              Modifier
                .width(DRAWER_LANDSCAPE_WIDTH)
                .fillMaxHeight()
            } else {
              Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
            },
          )
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          ),
        color = cs.surfaceContainer.copy(alpha = 0.96f),
        shape = drawerShape,
        shadowElevation = 12.dp,
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout.only(cutoutSides))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
          // Header: title + master switch + reset + close
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "弹幕样式",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
              )
              Switch(
                checked = enabled,
                onCheckedChange = onToggleEnabled,
              )
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier
                  .clip(RoundedCornerShape(9.dp))
                  .background(cs.surfaceBright)
                  .clickable(onClick = onResetStyle)
                  .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.Refresh,
                  contentDescription = "恢复默认",
                  tint = cs.onSurfaceVariant,
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  text = "默认",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = cs.onSurface,
                )
              }
              Box(
                modifier = Modifier
                  .size(30.dp)
                  .clip(RoundedCornerShape(9.dp))
                  .background(cs.surfaceBright)
                  .clickable(onClick = onDismissRequest),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Filled.Close,
                  contentDescription = "关闭",
                  tint = cs.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          Column(
            modifier = Modifier
              .weight(1f)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            // 7 plain integer sliders with large right-aligned readouts
            PlainIntegerSlider(
              label = "字号",
              value = style.fontSize.coerceIn(20, 60),
              range = 20..60,
              valueText = "${style.fontSize.coerceIn(20, 60)}",
              onValueChange = { v -> onUpdateStyle { it.copy(fontSize = v) } },
            )

            PlainIntegerSlider(
              label = "透明度",
              value = opacityPct,
              range = 15..100,
              valueText = "$opacityPct%",
              onValueChange = { v -> onUpdateStyle { it.copy(opacity = v / 100f) } },
            )

            PlainIntegerSlider(
              label = "显示区域",
              value = areaPct,
              range = 20..100,
              valueText = "$areaPct%",
              onValueChange = { v -> onUpdateStyle { it.copy(displayArea = v / 100f) } },
              onDraggingChange = { dragging ->
                areaDragging = dragging
                if (!dragging) {
                  areaHoldVisible = true
                  areaHoldNonce++
                }
              },
              onTapPulse = {
                areaHoldVisible = true
                areaHoldNonce++
              },
            )

            PlainIntegerSlider(
              label = "滚动时长",
              value = style.scrollSeconds.coerceIn(6, 20),
              range = 6..20,
              valueText = "${style.scrollSeconds.coerceIn(6, 20)}s",
              onValueChange = { v -> onUpdateStyle { it.copy(scrollSeconds = v) } },
            )

            PlainIntegerSlider(
              label = "描边",
              value = outlineInt,
              range = 0..4,
              valueText = "$outlineInt",
              onValueChange = { v -> onUpdateStyle { it.copy(outline = v.toFloat()) } },
            )

            PlainIntegerSlider(
              label = "阴影",
              value = shadowInt,
              range = 0..3,
              valueText = "$shadowInt",
              onValueChange = { v -> onUpdateStyle { it.copy(shadow = v.toFloat()) } },
            )

            PlainIntegerSlider(
              label = "同屏上限",
              value = densityInt,
              range = 15..120,
              valueText = if (densityInt >= 120) "不限" else "$densityInt",
              onValueChange = { v -> onUpdateStyle { it.copy(maxOnScreen = if (v >= 120) 0 else v) } },
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Group Card 1: 文字
            StyleSectionCard(title = "文字") {
              val context = LocalContext.current
              val porcelainPrefs = App.graph.porcelainPreferences
              val customFontPath by porcelainPrefs.danmakuCustomFontPath.collectAsState()
              val customFontName by porcelainPrefs.danmakuCustomFontName.collectAsState()
              val activeFontOption = DanmakuFontOption.fromId(style.fontChoice)
              val customFontPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
              ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                CustomFontManager.importFont(context, uri, CustomFontSlot.Danmaku)
                  .onSuccess { imported ->
                    porcelainPrefs.danmakuCustomFontPath.set(imported.path)
                    porcelainPrefs.danmakuCustomFontName.set(imported.displayName)
                    onUpdateStyle { it.copy(fontChoice = DanmakuFontOption.Custom.id) }
                    Toast.makeText(context, "已切换：${imported.displayName}", Toast.LENGTH_SHORT).show()
                  }
                  .onFailure { err ->
                    Toast.makeText(context, err.message ?: "字体加载失败", Toast.LENGTH_SHORT).show()
                  }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "字体",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  color = cs.onSurface,
                )
                if (activeFontOption == DanmakuFontOption.Custom && customFontPath.isNotBlank()) {
                  Text(
                    text = "${customFontName.ifBlank { "自定义" }} · 更换",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                      .clip(RoundedCornerShape(6.dp))
                      .clickable { customFontPicker.launch(arrayOf("font/*", "application/octet-stream", "*/*")) }
                      .padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }

              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(9.dp))
                  .background(cs.surfaceContainer)
                  .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                DanmakuFontOption.entries.forEach { font ->
                  val selected = activeFontOption == font
                  Box(
                    modifier = Modifier
                      .weight(1f)
                      .clip(RoundedCornerShape(7.dp))
                      .background(if (selected) cs.primary else Color.Transparent)
                      .clickable {
                        if (font == DanmakuFontOption.Custom && customFontPath.isBlank()) {
                          customFontPicker.launch(arrayOf("font/*", "application/octet-stream", "*/*"))
                        } else {
                          onUpdateStyle { it.copy(fontChoice = font.id) }
                        }
                      }
                      .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = font.label,
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                      color = if (selected) cs.onPrimary else cs.onSurface,
                      maxLines = 1,
                    )
                  }
                }
              }

              HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.55f))

              StyleSwitchRow(
                label = "粗体",
                checked = style.bold,
                onCheckedChange = { checked -> onUpdateStyle { it.copy(bold = checked) } },
              )

              HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.55f))

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "简繁",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  color = cs.onSurface,
                )
                Row(
                  modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(cs.surfaceContainer)
                    .padding(3.dp),
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  DanmakuChConvert.entries.forEach { mode ->
                    val selected = style.chConvert == mode.code
                    Box(
                      modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (selected) cs.primary else Color.Transparent)
                        .clickable { onUpdateStyle { it.copy(chConvert = mode.code) } }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                      contentAlignment = Alignment.Center,
                    ) {
                      Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) cs.onPrimary else cs.onSurface,
                      )
                    }
                  }
                }
              }
            }

            // Group Card 2: 过滤
            StyleSectionCard(title = "过滤") {
              StyleSwitchRow(
                label = "去重合并",
                checked = style.mergeDuplicates,
                onCheckedChange = { checked -> onUpdateStyle { it.copy(mergeDuplicates = checked) } },
              )

              HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.55f))

              Text(
                text = "屏蔽",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = cs.onSurface,
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                BlockPill("顶部", style.blockTop, Modifier.weight(1f)) {
                  onUpdateStyle { it.copy(blockTop = !it.blockTop) }
                }
                BlockPill("底部", style.blockBottom, Modifier.weight(1f)) {
                  onUpdateStyle { it.copy(blockBottom = !it.blockBottom) }
                }
                BlockPill("滚动", style.blockScroll, Modifier.weight(1f)) {
                  onUpdateStyle { it.copy(blockScroll = !it.blockScroll) }
                }
                BlockPill("彩色", style.blockColor, Modifier.weight(1f)) {
                  onUpdateStyle { it.copy(blockColor = !it.blockColor) }
                }
              }
            }

            Spacer(modifier = Modifier.height(6.dp))
          }
        }
      }
    }
  }
}

@Composable
private fun DisplayAreaVideoGuide(
  displayArea: Float,
  areaPct: Int,
  alpha: Float,
  isLandscapeWide: Boolean,
) {
  val cs = MaterialTheme.colorScheme
  val primaryColor = cs.primary
  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer { this.alpha = alpha },
  ) {
    val lineY = maxHeight * displayArea
    val visibleWidth = if (isLandscapeWide) {
      (maxWidth - DRAWER_LANDSCAPE_WIDTH).coerceAtLeast(120.dp)
    } else {
      maxWidth
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
      val boundaryY = (size.height * displayArea).coerceIn(0f, size.height)
      val drawW = if (isLandscapeWide) {
        (size.width - DRAWER_LANDSCAPE_WIDTH.toPx()).coerceAtLeast(0f)
      } else {
        size.width
      }
      drawRect(
        color = primaryColor.copy(alpha = 0.09f),
        topLeft = Offset.Zero,
        size = Size(drawW, boundaryY),
      )
      drawLine(
        color = primaryColor.copy(alpha = 0.92f),
        start = Offset(0f, boundaryY),
        end = Offset(drawW, boundaryY),
        strokeWidth = 2.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f),
      )
    }

    val badgeY = if (isLandscapeWide) {
      (lineY - 36.dp).coerceIn(12.dp, (maxHeight - 40.dp).coerceAtLeast(12.dp))
    } else {
      val topVisibleMax = (maxHeight * 0.28f - 36.dp).coerceAtLeast(12.dp)
      (lineY - 36.dp).coerceIn(12.dp, topVisibleMax)
    }

    Box(
      modifier = Modifier
        .width(visibleWidth)
        .offset(y = badgeY),
      contentAlignment = Alignment.TopCenter,
    ) {
      Surface(
        color = cs.surfaceContainer.copy(alpha = 0.94f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
        shadowElevation = 4.dp,
      ) {
        Text(
          text = "显示区域 $areaPct%",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = cs.primary,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
      }
    }
  }
}

@Composable
private fun StyleSectionCard(
  title: String,
  content: @Composable () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = cs.onSurfaceVariant,
      modifier = Modifier.padding(start = 2.dp),
    )
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(cs.surfaceBright)
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      content()
    }
  }
}

@Composable
private fun StyleSwitchRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
      color = cs.onSurface,
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
    )
  }
}

@Composable
private fun BlockPill(
  label: String,
  active: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(if (active) cs.primary else cs.surfaceContainer)
      .clickable(onClick = onClick)
      .padding(vertical = 7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
      color = if (active) cs.onPrimary else cs.onSurface,
      maxLines = 1,
    )
  }
}

@Composable
private fun PlainIntegerSlider(
  label: String,
  value: Int,
  range: IntRange,
  valueText: String,
  onValueChange: (Int) -> Unit,
  onDraggingChange: (Boolean) -> Unit = {},
  onTapPulse: () -> Unit = {},
) {
  val cs = MaterialTheme.colorScheme
  val haptics = LocalHapticFeedback.current
  val currentValue by rememberUpdatedState(value)
  val currentOnValueChange by rememberUpdatedState(onValueChange)
  val currentOnDraggingChange by rememberUpdatedState(onDraggingChange)
  val currentOnTapPulse by rememberUpdatedState(onTapPulse)

  val span = (range.last - range.first).coerceAtLeast(1)
  val norm = ((value - range.first).toFloat() / span).coerceIn(0f, 1f)

  val trackColor = cs.outlineVariant
  val activeColor = cs.primary
  val thumbCoreColor = cs.surfaceBright
  val shadowColor = cs.onSurface.copy(alpha = 0.14f)

  fun normToInt(t: Float): Int =
    (range.first + t.coerceIn(0f, 1f) * span).roundToInt().coerceIn(range.first, range.last)

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = cs.onSurface,
      )
      Text(
        text = valueText,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        color = cs.primary,
      )
    }

    var lastEmitted by remember { mutableIntStateOf(value) }
    val thumbRadius = 8.dp
    val trackHeight = 5.dp

    fun resolveX(x: Float, widthPx: Int, padPx: Float): Int {
      val trackW = (widthPx - padPx * 2).coerceAtLeast(1f)
      return normToInt((x - padPx) / trackW)
    }

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(28.dp)
        .pointerInput(range) {
          detectTapGestures(
            onTap = { offset ->
              val next = resolveX(offset.x, size.width, thumbRadius.toPx())
              if (next != currentValue) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentOnValueChange(next)
              }
              currentOnTapPulse()
            },
          )
        }
        .pointerInput(range) {
          detectHorizontalDragGestures(
            onDragStart = { offset ->
              currentOnDraggingChange(true)
              val next = resolveX(offset.x, size.width, thumbRadius.toPx())
              lastEmitted = next
              if (next != currentValue) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentOnValueChange(next)
              }
            },
            onDragEnd = { currentOnDraggingChange(false) },
            onDragCancel = { currentOnDraggingChange(false) },
            onHorizontalDrag = { change, _ ->
              change.consume()
              val next = resolveX(change.position.x, size.width, thumbRadius.toPx())
              if (next != lastEmitted) {
                lastEmitted = next
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentOnValueChange(next)
              }
            },
          )
        },
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val thumbR = thumbRadius.toPx()
        val trH = trackHeight.toPx()
        val trAx = thumbR
        val trBx = size.width - thumbR
        val trW = (trBx - trAx).coerceAtLeast(1f)
        val cy = size.height / 2f
        val fillX = trAx + trW * norm

        drawRoundRect(
          color = trackColor,
          topLeft = Offset(trAx, cy - trH / 2f),
          size = Size(trW, trH),
          cornerRadius = CornerRadius(trH / 2f, trH / 2f),
        )
        if (fillX > trAx + 1f) {
          drawRoundRect(
            color = activeColor,
            topLeft = Offset(trAx, cy - trH / 2f),
            size = Size(fillX - trAx, trH),
            cornerRadius = CornerRadius(trH / 2f, trH / 2f),
          )
        }
        drawCircle(
          color = shadowColor,
          radius = thumbR + 1.2.dp.toPx(),
          center = Offset(fillX, cy + 0.9.dp.toPx()),
        )
        drawCircle(
          color = activeColor,
          radius = thumbR,
          center = Offset(fillX, cy),
        )
        drawCircle(
          color = thumbCoreColor,
          radius = thumbR - 2.3.dp.toPx(),
          center = Offset(fillX, cy),
        )
      }
    }
  }
}
