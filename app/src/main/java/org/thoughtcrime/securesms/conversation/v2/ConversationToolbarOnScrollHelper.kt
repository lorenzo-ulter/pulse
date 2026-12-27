package org.thoughtcrime.securesms.conversation.v2

import android.view.View
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.util.Material3OnScrollHelper

/**
 * Scroll helper to manage the color state of the top bar and status bar.
 *
 * Fork: in a normal chat there is no bar, only pieces of glass over the messages, so both stay clear.
 *
 * @param onSetToolbarColor Receives every animated frame, for scrims drawn outside the view hierarchy.
 */
class ConversationToolbarOnScrollHelper(
  activity: FragmentActivity,
  toolbarBackgrounds: List<View>,
  onSetToolbarColor: (Int) -> Unit,
  private val releaseNotesProvider: () -> Boolean,
  lifecycleOwner: LifecycleOwner,
  private val incognito: Boolean = false
) : Material3OnScrollHelper(
  activity = activity,
  views = toolbarBackgrounds,
  onSetToolbarColor = onSetToolbarColor,
  lifecycleOwner = lifecycleOwner
) {
  override val activeColorSet: ColorSet
    get() = when {
      incognito -> ColorSet(R.color.conversation_toolbar_color_incognito)
      releaseNotesProvider() -> ColorSet(R.color.release_notes_toolbar_scrolled)
      else -> ColorSet(R.color.glass_clear)
    }

  override val inactiveColorSet: ColorSet
    get() = when {
      incognito -> ColorSet(R.color.conversation_toolbar_color_incognito)
      releaseNotesProvider() -> ColorSet(R.color.release_notes_toolbar_transparent)
      else -> ColorSet(R.color.glass_clear)
    }
}
