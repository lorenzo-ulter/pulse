package org.thoughtcrime.securesms.conversation.v2.keyboard

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bumptech.glide.load.engine.DiskCacheStrategy
import org.signal.core.models.media.Media
import org.signal.core.ui.compose.keyboard.KeyboardSheetDragRegion
import org.signal.core.ui.compose.navigationBarsCompat
import org.signal.core.ui.compose.theme.GlassSans
import org.signal.core.ui.util.StorageUtil
import org.signal.glide.compose.GlideImage
import org.signal.glide.compose.GlideImageScaleType
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.conversation.AttachmentKeyboardButton
import org.thoughtcrime.securesms.glass.GlassBackdrop
import org.thoughtcrime.securesms.glass.glassBackdrop
import org.thoughtcrime.securesms.glass.glassPane
import org.thoughtcrime.securesms.glass.glassScene
import org.thoughtcrime.securesms.glass.rememberGlassBackdrop
import org.thoughtcrime.securesms.util.MediaUtil
import java.util.concurrent.TimeUnit
import org.signal.core.ui.R as CoreUiR

private enum class AttachmentSheetTab {
  GALLERY,
  MORE
}

private const val MEDIA_COLUMNS = 3
private const val TAB_ANIMATION_MS = 180
private val SHEET_CORNER_RADIUS = 28.dp
private val HEADER_HEIGHT = 64.dp
private val FLOATING_PILL_HEIGHT = 62.dp
private val GRID_GUTTER = 2.5.dp
private val GRID_HORIZONTAL_PADDING = 6.dp

/**
 * Fork only: Telegram-inspired frosted glass attachment bottom sheet with an edge-to-edge
 * expandable media grid and a live-blurred floating 4-option pill (Gallery, Camera, File, More).
 */
