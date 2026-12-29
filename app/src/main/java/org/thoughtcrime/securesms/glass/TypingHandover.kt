package org.thoughtcrime.securesms.glass

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.thoughtcrime.securesms.conversation.v2.ConversationTypingIndicatorAdapter.State
import org.thoughtcrime.securesms.conversation.v2.data.ConversationMessageElement

/**
 * Fork only: takes the typing bubble away in the same moment that the message it stood for appears.
 *
 * The end of the typing and the message arrive separately, in either order. On their own, the first would move the whole
 * chat down and the second would move it up again.
 */
class TypingHandover(
  private val scope: CoroutineScope,
  private val show: (State) -> Unit
) {
  private var shown = State()
  private var waiting: State? = null
  private var timeout: Job? = null
  private var newestMessageId: Long? = null

  fun onTypingChanged(state: State) {
    timeout?.cancel()
    waiting = null

    if (state.isReplacedByIncomingMessage && shown.typists.size > state.typists.size) {
      waiting = state
      timeout = scope.launch {
        // The message may be for another place, such as an edit of an older one.
        delay(LONGEST_WAIT)
        showWaiting()
      }
    } else {
      setShown(state)
    }
  }

  /** Call right after the list got new contents, so that both changes end up in the same layout. */
  fun onMessagesChanged(newest: ConversationMessageElement?) {
    val message = newest?.conversationMessage?.messageRecord ?: return
    val isNew = newestMessageId != null && newestMessageId != message.id
    newestMessageId = message.id

    if (!isNew || message.isOutgoing) return

    if (waiting != null) {
      timeout?.cancel()
      showWaiting()
    } else if (shown.typists.any { it.id == message.fromRecipient.id }) {
      setShown(shown.copy(typists = shown.typists.filter { it.id != message.fromRecipient.id }))
    }
  }

  private fun showWaiting() {
    waiting?.let { setShown(it) }
    waiting = null
  }

  private fun setShown(state: State) {
    shown = state
    show(state)
  }

  companion object {
    private const val LONGEST_WAIT = 400L
  }
}
