package live.mehiz.mpvkt.ui.preferences

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import kotlinx.serialization.Serializable
import live.mehiz.mpvkt.App
import live.mehiz.mpvkt.R
import live.mehiz.mpvkt.preferences.preference.collectAsState
import live.mehiz.mpvkt.presentation.Screen
import live.mehiz.mpvkt.ui.player.PlayerOrientation
import live.mehiz.mpvkt.ui.player.SingleActionGesture
import live.mehiz.mpvkt.ui.player.toFixed
import live.mehiz.mpvkt.ui.utils.LocalBackStack
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.PreferenceCategory
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import me.zhanghai.compose.preference.SliderPreference
import me.zhanghai.compose.preference.SwitchPreference

@Serializable
object PlayerPreferencesScreen : Screen {
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    val preferences = App.graph.playerPreferences
    val gesturePreferences = App.graph.gesturePreferences
    Scaffold(
      topBar = {
        TopAppBar(
          title = { Text(text = stringResource(id = R.string.pref_player)) },
          navigationIcon = {
            IconButton(onClick = backstack::removeLastOrNull) {
              Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
            }
          },
        )
      },
    ) { padding ->
      ProvidePreferenceLocals {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding),
        ) {
          val orientation by preferences.orientation.collectAsState()
          ListPreference(
            value = orientation,
            onValueChange = preferences.orientation::set,
            values = PlayerOrientation.entries,
            valueToText = { AnnotatedString(context.getString(it.titleRes)) },
            title = { Text(text = stringResource(id = R.string.pref_player_orientation)) },
            summary = { Text(text = stringResource(id = orientation.titleRes)) },
          )
          val drawOverDisplayCutout by preferences.drawOverDisplayCutout.collectAsState()
          SwitchPreference(
            value = drawOverDisplayCutout,
            onValueChange = preferences.drawOverDisplayCutout::set,
            title = { Text(stringResource(R.string.pref_player_draw_over_cutout)) },
          )
          val savePositionOnQuit by preferences.savePositionOnQuit.collectAsState()
          SwitchPreference(
            value = savePositionOnQuit,
            onValueChange = preferences.savePositionOnQuit::set,
            title = { Text(stringResource(R.string.pref_player_save_position_on_quit)) },
          )
          if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            val enterPiPAutomatically by preferences.automaticallyEnterPip.collectAsState()
            SwitchPreference(
              value = enterPiPAutomatically,
              onValueChange = preferences.automaticallyEnterPip::set,
              title = { Text(text = stringResource(id = R.string.pref_player_automatically_enter_pip)) },
            )
          }
          val enterBackgroundPlaybackAutomatically by preferences.automaticBackgroundPlayback.collectAsState()
          SwitchPreference(
            value = enterBackgroundPlaybackAutomatically,
            onValueChange = preferences.automaticBackgroundPlayback::set,
            title = { Text(stringResource(R.string.pref_enable_background_playback)) },
          )
          val closeAtEOF by preferences.closeAfterReachingEndOfVideo.collectAsState()
          SwitchPreference(
            value = closeAtEOF,
            onValueChange = preferences.closeAfterReachingEndOfVideo::set,
            title = { Text(text = stringResource(id = R.string.pref_player_close_after_eof)) },
          )
          val rememberBrightness by preferences.rememberBrightness.collectAsState()
          SwitchPreference(
            value = rememberBrightness,
            onValueChange = preferences.rememberBrightness::set,
            title = { Text(text = stringResource(R.string.pref_player_remember_brightness)) },
          )
          PreferenceCategory(
            title = { Text(stringResource(R.string.pref_player_seeking_title)) },
          )
          val horizontalSeekGesture by preferences.horizontalSeekGesture.collectAsState()
          SwitchPreference(
            value = horizontalSeekGesture,
            onValueChange = preferences.horizontalSeekGesture::set,
            title = { Text(stringResource(R.string.pref_player_gestures_seek)) },
          )
          val showSeekbarWhenSeeking by preferences.showSeekBarWhenSeeking.collectAsState()
          SwitchPreference(
            value = showSeekbarWhenSeeking,
            onValueChange = preferences.showSeekBarWhenSeeking::set,
            title = { Text(stringResource(R.string.pref_player_show_seekbar_when_seeking)) },
          )
          val preciseSeeking by preferences.preciseSeeking.collectAsState()
          SwitchPreference(
            value = preciseSeeking,
            onValueChange = preferences.preciseSeeking::set,
            title = { Text(stringResource(R.string.pref_player_precise_seeking_title)) },
          )
          val doubleTapToSeekDuration by gesturePreferences.doubleTapToSeekDuration.collectAsState()
          ListPreference(
            value = doubleTapToSeekDuration,
            onValueChange = gesturePreferences.doubleTapToSeekDuration::set,
            values = listOf(3, 5, 10, 15, 20, 25, 30),
            valueToText = { AnnotatedString(context.resources.getQuantityString(R.plurals.seconds, it, it)) },
            title = { Text(stringResource(R.string.pref_player_double_tap_seek_duration)) },
            summary = { Text(pluralStringResource(R.plurals.seconds, doubleTapToSeekDuration, doubleTapToSeekDuration)) },
          )
          val showDoubleTapOvals by preferences.showDoubleTapOvals.collectAsState()
          SwitchPreference(
            value = showDoubleTapOvals,
            onValueChange = preferences.showDoubleTapOvals::set,
            title = { Text(stringResource(R.string.show_splash_ovals_on_double_tap_to_seek)) },
          )
          val showSeekIcon by preferences.showSeekIcon.collectAsState()
          SwitchPreference(
            value = showSeekIcon,
            onValueChange = preferences.showSeekIcon::set,
            title = { Text(stringResource(R.string.show_icon_on_double_tap_to_seek)) },
          )
          val showSeekTimeWhileSeeking by preferences.showSeekTimeWhileSeeking.collectAsState()
          SwitchPreference(
            value = showSeekTimeWhileSeeking,
            onValueChange = preferences.showSeekTimeWhileSeeking::set,
            title = { Text(stringResource(R.string.show_time_on_double_tap_to_seek)) },
          )
          PreferenceCategory(
            title = { Text(stringResource(R.string.pref_player_gestures)) },
          )
          val brightnessGesture by preferences.brightnessGesture.collectAsState()
          SwitchPreference(
            value = brightnessGesture,
            onValueChange = preferences.brightnessGesture::set,
            title = { Text(stringResource(R.string.pref_player_gestures_brightness)) },
          )
          val volumeGesture by preferences.volumeGesture.collectAsState()
          SwitchPreference(
            value = volumeGesture,
            onValueChange = preferences.volumeGesture::set,
            title = { Text(stringResource(R.string.pref_player_gestures_volume)) },
          )
          val holdForMultipleSpeed by preferences.holdForMultipleSpeed.collectAsState()
          SliderPreference(
            value = holdForMultipleSpeed,
            onValueChange = { preferences.holdForMultipleSpeed.set(it.toFixed(2)) },
            title = { Text(stringResource(R.string.pref_player_gestures_hold_for_multiple_speed)) },
            valueRange = 0f..6f,
            summary = {
              Text(
                if (holdForMultipleSpeed == 0F) {
                  stringResource(R.string.generic_disabled)
                } else {
                  "%.2fx".format(holdForMultipleSpeed)
                },
              )
            },
            onSliderValueChange = { preferences.holdForMultipleSpeed.set(it.toFixed(2)) },
            sliderValue = holdForMultipleSpeed,
          )
          val leftGesture by gesturePreferences.leftSingleActionGesture.collectAsState()
          ListPreference(
            value = leftGesture,
            onValueChange = gesturePreferences.leftSingleActionGesture::set,
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(context.getString(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_gesture_double_tap_left_title)) },
            summary = { Text(stringResource(leftGesture.titleRes)) },
          )
          val centerGesture by gesturePreferences.centerSingleActionGesture.collectAsState()
          ListPreference(
            value = centerGesture,
            onValueChange = gesturePreferences.centerSingleActionGesture::set,
            values = SingleActionGesture.entries.filter { it != SingleActionGesture.Seek },
            valueToText = { AnnotatedString(context.getString(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_gesture_double_tap_center_title)) },
            summary = { Text(stringResource(centerGesture.titleRes)) },
          )
          val rightGesture by gesturePreferences.rightSingleActionGesture.collectAsState()
          ListPreference(
            value = rightGesture,
            onValueChange = gesturePreferences.rightSingleActionGesture::set,
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(context.getString(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_gesture_double_tap_right_title)) },
            summary = { Text(stringResource(rightGesture.titleRes)) },
          )
          PreferenceCategory(
            title = { Text(stringResource(R.string.pref_gesture_media_title)) },
          )
          val mediaPreviousGesture by gesturePreferences.mediaPreviousGesture.collectAsState()
          ListPreference(
            value = mediaPreviousGesture,
            onValueChange = gesturePreferences.mediaPreviousGesture::set,
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(context.getString(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_gesture_media_previous)) },
            summary = { Text(stringResource(mediaPreviousGesture.titleRes)) },
          )
          val mediaPlayGesture by gesturePreferences.mediaPlayGesture.collectAsState()
          ListPreference(
            value = mediaPlayGesture,
            onValueChange = gesturePreferences.mediaPlayGesture::set,
            values = SingleActionGesture.entries.filter { it != SingleActionGesture.Seek },
            valueToText = { AnnotatedString(context.getString(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_gesture_media_play)) },
            summary = { Text(stringResource(mediaPlayGesture.titleRes)) },
          )
          val mediaNextGesture by gesturePreferences.mediaNextGesture.collectAsState()
          ListPreference(
            value = mediaNextGesture,
            onValueChange = gesturePreferences.mediaNextGesture::set,
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(context.getString(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_gesture_media_next)) },
            summary = { Text(stringResource(mediaNextGesture.titleRes)) },
          )
          PreferenceCategory(
            title = { Text(stringResource(R.string.pref_player_controls)) },
          )
          val allowGesturesInPanels by preferences.allowGesturesInPanels.collectAsState()
          SwitchPreference(
            value = allowGesturesInPanels,
            onValueChange = preferences.allowGesturesInPanels::set,
            title = { Text(text = stringResource(id = R.string.pref_player_controls_allow_gestures_in_panels)) },
          )
          val displayVolumeAsPercentage by preferences.displayVolumeAsPercentage.collectAsState()
          SwitchPreference(
            value = displayVolumeAsPercentage,
            onValueChange = preferences.displayVolumeAsPercentage::set,
            title = { Text(stringResource(R.string.pref_player_controls_display_volume_as_percentage)) },
          )
          val swapVolumeAndBrightness by preferences.swapVolumeAndBrightness.collectAsState()
          SwitchPreference(
            value = swapVolumeAndBrightness,
            onValueChange = preferences.swapVolumeAndBrightness::set,
            title = { Text(stringResource(R.string.swap_the_volume_and_brightness_slider)) },
          )
          val showLoadingCircle by preferences.showLoadingCircle.collectAsState()
          SwitchPreference(
            value = showLoadingCircle,
            onValueChange = preferences.showLoadingCircle::set,
            title = { Text(stringResource(R.string.pref_player_controls_show_loading_circle)) },
          )

          PreferenceCategory(
            title = { Text(stringResource(R.string.pref_player_display)) },
          )

          val showSystemStatusBar by preferences.showSystemStatusBar.collectAsState()
          SwitchPreference(
            value = showSystemStatusBar,
            onValueChange = preferences.showSystemStatusBar::set,
            title = { Text(stringResource(R.string.pref_player_display_show_status_bar)) },
          )
          val reduceMotion by preferences.reduceMotion.collectAsState()
          SwitchPreference(
            value = reduceMotion,
            onValueChange = preferences.reduceMotion::set,
            title = { Text(stringResource(R.string.pref_player_display_reduce_player_animation)) },
          )
          val playerTimeToDisappear by preferences.playerTimeToDisappear.collectAsState()
          ListPreference(
            value = playerTimeToDisappear,
            onValueChange = preferences.playerTimeToDisappear::set,
            values = listOf(500, 1000, 1500, 2000, 2500, 3000, 3500, 4000, 4500, 5000),
            valueToText = { AnnotatedString("$it ms") },
            title = { Text(text = stringResource(R.string.pref_player_display_hide_player_control_time)) },
            summary = { Text(text = "$playerTimeToDisappear ms") },
          )
          val panelTransparency by preferences.panelTransparency.collectAsState()
          SliderPreference(
            value = panelTransparency,
            onValueChange = { preferences.panelTransparency.set(it) },
            title = { Text(stringResource(R.string.pref_player_display_panel_opacity)) },
            valueRange = 0f..1f,
            summary = {
              Text(
                text = stringResource(
                  id = R.string.pref_player_display_panel_transparency_summary,
                  panelTransparency.times(100).toInt(),
                ),
              )
            },
            onSliderValueChange = { preferences.panelTransparency.set(it) },
            sliderValue = panelTransparency,
          )
        }
      }
    }
  }
}