@Composable
fun AttachmentSheet(
  media: List<Media>,
  hasLoadedMedia: Boolean,
  permissionRevision: Int,
  isPaymentsAvailable: Boolean,
  onMediaSelected: (List<Media>) -> Unit,
  onButtonClicked: (AttachmentKeyboardButton) -> Unit,
  onRequestPermissions: () -> Unit,
  onSelectMorePhotos: () -> Unit,
  onOpenAppSettings: () -> Unit,
  onSheetOpened: () -> Unit,
  modifier: Modifier = Modifier
) {
  LaunchedEffect(Unit) {
    onSheetOpened()
  }

  val backdrop = rememberGlassBackdrop()
  var activeTab by remember { mutableStateOf(AttachmentSheetTab.GALLERY) }
  val selectedMedia = remember { mutableStateListOf<Media>() }
  var showManageOptions by remember { mutableStateOf(false) }

  val surfaceColor = colorResource(R.color.glass_pane_no_blur)
  val borderColor = colorResource(R.color.glass_line)
  val navBarBottom = WindowInsets.navigationBarsCompat.asPaddingValues().calculateBottomPadding()
  val canReadAny = remember(permissionRevision) { StorageUtil.canReadAnyFromMediaStore() }
  val canOnlyReadSelected = remember(permissionRevision) { StorageUtil.canOnlyReadSelectedMediaStore() }

  Box(
    modifier = modifier
      .fillMaxSize()
      .glassScene()
  ) {
    // Backdrop layer: sheet background + scrolling grid live here so the floating glass pill blurs them cleanly.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .glassBackdrop(backdrop, topFade = 0.dp)
        .background(surfaceColor)
    ) {
      AnimatedContent(
        targetState = activeTab,
        transitionSpec = {
          fadeIn(tween(TAB_ANIMATION_MS)) togetherWith fadeOut(tween(120))
        },
        label = "attachment_sheet_tab",
        modifier = Modifier.fillMaxSize()
      ) { tab ->
        when (tab) {
          AttachmentSheetTab.GALLERY -> {
            GalleryContent(
              media = media,
              hasLoadedMedia = hasLoadedMedia,
              canReadAny = canReadAny,
              canOnlyReadSelected = canOnlyReadSelected,
              selectedMedia = selectedMedia,
              bottomClearance = FLOATING_PILL_HEIGHT + navBarBottom + 32.dp,
              onMediaTap = { item ->
                if (selectedMedia.isEmpty()) {
                  onMediaSelected(listOf(item))
                } else {
                  toggleSelection(selectedMedia, item)
                }
              },
              onMediaToggleSelect = { item ->
                toggleSelection(selectedMedia, item)
              },
              onRequestPermissions = onRequestPermissions,
              onSelectMorePhotos = onSelectMorePhotos
            )
          }

          AttachmentSheetTab.MORE -> {
            MoreActionsGrid(
              isPaymentsAvailable = isPaymentsAvailable,
              bottomClearance = FLOATING_PILL_HEIGHT + navBarBottom + 32.dp,
              onActionClick = onButtonClicked
            )
          }
        }
      }
    }

    // Top overlay header (handle + title + All media / Manage / Clear chip). Part of dragRegion for smooth expand/dismiss.
    KeyboardSheetDragRegion(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
    ) {
      AttachmentSheetHeader(
        activeTab = activeTab,
        selectedCount = selectedMedia.size,
        surfaceColor = surfaceColor,
        showManageChip = activeTab == AttachmentSheetTab.GALLERY && canOnlyReadSelected && media.isNotEmpty(),
        showManageOptions = showManageOptions,
        onToggleManageOptions = { showManageOptions = !showManageOptions },
        onSelectMorePhotos = {
          showManageOptions = false
          onSelectMorePhotos()
        },
        onOpenAppSettings = {
          showManageOptions = false
          onOpenAppSettings()
        },
        onClearSelection = { selectedMedia.clear() },
        onAllAlbumsClick = { onButtonClicked(AttachmentKeyboardButton.GALLERY) },
        modifier = Modifier.fillMaxWidth()
      )
    }

    // Subtle ColorOS top contour rim tracing only the rounded top edge of the sheet.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .drawBehind {
          val strokePx = 1.dp.toPx()
          val cornerPx = SHEET_CORNER_RADIUS.toPx()
          drawRoundRect(
            brush = Brush.verticalGradient(
              0f to borderColor,
              0.08f to borderColor.copy(alpha = 0.25f),
              0.16f to Color.Transparent
            ),
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(size.width - strokePx, size.height + cornerPx),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
          )
        }
    )

    // Bottom floating frosted glass pill (4 options: Gallery, Camera, File, More) + animated Send button when multi-selecting.
    AttachmentFloatingDock(
      activeTab = activeTab,
      selectedCount = selectedMedia.size,
      backdrop = backdrop,
      onGalleryClick = {
        showManageOptions = false
        if (activeTab == AttachmentSheetTab.GALLERY) {
          onButtonClicked(AttachmentKeyboardButton.GALLERY)
        } else {
          activeTab = AttachmentSheetTab.GALLERY
        }
      },
      onCameraClick = {
        showManageOptions = false
        onButtonClicked(AttachmentKeyboardButton.CAMERA)
      },
      onFileClick = {
        showManageOptions = false
        onButtonClicked(AttachmentKeyboardButton.FILE)
      },
      onMoreClick = {
        showManageOptions = false
        activeTab = if (activeTab == AttachmentSheetTab.MORE) AttachmentSheetTab.GALLERY else AttachmentSheetTab.MORE
      },
      onSendSelected = {
        if (selectedMedia.isNotEmpty()) {
          onMediaSelected(selectedMedia.toList())
        }
      },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .padding(start = 16.dp, end = 16.dp, bottom = navBarBottom + 14.dp)
    )
  }
}

private fun toggleSelection(selectedMedia: MutableList<Media>, item: Media) {
  val existingIndex = selectedMedia.indexOfFirst { it.uri == item.uri }
  if (existingIndex >= 0) {
    selectedMedia.removeAt(existingIndex)
  } else {
    selectedMedia.add(item)
  }
}

