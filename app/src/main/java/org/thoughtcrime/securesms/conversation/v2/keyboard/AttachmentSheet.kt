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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bumptech.glide.load.engine.DiskCacheStrategy
import org.signal.core.models.media.Media
import org.signal.core.models.media.MediaFolder
import org.signal.core.ui.compose.keyboard.KeyboardSheetDragRegion
import org.signal.core.ui.compose.keyboard.LocalKeyboardSheetController
import org.signal.core.ui.compose.keyboard.LocalKeyboardSheetExpandProgress
import org.signal.core.ui.compose.navigationBarsCompat
import org.signal.core.ui.compose.statusBarsCompat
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
private val FLUSH_HANDLE_HEIGHT = 20.dp
private val TOP_PILL_HEIGHT = 48.dp
private val FLOATING_PILL_HEIGHT = 58.dp
private val GRID_GUTTER = 2.dp

private data class PillAttachmentOption(
  val button: AttachmentKeyboardButton,
  @StringRes val labelRes: Int,
  @DrawableRes val iconRes: Int,
  val isSelected: Boolean = false
)

/**
 * Fork only: Telegram-style frosted glass attachment sheet.
 *
 * - Half-open: flush edge-to-edge 3-column photo grid with a minimal top drag pill and a
 *   live-blurred floating bottom pill showing all attachment options in view without scrolling.
 * - Swiped up to full screen: photos fill 100% of the screen behind the status bar, the bottom
 *   pill glides out of the way, and floating frosted glass pills (`[←]` `[Gallery ▾]` `[⋮]`) appear
 *   at the top with an in-place album/folder switcher.
 */
