package live.mehiz.mpvkt.ui.player.controls.components.panels

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import live.mehiz.mpvkt.R
import live.mehiz.mpvkt.ui.player.VideoFilters
import live.mehiz.mpvkt.ui.player.controls.components.panels.components.MultiCardPanel

@Composable
fun VideoSettingsPanel(
  onDismissRequest: () -> Unit,
  onVideoFilterChange: (VideoFilters, Int) -> Unit,
  isGpuNextEnabled: Boolean,
  filterValue: (VideoFilters) -> Int,
  onFilterReset: () -> Unit,
  modifier: Modifier = Modifier,
) {
  MultiCardPanel(
    onDismissRequest = onDismissRequest,
    titleRes = R.string.player_sheets_video_settings_title,
    cardCount = 1,
    modifier = modifier,
  ) { index, cardModifier ->
    if (index == 0) {
      VideoSettingsFiltersCard(
        isGpuNextEnabled = isGpuNextEnabled,
        filterValue = filterValue,
        onFilterValueChange = onVideoFilterChange,
        onReset = onFilterReset,
        modifier = cardModifier,
      )
    }
  }
}