@Composable
private fun AttachmentSheetHeader(
  activeTab: AttachmentSheetTab,
  selectedCount: Int,
  surfaceColor: Color,
  showManageChip: Boolean,
  showManageOptions: Boolean,
  onToggleManageOptions: () -> Unit,
  onSelectMorePhotos: () -> Unit,
  onOpenAppSettings: () -> Unit,
  onClearSelection: () -> Unit,
  onAllAlbumsClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val ink = colorResource(R.color.glass_ink)
  val dim = colorResource(R.color.glass_dim)
  val chipColor = colorResource(R.color.glass_chip)

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier
      .background(
        Brush.verticalGradient(
          0f to surfaceColor,
          0.78f to surfaceColor.copy(alpha = 0.94f),
          1f to surfaceColor.copy(alpha = 0f)
        )
      )
      .padding(bottom = 10.dp)
  ) {
    // Sleek drag handle
    Box(
      modifier = Modifier
        .padding(top = 10.dp, bottom = 6.dp)
        .size(width = 38.dp, height = 4.dp)
        .clip(CircleShape)
        .background(dim.copy(alpha = 0.35f))
    )

    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .height(38.dp)
        .padding(horizontal = 16.dp)
    ) {
      val title = when {
        selectedCount > 0 -> "$selectedCount"
        activeTab == AttachmentSheetTab.GALLERY -> stringResource(R.string.AttachmentKeyboard_gallery)
        else -> stringResource(R.string.SignalBottomActionBar_more)
      }

      Text(
        text = title,
        color = ink,
        fontFamily = GlassSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )

      Spacer(modifier = Modifier.weight(1f))

      if (selectedCount > 0) {
        HeaderChip(
          label = stringResource(R.string.SearchFilterBottomSheet__clear),
          background = chipColor,
          textColor = ink,
          onClick = onClearSelection
        )
      } else if (activeTab == AttachmentSheetTab.GALLERY) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (showManageChip) {
            HeaderChip(
              label = stringResource(R.string.AttachmentKeyboard_manage),
              background = chipColor,
              textColor = ink,
              onClick = onToggleManageOptions
            )
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
              .clip(CircleShape)
              .background(chipColor)
              .clickable(role = Role.Button, onClick = onAllAlbumsClick)
              .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
          ) {
            Text(
              text = stringResource(R.string.MediaRepository_all_media),
              color = ink,
              fontFamily = GlassSans,
              fontWeight = FontWeight.Medium,
              fontSize = 13.sp,
              maxLines = 1
            )
            Icon(
              imageVector = ImageVector.vectorResource(R.drawable.symbol_chevron_right_compact_bold_16),
              contentDescription = null,
              tint = dim,
              modifier = Modifier.size(14.dp)
            )
          }
        }
      }
    }

    AnimatedVisibility(visible = showManageOptions && showManageChip) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp)
      ) {
        HeaderChip(
          label = stringResource(R.string.AttachmentKeyboard_select_more_photos),
          background = chipColor,
          textColor = ink,
          onClick = onSelectMorePhotos
        )
        HeaderChip(
          label = stringResource(R.string.AttachmentKeyboard_go_to_settings),
          background = chipColor,
          textColor = ink,
          onClick = onOpenAppSettings
        )
      }
    }
  }
}

@Composable
private fun HeaderChip(
  label: String,
  background: Color,
  textColor: Color,
  onClick: () -> Unit
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .clip(CircleShape)
      .background(background)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 6.dp)
  ) {
    Text(
      text = label,
      color = textColor,
      fontFamily = GlassSans,
      fontWeight = FontWeight.Medium,
      fontSize = 13.sp,
      maxLines = 1
    )
  }
}

