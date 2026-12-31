package org.thoughtcrime.securesms.glass

import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
import kotlin.math.roundToInt

private val BUTTON_SIZE = 48.dp
private val BUTTON_SPACING = 8.dp

private val SEARCH_OPEN_SPRING = spring<Float>(
  dampingRatio = Spring.DampingRatioNoBouncy,
  stiffness = 700f
)

private val SEARCH_CLOSE_SPRING = spring<Float>(
  dampingRatio = Spring.DampingRatioNoBouncy,
  stiffness = 750f
)

/** Fork only: the large title with round glass buttons. The search button grows into the search field. */
@Composable
fun GlassToolbar(
  state: MainToolbarState,
  callback: MainToolbarCallback
) {
  val isSearching = state.mode == MainToolbarMode.SEARCH
  val progress = remember { Animatable(if (isSearching) 1f else 0f) }
  var showSearchContent by remember { mutableStateOf(isSearching) }
  var hideTitleRow by remember { mutableStateOf(isSearching) }
  val focusRequester = remember { FocusRequester() }
  val focusManager = LocalFocusManager.current

  LaunchedEffect(isSearching) {
    if (isSearching) {
      showSearchContent = true
      progress.animateTo(1f, SEARCH_OPEN_SPRING)
      hideTitleRow = true
      focusRequester.requestFocus()
    } else {
      hideTitleRow = false
      focusManager.clearFocus()
      progress.animateTo(0f, SEARCH_CLOSE_SPRING)
      showSearchContent = false
    }
  }

  BoxWithConstraints(
    contentAlignment = Alignment.CenterStart,
    modifier = Modifier
      .fillMaxWidth()
      .windowInsetsPadding(WindowInsets.statusBarsCompat)
      .padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 10.dp)
      .height(BUTTON_SIZE)
  ) {
    val density = LocalDensity.current
    val maxWidthPx = with(density) { maxWidth.toPx() }
    val buttonPx = with(density) { BUTTON_SIZE.toPx() }

    if (!hideTitleRow) {
      TitleRow(
        state = state,
        callback = callback,
        enabled = !isSearching,
        modifier = Modifier
          .padding(end = BUTTON_SIZE + BUTTON_SPACING)
          .graphicsLayer {
            val p = progress.value
            alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
            translationX = -p * 14.dp.toPx()
          }
      )
    }

    SearchPillOverlay(
      state = state,
      callback = callback,
      isSearching = isSearching,
      showSearchContent = showSearchContent,
      progressProvider = { progress.value },
      maxWidthPx = maxWidthPx,
      buttonPx = buttonPx,
      focusRequester = focusRequester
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

/**
 * Draws the growing glass search pill and glides the leading icon + input together inside the pill clip,
 * strictly in Draw/Placement/GraphicsLayer phases so nothing ever collides or recomposes per frame.
 */
@Composable
private fun SearchPillOverlay(
  state: MainToolbarState,
  callback: MainToolbarCallback,
  isSearching: Boolean,
  showSearchContent: Boolean,
  progressProvider: () -> Float,
  maxWidthPx: Float,
  buttonPx: Float,
  focusRequester: FocusRequester
) {
  val context = LocalContext.current
  val style = GlassOptionsStore.get(context)
  val glass = remember(context, LocalConfiguration.current, style) { FrostedGlass(context, style) }
  val pillRect = remember { RectF() }
  val composePath = remember { Path() }

  val ink = colorResource(R.color.glass_ink)
  val dim = colorResource(R.color.glass_dim)

  Box(
    modifier = Modifier
      .fillMaxSize()
      .drawWithContent {
        val p = progressProvider()
        val left = ((size.width - buttonPx) * (1f - p)).coerceAtLeast(0f)
        val radius = size.height / 2f
        pillRect.set(left, 0f, size.width, size.height)
        val androidPath = composePath.asAndroidPath()
        androidPath.rewind()
        androidPath.addRoundRect(pillRect, radius, radius, AndroidPath.Direction.CW)

        val canvas = drawContext.canvas.nativeCanvas
        glass.drawShadow(canvas, pillRect, radius, androidPath)
        glass.drawWithoutBlur(canvas, pillRect, radius, solid = false)

        clipPath(composePath) {
          this@drawWithContent.drawContent()
        }
      }
  ) {
    // Full-width search input riding strictly inside the pill (shifted with the pill's left edge so
    // it never crosses the gliding arrow, and clipped cleanly inside the rounded pill bounds).
    if (showSearchContent) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .fillMaxSize()
          .padding(start = BUTTON_SIZE)
          .graphicsLayer {
            val p = progressProvider()
            val travel = (maxWidthPx - buttonPx).coerceAtLeast(0f)
            translationX = travel * (1f - p)
            alpha = ((p - 0.50f) / 0.50f).coerceIn(0f, 1f)
          }
      ) {
        Box(
          contentAlignment = Alignment.CenterStart,
          modifier = Modifier.weight(1f)
        ) {
          val textStyle = TextStyle(
            color = ink,
            fontFamily = GlassSans,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
          )

          if (state.searchQuery.isEmpty()) {
            Text(
              text = stringResource(state.searchHint),
              style = textStyle,
              color = dim,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          BasicTextField(
            value = state.searchQuery,
            onValueChange = callback::onSearchQueryUpdated,
            singleLine = true,
            textStyle = textStyle,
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
      }
    }

    // Gliding leading icon locked to the left cap of the growing pill.
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .offset {
          val travel = (maxWidthPx - buttonPx).coerceAtLeast(0f)
          IntOffset((travel * (1f - progressProvider())).roundToInt(), 0)
        }
        .size(BUTTON_SIZE)
        .clip(CircleShape)
        .clickable(
          role = Role.Button,
          onClickLabel = stringResource(
            if (isSearching) R.string.MainToolbar__close_search_content_description else R.string.conversation_list_search_description
          ),
          onClick = if (isSearching) callback::onCloseSearchClick else callback::onSearchClick
        )
    ) {
      Icon(
        imageVector = ImageVector.vectorResource(R.drawable.glass_search_24),
        contentDescription = null,
        tint = ink,
        modifier = Modifier.graphicsLayer {
          val p = progressProvider()
          alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
          rotationZ = p * 45f
          val s = (1f - p * 0.25f).coerceAtLeast(0.75f)
          scaleX = s
          scaleY = s
        }
      )

      Icon(
        imageVector = SignalIcons.ArrowStart.imageVector,
        contentDescription = null,
        tint = ink,
        modifier = Modifier.graphicsLayer {
          val a = ((progressProvider() - 0.35f) / 0.65f).coerceIn(0f, 1f)
          alpha = a
          rotationZ = (1f - a) * -45f
          val s = 0.78f + a * 0.22f
          scaleX = s
          scaleY = s
        }
      )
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
