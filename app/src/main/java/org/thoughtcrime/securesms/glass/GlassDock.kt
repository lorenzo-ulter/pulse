package org.thoughtcrime.securesms.glass

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.signal.core.ui.compose.theme.GlassSans
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.main.MainFloatingActionButtonsCallback
import org.thoughtcrime.securesms.main.MainListRoute
import org.thoughtcrime.securesms.main.MainNavigationBarState
import org.signal.core.ui.R as CoreUiR

private const val TAB_ANIMATION_MS = 250

/** Fork only: the floating tab bar and the round button next to it, in place of Signal's navigation bar and buttons. */
@Composable
fun GlassDock(
  state: MainNavigationBarState,
  backdrop: GlassBackdrop,
  callback: MainFloatingActionButtonsCallback,
  onDestinationSelected: (MainListRoute) -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    modifier = modifier
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      modifier = Modifier
        .height(60.dp)
        .glassPane(CircleShape, backdrop)
        .padding(5.dp)
    ) {
      state.destinations.forEach { destination ->
        GlassTab(
          destination = destination,
          selected = state.currentListLocation == destination,
          hasNews = when (destination) {
            MainListRoute.Calls -> state.callsCount > 0
            MainListRoute.Stories -> state.storiesCount > 0
            else -> state.chatsCount > 0
          },
          onClick = { onDestinationSelected(destination) }
        )
      }
    }

    GlassMainButton(destination = state.currentListLocation, backdrop = backdrop, callback = callback)
  }
}

@Composable
private fun GlassTab(
  destination: MainListRoute,
  selected: Boolean,
  hasNews: Boolean,
  onClick: () -> Unit
) {
  val background by animateColorAsState(if (selected) colorResource(R.color.glass_selected) else Color.Transparent, tween(TAB_ANIMATION_MS))
  val ink by animateColorAsState(colorResource(if (selected) R.color.glass_ink else R.color.glass_dim), tween(TAB_ANIMATION_MS))
  val label = stringResource(destination.label)

  Row(
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .fillMaxHeight()
      .defaultMinSize(minWidth = 58.dp)
      .clip(CircleShape)
      .background(background)
      .selectable(selected = selected, role = Role.Tab, onClick = onClick)
      .padding(horizontal = 17.dp)
  ) {
    Box {
      Icon(
        imageVector = ImageVector.vectorResource(
          when (destination) {
            MainListRoute.Calls -> R.drawable.glass_call_24
            MainListRoute.Stories -> R.drawable.glass_story_24
            else -> R.drawable.glass_chat_24
          }
        ),
        contentDescription = if (selected) null else label,
        tint = ink
      )

      if (hasNews && !selected) {
        Box(
          Modifier
            .align(Alignment.TopEnd)
            .offset(x = 3.dp, y = (-2).dp)
            .size(8.dp)
            .background(colorResource(R.color.glass_solid), CircleShape)
        )
      }
    }

    AnimatedVisibility(
      visible = selected,
      enter = expandHorizontally(tween(TAB_ANIMATION_MS)) + fadeIn(tween(TAB_ANIMATION_MS)),
      exit = shrinkHorizontally(tween(TAB_ANIMATION_MS)) + fadeOut(tween(TAB_ANIMATION_MS))
    ) {
      Text(
        text = label,
        color = ink,
        fontFamily = GlassSans,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.padding(start = 8.dp)
      )
    }
  }
}

@Composable
private fun GlassMainButton(
  destination: MainListRoute,
  backdrop: GlassBackdrop,
  callback: MainFloatingActionButtonsCallback
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(60.dp)
      .glassPane(CircleShape, backdrop)
      .clickable(role = Role.Button) {
        when (destination) {
          MainListRoute.Calls -> callback.onNewCallClick()
          MainListRoute.Stories -> callback.onCameraClick(destination)
          else -> callback.onNewChatClick()
        }
      }
  ) {
    AnimatedContent(destination, label = "glass_main_button") { target ->
      val (icon, description) = when (target) {
        MainListRoute.Calls -> R.drawable.symbol_phone_plus_24 to R.string.CallLogFragment__start_a_new_call
        MainListRoute.Stories -> CoreUiR.drawable.symbol_camera_24 to R.string.conversation_list_fragment__open_camera_description
        else -> R.drawable.glass_pen_24 to R.string.conversation_list_fragment__fab_content_description
      }

      Icon(
        imageVector = ImageVector.vectorResource(icon),
        contentDescription = stringResource(description),
        tint = colorResource(R.color.glass_ink),
        modifier = Modifier.size(23.dp)
      )
    }
  }
}
