/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.updates

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.signal.appsettings.routes.AppSettingsNavigationEvent
import org.signal.appsettings.routes.navigateBack
import org.signal.appsettings.updates.AppUpdatesSettingsEvent
import org.signal.appsettings.updates.AppUpdatesSettingsState
import org.signal.core.ui.compose.EventDrivenViewModel
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.apkupdate.ApkUpdateInstaller
import org.thoughtcrime.securesms.apkupdate.ApkUpdateStatus
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.ApkUpdateJob
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.util.Environment
import kotlin.time.Duration.Companion.milliseconds

class AppUpdatesSettingsViewModel(
  private val parentEventEmitter: (AppSettingsNavigationEvent) -> Unit,
  // Fork: Signal's updater never installs by itself, whatever this switch says, so Pulse does not show it.
  private val isAutoUpdateSupported: Boolean = Build.VERSION.SDK_INT >= 31 && !Environment.IS_PULSE
) : EventDrivenViewModel<AppUpdatesSettingsEvent>(TAG) {

  companion object {
    private val TAG = Log.tag(AppUpdatesSettingsViewModel::class)
  }

  private val _state = MutableStateFlow(readState())

  val state: StateFlow<AppUpdatesSettingsState> = _state.asStateFlow()

  override suspend fun processEvent(event: AppUpdatesSettingsEvent) {
    when (event) {
      AppUpdatesSettingsEvent.ScreenResumed -> refresh()

      AppUpdatesSettingsEvent.NavigateBackClicked -> parentEventEmitter.navigateBack()

      is AppUpdatesSettingsEvent.AutoUpdateToggled -> {
        SignalStore.apkUpdate.autoUpdate = event.enabled
        refresh()
      }

      AppUpdatesSettingsEvent.CheckForUpdatesClicked -> {
        ApkUpdateStatus.onCheckStarted()
        AppDependencies.jobManager.add(ApkUpdateJob())
      }

      AppUpdatesSettingsEvent.InstallClicked -> {
        ApkUpdateStatus.onInstallStarted()
        withContext(Dispatchers.IO) {
          ApkUpdateInstaller.installOrPromptForInstall(AppDependencies.application, SignalStore.apkUpdate.downloadId, userInitiated = true)
        }
      }
    }
  }

  /** Fork: keeps the state up to date with the check and the download, which are not on this screen, until it is cancelled. */
  suspend fun watchStatus() {
    val installedVersion = ApkUpdateStatus.installedVersion(AppDependencies.application)
    while (true) {
      val status = withContext(Dispatchers.IO) { ApkUpdateStatus.read(AppDependencies.application) }
      _state.update { it.copy(installedVersion = installedVersion, status = status, lastCheckedTime = SignalStore.apkUpdate.lastSuccessfulCheck.milliseconds) }
      delay(500.milliseconds)
    }
  }

  private fun refresh() {
    _state.update { readState().copy(installedVersion = it.installedVersion, status = it.status) }
  }

  private fun readState(): AppUpdatesSettingsState {
    return AppUpdatesSettingsState(
      lastCheckedTime = SignalStore.apkUpdate.lastSuccessfulCheck.milliseconds,
      autoUpdateEnabled = SignalStore.apkUpdate.autoUpdate,
      isAutoUpdateSupported = isAutoUpdateSupported
    )
  }
}
