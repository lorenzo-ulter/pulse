package org.thoughtcrime.securesms.glass

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import org.signal.core.ui.compose.DropdownMenus
import org.signal.core.ui.compose.IconButtons
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.Tooltips
import org.signal.core.ui.compose.statusBarsCompat
import org.signal.core.ui.compose.theme.GlassSans
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.main.CallDropdownItems
import org.thoughtcrime.securesms.main.ChatDropdownItems
import org.thoughtcrime.securesms.main.HeadsUpIndicator
import org.thoughtcrime.securesms.main.MainListRoute
import org.thoughtcrime.securesms.main.MainToolbarCallback
import org.thoughtcrime.securesms.main.MainToolbarMode
import org.thoughtcrime.securesms.main.MainToolbarState
import org.thoughtcrime.securesms.main.NotificationProfileAction
import org.thoughtcrime.securesms.main.ProxyAction
import org.thoughtcrime.securesms.main.StoryDropDownItems

private val BUTTON_SIZE = 48.dp
private val BUTTON_SPACING = 8.dp

/** Fork only: the large title with round glass buttons. The search button grows into the search field. */
@Composable
fun GlassToolbar(
  state: MainToolbarState,
  callback: MainToolbarCallback
) {
  val isSearching = state.mode == MainToolbarMode.SEARCH
  val searchProgress by animateFloatAsState(if (isSearching) 1f else 0f, tween(durationMillis = 300, easing = FastOutSlowInEasing))

  BoxWithConstraints(
    contentAlignment = Alignment.CenterEnd,
    modifier = Modifier
      .fillMaxWidth()
      .windowInsetsPadding(WindowInsets.statusBarsCompat)
      .padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 10.dp)
      .height(BUTTON_SIZE)
  ) {
    if (searchProgress < 1f) {
      TitleRow(
        state = state,
        callback = callback,
        enabled = !isSearching,
        modifier = Modifier
          .alpha((1f - searchProgress * 2f).coerceAtLeast(0f))
          .padding(end = BUTTON_SIZE + BUTTON_SPACING)
      )
    }

    SearchField(
      state = state,
      callback = callback,
      isSearching = isSearching,
      modifier = Modifier.width(lerp(BUTTON_SIZE, maxWidth, searchProgress))
    )
  }
}

@Composable
private fun TitleRow(
  state: MainToolbarState,
  callback: MainToolbarCallback,
  enabled: Boolean,
  modifier: Modifier = Modifier
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier.fillMaxWidth()
  ) {
    Text(
      text = stringResource(state.destination.label),
      color = colorResource(R.color.glass_ink),
      fontFamily = GlassSans,
      fontWeight = FontWeight.SemiBold,
      fontSize = 34.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier
        .weight(1f)
        .semantics { heading() }
    )

    NotificationProfileAction(state, callback)
    ProxyAction(state, callback)

    if (state.destination == MainListRoute.Stories && SignalStore.labs.storyArchive) {
      IconButtons.IconButton(onClick = callback::onStoryArchiveClick) {
        Icon(
          imageVector = ImageVector.vectorResource(R.drawable.symbol_story_archive_24),
          contentDescription = stringResource(R.string.StoryArchive__story_archive)
        )
      }
    }

    MenuButton(state, callback, enabled)
  }
}

