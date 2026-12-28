package live.mehiz.mpvkt.ui.preferences

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import live.mehiz.mpvkt.App
import live.mehiz.mpvkt.bangumi.BangumiApi
import live.mehiz.mpvkt.danmaku.DandanplayApi
import live.mehiz.mpvkt.danmaku.DanmakuChConvert
import live.mehiz.mpvkt.preferences.PorcelainPreferences
import live.mehiz.mpvkt.preferences.preference.collectAsState
import live.mehiz.mpvkt.presentation.Screen
import live.mehiz.mpvkt.ui.components.BangumiApiConfigSection
import live.mehiz.mpvkt.ui.components.BangumiLoginSection
import live.mehiz.mpvkt.ui.components.BangumiSyncModeSelector
import live.mehiz.mpvkt.ui.components.DanmakuServerList
import live.mehiz.mpvkt.ui.components.PorcelainStatusBanner
import live.mehiz.mpvkt.ui.utils.LocalBackStack

@Serializable
object PorcelainSettingsScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val prefs = App.graph.porcelainPreferences
    val bgmApi = remember { BangumiApi(App.graph.json) { prefs.resolveBangumiApiBaseUrl() } }
    val dmApi = remember { DandanplayApi(App.graph.json) { prefs.resolveDanmakuApiBaseUrl() } }
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    val dmEnabled by prefs.danmakuEnabled.collectAsState()
    val dmAutoLoad by prefs.danmakuAutoLoad.collectAsState()
    val dmApiServer by prefs.danmakuApiServer.collectAsState()
    val dmSavedServersRaw by prefs.danmakuApiSavedServers.collectAsState()
    val dmChConvert by prefs.danmakuChConvert.collectAsState()
    val bgmToken by prefs.bangumiAccessToken.collectAsState()
    val bgmUsername by prefs.bangumiUsername.collectAsState()
    val bgmNickname by prefs.bangumiNickname.collectAsState()
    val bgmSyncMode by prefs.bangumiSyncMode.collectAsState()
    val bgmPromptTimeoutSec by prefs.bangumiPromptTimeoutSec.collectAsState()
    val bgmRemainingSec by prefs.bangumiRemainingSec.collectAsState()
    val bgmApiServer by prefs.bangumiApiServer.collectAsState()

    var serverInput by remember(dmApiServer) { mutableStateOf(dmApiServer) }
    var dmBusy by remember { mutableStateOf(false) }
    var dmStatusMsg by remember { mutableStateOf<String?>(null) }
    var dmErrorMsg by remember { mutableStateOf<String?>(null) }
    val dmSavedServers = remember(dmSavedServersRaw) {
      PorcelainPreferences.parseSavedDanmakuServers(dmSavedServersRaw)
    }
    val activeDmApiUrl = remember(dmApiServer) { prefs.resolveDanmakuApiBaseUrl() }
    var bgmApiInput by remember(bgmApiServer) { mutableStateOf(bgmApiServer) }
    var tokenInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val activeBgmApiUrl = remember(bgmApiServer) { prefs.resolveBangumiApiBaseUrl() }

    Scaffold(
      containerColor = cs.background,
      topBar = {
        TopAppBar(
          title = { Text("弹幕与 Bangumi", fontWeight = FontWeight.Bold) },
          navigationIcon = {
            IconButton(onClick = backstack::removeLastOrNull) {
              Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
            }
          },
        )
      },
    ) { padding ->
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(padding)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Bangumi Card
        Surface(
          color = cs.surfaceContainerLow,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "Bangumi",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = cs.onSurface,
            )

            PorcelainStatusBanner(message = statusMsg, isError = false)
            PorcelainStatusBanner(message = errorMsg, isError = true)

            if (bgmToken.isNotBlank() && bgmUsername.isNotBlank()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column {
                  Text(
                    text = bgmNickname.ifBlank { bgmUsername },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                  )
                  Text(
                    text = "@$bgmUsername",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.primary,
                  )
                }
                OutlinedButton(
                  onClick = {
                    prefs.bangumiAccessToken.set("")
                    prefs.bangumiUsername.set("")
                    prefs.bangumiNickname.set("")
                    statusMsg = "已退出"
                    errorMsg = null
                  },
                  shape = RoundedCornerShape(10.dp),
                ) {
                  Text("退出")
                }
              }
            } else {
              BangumiLoginSection(
                tokenInput = tokenInput,
                onTokenInputChange = { tokenInput = it },
                busy = busy,
                onLogin = {
                  busy = true
                  statusMsg = null
                  errorMsg = null
                  scope.launch {
                    bgmApi.verifyToken(tokenInput)
                      .onSuccess { user ->
                        prefs.bangumiAccessToken.set(tokenInput.trim())
                        prefs.bangumiUsername.set(user.username)
                        prefs.bangumiNickname.set(user.nickname)
                        tokenInput = ""
                        statusMsg = "已登录：${user.nickname}"
                      }
                      .onFailure { e ->
                        errorMsg = e.message ?: "登录失败"
                      }
                    busy = false
                  }
                },
                onOpenTokenUrl = {
                  runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, BangumiApi.ACCESS_TOKEN_URL.toUri()))
                  }
                },
              )
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))

            Text(
              text = "片尾同步",
              style = MaterialTheme.typography.labelMedium,
              color = cs.onSurfaceVariant,
            )
            BangumiSyncModeSelector(
              selected = bgmSyncMode,
              onSelect = prefs.bangumiSyncMode::set,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              NumericSettingField(
                label = "提示时长",
                placeholder = "0 不消失",
                value = bgmPromptTimeoutSec,
                range = 0..300,
                defaultValue = PorcelainPreferences.DEFAULT_BANGUMI_PROMPT_TIMEOUT_SEC,
                onCommit = prefs.bangumiPromptTimeoutSec::set,
                modifier = Modifier.weight(1f),
              )
              NumericSettingField(
                label = "片尾提前弹出",
                placeholder = "${PorcelainPreferences.DEFAULT_BANGUMI_REMAINING_SEC}",
                value = bgmRemainingSec,
                range = 5..600,
                defaultValue = PorcelainPreferences.DEFAULT_BANGUMI_REMAINING_SEC,
                onCommit = prefs.bangumiRemainingSec::set,
                modifier = Modifier.weight(1f),
              )
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))

            BangumiApiConfigSection(
              apiInput = bgmApiInput,
              onApiInputChange = { bgmApiInput = it },
              busy = busy,
              onSave = {
                val normalized = PorcelainPreferences.normalizeMirrorUrl(bgmApiInput)
                if (normalized != null) {
                  bgmApiInput = normalized
                  prefs.bangumiApiServer.set(normalized)
                  errorMsg = null
                  statusMsg = "已保存"
                } else {
                  statusMsg = null
                  errorMsg = "地址格式无效"
                }
              },
              onReset = {
                val def = PorcelainPreferences.DEFAULT_BANGUMI_API
                bgmApiInput = def
                prefs.bangumiApiServer.set(def)
                errorMsg = null
                statusMsg = "已恢复默认"
              },
              onTest = {
                val normalized = PorcelainPreferences.normalizeMirrorUrl(bgmApiInput)
                if (normalized != null && normalized != activeBgmApiUrl) {
                  bgmApiInput = normalized
                  prefs.bangumiApiServer.set(normalized)
                }
                val token = bgmToken.trim().takeIf { it.isNotEmpty() }
                busy = true
                statusMsg = "测试中…"
                errorMsg = null
                scope.launch {
                  bgmApi.testConnection(token = token)
                    .onSuccess { res ->
                      val authSuffix = if (res.authChecked) " · 已鉴权" else ""
                      statusMsg = "连接正常 · ${res.elapsedMs} ms$authSuffix"
                    }
                    .onFailure { e ->
                      statusMsg = null
                      errorMsg = e.message ?: "连接失败"
                    }
                  busy = false
                }
              },
            )
          }
        }

        // Danmaku Card
        Surface(
          color = cs.surfaceContainerLow,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "弹幕",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = cs.onSurface,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("默认开启弹幕", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
              Switch(checked = dmEnabled, onCheckedChange = prefs.danmakuEnabled::set)
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("自动匹配弹幕", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
              Switch(checked = dmAutoLoad, onCheckedChange = prefs.danmakuAutoLoad::set)
            }

            Text(
              text = "简繁转换",
              style = MaterialTheme.typography.labelMedium,
              color = cs.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              DanmakuChConvert.entries.forEach { mode ->
                val active = dmChConvert == mode.code
                Box(
                  modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) cs.primary else cs.surfaceContainerHigh)
                    .clickable { prefs.danmakuChConvert.set(mode.code) }
                    .padding(vertical = 9.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) cs.onPrimary else cs.onSurface,
                  )
                }
              }
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))

            Text(
              text = "API 源",
              style = MaterialTheme.typography.labelMedium,
              color = cs.onSurfaceVariant,
            )

            PorcelainStatusBanner(message = dmStatusMsg, isError = false)
            PorcelainStatusBanner(message = dmErrorMsg, isError = true)

            DanmakuServerList(
              activeServer = activeDmApiUrl,
              savedServers = dmSavedServers,
              onSelect = { srv ->
                serverInput = srv
                prefs.danmakuApiServer.set(srv)
                dmErrorMsg = null
                dmStatusMsg = "已切换：${PorcelainPreferences.danmakuServerShortLabel(srv)}"
              },
              onRemove = { srv ->
                prefs.removeSavedDanmakuServer(srv)
                dmErrorMsg = null
                dmStatusMsg = "已删除"
              },
            )

            OutlinedTextField(
              value = serverInput,
              onValueChange = { serverInput = it },
              label = { Text("自定义地址") },
              placeholder = { Text(PorcelainPreferences.DEFAULT_DANMAKU_API) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(10.dp),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = {
                  val normalized = PorcelainPreferences.normalizeDanmakuServerUrl(serverInput)
                  if (normalized != null) {
                    serverInput = normalized
                    prefs.addSavedDanmakuServer(normalized)
                    prefs.danmakuApiServer.set(normalized)
                    dmErrorMsg = null
                    dmStatusMsg = "已保存"
                  } else {
                    dmStatusMsg = null
                    dmErrorMsg = "地址格式无效"
                  }
                },
                enabled = serverInput.isNotBlank(),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
              ) {
                Text("保存")
              }
              OutlinedButton(
                onClick = {
                  val def = PorcelainPreferences.DEFAULT_DANMAKU_API
                  serverInput = def
                  prefs.danmakuApiServer.set(def)
                  dmErrorMsg = null
                  dmStatusMsg = "已恢复默认"
                },
                shape = RoundedCornerShape(10.dp),
              ) {
                Text("默认")
              }
              OutlinedButton(
                onClick = {
                  val normalized = PorcelainPreferences.normalizeDanmakuServerUrl(serverInput)
                  if (normalized == null) {
                    dmStatusMsg = null
                    dmErrorMsg = "地址格式无效"
                    return@OutlinedButton
                  }
                  serverInput = normalized
                  prefs.addSavedDanmakuServer(normalized)
                  prefs.danmakuApiServer.set(normalized)
                  dmBusy = true
                  dmStatusMsg = "测试中…"
                  dmErrorMsg = null
                  scope.launch {
                    dmApi.testConnection(normalized)
                      .onSuccess { info ->
                        dmStatusMsg = "连接正常 · ${info.elapsedMs} ms"
                      }
                      .onFailure { e ->
                        dmStatusMsg = null
                        dmErrorMsg = e.message ?: "连接失败"
                      }
                    dmBusy = false
                  }
                },
                enabled = !dmBusy,
                shape = RoundedCornerShape(10.dp),
              ) {
                Text(if (dmBusy) "测试中…" else "测试")
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun NumericSettingField(
  label: String,
  placeholder: String,
  value: Int,
  range: IntRange,
  defaultValue: Int,
  onCommit: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val focusManager = LocalFocusManager.current
  var text by remember { mutableStateOf(value.toString()) }
  var focused by remember { mutableStateOf(false) }

  LaunchedEffect(value, focused) {
    if (!focused) {
      text = value.toString()
    }
  }

  fun commit() {
    val parsed = text.toIntOrNull()
    val clamped = (parsed ?: defaultValue).coerceIn(range)
    text = clamped.toString()
    if (clamped != value) onCommit(clamped)
  }

  OutlinedTextField(
    value = text,
    onValueChange = { raw ->
      val digits = raw.filter(Char::isDigit).take(3)
      text = digits
      val n = digits.toIntOrNull()
      if (n != null && n in range && n != value) {
        onCommit(n)
      }
    },
    label = { Text(label) },
    placeholder = { Text(placeholder) },
    suffix = { Text("秒") },
    singleLine = true,
    keyboardOptions = KeyboardOptions(
      keyboardType = KeyboardType.Number,
      imeAction = ImeAction.Done,
    ),
    keyboardActions = KeyboardActions(
      onDone = {
        commit()
        focusManager.clearFocus()
      },
    ),
    modifier = modifier.onFocusChanged { state ->
      if (focused && !state.isFocused) {
        commit()
      }
      focused = state.isFocused
    },
    shape = RoundedCornerShape(10.dp),
  )
}
