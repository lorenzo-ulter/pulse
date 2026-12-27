package org.thoughtcrime.securesms.customtheme

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.annotation.ColorInt
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import org.signal.core.ui.compose.theme.ColorOverrides
import org.signal.core.util.ThreadUtil
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.keyvalue.SettingsValues
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.util.CachedInflater
import org.thoughtcrime.securesms.util.DynamicTheme
import java.io.FileOutputStream
import java.lang.ref.WeakReference

/**
 * Fork only: keeps the user's [CustomTheme] and puts it to use in the whole app.
 *
 * Android 11 and up can lay a table with other values over the resources of an app that is running. That reaches every
 * layout, drawable and theme that names a color, without a change to any of them. The colors that Compose has in code
 * follow through [ColorOverrides].
 *
 * It has a preference file of its own: it is only about looks, and stays out of Signal's storage and backups.
 */
object CustomThemes {
  private val TAG = Log.tag(CustomThemes::class.java)

  private const val PREFERENCES = "custom_theme"
  private const val BACKGROUND = "background"
  private const val ACCENT = "accent"
  private const val SENT_BUBBLE = "sent_bubble"
  private const val RECEIVED_BUBBLE = "received_bubble"

  /** The light/dark setting from before a background needed the other one, and the setting it was changed to. */
  private const val PREVIOUS_MODE = "previous_mode"
  private const val FORCED_MODE = "forced_mode"

  val isSupported: Boolean
    get() = Build.VERSION.SDK_INT >= 30

  @Volatile
  var current = CustomTheme()
    private set

  private lateinit var application: Application
  private lateinit var preferences: SharedPreferences
  private lateinit var lightDefaults: Resources
  private lateinit var darkDefaults: Resources

  private var loader: ResourcesLoader? = null
  private val activities = mutableListOf<WeakReference<Activity>>()

  @MainThread
  fun initialize(application: Application) {
    if (Build.VERSION.SDK_INT < 30) return

    this.application = application
    preferences = application.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    lightDefaults = application.resourcesFor(Configuration.UI_MODE_NIGHT_NO)
    darkDefaults = application.resourcesFor(Configuration.UI_MODE_NIGHT_YES)
    current = CustomTheme(
      background = preferences.color(BACKGROUND),
      accent = preferences.color(ACCENT),
      sentBubble = preferences.color(SENT_BUBBLE),
      receivedBubble = preferences.color(RECEIVED_BUBBLE)
    )

    apply()
    application.registerActivityLifecycleCallbacks(ActivityObserver)
  }

  /** The app's own colors, whatever the current theme is. */
  fun defaults(dark: Boolean): Resources = if (dark) darkDefaults else lightDefaults

  /** Makes [theme] the current one and shows it, by recreating the open screens. */
  @MainThread
  fun save(activity: AppCompatActivity, theme: CustomTheme) {
    if (Build.VERSION.SDK_INT < 30) return

    store(theme)
    apply()
    updateMode(activity)
    CachedInflater.from(activity).clear()
    activities.mapNotNull { it.get() }.forEach { it.recreate() }
  }

  /** For when another color is picked in Signal's own chat color settings: the last choice counts. */
  fun clearSentBubble() {
    if (current.sentBubble == null) return

    store(current.copy(sentBubble = null))
    ThreadUtil.runOnMain { if (Build.VERSION.SDK_INT >= 30) apply() }
  }

  /** [color], for text on the other person's bubble, made readable if that has a color of its own. */
  @JvmStatic
  @ColorInt
  fun readableOnReceivedBubble(@ColorInt color: Int): Int {
    val bubble = current.receivedBubble ?: return color
    return CustomTheme.readable(color, bubble, contrast = 4.5)
  }

  private fun store(theme: CustomTheme) {
    current = theme
    preferences.edit {
      putColor(BACKGROUND, theme.background)
      putColor(ACCENT, theme.accent)
      putColor(SENT_BUBBLE, theme.sentBubble)
      putColor(RECEIVED_BUBBLE, theme.receivedBubble)
    }
  }

