package org.thoughtcrime.securesms.apkupdate

import android.app.DownloadManager
import android.content.Context
import androidx.annotation.WorkerThread
import androidx.core.content.pm.PackageInfoCompat
import org.signal.appsettings.updates.AppUpdatesSettingsState.Status
import org.signal.core.util.ServiceUtil
import org.signal.core.util.getDownloadManager
import org.signal.core.util.requireInt
import org.signal.core.util.requireLong
import org.thoughtcrime.securesms.keyvalue.SignalStore
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Fork only: where the update is at, for the screen. The work itself is done by Signal's own updater. */
object ApkUpdateStatus {

  /** The name that the updater gives the file, in the app's own folder. */
  const val FILE_NAME = "signal-update.apk"

  private val CHECK_TIMEOUT = 45.seconds.inWholeMilliseconds
  private val INSTALL_TIMEOUT = 2.minutes.inWholeMilliseconds

  private enum class Check { NONE, RUNNING, UP_TO_DATE, FAILED }

  @Volatile
  private var check = Check.NONE

  @Volatile
  private var checkStarted = 0L

  @Volatile
  private var installStarted = 0L

  /** The version in the downloaded file, by the download it belongs to, because reading it takes a moment. */
  @Volatile
  private var downloaded: Pair<Long, Version?>? = null

  private data class Version(val code: Long, val name: String)

  fun onCheckStarted() {
    checkStarted = System.currentTimeMillis()
    check = Check.RUNNING
  }

  fun onCheckFinished(isUpToDate: Boolean) {
    check = if (isUpToDate) Check.UP_TO_DATE else Check.NONE
  }

  fun onCheckFailed() {
    check = Check.FAILED
  }

  fun onInstallStarted() {
    installStarted = System.currentTimeMillis()
  }

  /** The system has answered: it is installed, it failed, or it is up to the user now. */
  fun onInstallAnswered() {
    installStarted = 0
  }

  /** The version code ends in the number of the Pulse release. */
  fun describe(versionName: String?, versionCode: Long): String = "$versionName (Pulse ${versionCode % 100})"

  fun installedVersion(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return describe(info.versionName, PackageInfoCompat.getLongVersionCode(info))
  }

  /** Whether there is a network that the update may use, which is one that does not cost anything. */
  fun canDownload(context: Context): Boolean = !ServiceUtil.getConnectivityManager(context).isActiveNetworkMetered

  @WorkerThread
  fun read(context: Context): Status {
    val now = System.currentTimeMillis()
    if (now - installStarted < INSTALL_TIMEOUT) return Status.Installing

    return readDownload(context) ?: when (check) {
      Check.NONE -> Status.None
      // Without a connection the check waits for one, and there is nothing to see of that.
      Check.RUNNING -> if (now - checkStarted < CHECK_TIMEOUT) Status.Checking else Status.CheckFailed
      Check.UP_TO_DATE -> Status.UpToDate
      Check.FAILED -> Status.CheckFailed
    }
  }

  private fun readDownload(context: Context): Status? {
    val id = SignalStore.apkUpdate.downloadId
    if (id < 0 || SignalStore.apkUpdate.digest == null) return null

    return context.getDownloadManager().query(DownloadManager.Query().setFilterById(id)).use { cursor ->
      if (!cursor.moveToFirst()) return null

      when (cursor.requireInt(DownloadManager.COLUMN_STATUS)) {
        DownloadManager.STATUS_SUCCESSFUL -> {
          val version = readVersion(context, id)
          // The file of the last update stays behind until the next one.
          val isNewer = version != null && version.code > PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
          if (isNewer) Status.ReadyToInstall(version.name) else null
        }
        DownloadManager.STATUS_FAILED -> Status.DownloadFailed
        DownloadManager.STATUS_PAUSED -> if (canDownload(context)) Status.DownloadPaused else Status.WaitingForWifi
        else -> {
          val total = cursor.requireLong(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
          val done = cursor.requireLong(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
          Status.Downloading(percent = if (total > 0) (done * 100 / total).toInt() else 0)
        }
      }
    }
  }

  private fun readVersion(context: Context, downloadId: Long): Version? {
    downloaded?.takeIf { it.first == downloadId }?.let { return it.second }

    val file = File(context.getExternalFilesDir(null), FILE_NAME)
    val version = context.packageManager.getPackageArchiveInfo(file.path, 0)?.let {
      val code = PackageInfoCompat.getLongVersionCode(it)
      Version(code, describe(it.versionName, code))
    }
    downloaded = downloadId to version
    return version
  }
}