@Composable
private fun GalleryContent(
  media: List<Media>,
  hasLoadedMedia: Boolean,
  canReadAny: Boolean,
  canOnlyReadSelected: Boolean,
  selectedMedia: List<Media>,
  bottomClearance: Dp,
  onMediaTap: (Media) -> Unit,
  onMediaToggleSelect: (Media) -> Unit,
  onRequestPermissions: () -> Unit,
  onSelectMorePhotos: () -> Unit
) {
  when {
    !canReadAny -> {
      PermissionPrompt(
        message = stringResource(R.string.AttachmentKeyboard_Signal_needs_permission_to_show_your_photos_and_videos),
        buttonText = stringResource(R.string.AttachmentKeyboard_allow_access),
        bottomClearance = bottomClearance,
        onAction = onRequestPermissions
      )
    }

    canOnlyReadSelected && hasLoadedMedia && media.isEmpty() -> {
      PermissionPrompt(
        message = stringResource(R.string.AttachmentKeyboard_no_photos_found),
        buttonText = stringResource(R.string.AttachmentKeyboard_manage),
        bottomClearance = bottomClearance,
        onAction = onSelectMorePhotos
      )
    }

    else -> {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val tileDp = ((maxWidth - GRID_HORIZONTAL_PADDING * 2 - GRID_GUTTER * (MEDIA_COLUMNS - 1)) / MEDIA_COLUMNS)
          .coerceAtLeast(96.dp)
        val tileImageSize = remember(tileDp) { DpSize(tileDp, tileDp) }
        val placeholderColor = colorResource(R.color.glass_chip)
        val accentColor = colorResource(R.color.glass_solid)
        val onAccentColor = colorResource(R.color.glass_on_solid)

        LazyVerticalGrid(
          columns = GridCells.Fixed(MEDIA_COLUMNS),
          contentPadding = PaddingValues(
            start = GRID_HORIZONTAL_PADDING,
            end = GRID_HORIZONTAL_PADDING,
            top = HEADER_HEIGHT + 4.dp,
            bottom = bottomClearance
          ),
          horizontalArrangement = Arrangement.spacedBy(GRID_GUTTER),
          verticalArrangement = Arrangement.spacedBy(GRID_GUTTER),
          modifier = Modifier.fillMaxSize()
        ) {
          items(
            items = media,
            key = { it.uri },
            contentType = { "media_tile" }
          ) { item ->
            val selectionIndex = selectedMedia.indexOfFirst { it.uri == item.uri }
            MediaGridTile(
              media = item,
              imageSize = tileImageSize,
              selectionIndex = selectionIndex,
              placeholderColor = placeholderColor,
              accentColor = accentColor,
              onAccentColor = onAccentColor,
              onTap = { onMediaTap(item) },
              onToggleSelect = { onMediaToggleSelect(item) }
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MediaGridTile(
  media: Media,
  imageSize: DpSize,
  selectionIndex: Int,
  placeholderColor: Color,
  accentColor: Color,
  onAccentColor: Color,
  onTap: () -> Unit,
  onToggleSelect: () -> Unit
) {
  val isSelected = selectionIndex >= 0
  val scale by animateFloatAsState(
    targetValue = if (isSelected) 0.90f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
    label = "tile_scale"
  )
  val cornerRadius by animateDpAsState(
    targetValue = if (isSelected) 12.dp else 6.dp,
    animationSpec = tween(140),
    label = "tile_corner"
  )
  val isVideo = remember(media.contentType) { MediaUtil.isVideoType(media.contentType) }
  val formattedDuration = remember(media.duration) {
    if (media.duration > 0L) formatDuration(media.duration) else null
  }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .aspectRatio(1f)
      .clip(RoundedCornerShape(6.dp))
      .background(placeholderColor)
      .clickable(role = Role.Button, onClick = onTap)
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .clip(RoundedCornerShape(cornerRadius))
    ) {
      GlideImage(
        model = media.uri,
        imageSize = imageSize,
        scaleType = GlideImageScaleType.CENTER_CROP,
        contentScale = ContentScale.Crop,
        diskCacheStrategy = DiskCacheStrategy.RESOURCE,
        fadeIn = false,
        modifier = Modifier.fillMaxSize()
      )

      if (formattedDuration != null) {
        Box(
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(6.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
          Text(
            text = formattedDuration,
            color = Color.White,
            fontFamily = GlassSans,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            maxLines = 1
          )
        }
      } else if (isVideo) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(6.dp)
            .size(22.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.62f))
        ) {
          Icon(
            imageVector = ImageVector.vectorResource(R.drawable.triangle_right),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
              .size(10.dp)
              .offset(x = 1.dp)
          )
        }
      }
    }

    // Telegram-style top-right multi-select circle with generous touch target.
    Box(
      contentAlignment = Alignment.TopEnd,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .size(38.dp)
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          role = Role.Checkbox,
          onClick = onToggleSelect
        )
        .padding(7.dp)
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(20.dp)
          .clip(CircleShape)
          .background(if (isSelected) accentColor else Color.Black.copy(alpha = 0.22f))
          .border(
            width = 1.5.dp,
            color = if (isSelected) accentColor else Color.White.copy(alpha = 0.78f),
            shape = CircleShape
          )
      ) {
        if (isSelected) {
          Text(
            text = "${selectionIndex + 1}",
            color = onAccentColor,
            fontFamily = GlassSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            maxLines = 1
          )
        }
      }
    }
  }
}

