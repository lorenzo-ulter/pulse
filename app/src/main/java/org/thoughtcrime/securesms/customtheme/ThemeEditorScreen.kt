package org.thoughtcrime.securesms.customtheme

import androidx.activity.compose.BackHandler
import androidx.annotation.ColorInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.signal.core.ui.compose.Dialogs
import org.signal.core.ui.compose.Scaffolds
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.GlassSans
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.conversation.colors.ChatColorsPalette
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.signal.core.ui.R as CoreUiR

private enum class Part(val label: String) {
  BACKGROUND("Background"),
  ACCENT("Accent"),
  SENT_BUBBLE("Your\nbubbles"),
  RECEIVED_BUBBLE("Their\nbubbles")
}

private val BACKGROUNDS = listOf(0x1B1B1B, 0x000000, 0x262626, 0x10151C, 0x0E1A2B, 0x10201B, 0x20142A, 0x241815, 0xF6F6F6, 0xF3EDE2)
private val ACCENTS = listOf(0xF3F3F3, 0x4C8DFF, 0x2DD4E0, 0x3DDC97, 0xB7E04A, 0xFFC93C, 0xFF8A3D, 0xFF5C5C, 0xFF7AB6, 0xB48CFF)
private val BUBBLES = listOf(0x3A3A3A, 0x585858, 0x2457C5, 0x0B7285, 0x1D7F5F, 0x6741C9, 0xA83279, 0xB3402E, 0xE4E4E4, 0xFFE08A)

private fun CustomTheme.get(part: Part): Int? = when (part) {
  Part.BACKGROUND -> background
  Part.ACCENT -> accent
  Part.SENT_BUBBLE -> sentBubble
  Part.RECEIVED_BUBBLE -> receivedBubble
}

private fun CustomTheme.with(part: Part, @ColorInt color: Int?): CustomTheme = when (part) {
  Part.BACKGROUND -> copy(background = color)
  Part.ACCENT -> copy(accent = color)
  Part.SENT_BUBBLE -> copy(sentBubble = color)
  Part.RECEIVED_BUBBLE -> copy(receivedBubble = color)
}

/** What the app will look like with a theme that is not saved yet, all opaque. */
private class Look(private val theme: CustomTheme) {
  private val dark = CustomThemes.isDarkWith(theme)
  private val overrides = theme.colorOverrides(dark)
  private val defaults = CustomThemes.defaults(dark)

  val background = color(CoreUiR.color.signal_colorBackground)
  val pane = color(R.color.glass_pane).compositeOver(background)
  val line = color(R.color.glass_line).compositeOver(pane)
  val ink = color(R.color.glass_ink)
  val dim = color(R.color.glass_dim)
  val accent = color(R.color.glass_solid)
  val onAccent = color(R.color.glass_on_solid)
  val received = color(R.color.glass_bubble).compositeOver(background)
  val receivedInk = color(R.color.glass_bubble_ink)
  val receivedDim = color(R.color.glass_bubble_dim)
  val sent = Color(theme.sentBubble ?: SignalStore.chatColors.signalChatColors?.asSingleColor() ?: ChatColorsPalette.Bubbles.defaultFor(dark).asSingleColor()).compositeOver(background)
  val sentInk = color(R.color.conversation_outgoing_body_color)
  val sentDim = color(R.color.conversation_outgoing_footer_color)

  private fun color(id: Int): Color = Color(overrides[id] ?: defaults.getColor(id, null))

  fun get(part: Part): Color = when (part) {
    Part.BACKGROUND -> background
    Part.ACCENT -> accent
    Part.SENT_BUBBLE -> sent
    Part.RECEIVED_BUBBLE -> received
  }
}

/** Fork only: lets the user pick the colors of the app, with an example of a chat that shows them right away. */
@Composable
fun ThemeEditorScreen(
  saved: CustomTheme,
  onSave: (CustomTheme) -> Unit,
  onClose: () -> Unit
) {
  var theme by rememberSaveable { mutableStateOf(saved) }
  var part by rememberSaveable { mutableStateOf(Part.BACKGROUND) }
  var isAskingToDiscard by rememberSaveable { mutableStateOf(false) }

  val look = remember(theme) { Look(theme) }
  val hasChanges = theme != saved
  val close = { if (hasChanges) isAskingToDiscard = true else onClose() }

  BackHandler(enabled = hasChanges) { isAskingToDiscard = true }

  Scaffolds.Settings(
    title = "Theme editor",
    onNavigationClick = close,
    navigationIcon = SignalIcons.ArrowStart.imageVector,
    navigationContentDescription = "Back",
    // The preview stays under the bar, so nothing ever scrolls below it.
    scrolledContainerColor = MaterialTheme.colorScheme.background,
    actions = {
      TextButton(onClick = { onSave(theme) }, enabled = hasChanges) {
        Text(text = "Save")
      }
    }
  ) { paddingValues ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(paddingValues)
        .imePadding()
        .padding(horizontal = 16.dp)
    ) {
      Preview(look)

      Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState())
          .padding(top = 16.dp, bottom = 32.dp)
      ) {
        Parts(look = look, selected = part, onSelect = { part = it })

        val color = look.get(part).toArgb()

        ColorPicker(
          color = color,
          onColorChange = { theme = theme.with(part, it) }
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.fillMaxWidth()
        ) {
          HexField(color = color, onColorChange = { theme = theme.with(part, it) })

          TextButton(onClick = { theme = theme.with(part, null) }, enabled = theme.get(part) != null) {
            Text(text = "Use default")
          }
        }

        Swatches(
          colors = when (part) {
            Part.BACKGROUND -> BACKGROUNDS
            Part.ACCENT -> ACCENTS
            Part.SENT_BUBBLE, Part.RECEIVED_BUBBLE -> BUBBLES
          },
          selected = color,
          onSelect = { theme = theme.with(part, it) }
        )

        TextButton(
          onClick = { theme = CustomTheme() },
          enabled = !theme.isDefault,
          modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
          Text(text = "Reset all colors")
        }
      }
    }
  }

  if (isAskingToDiscard) {
    Dialogs.SimpleAlertDialog(
      title = "Discard changes?",
      body = "The new colors are not saved yet.",
      confirm = "Discard",
      dismiss = "Keep editing",
      onConfirm = onClose,
      onDismiss = { isAskingToDiscard = false }
    )
  }
}

