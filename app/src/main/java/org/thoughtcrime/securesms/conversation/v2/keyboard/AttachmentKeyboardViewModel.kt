/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2.keyboard

import androidx.lifecycle.ViewModel
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.kotlin.plusAssign
import io.reactivex.rxjava3.kotlin.subscribeBy
import io.reactivex.rxjava3.subjects.BehaviorSubject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.signal.core.models.media.Media
import org.signal.core.models.media.MediaFolder
import org.thoughtcrime.securesms.mediasend.MediaRepository

class AttachmentKeyboardViewModel(
  private val mediaRepository: MediaRepository = MediaRepository()
) : ViewModel() {

  private val refreshRecentMedia = BehaviorSubject.createDefault(Media.ALL_MEDIA_BUCKET_ID)
  private val disposables = CompositeDisposable()

  private val _recentMedia = MutableStateFlow<List<Media>>(emptyList())
  val recentMedia: StateFlow<List<Media>> = _recentMedia.asStateFlow()

  private val _folders = MutableStateFlow<List<MediaFolder>>(emptyList())
  val folders: StateFlow<List<MediaFolder>> = _folders.asStateFlow()

  private val _selectedFolder = MutableStateFlow<MediaFolder?>(null)
  val selectedFolder: StateFlow<MediaFolder?> = _selectedFolder.asStateFlow()

  private val _hasLoadedMedia = MutableStateFlow(false)
  val hasLoadedMedia: StateFlow<Boolean> = _hasLoadedMedia.asStateFlow()

  private val _permissionRevision = MutableStateFlow(0)
  val permissionRevision: StateFlow<Int> = _permissionRevision.asStateFlow()

  private var started = false

  fun getRecentMedia(): Observable<MutableList<Media>> {
    return refreshRecentMedia
      .switchMapSingle { bucketId ->
        mediaRepository.getRecentMedia(bucketId, RECENT_MEDIA_LIMIT)
      }
      .observeOn(AndroidSchedulers.mainThread())
  }

  fun ensureLoaded() {
    if (!started) {
      started = true
      disposables += getRecentMedia().subscribeBy(
        onNext = { list ->
          _recentMedia.value = list
          _hasLoadedMedia.value = true
        },
        onError = {
          _hasLoadedMedia.value = true
        }
      )
      loadFolders()
    } else {
      refreshRecentMedia()
    }
  }

  fun selectFolder(folder: MediaFolder?) {
    _selectedFolder.value = folder
    refreshRecentMedia.onNext(folder?.bucketId ?: Media.ALL_MEDIA_BUCKET_ID)
  }

  fun refreshRecentMedia() {
    _permissionRevision.value += 1
    refreshRecentMedia.onNext(_selectedFolder.value?.bucketId ?: Media.ALL_MEDIA_BUCKET_ID)
    loadFolders()
  }

  private fun loadFolders() {
    disposables += mediaRepository.getFoldersRx()
      .observeOn(AndroidSchedulers.mainThread())
      .subscribeBy(
        onSuccess = { list -> _folders.value = list },
        onError = {}
      )
  }

  override fun onCleared() {
    super.onCleared()
    disposables.clear()
  }

  companion object {
    private const val RECENT_MEDIA_LIMIT = 240
  }
}