@Composable
private fun PermissionPrompt(
  message: String,
  buttonText: String,
  bottomClearance: Dp,
  onAction: () -> Unit
) {
  val ink = colorResource(R.color.glass_ink)
  val dim = colorResource(R.color.glass_dim)
  val solid = colorResource(R.color.glass_solid)
  val onSolid = colorResource(R.color.glass_on_solid)

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = Modifier
      .fillMaxSize()
      .padding(start = 32.dp, end = 32.dp, top = HEADER_HEIGHT, bottom = bottomClearance)
  ) {
    Text(
      text = message,
      color = dim,
      fontFamily = GlassSans,
      fontWeight = FontWeight.Normal,
      fontSize = 15.sp,
      textAlign = TextAlign.Center
    )

    Spacer(modifier = Modifier.height(16.dp))

    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .clip(CircleShape)
        .background(solid)
        .clickable(role = Role.Button, onClick = onAction)
        .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
      Text(
        text = buttonText,
        color = onSolid,
        fontFamily = GlassSans,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp
      )
    }
  }
}

private data class MoreAttachmentAction(
  val button: AttachmentKeyboardButton,
  @StringRes val labelRes: Int,
  @DrawableRes val iconRes: Int,
  val badgeTint: Color
)

@Composable
private fun MoreActionsGrid(
  isPaymentsAvailable: Boolean,
  bottomClearance: Dp,
  onActionClick: (AttachmentKeyboardButton) -> Unit
) {
  val actions = remember(isPaymentsAvailable) {
    buildList {
      add(MoreAttachmentAction(AttachmentKeyboardButton.LOCATION, R.string.AttachmentKeyboard_location, R.drawable.symbol_location_circle_24, Color(0xFF34C759)))
      add(MoreAttachmentAction(AttachmentKeyboardButton.CONTACT, R.string.AttachmentKeyboard_contact, CoreUiR.drawable.symbol_person_circle_24, Color(0xFF3A86FF)))
      add(MoreAttachmentAction(AttachmentKeyboardButton.POLL, R.string.AttachmentKeyboard_poll, R.drawable.symbol_poll_24, Color(0xFFFF9F0A)))
      if (isPaymentsAvailable) {
        add(MoreAttachmentAction(AttachmentKeyboardButton.PAYMENT, R.string.AttachmentKeyboard_payment, CoreUiR.drawable.symbol_payment_24, Color(0xFFAF52DE)))
      }
    }
  }

  val cardColor = colorResource(R.color.glass_chip)
  val borderColor = colorResource(R.color.glass_line)
  val ink = colorResource(R.color.glass_ink)
  val columns = if (actions.size == 3) 3 else 2

  LazyVerticalGrid(
    columns = GridCells.Fixed(columns),
    contentPadding = PaddingValues(
      start = 16.dp,
      end = 16.dp,
      top = HEADER_HEIGHT + 16.dp,
      bottom = bottomClearance
    ),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    modifier = Modifier.fillMaxSize()
  ) {
    items(items = actions, key = { it.button.name }) { action ->
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
          .fillMaxWidth()
          .height(112.dp)
          .clip(RoundedCornerShape(22.dp))
          .background(cardColor)
          .border(1.dp, borderColor, RoundedCornerShape(22.dp))
          .clickable(role = Role.Button) { onActionClick(action.button) }
          .padding(12.dp)
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(action.badgeTint.copy(alpha = 0.18f))
        ) {
          Icon(
            imageVector = ImageVector.vectorResource(action.iconRes),
            contentDescription = null,
            tint = action.badgeTint,
            modifier = Modifier.size(24.dp)
          )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
          text = stringResource(action.labelRes),
          color = ink,
          fontFamily = GlassSans,
          fontWeight = FontWeight.Medium,
          fontSize = 14.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

@Composable
private fun AttachmentFloatingDock(
  activeTab: AttachmentSheetTab,
  selectedCount: Int,
  backdrop: GlassBackdrop,
  onGalleryClick: () -> Unit,
  onCameraClick: () -> Unit,
  onFileClick: () -> Unit,
  onMoreClick: () -> Unit,
  onSendSelected: () -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .weight(1f, fill = false)
        .widthIn(max = 380.dp)
        .height(FLOATING_PILL_HEIGHT)
        .glassPane(CircleShape, backdrop)
        .padding(5.dp)
    ) {
      FloatingPillOption(
        iconRes = R.drawable.symbol_album_tilt_24,
        label = stringResource(R.string.AttachmentKeyboard_gallery),
        selected = activeTab == AttachmentSheetTab.GALLERY,
        onClick = onGalleryClick,
        modifier = Modifier.weight(1f)
      )
      FloatingPillOption(
        iconRes = CoreUiR.drawable.symbol_camera_24,
        label = stringResource(R.string.MediaRepository__camera),
        selected = false,
        onClick = onCameraClick,
        modifier = Modifier.weight(1f)
      )
      FloatingPillOption(
        iconRes = R.drawable.symbol_file_24,
        label = stringResource(R.string.AttachmentKeyboard_file),
        selected = false,
        onClick = onFileClick,
        modifier = Modifier.weight(1f)
      )
      FloatingPillOption(
        iconRes = R.drawable.ic_more_horiz_24,
        label = stringResource(R.string.SignalBottomActionBar_more),
        selected = activeTab == AttachmentSheetTab.MORE,
        onClick = onMoreClick,
        modifier = Modifier.weight(1f)
      )
    }

    AnimatedVisibility(
      visible = selectedCount > 0,
      enter = scaleIn(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(140)),
      exit = scaleOut(tween(120)) + fadeOut(tween(120))
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(FLOATING_PILL_HEIGHT)
          .clip(CircleShape)
          .background(colorResource(R.color.glass_solid))
          .clickable(role = Role.Button, onClick = onSendSelected)
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center
        ) {
          Icon(
            imageVector = ImageVector.vectorResource(R.drawable.glass_send_24),
            contentDescription = stringResource(R.string.AttachmentKeyboard_gallery),
            tint = colorResource(R.color.glass_on_solid),
            modifier = Modifier.size(22.dp)
          )
          Text(
            text = "$selectedCount",
            color = colorResource(R.color.glass_on_solid),
            fontFamily = GlassSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            maxLines = 1
          )
        }
      }
    }
  }
}

