package org.thoughtcrime.securesms.conversation.v2.keyboard

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import org.signal.core.ui.compose.keyboard.LocalKeyboardSheetController
import org.signal.core.ui.compose.keyboard.LocalKeyboardSheetExpandProgress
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

private const val MEDIA_COLUMNS = 3
private val SHEET_CORNER_RADIUS = 28.dp
private val FLUSH_HANDLE_HEIGHT = 22.dp
private val EXPANDED_TOOLBAR_HEIGHT = 54.dp
private val FLOATING_PILL_HEIGHT = 62.dp
private val GRID_GUTTER = 2.5.dp
private val GRID_HORIZONTAL_PADDING = 6.dp
private val OUTER_TOP_TILE_RADIUS = 20.dp

private data class PillAttachmentOption(
  val button: AttachmentKeyboardButton,
  @StringRes val labelRes: Int,
  @DrawableRes val iconRes: Int,
  val isSelected: Boolean = false
)

/**
 * Fork only: Telegram-style frosted glass attachment sheet.
 *
 * Opens flush with a minimal drag handle so photos fill the view immediately; swiping up to full
 * height smoothly reveals the top bar (close, All media, Manage/Clear). All attachment actions live
 * directly on the live-blurred floating frosted glass pill at the bottom.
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

  val sheetController = LocalKeyboardSheetController.current
  val expandProgressProvider = LocalKeyboardSheetExpandProgress.current
  val backdrop = rememberGlassBackdrop()
  val selectedMedia = remember { mutableStateListOf<Media>() }
  var showManageOptions by remember { mutableStateOf(false) }

  // Smoothly reveals top controls only once the user swipes up past halfway toward full-screen.
  val toolbarProgress by remember(expandProgressProvider) {
    derivedStateOf {
      ((expandProgressProvider() - 0.50f) / 0.50f).coerceIn(0f, 1f)
    }
  }
  val isExpandedToolbarVisible = toolbarProgress > 0.02f || selectedMedia.isNotEmpty()
  val effectiveToolbarProgress by animateFloatAsState(
    targetValue = if (selectedMedia.isNotEmpty()) 1f else toolbarProgress,
    animationSpec = tween(140),
    label = "toolbar_progress"
  )

  val surfaceColor = colorResource(R.color.glass_pane_no_blur)
  val borderColor = colorResource(R.color.glass_line)
  val navBarBottom = WindowInsets.navigationBarsCompat.asPaddingValues().calculateBottomPadding()
  val canReadAny = remember(permissionRevision) { StorageUtil.canReadAnyFromMediaStore() }
  val canOnlyReadSelected = remember(permissionRevision) { StorageUtil.canOnlyReadSelectedMediaStore() }

  val topInset = FLUSH_HANDLE_HEIGHT + (EXPANDED_TOOLBAR_HEIGHT - FLUSH_HANDLE_HEIGHT) * effectiveToolbarProgress

  Box(
    modifier = modifier
      .fillMaxSize()
      .glassScene()
  ) {
    // Backdrop layer: sheet background + flush photo grid so the floating pill live-blurs them cleanly.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .glassBackdrop(backdrop, topFade = 0.dp)
        .background(surfaceColor)
    ) {
      GalleryContent(
        media = media,
        hasLoadedMedia = hasLoadedMedia,
        canReadAny = canReadAny,
        canOnlyReadSelected = canOnlyReadSelected,
        selectedMedia = selectedMedia,
        topClearance = topInset,
        bottomClearance = FLOATING_PILL_HEIGHT + navBarBottom + 32.dp,
        roundTopOuterCorners = effectiveToolbarProgress < 0.5f,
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

    // Top drag region: minimal centered handle when half-open; Telegram-style controls appear on swipe-up.
    KeyboardSheetDragRegion(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
    ) {
      AttachmentTopChrome(
        toolbarProgress = effectiveToolbarProgress,
        showExpandedControls = isExpandedToolbarVisible,
        selectedCount = selectedMedia.size,
        surfaceColor = surfaceColor,
        borderColor = borderColor,
        showManageChip = canOnlyReadSelected && media.isNotEmpty(),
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
        onCollapseOrClose = {
          showManageOptions = false
          if (selectedMedia.isNotEmpty()) {
            selectedMedia.clear()
          } else {
            sheetController?.collapse()
          }
        },
        modifier = Modifier.fillMaxWidth()
      )
    }

    // Subtle top contour rim tracing only the rounded top edge of the sheet.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .drawBehind {
          val strokePx = 1.dp.toPx()
          val cornerPx = SHEET_CORNER_RADIUS.toPx()
          drawRoundRect(
            brush = Brush.verticalGradient(
              0f to borderColor,
              0.06f to borderColor.copy(alpha = 0.2f),
              0.12f to Color.Transparent
            ),
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(size.width - strokePx, size.height + cornerPx),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
          )
        }
    )

    // Bottom floating frosted glass pill containing ALL attachment options directly + Send button when selecting.
    AttachmentFloatingDock(
      isPaymentsAvailable = isPaymentsAvailable,
      selectedCount = selectedMedia.size,
      backdrop = backdrop,
      onButtonClicked = { button ->
        showManageOptions = false
        onButtonClicked(button)
      },
      onSendSelected = {
        if (selectedMedia.isNotEmpty()) {
          onMediaSelected(selectedMedia.toList())
        }
      },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .padding(start = 14.dp, end = 14.dp, bottom = navBarBottom + 14.dp)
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
private fun AttachmentTopChrome(
  toolbarProgress: Float,
  showExpandedControls: Boolean,
  selectedCount: Int,
  surfaceColor: Color,
  borderColor: Color,
  showManageChip: Boolean,
  showManageOptions: Boolean,
  onToggleManageOptions: () -> Unit,
  onSelectMorePhotos: () -> Unit,
  onOpenAppSettings: () -> Unit,
  onClearSelection: () -> Unit,
  onAllAlbumsClick: () -> Unit,
  onCollapseOrClose: () -> Unit,
  modifier: Modifier = Modifier
) {
  val ink = colorResource(R.color.glass_ink)
  val dim = colorResource(R.color.glass_dim)
  val chipColor = colorResource(R.color.glass_chip)

  Box(modifier = modifier) {
    // Minimal drag handle visible when half-open, fading cleanly out as the expanded toolbar glides in.
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .fillMaxWidth()
        .height(FLUSH_HANDLE_HEIGHT)
        .graphicsLayer { alpha = (1f - toolbarProgress * 1.6f).coerceIn(0f, 1f) }
    ) {
      Box(
        modifier = Modifier
          .size(width = 36.dp, height = 4.dp)
          .clip(CircleShape)
          .background(dim.copy(alpha = 0.35f))
      )
    }

    // Telegram-style expanded top bar: appears smoothly only when swiped up (or when multi-selecting).
    if (showExpandedControls && toolbarProgress > 0.01f) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .graphicsLayer {
            alpha = toolbarProgress
            translationY = (1f - toolbarProgress) * (-12.dp.toPx())
          }
          .background(surfaceColor.copy(alpha = 0.96f))
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .fillMaxWidth()
            .height(EXPANDED_TOOLBAR_HEIGHT)
            .padding(horizontal = 8.dp)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(40.dp)
              .clip(CircleShape)
              .clickable(role = Role.Button, onClick = onCollapseOrClose)
          ) {
            Icon(
              imageVector = ImageVector.vectorResource(CoreUiR.drawable.symbol_x_24),
              contentDescription = null,
              tint = ink,
              modifier = Modifier.size(20.dp)
            )
          }

          if (selectedCount > 0) {
            Text(
              text = "$selectedCount",
              color = ink,
              fontFamily = GlassSans,
              fontWeight = FontWeight.SemiBold,
              fontSize = 17.sp,
              maxLines = 1,
              modifier = Modifier.padding(start = 6.dp)
            )
          } else {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onAllAlbumsClick)
                .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
              Text(
                text = stringResource(R.string.MediaRepository_all_media),
                color = ink,
                fontFamily = GlassSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Icon(
                imageVector = ImageVector.vectorResource(R.drawable.symbol_chevron_down_24),
                contentDescription = null,
                tint = dim,
                modifier = Modifier.size(18.dp)
              )
            }
          }

          Spacer(modifier = Modifier.weight(1f))

          if (selectedCount > 0) {
            HeaderChip(
              label = stringResource(R.string.SearchFilterBottomSheet__clear),
              background = chipColor,
              textColor = ink,
              onClick = onClearSelection
            )
          } else if (showManageChip) {
            HeaderChip(
              label = stringResource(R.string.AttachmentKeyboard_manage),
              background = chipColor,
              textColor = ink,
              onClick = onToggleManageOptions
            )
          }
        }

        AnimatedVisibility(visible = showManageOptions && showManageChip && selectedCount == 0) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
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

        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(borderColor)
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
      .padding(end = 6.dp)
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
  topClearance: Dp,
  bottomClearance: Dp,
  roundTopOuterCorners: Boolean,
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
        topClearance = topClearance,
        bottomClearance = bottomClearance,
        onAction = onRequestPermissions
      )
    }

    canOnlyReadSelected && hasLoadedMedia && media.isEmpty() -> {
      PermissionPrompt(
        message = stringResource(R.string.AttachmentKeyboard_no_photos_found),
        buttonText = stringResource(R.string.AttachmentKeyboard_manage),
        topClearance = topClearance,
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
            top = topClearance,
            bottom = bottomClearance
          ),
          horizontalArrangement = Arrangement.spacedBy(GRID_GUTTER),
          verticalArrangement = Arrangement.spacedBy(GRID_GUTTER),
          modifier = Modifier.fillMaxSize()
        ) {
          itemsIndexed(
            items = media,
            key = { _, item -> item.uri },
            contentType = { _, _ -> "media_tile" }
          ) { index, item ->
            val selectionIndex = selectedMedia.indexOfFirst { it.uri == item.uri }
            val topStartCorner = if (roundTopOuterCorners && index == 0) OUTER_TOP_TILE_RADIUS else 5.dp
            val topEndCorner = if (roundTopOuterCorners && index == MEDIA_COLUMNS - 1) OUTER_TOP_TILE_RADIUS else 5.dp

            MediaGridTile(
              media = item,
              imageSize = tileImageSize,
              selectionIndex = selectionIndex,
              topStartCorner = topStartCorner,
              topEndCorner = topEndCorner,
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
  topStartCorner: Dp,
  topEndCorner: Dp,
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
  val animatedTopStart by animateDpAsState(if (isSelected) 12.dp else topStartCorner, tween(140), label = "ts")
  val animatedTopEnd by animateDpAsState(if (isSelected) 12.dp else topEndCorner, tween(140), label = "te")
  val animatedBottom by animateDpAsState(if (isSelected) 12.dp else 5.dp, tween(140), label = "b")

  val outerShape = RoundedCornerShape(
    topStart = topStartCorner,
    topEnd = topEndCorner,
    bottomStart = 5.dp,
    bottomEnd = 5.dp
  )
  val innerShape = RoundedCornerShape(
    topStart = animatedTopStart,
    topEnd = animatedTopEnd,
    bottomStart = animatedBottom,
    bottomEnd = animatedBottom
  )

  val isVideo = remember(media.contentType) { MediaUtil.isVideoType(media.contentType) }
  val formattedDuration = remember(media.duration) {
    if (media.duration > 0L) formatDuration(media.duration) else null
  }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .aspectRatio(1f)
      .clip(outerShape)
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
        .clip(innerShape)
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
  topClearance: Dp,
  bottomClearance: Dp,
  onAction: () -> Unit
) {
  val dim = colorResource(R.color.glass_dim)
  val solid = colorResource(R.color.glass_solid)
  val onSolid = colorResource(R.color.glass_on_solid)

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = Modifier
      .fillMaxSize()
      .padding(start = 32.dp, end = 32.dp, top = topClearance, bottom = bottomClearance)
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

@Composable
private fun AttachmentFloatingDock(
  isPaymentsAvailable: Boolean,
  selectedCount: Int,
  backdrop: GlassBackdrop,
  onButtonClicked: (AttachmentKeyboardButton) -> Unit,
  onSendSelected: () -> Unit,
  modifier: Modifier = Modifier
) {
  val options = remember(isPaymentsAvailable) {
    buildList {
      add(PillAttachmentOption(AttachmentKeyboardButton.GALLERY, R.string.AttachmentKeyboard_gallery, R.drawable.symbol_album_tilt_24, isSelected = true))
      add(PillAttachmentOption(AttachmentKeyboardButton.CAMERA, R.string.MediaRepository__camera, CoreUiR.drawable.symbol_camera_24))
      add(PillAttachmentOption(AttachmentKeyboardButton.FILE, R.string.AttachmentKeyboard_file, R.drawable.symbol_file_24))
      add(PillAttachmentOption(AttachmentKeyboardButton.LOCATION, R.string.AttachmentKeyboard_location, R.drawable.symbol_location_circle_24))
      add(PillAttachmentOption(AttachmentKeyboardButton.CONTACT, R.string.AttachmentKeyboard_contact, CoreUiR.drawable.symbol_person_circle_24))
      add(PillAttachmentOption(AttachmentKeyboardButton.POLL, R.string.AttachmentKeyboard_poll, R.drawable.symbol_poll_24))
      if (isPaymentsAvailable) {
        add(PillAttachmentOption(AttachmentKeyboardButton.PAYMENT, R.string.AttachmentKeyboard_payment, CoreUiR.drawable.symbol_payment_24))
      }
    }
  }

  val scrollState = rememberScrollState()

  Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .weight(1f, fill = false)
        .height(FLOATING_PILL_HEIGHT)
        .glassPane(CircleShape, backdrop)
        .padding(5.dp)
        .clip(CircleShape)
        .horizontalScroll(scrollState)
    ) {
      options.forEach { option ->
        FloatingPillOption(
          iconRes = option.iconRes,
          label = stringResource(option.labelRes),
          selected = option.isSelected,
          onClick = { onButtonClicked(option.button) }
        )
      }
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
  onClick: () -> Unit
) {
  val background = if (selected) colorResource(R.color.glass_selected) else Color.Transparent
  val tint = colorResource(if (selected) R.color.glass_ink else R.color.glass_dim)

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = Modifier
      .fillMaxHeight()
      .defaultMinSize(minWidth = 72.dp)
      .clip(CircleShape)
      .background(background)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 10.dp)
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
      softWrap = false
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
