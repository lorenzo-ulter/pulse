/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2

import androidx.lifecycle.ViewModel
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.processors.BehaviorProcessor
import org.signal.core.models.database.StickerRecord
import org.thoughtcrime.securesms.stickers.StickerSearchRepository
import java.util.concurrent.TimeUnit

class StickerSuggestionsViewModel(
  private val stickerSearchRepository: StickerSearchRepository = StickerSearchRepository()
) : ViewModel() {

  private val stickerSearchProcessor = BehaviorProcessor.createDefault("")

  val stickers: Flowable<List<StickerRecord>> = stickerSearchProcessor
    .distinctUntilChanged()
    .debounce(100, TimeUnit.MILLISECONDS)
    .switchMapSingle { stickerSearchRepository.searchByEmoji(it) }
    .observeOn(AndroidSchedulers.mainThread())

  fun onInputTextUpdated(text: String) {
    stickerSearchProcessor.onNext(text)
  }
}