@Composable
fun AttachmentSheet(
  media: List<Media>,
  folders: List<MediaFolder>,
  selectedFolder: MediaFolder?,
  hasLoadedMedia: Boolean,
  permissionRevision: Int,
  isPaymentsAvailable: Boolean,
  onFolderSelected: (MediaFolder?) -> Unit,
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
  var showFolderMenu by remember { mutableStateOf(false) }
  var showOverflowMenu by remember { mutableStateOf(false) }

  // Progress for full-screen top pills (0f half-open -> 1f full-screen).
  val fullScreenProgress by remember(expandProgressProvider) {
    derivedStateOf {
      ((expandProgressProvider() - 0.55f) / 0.45f).coerceIn(0f, 1f)
    }
  }
  // Progress for bottom pill hiding as sheet expands toward full-screen.
  val dockHideProgress by remember(expandProgressProvider) {
    derivedStateOf {
      ((expandProgressProvider() - 0.35f) / 0.45f).coerceIn(0f, 1f)
    }
  }

  // Dismiss menus if user drags back down to half-sheet.
  LaunchedEffect(fullScreenProgress < 0.2f) {
    if (fullScreenProgress < 0.2f) {
      showFolderMenu = false
      showOverflowMenu = false
    }
  }

  val surfaceColor = colorResource(R.color.glass_pane_no_blur)
  val statusBarTop = WindowInsets.statusBarsCompat.asPaddingValues().calculateTopPadding()
  val navBarBottom = WindowInsets.navigationBarsCompat.asPaddingValues().calculateBottomPadding()
  val canReadAny = remember(permissionRevision) { StorageUtil.canReadAnyFromMediaStore() }
  val canOnlyReadSelected = remember(permissionRevision) { StorageUtil.canOnlyReadSelectedMediaStore() }

  // Top grid padding: minimal flush handle at half-open; clears status bar + floating top pills at full screen.
  val topGridPadding = FLUSH_HANDLE_HEIGHT + (statusBarTop + TOP_PILL_HEIGHT + 14.dp - FLUSH_HANDLE_HEIGHT) * fullScreenProgress
  val bottomGridPadding = FLOATING_PILL_HEIGHT + navBarBottom + 24.dp

  Box(
    modifier = modifier
      .fillMaxSize()
      .glassScene()
  ) {
    // Backdrop layer: sheet surface + edge-to-edge scrolling photos so top & bottom glass pills blur them live.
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
        topClearance = topGridPadding,
        bottomClearance = bottomGridPadding,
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

    // Subtle status bar scrim when expanded to full screen so status bar icons stay crisp over bright photos.
    if (fullScreenProgress > 0.01f) {
      Box(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .height(statusBarTop + 28.dp)
          .graphicsLayer { alpha = fullScreenProgress }
          .background(
            Brush.verticalGradient(
              0f to Color.Black.copy(alpha = 0.45f),
              1f to Color.Transparent
            )
          )
      )
    }

    // Half-open minimal flush drag handle (fades out cleanly as sheet expands to full screen).
    if (fullScreenProgress < 0.85f) {
      KeyboardSheetDragRegion(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .height(FLUSH_HANDLE_HEIGHT)
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = (1f - fullScreenProgress * 1.6f).coerceIn(0f, 1f) }
        ) {
          Box(
            modifier = Modifier
              .size(width = 36.dp, height = 4.dp)
              .clip(CircleShape)
              .background(colorResource(R.color.glass_dim).copy(alpha = 0.35f))
          )
        }
      }
    }

    // Telegram-style floating frosted glass top pills when swiped up to full screen: [←]  [Gallery ▾]  [⋮]
    if (fullScreenProgress > 0.02f) {
      KeyboardSheetDragRegion(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .padding(top = statusBarTop + 8.dp, start = 14.dp, end = 14.dp)
      ) {
        FullScreenTopPills(
          progress = fullScreenProgress,
          folderTitle = selectedFolder?.title ?: stringResource(R.string.AttachmentKeyboard_gallery),
          selectedCount = selectedMedia.size,
          backdrop = backdrop,
          onBackClick = {
            showFolderMenu = false
            showOverflowMenu = false
            if (selectedMedia.isNotEmpty()) {
              selectedMedia.clear()
            } else {
              sheetController?.collapse()
            }
          },
          onFolderPillClick = {
            showOverflowMenu = false
            showFolderMenu = !showFolderMenu
          },
          onOverflowClick = {
            showFolderMenu = false
            if (selectedMedia.isNotEmpty()) {
              selectedMedia.clear()
            } else {
              showOverflowMenu = !showOverflowMenu
            }
          }
        )
      }
    }

    // Tap-outside dismiss scrim for open top dropdowns.
    if (showFolderMenu || showOverflowMenu) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
          ) {
            showFolderMenu = false
            showOverflowMenu = false
          }
      )
    }

    // In-place frosted glass Folder Picker dropdown below the center [Gallery ▾] pill.
    AnimatedVisibility(
      visible = showFolderMenu && fullScreenProgress > 0.5f,
      enter = fadeIn(tween(130)) + scaleIn(tween(150), initialScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 0f)),
      exit = fadeOut(tween(100)) + scaleOut(tween(110), targetScale = 0.95f, transformOrigin = TransformOrigin(0.5f, 0f)),
      modifier = Modifier
        .align(Alignment.TopCenter)
        .padding(top = statusBarTop + TOP_PILL_HEIGHT + 16.dp, start = 24.dp, end = 24.dp)
    ) {
      FolderPickerMenu(
        folders = folders,
        selectedBucketId = selectedFolder?.bucketId ?: Media.ALL_MEDIA_BUCKET_ID,
        backdrop = backdrop,
        onSelect = { folder ->
          showFolderMenu = false
          onFolderSelected(folder)
        }
      )
    }

    // Frosted glass overflow menu below the right [⋮] pill.
    AnimatedVisibility(
      visible = showOverflowMenu && fullScreenProgress > 0.5f,
      enter = fadeIn(tween(130)) + scaleIn(tween(150), initialScale = 0.92f, transformOrigin = TransformOrigin(1f, 0f)),
      exit = fadeOut(tween(100)) + scaleOut(tween(110), targetScale = 0.95f, transformOrigin = TransformOrigin(1f, 0f)),
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(top = statusBarTop + TOP_PILL_HEIGHT + 16.dp, end = 14.dp)
    ) {
      OverflowOptionsMenu(
        canOnlyReadSelected = canOnlyReadSelected,
        backdrop = backdrop,
        onOpenFullGallery = {
          showOverflowMenu = false
          onButtonClicked(AttachmentKeyboardButton.GALLERY)
        },
        onSelectMorePhotos = {
          showOverflowMenu = false
          onSelectMorePhotos()
        },
        onOpenAppSettings = {
          showOverflowMenu = false
          onOpenAppSettings()
        }
      )
    }

    // Bottom floating frosted glass pill (ALL options in view, ZERO scrolling, dead-center vertically).
    // Glides smoothly down out of the way when expanded to full screen (just like Telegram).
    if (dockHideProgress < 0.99f) {
      AttachmentFloatingDock(
        isPaymentsAvailable = isPaymentsAvailable,
        selectedCount = selectedMedia.size,
        backdrop = backdrop,
        onButtonClicked = { button ->
          showFolderMenu = false
          showOverflowMenu = false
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
          .padding(start = 10.dp, end = 10.dp, bottom = navBarBottom + 12.dp)
          .graphicsLayer {
            alpha = 1f - dockHideProgress
            translationY = dockHideProgress * 84.dp.toPx()
          }
      )
    }

    // When expanded to full screen AND photos are multi-selected, float the solid Send button at bottom-end.
    AnimatedVisibility(
      visible = dockHideProgress >= 0.99f && selectedMedia.isNotEmpty(),
      enter = scaleIn(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(140)),
      exit = scaleOut(tween(120)) + fadeOut(tween(120)),
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 16.dp, bottom = navBarBottom + 16.dp)
    ) {
      SendSelectedCircleButton(
        selectedCount = selectedMedia.size,
        onClick = {
          if (selectedMedia.isNotEmpty()) {
            onMediaSelected(selectedMedia.toList())
          }
        }
      )
    }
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
private fun FullScreenTopPills(
  progress: Float,
  folderTitle: String,
  selectedCount: Int,
  backdrop: GlassBackdrop,
  onBackClick: () -> Unit,
  onFolderPillClick: () -> Unit,
  onOverflowClick: () -> Unit
) {
  val ink = colorResource(R.color.glass_ink)

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(TOP_PILL_HEIGHT)
      .graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * (-16.dp.toPx())
      }
  ) {
    // Left floating frosted back button
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .align(Alignment.CenterStart)
        .size(TOP_PILL_HEIGHT)
        .glassPane(CircleShape, backdrop)
        .clickable(role = Role.Button, onClick = onBackClick)
    ) {
      Icon(
        imageVector = ImageVector.vectorResource(R.drawable.glass_back_24),
        contentDescription = null,
        tint = ink,
        modifier = Modifier.size(22.dp)
      )
    }

    // Center floating frosted folder switcher pill ("Gallery ▾" or selected folder name)
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier
        .align(Alignment.Center)
        .height(TOP_PILL_HEIGHT)
        .widthIn(min = 128.dp, max = 216.dp)
        .glassPane(CircleShape, backdrop)
        .clickable(
          enabled = selectedCount == 0,
          role = Role.DropdownList,
          onClick = onFolderPillClick
        )
        .padding(start = 20.dp, end = if (selectedCount == 0) 14.dp else 20.dp)
    ) {
      Text(
        text = if (selectedCount > 0) "$selectedCount" else folderTitle,
        color = ink,
        style = TextStyle(
          fontFamily = GlassSans,
          fontWeight = FontWeight.SemiBold,
          fontSize = 16.sp,
          lineHeight = 18.sp,
          platformStyle = PlatformTextStyle(includeFontPadding = false)
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      if (selectedCount == 0) {
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
          imageVector = ImageVector.vectorResource(R.drawable.symbol_chevron_down_24),
          contentDescription = null,
          tint = ink,
          modifier = Modifier.size(18.dp)
        )
      }
    }

    // Right floating frosted overflow / clear button
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .align(Alignment.CenterEnd)
        .size(TOP_PILL_HEIGHT)
        .glassPane(CircleShape, backdrop)
        .clickable(role = Role.Button, onClick = onOverflowClick)
    ) {
      Icon(
        imageVector = ImageVector.vectorResource(
          if (selectedCount > 0) CoreUiR.drawable.symbol_x_24 else CoreUiR.drawable.symbol_more_vertical_24
        ),
        contentDescription = null,
        tint = ink,
        modifier = Modifier.size(21.dp)
      )
    }
  }
}