/** The user's own picture, which opens the menu (settings included). */
@Composable
private fun MenuButton(
  state: MainToolbarState,
  callback: MainToolbarCallback,
  enabled: Boolean
) {
  val controller = remember { DropdownMenus.MenuController() }
  val dismiss = remember(controller) { { controller.hide() } }

  Tooltips.Popup(
    onDismiss = callback::onNotificationProfileTooltipDismissed,
    isTooltipVisible = state.showNotificationProfilesTooltip,
    position = Tooltips.Position.Below,
    tooltipContent = {
      Text(text = stringResource(R.string.ConversationListFragment__turn_your_notification_profile_on_or_off_here))
    },
    anchorContent = {
      Box {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(BUTTON_SIZE)
            .glassPane(CircleShape)
            .clickable(
              enabled = enabled,
              role = Role.Button,
              onClickLabel = stringResource(R.string.MainToolbar__more_options_content_description),
              onClick = { controller.show() }
            )
        ) {
          AvatarImage(
            recipient = state.self,
            contentDescription = stringResource(R.string.MainToolbar__more_options_content_description),
            modifier = Modifier
              .size(36.dp)
              .clip(CircleShape)
          )
        }

        HeadsUpIndicator(state = state, modifier = Modifier.align(Alignment.TopEnd))
      }
    }
  )

  DropdownMenus.Menu(controller = controller, offsetY = 8.dp) {
    when (state.destination) {
      MainListRoute.Archive -> Unit
      MainListRoute.Chats -> ChatDropdownItems(state, callback, dismiss)
      MainListRoute.Calls -> CallDropdownItems(state.callFilter, callback, dismiss)
      MainListRoute.Stories -> {
        StoryDropDownItems(callback, dismiss)
        // Signal has settings behind the picture here, which now opens this menu.
        DropdownMenus.Item(
          leadingIconResId = org.signal.core.ui.R.drawable.symbol_settings_android_24,
          text = { Text(text = stringResource(R.string.text_secure_normal__menu_settings)) },
          onClick = {
            callback.onSettingsClick()
            dismiss()
          }
        )
      }
    }
  }
}

@Composable
private fun SearchField(
  state: MainToolbarState,
  callback: MainToolbarCallback,
  isSearching: Boolean,
  modifier: Modifier = Modifier
) {
  val focusRequester = remember { FocusRequester() }
  val ink = colorResource(R.color.glass_ink)

  Row(
    horizontalArrangement = Arrangement.Start,
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
      .height(BUTTON_SIZE)
      .glassPane(CircleShape)
  ) {
    RoundIcon(
      icon = if (isSearching) SignalIcons.ArrowStart.imageVector else ImageVector.vectorResource(R.drawable.glass_search_24),
      description = stringResource(if (isSearching) R.string.MainToolbar__close_search_content_description else R.string.conversation_list_search_description),
      onClick = if (isSearching) callback::onCloseSearchClick else callback::onSearchClick
    )

    if (isSearching) {
      Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier.weight(1f)
      ) {
        val style = TextStyle(color = ink, fontFamily = GlassSans, fontSize = 16.sp)

        if (state.searchQuery.isEmpty()) {
          Text(
            text = stringResource(state.searchHint),
            style = style,
            color = colorResource(R.color.glass_dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }

        BasicTextField(
          value = state.searchQuery,
          onValueChange = callback::onSearchQueryUpdated,
          singleLine = true,
          textStyle = style,
          cursorBrush = SolidColor(ink),
          modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
        )
      }

      if (SignalStore.labs.betterSearch) {
        Box {
          RoundIcon(
            icon = ImageVector.vectorResource(R.drawable.symbol_filter_24),
            description = stringResource(R.string.MainToolbar__search_filter_content_description),
            onClick = callback::onSearchFilterClick
          )

          if (state.hasActiveSearchFilter) {
            Box(
              Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 8.dp)
                .size(8.dp)
                .background(colorResource(R.color.glass_solid), CircleShape)
            )
          }
        }
      }

      if (state.searchQuery.isNotEmpty()) {
        RoundIcon(
          icon = ImageVector.vectorResource(R.drawable.ic_x_20),
          description = stringResource(R.string.MainToolbar__clear_search_content_description),
          onClick = { callback.onSearchQueryUpdated("") }
        )
      }

      LaunchedEffect(Unit) {
        focusRequester.requestFocus()
      }
    }
  }
}

@Composable
private fun RoundIcon(
  icon: ImageVector,
  description: String,
  onClick: () -> Unit
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(BUTTON_SIZE)
      .clip(CircleShape)
      .clickable(role = Role.Button, onClick = onClick)
  ) {
    Icon(
      imageVector = icon,
      contentDescription = description,
      tint = colorResource(R.color.glass_ink)
    )
  }
}
