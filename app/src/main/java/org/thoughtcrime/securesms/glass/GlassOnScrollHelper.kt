package org.thoughtcrime.securesms.glass

import android.view.View
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.util.Material3OnScrollHelper

/** Fork only: [Material3OnScrollHelper] for bars that are always clear, because the content fades out under them. */
class GlassOnScrollHelper(
  activity: FragmentActivity,
  setChatFolderColor: (Int) -> Unit = {},
  onSetToolbarColor: (Int) -> Unit = {},
  views: List<View> = emptyList(),
  lifecycleOwner: LifecycleOwner
) : Material3OnScrollHelper(
  activity = activity,
  setChatFolderColor = setChatFolderColor,
  onSetToolbarColor = onSetToolbarColor,
  views = views,
  lifecycleOwner = lifecycleOwner
) {
  override val activeColorSet: ColorSet
    get() = ColorSet(toolbarColorRes = R.color.glass_clear, chatFolderColorRes = R.color.glass_chip)

  override val inactiveColorSet: ColorSet
    get() = ColorSet(toolbarColorRes = R.color.glass_clear, chatFolderColorRes = R.color.glass_chip)
}