@Composable
private fun FolderPickerMenu(
  folders: List<MediaFolder>,
  selectedBucketId: String,
  backdrop: GlassBackdrop,
  onSelect: (MediaFolder?) -> Unit
) {
  val ink = colorResource(R.color.glass_ink)
  val dim = colorResource(R.color.glass_dim)
  val selectedBg = colorResource(R.color.glass_selected)
  val placeholderBg = colorResource(R.color.glass_chip)
  val shape = RoundedCornerShape(22.dp)

  Box(
    modifier = Modifier
      .widthIn(min = 230.dp, max = 290.dp)
      .heightIn(max = 360.dp)
      .glassPane(shape, backdrop)
      .padding(vertical = 8.dp)
  ) {
    LazyColumn(modifier = Modifier.fillMaxWidth()) {
      items(items = folders, key = { it.bucketId }) { folder ->
        val isSelected = folder.bucketId == selectedBucketId
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) selectedBg else Color.Transparent)
            .clickable(role = Role.Button) {
              onSelect(if (folder.bucketId == Media.ALL_MEDIA_BUCKET_ID) null else folder)
            }
            .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
          Box(
            modifier = Modifier
              .size(38.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(placeholderBg)
          ) {
            GlideImage(
              model = folder.thumbnailUri,
              imageSize = DpSize(38.dp, 38.dp),
              scaleType = GlideImageScaleType.CENTER_CROP,
              contentScale = ContentScale.Crop,
              diskCacheStrategy = DiskCacheStrategy.RESOURCE,
              fadeIn = false,
              modifier = Modifier.fillMaxSize()
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = folder.title,
              color = ink,
              style = TextStyle(
                fontFamily = GlassSans,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false)
              ),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "${folder.itemCount}",
              color = dim,
              style = TextStyle(
                fontFamily = GlassSans,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false)
              ),
              maxLines = 1
            )
          }

          if (isSelected) {
            Icon(
              imageVector = ImageVector.vectorResource(R.drawable.symbol_check_compact_bold_16),
              contentDescription = null,
              tint = ink,
              modifier = Modifier.size(16.dp)
            )
          }
        }
      }
    }
  }
}

