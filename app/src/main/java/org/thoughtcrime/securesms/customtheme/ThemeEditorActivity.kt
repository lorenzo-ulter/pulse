package org.thoughtcrime.securesms.customtheme

import android.os.Bundle
import androidx.activity.compose.setContent
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme

/** Fork only: hosts [ThemeEditorScreen]. */
class ThemeEditorActivity : PassphraseRequiredActivity() {

  private val dynamicTheme = DynamicNoActionBarTheme()

  override fun onPreCreate() {
    dynamicTheme.onCreate(this)
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    setContent {
      SignalTheme {
        ThemeEditorScreen(
          saved = CustomThemes.settings,
          onSave = { CustomThemes.save(this, it) },
          onClose = { finish() }
        )
      }
    }
  }

  override fun onResume() {
    super.onResume()
    dynamicTheme.onResume(this)
  }
}
