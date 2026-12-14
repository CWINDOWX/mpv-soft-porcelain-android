package live.mehiz.mpvkt.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import live.mehiz.mpvkt.preferences.BangumiSyncMode
import live.mehiz.mpvkt.preferences.PorcelainPreferences

@Composable
fun PorcelainStatusBanner(
  message: String?,
  isError: Boolean,
  modifier: Modifier = Modifier,
) {
  if (message.isNullOrBlank()) return
  val cs = MaterialTheme.colorScheme
  Box(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(if (isError) cs.errorContainer else cs.primaryContainer)
      .padding(horizontal = 12.dp, vertical = 8.dp),
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodySmall,
      color = if (isError) cs.onErrorContainer else cs.onPrimaryContainer,
      fontWeight = FontWeight.Medium,
    )
  }
}

@Composable
fun BangumiSyncModeSelector(
  selected: BangumiSyncMode,
  onSelect: (BangumiSyncMode) -> Unit,
  modifier: Modifier = Modifier,
  inactiveContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
  val cs = MaterialTheme.colorScheme
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    BangumiSyncMode.entries.forEach { mode ->
      val active = mode == selected
      Box(
        modifier = Modifier
          .weight(1f)
          .clip(RoundedCornerShape(10.dp))
          .background(if (active) cs.primary else inactiveContainerColor)
          .clickable { onSelect(mode) }
          .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = mode.title,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
          color = if (active) cs.onPrimary else cs.onSurface,
        )
      }
    }
  }
}

@Composable
fun BangumiApiConfigSection(
  apiInput: String,
  onApiInputChange: (String) -> Unit,
  busy: Boolean,
  onSave: () -> Unit,
  onReset: () -> Unit,
  onTest: () -> Unit,
  modifier: Modifier = Modifier,
  showLabel: Boolean = true,
) {
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedTextField(
      value = apiInput,
      onValueChange = onApiInputChange,
      label = if (showLabel) {
        { Text("API 地址") }
      } else {
        null
      },
      placeholder = { Text(PorcelainPreferences.DEFAULT_BANGUMI_API) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(10.dp),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = onSave,
        enabled = apiInput.isNotBlank(),
        modifier = Modifier.weight(1f),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text("保存")
      }
      OutlinedButton(
        onClick = onReset,
        shape = RoundedCornerShape(10.dp),
      ) {
        Text("官方")
      }
      OutlinedButton(
        onClick = onTest,
        enabled = !busy,
        shape = RoundedCornerShape(10.dp),
      ) {
        Text(if (busy) "测试中…" else "测试")
      }
    }
  }
}

@Composable
fun BangumiLoginSection(
  tokenInput: String,
  onTokenInputChange: (String) -> Unit,
  busy: Boolean,
  onLogin: () -> Unit,
  onOpenTokenUrl: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedTextField(
      value = tokenInput,
      onValueChange = onTokenInputChange,
      label = { Text("Access Token") },
      singleLine = true,
      visualTransformation = PasswordVisualTransformation(),
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(10.dp),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = onLogin,
        enabled = !busy && tokenInput.isNotBlank(),
        modifier = Modifier.weight(1f),
        shape = RoundedCornerShape(10.dp),
      ) {
        if (busy) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = cs.onPrimary,
          )
        } else {
          Text("登录", fontWeight = FontWeight.SemiBold)
        }
      }
      OutlinedButton(
        onClick = onOpenTokenUrl,
        shape = RoundedCornerShape(10.dp),
      ) {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("获取 Token")
      }
    }
  }
}

@Composable
fun DanmakuServerList(
  activeServer: String,
  savedServers: List<String>,
  onSelect: (String) -> Unit,
  onRemove: (String) -> Unit,
  modifier: Modifier = Modifier,
  inactiveContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
  compact: Boolean = false,
) {
  val cs = MaterialTheme.colorScheme
  val allSources = remember(savedServers) {
    listOf(PorcelainPreferences.DEFAULT_DANMAKU_API) + savedServers
  }
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp),
  ) {
    allSources.forEach { srv ->
      val isDefault = PorcelainPreferences.isSameDanmakuServer(srv, PorcelainPreferences.DEFAULT_DANMAKU_API)
      val active = PorcelainPreferences.isSameDanmakuServer(activeServer, srv)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(if (compact) 9.dp else 11.dp))
          .background(if (active) cs.primaryContainer else inactiveContainerColor)
          .clickable { onSelect(srv) }
          .padding(
            horizontal = if (compact) 10.dp else 12.dp,
            vertical = if (compact) 7.dp else 9.dp,
          ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
      ) {
        Icon(
          imageVector = if (active) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
          contentDescription = null,
          tint = if (active) cs.primary else cs.onSurfaceVariant,
          modifier = Modifier.size(if (compact) 16.dp else 18.dp),
        )
        Text(
          text = PorcelainPreferences.danmakuServerShortLabel(srv),
          style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
          fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
          color = if (active) cs.onPrimaryContainer else cs.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        val badge = when {
          isDefault -> "默认"
          active -> "当前"
          else -> ""
        }
        if (badge.isNotEmpty()) {
          Text(
            text = badge,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) cs.primary else cs.onSurfaceVariant,
          )
        }
        if (!isDefault) {
          IconButton(
            onClick = { onRemove(srv) },
            modifier = Modifier.size(if (compact) 24.dp else 30.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.DeleteOutline,
              contentDescription = "删除",
              tint = cs.onSurfaceVariant,
              modifier = Modifier.size(if (compact) 16.dp else 18.dp),
            )
          }
        }
      }
    }
  }
}