@Composable
private fun OverflowOptionsMenu(
  canOnlyReadSelected: Boolean,
  backdrop: GlassBackdrop,
  onOpenFullGallery: () -> Unit,
  onSelectMorePhotos: () -> Unit,
  onOpenAppSettings: () -> Unit
) {
  val ink = colorResource(R.color.glass_ink)
  val shape = RoundedCornerShape(20.dp)

  Column(
    modifier = Modifier
      .widthIn(min = 190.dp, max = 240.dp)
      .glassPane(shape, backdrop)
      .padding(vertical = 6.dp)
  ) {
    OverflowMenuItem(
      label = stringResource(R.string.MediaRepository_all_media),
      ink = ink,
      onClick = onOpenFullGallery
    )
    if (canOnlyReadSelected) {
      OverflowMenuItem(
        label = stringResource(R.string.AttachmentKeyboard_select_more_photos),
        ink = ink,
        onClick = onSelectMorePhotos
      )
      OverflowMenuItem(
        label = stringResource(R.string.AttachmentKeyboard_go_to_settings),
        ink = ink,
        onClick = onOpenAppSettings
      )
    }
  }
}

@Composable
private fun OverflowMenuItem(
  label: String,
  ink: Color,
  onClick: () -> Unit
) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 6.dp, vertical = 2.dp)
      .clip(RoundedCornerShape(12.dp))
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 12.dp)
  ) {
    Text(
      text = label,
      color = ink,
      style = TextStyle(
        fontFamily = GlassSans,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 18.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
      ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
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
        val tileDp = ((maxWidth - GRID_GUTTER * (MEDIA_COLUMNS - 1)) / MEDIA_COLUMNS)
          .coerceAtLeast(96.dp)
        val tileImageSize = remember(tileDp) { DpSize(tileDp, tileDp) }
        val placeholderColor = colorResource(R.color.glass_chip)
        val accentColor = colorResource(R.color.glass_solid)
        val onAccentColor = colorResource(R.color.glass_on_solid)

        LazyVerticalGrid(
          columns = GridCells.Fixed(MEDIA_COLUMNS),
          contentPadding = PaddingValues(
            top = topClearance,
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
    targetValue = if (isSelected) 0.88f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
    label = "tile_scale"
  )
  val cornerRadius by animateDpAsState(if (isSelected) 10.dp else 0.dp, tween(140), label = "tile_r")

  val isVideo = remember(media.contentType) { MediaUtil.isVideoType(media.contentType) }
  val formattedDuration = remember(media.duration) {
    if (media.duration > 0L) formatDuration(media.duration) else null
  }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .aspectRatio(1f)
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
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(6.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
          Icon(
            imageVector = ImageVector.vectorResource(R.drawable.triangle_right),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(8.dp)
          )
          Text(
            text = formattedDuration,
            color = Color.White,
            style = TextStyle(
              fontFamily = GlassSans,
              fontWeight = FontWeight.Medium,
              fontSize = 11.sp,
              lineHeight = 13.sp,
              platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            maxLines = 1
          )
        }
      } else if (isVideo) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(6.dp)
            .size(20.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.58f))
        ) {
          Icon(
            imageVector = ImageVector.vectorResource(R.drawable.triangle_right),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
              .size(9.dp)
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
            color = if (isSelected) accentColor else Color.White.copy(alpha = 0.80f),
            shape = CircleShape
          )
      ) {
        if (isSelected) {
          Text(
            text = "${selectionIndex + 1}",
            color = onAccentColor,
            style = TextStyle(
              fontFamily = GlassSans,
              fontWeight = FontWeight.SemiBold,
              fontSize = 10.sp,
              lineHeight = 11.sp,
              platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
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

  Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .weight(1f)
        .height(FLOATING_PILL_HEIGHT)
        .glassPane(CircleShape, backdrop)
        .padding(4.dp)
    ) {
      options.forEach { option ->
        FloatingPillOption(
          iconRes = option.iconRes,
          label = stringResource(option.labelRes),
          selected = option.isSelected,
          onClick = { onButtonClicked(option.button) },
          modifier = Modifier.weight(1f)
        )
      }
    }

    AnimatedVisibility(
      visible = selectedCount > 0,
      enter = scaleIn(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(140)),
      exit = scaleOut(tween(120)) + fadeOut(tween(120))
    ) {
      SendSelectedCircleButton(
        selectedCount = selectedCount,
        onClick = onSendSelected
      )
    }
  }
}

@Composable
private fun SendSelectedCircleButton(
  selectedCount: Int,
  onClick: () -> Unit
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(FLOATING_PILL_HEIGHT)
      .clip(CircleShape)
      .background(colorResource(R.color.glass_solid))
      .clickable(role = Role.Button, onClick = onClick)
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
    ) {
      Icon(
        imageVector = ImageVector.vectorResource(R.drawable.glass_send_24),
        contentDescription = stringResource(R.string.AttachmentKeyboard_gallery),
        tint = colorResource(R.color.glass_on_solid),
        modifier = Modifier.size(20.dp)
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = "$selectedCount",
        color = colorResource(R.color.glass_on_solid),
        style = TextStyle(
          fontFamily = GlassSans,
          fontWeight = FontWeight.SemiBold,
          fontSize = 10.sp,
          lineHeight = 11.sp,
          platformStyle = PlatformTextStyle(includeFontPadding = false)
        ),
        maxLines = 1
      )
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
  val background = if (selected) colorResource(R.color.glass_selected) else Color.Transparent
  val tint = colorResource(if (selected) R.color.glass_ink else R.color.glass_dim)

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = modifier
      .fillMaxHeight()
      .clip(CircleShape)
      .background(background)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 2.dp)
  ) {
    Icon(
      imageVector = ImageVector.vectorResource(iconRes),
      contentDescription = label,
      tint = tint,
      modifier = Modifier.size(19.dp)
    )
    Spacer(modifier = Modifier.height(3.dp))
    Text(
      text = label,
      color = tint,
      style = TextStyle(
        fontFamily = GlassSans,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 11.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
      ),
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Clip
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
