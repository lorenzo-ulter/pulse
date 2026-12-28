/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.updates

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.signal.appsettings.AppSettingsLazyColumn
import org.signal.appsettings.R
import org.signal.appsettings.updates.AppUpdatesSettingsState.Status
import org.signal.core.ui.compose.Buttons
import org.signal.core.ui.compose.DayNightPreviews
import org.signal.core.ui.compose.Rows
import org.signal.core.ui.compose.Scaffolds
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.SignalPreviewWrapper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@VisibleForTesting
object AppUpdatesSettingsTestTags {
  const val SCROLLER = "scroller"
  const val ROW_AUTO_UPDATE = "row-auto-update"
  const val ROW_CHECK_FOR_UPDATES = "row-check-for-updates"
  const val STATUS = "status"
  const val BUTTON_INSTALL = "button-install"
}

/**
 * Settings around app updates. Only shown for builds that manage their own app updates.
 */
@Composable
fun AppUpdatesSettingsScreen(
  state: AppUpdatesSettingsState,
  onEvent: (AppUpdatesSettingsEvent) -> Unit,
  modifier: Modifier = Modifier
) {
  LifecycleResumeEffect(Unit) {
    onEvent(AppUpdatesSettingsEvent.ScreenResumed)
    onPauseOrDispose {}
  }

  Scaffolds.Settings(
    title = stringResource(R.string.preferences_app_updates__title),
    onNavigationClick = { onEvent(AppUpdatesSettingsEvent.NavigateBackClicked) },
    navigationIcon = SignalIcons.ArrowStart.imageVector,
    modifier = modifier,
    expandableTitle = true
  ) { paddingValues ->
    AppSettingsLazyColumn(
      scaffoldPadding = paddingValues,
      modifier = Modifier.testTag(AppUpdatesSettingsTestTags.SCROLLER)
    ) {
      state.installedVersion?.let { version ->
        item {
          Rows.TextRow(
            text = "Installed version",
            label = version
          )
        }
      }

      if (state.isAutoUpdateSupported) {
        item {
          Rows.ToggleRow(
            checked = state.autoUpdateEnabled,
            text = "Automatic updates",
            label = "Automatically download and install app updates",
            onCheckChanged = { onEvent(AppUpdatesSettingsEvent.AutoUpdateToggled(it)) },
            modifier = Modifier.testTag(AppUpdatesSettingsTestTags.ROW_AUTO_UPDATE)
          )
        }
      }

      item {
        Rows.TextRow(
          text = "Check for updates",
          label = "Last checked on: ${rememberLastSuccessfulUpdateString(state.lastCheckedTime)}",
          onClick = { onEvent(AppUpdatesSettingsEvent.CheckForUpdatesClicked) },
          modifier = Modifier.testTag(AppUpdatesSettingsTestTags.ROW_CHECK_FOR_UPDATES)
        )
      }

      if (state.status != Status.None) {
        item {
          UpdateStatus(
            status = state.status,
            onInstallClick = { onEvent(AppUpdatesSettingsEvent.InstallClicked) }
          )
        }
      }
    }
  }
}

/** Fork: what came of the check, up to the button that installs the update. */
@Composable
private fun UpdateStatus(
  status: Status,
  onInstallClick: () -> Unit
) {
  Column(
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 24.dp, vertical = 16.dp)
      .testTag(AppUpdatesSettingsTestTags.STATUS)
  ) {
    Text(
      text = when (status) {
        Status.None -> ""
        Status.Checking -> "Checking…"
        Status.UpToDate -> "You have the latest version."
        Status.CheckFailed -> "Could not check for updates. Check your connection and try again."
        Status.WaitingForWifi -> "There is an update. It will download once you are on Wi-Fi."
        Status.DownloadPaused -> "The download is paused. Check for updates to start it again."
        is Status.Downloading -> "Downloading the update, ${status.percent}%"
        Status.DownloadFailed -> "The download failed. Check for updates to try again."
        is Status.ReadyToInstall -> "${status.version} is ready to install."
        Status.Installing -> "Installing…"
      },
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    when (status) {
      is Status.Downloading -> LinearProgressIndicator(progress = { status.percent / 100f }, modifier = Modifier.fillMaxWidth())
      Status.Checking, Status.Installing -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      is Status.ReadyToInstall -> {
        Buttons.LargeTonal(
          onClick = onInstallClick,
          modifier = Modifier.testTag(AppUpdatesSettingsTestTags.BUTTON_INSTALL)
        ) {
          Text(text = "Install update")
        }
      }
      else -> Unit
    }
  }
}

@Composable
private fun rememberLastSuccessfulUpdateString(lastUpdateTime: Duration): String {
  return remember(lastUpdateTime) {
    if (lastUpdateTime > Duration.ZERO) {
      val dateFormat = SimpleDateFormat("MMMM dd, yyyy 'at' h:mma", Locale.US)
      dateFormat.format(Date(lastUpdateTime.inWholeMilliseconds))
    } else {
      "Never"
    }
  }
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun AppUpdatesSettingsScreenPreview() {
  AppUpdatesSettingsScreen(
    state = AppUpdatesSettingsState(
      lastCheckedTime = System.currentTimeMillis().milliseconds,
      autoUpdateEnabled = true,
      isAutoUpdateSupported = true
    ),
    onEvent = {}
  )
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun AppUpdatesSettingsScreenNeverCheckedPreview() {
  AppUpdatesSettingsScreen(
    state = AppUpdatesSettingsState(),
    onEvent = {}
  )
}