  @MainThread
  @RequiresApi(30)
  private fun apply() {
    val light = current.colorOverrides(dark = false)
    val dark = current.colorOverrides(dark = true)

    // Without a theme nothing is laid over the app at all.
    if (loader != null || light.isNotEmpty() || dark.isNotEmpty()) {
      try {
        val loader = loader ?: ResourcesLoader().also { loader = it }
        // The provider that this replaces is not closed, because cached resources may still be reading from it.
        loader.providers = if (light.isEmpty() && dark.isEmpty()) emptyList() else listOf(createProvider(light, dark))
        application.resources.addLoaders(loader)
      } catch (e: Exception) {
        // A wrong color is no reason to keep someone from their messages.
        Log.w(TAG, "Could not apply the theme", e)
        return
      }
    }

    ColorOverrides.light = light
    ColorOverrides.dark = dark
  }

  @RequiresApi(30)
  private fun createProvider(light: Map<Int, Int>, dark: Map<Int, Int>): ResourcesProvider {
    val table = ColorTable.create(application.packageName, light, dark) { application.resources.getResourceEntryName(it) }
    val file = Os.memfd_create("custom_theme.arsc", 0)
    try {
      FileOutputStream(file).write(table)
      return ParcelFileDescriptor.dup(file).use { ResourcesProvider.loadFromTable(it, null) }
    } finally {
      Os.close(file)
    }
  }

  /** Whether the app will be dark with [theme], as in [updateMode]. */
  fun isDarkWith(theme: CustomTheme): Boolean {
    val mode = neededMode(theme) ?: ownMode()
    return (if (mode == SettingsValues.Theme.SYSTEM) systemMode() else mode) == SettingsValues.Theme.DARK
  }

  /** Switches between light and dark if the background needs it, and back again when that is over. */
  private fun updateMode(activity: AppCompatActivity) {
    val own = ownMode()
    val needed = neededMode(current)
    val isEnough = needed == null || needed == own || (own == SettingsValues.Theme.SYSTEM && needed == systemMode())
    val new = if (isEnough) own else needed

    preferences.edit {
      putString(PREVIOUS_MODE, if (isEnough) null else own.name)
      putString(FORCED_MODE, if (isEnough) null else new.name)
    }

    if (new != SignalStore.settings.theme) {
      SignalStore.settings.theme = new
      DynamicTheme.setDefaultDayNightMode(activity)
    }
  }

  private fun neededMode(theme: CustomTheme): SettingsValues.Theme? {
    val background = theme.background ?: return null
    return if (CustomTheme.needsLightText(background)) SettingsValues.Theme.DARK else SettingsValues.Theme.LIGHT
  }

  /** The user's own light/dark setting: the one from before it was changed for a background, unless they changed it since. */
  private fun ownMode(): SettingsValues.Theme {
    val setting = SignalStore.settings.theme
    val previous = preferences.getString(PREVIOUS_MODE, null)
    return if (previous != null && preferences.getString(FORCED_MODE, null) == setting.name) SettingsValues.Theme.valueOf(previous) else setting
  }

  private fun systemMode(): SettingsValues.Theme {
    val uiMode = Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return if (uiMode == Configuration.UI_MODE_NIGHT_YES) SettingsValues.Theme.DARK else SettingsValues.Theme.LIGHT
  }

  private fun Context.resourcesFor(nightMode: Int): Resources {
    val config = Configuration(resources.configuration)
    config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
    return createConfigurationContext(config).resources
  }

  private fun SharedPreferences.color(key: String): Int? = if (contains(key)) getInt(key, 0) else null

  private fun SharedPreferences.Editor.putColor(key: String, color: Int?) {
    if (color != null) putInt(key, color) else remove(key)
  }

  private object ActivityObserver : Application.ActivityLifecycleCallbacks {
    /** Before the activity reads its theme, and so its first color. */
    @RequiresApi(30)
    override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
      loader?.let { activity.resources.addLoaders(it) }
      activities.removeAll { it.get() == null }
      activities += WeakReference(activity)
    }

    override fun onActivityDestroyed(activity: Activity) {
      activities.removeAll { it.get() == null || it.get() === activity }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
  }
}