@Composable
private fun FloatingPillOption(
  @DrawableRes iconRes: Int,
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val background by animateColorAsState(
    targetValue = if (selected) colorResource(R.color.glass_selected) else Color.Transparent,
    animationSpec = tween(TAB_ANIMATION_MS),
    label = "pill_bg"
  )
  val tint by animateColorAsState(
    targetValue = colorResource(if (selected) R.color.glass_ink else R.color.glass_dim),
    animationSpec = tween(TAB_ANIMATION_MS),
    label = "pill_tint"
  )

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = modifier
      .fillMaxHeight()
      .clip(CircleShape)
      .background(background)
      .clickable(role = Role.Tab, onClick = onClick)
      .padding(horizontal = 4.dp)
  ) {
    Icon(
      imageVector = ImageVector.vectorResource(iconRes),
      contentDescription = label,
      tint = tint,
      modifier = Modifier.size(21.dp)
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = label,
      color = tint,
      fontFamily = GlassSans,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      fontSize = 11.sp,
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Ellipsis
    )
  }
}

private fun formatDuration(durationMs: Long): String {
  var remaining = durationMs
  val hours = TimeUnit.MILLISECONDS.toHours(remaining)
  remaining -= TimeUnit.HOURS.toMillis(hours)
  val minutes = TimeUnit.MILLISECONDS.toMinutes(remaining)
  remaining -= TimeUnit.MINUTES.toMillis(minutes)
  val seconds = TimeUnit.MILLISECONDS.toSeconds(remaining)
  return if (hours > 0) {
    "%d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%d:%02d".format(minutes, seconds)
  }
}