@Composable
private fun Preview(look: Look) {
  Column(
    verticalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(24.dp))
      .background(look.background)
      .border(1.dp, look.line, RoundedCornerShape(24.dp))
      .padding(12.dp)
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(
        text = "Chats",
        color = look.ink,
        fontFamily = GlassSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        modifier = Modifier.weight(1f)
      )

      Text(
        text = "3",
        color = look.onAccent,
        fontFamily = GlassSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        modifier = Modifier
          .background(look.accent, CircleShape)
          .padding(horizontal = 9.dp, vertical = 3.dp)
      )
    }

    Bubble(text = "Did you change the colors?", time = "9:41", color = look.received, ink = look.receivedInk, dim = look.receivedDim)
    Bubble(text = "Yes, how do they look?", time = "9:42", color = look.sent, ink = look.sentInk, dim = look.sentDim, modifier = Modifier.align(Alignment.End))

    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(top = 4.dp)
    ) {
      Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
          .weight(1f)
          .height(44.dp)
          .background(look.pane, CircleShape)
          .border(1.dp, look.line, CircleShape)
          .padding(horizontal = 16.dp)
      ) {
        Text(text = "Message", color = look.dim, fontFamily = GlassSans, fontSize = 15.sp)
      }

      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(44.dp)
          .background(look.accent, CircleShape)
      ) {
        Icon(
          imageVector = ImageVector.vectorResource(R.drawable.glass_send_24),
          contentDescription = null,
          tint = look.onAccent,
          modifier = Modifier.size(20.dp)
        )
      }
    }
  }
}

@Composable
private fun Bubble(
  text: String,
  time: String,
  color: Color,
  ink: Color,
  dim: Color,
  modifier: Modifier = Modifier
) {
  Row(
    verticalAlignment = Alignment.Bottom,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = modifier
      .widthIn(max = 280.dp)
      .background(color, RoundedCornerShape(18.dp))
      .padding(horizontal = 12.dp, vertical = 8.dp)
  ) {
    Text(text = text, color = ink, fontFamily = GlassSans, fontSize = 15.sp, modifier = Modifier.weight(1f, fill = false))
    Text(text = time, color = dim, fontFamily = GlassSans, fontSize = 11.sp)
  }
}

/** Which of the colors is being edited. */
@Composable
private fun Parts(
  look: Look,
  selected: Part,
  onSelect: (Part) -> Unit
) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Part.entries.forEach { part ->
      val isSelected = part == selected

      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
          .weight(1f)
          .clip(RoundedCornerShape(16.dp))
          .background(if (isSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
          .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(part) })
          .padding(horizontal = 2.dp, vertical = 10.dp)
      ) {
        Box(
          Modifier
            .size(32.dp)
            .background(look.get(part), CircleShape)
            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
        )

        Text(
          text = part.label,
          color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
          fontWeight = FontWeight.Medium,
          fontSize = 12.sp,
          lineHeight = 14.sp,
          textAlign = TextAlign.Center,
          minLines = 2,
          maxLines = 2
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(
  colors: List<Int>,
  @ColorInt selected: Int,
  onSelect: (Int) -> Unit
) {
  FlowRow(
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalArrangement = Arrangement.spacedBy(12.dp),
    maxItemsInEachRow = 5,
    modifier = Modifier.fillMaxWidth()
  ) {
    colors.forEach { rgb ->
      val color = rgb or 0xFF000000.toInt()

      Box(
        Modifier
          .size(48.dp)
          .border(2.dp, if (color == selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
          .padding(5.dp)
          .clip(CircleShape)
          .background(Color(color))
          .border(1.dp, SignalTheme.colors.colorTransparent3, CircleShape)
          .clickable(role = Role.Button) { onSelect(color) }
          .semantics { contentDescription = color.toHex() }
      )
    }
  }
}

/** Shows the color as #RRGGBB, and takes one that is typed or pasted. */
@Composable
private fun HexField(
  @ColorInt color: Int,
  onColorChange: (Int) -> Unit
) {
  val focusManager = LocalFocusManager.current
  // What was typed, as long as it does not make up another color than the one that is shown.
  var typed by remember { mutableStateOf<String?>(null) }
  val text = typed?.takeIf { it.length < 6 || it.toColor() == color } ?: color.toHex().drop(1)

  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .height(44.dp)
      .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
      .padding(horizontal = 16.dp)
  ) {
    val style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)

    Text(text = "#", style = style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))

    BasicTextField(
      value = text,
      onValueChange = { new ->
        val digits = new.removePrefix("#").filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' }.take(6).uppercase()
        typed = digits
        digits.toColor()?.let(onColorChange)
      },
      singleLine = true,
      textStyle = style,
      cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
      keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = {
        typed = null
        focusManager.clearFocus()
      }),
      modifier = Modifier
        .widthIn(min = 72.dp, max = 72.dp)
        .semantics { contentDescription = "Color code" }
    )
  }
}

private fun Int.toHex(): String = "#%06X".format(this and 0xFFFFFF)

private fun String.toColor(): Int? = if (length == 6) toIntOrNull(16)?.or(0xFF000000.toInt()) else null
