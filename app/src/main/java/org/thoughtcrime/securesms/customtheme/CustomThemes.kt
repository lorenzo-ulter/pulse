package org.thoughtcrime.securesms.customtheme

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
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
import org.thoughtcrime.securesms.util.SplashScreenUtil
import java.io.FileOutputStream
import java.lang.ref.WeakReference

/**
 * Fork only: keeps the user's [ThemeSettings] and puts it to use in the whole app.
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
  private const val THEME = "theme"
  private const val OWN_THEMES = "own_themes"
  private const val SENT_BUBBLE_FROM_SIGNAL = "sent_bubble_from_signal"

  /** The light/dark setting from before a background needed the other one, and the setting it was changed to. */
  private const val PREVIOUS_MODE = "previous_mode"
  private const val FORCED_MODE = "forced_mode"

  val isSupported: Boolean
    get() = Build.VERSION.SDK_INT >= 30

  /** What was chosen. Its mode is not kept up to date, see [settings]. */
  @Volatile
  private var chosen = ThemeSettings()

  /** The system's colors, null where Android has none or not loaded yet. */
  @Volatile
  private var material: ThemePreset? = null

  @Volatile
  private var materialLoaded = false

  @Volatile
  private var cachedLight: CustomTheme = ThemePreset.PULSE.colors(dark = false)

  @Volatile
  private var cachedDark: CustomTheme = ThemePreset.PULSE.colors(dark = true)

  /** The colors that are on now, for light or dark, whichever the app is in. */
  val current: CustomTheme
    get() = if (chosen.id == ThemePreset.PULSE.id) {
      ThemePreset.PULSE.colors(dark = true)
    } else if (isDark(SignalStore.settings.theme)) {
      cachedDark
    } else {
      cachedLight
    }

  val settings: ThemeSettings
    get() = chosen.copy(mode = ownMode())

  private lateinit var application: Application
  private lateinit var preferences: SharedPreferences
  private val lightDefaults: Resources by lazy { application.resourcesFor(Configuration.UI_MODE_NIGHT_NO) }
  private val darkDefaults: Resources by lazy { application.resourcesFor(Configuration.UI_MODE_NIGHT_YES) }

  private var loader: ResourcesLoader? = null
  private val activities = mutableListOf<WeakReference<Activity>>()

  @MainThread
  fun initialize(application: Application) {
    if (Build.VERSION.SDK_INT < 30) return

    this.application = application
    preferences = application.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    chosen = ThemeSettings(
      id = preferences.getString(THEME, null) ?: ThemePreset.PULSE.id,
      own = preferences.getString(OWN_THEMES, null).orEmpty().split(';').mapNotNull { OwnTheme.parse(it) },
      isSentBubbleFromSignal = preferences.getBoolean(SENT_BUBBLE_FROM_SIGNAL, false)
    )
    if (chosen.id == ThemePreset.MATERIAL_ID) {
      material = readMaterial()
      materialLoaded = true
    }

    apply()
    application.registerActivityLifecycleCallbacks(ActivityObserver)
    application.registerComponentCallbacks(ConfigurationObserver)
  }

  /** The app's own colors, whatever the current theme is. */
  fun defaults(dark: Boolean): Resources = if (dark) darkDefaults else lightDefaults

  /** All themes to choose from, the user's own first. */
  fun presets(settings: ThemeSettings): List<ThemePreset> {
    if (!materialLoaded && this::application.isInitialized) {
      material = readMaterial()
      materialLoaded = true
    }
    return settings.own.map { it.toPreset() } + listOfNotNull(ThemePreset.PULSE, material) + ThemePreset.BUILT_IN
  }

  private fun preset(settings: ThemeSettings): ThemePreset = presets(settings).firstOrNull { it.id == settings.id } ?: ThemePreset.PULSE

  /** The colors of the theme in use in [settings]. */
  fun colors(settings: ThemeSettings, dark: Boolean): CustomTheme {
    val colors = preset(settings).colors(dark)
    return if (settings.isSentBubbleFromSignal) colors.copy(sentBubble = null) else colors
  }

  /** Makes [settings] the current ones and shows them, by recreating the open screens. */
  @MainThread
  fun save(activity: AppCompatActivity, settings: ThemeSettings) {
    if (Build.VERSION.SDK_INT < 30) return

    store(settings)
    apply()
    updateMode(activity, settings)
    CachedInflater.from(activity).clear()
    activities.mapNotNull { it.get() }.forEach { it.recreate() }
  }

  /** For when another color is picked in Signal's own chat color settings: the last choice counts. */
  fun clearSentBubble() {
    if (chosen.id == ThemePreset.PULSE.id || chosen.isSentBubbleFromSignal) return

    store(chosen.copy(isSentBubbleFromSignal = true))
    ThreadUtil.runOnMain { if (Build.VERSION.SDK_INT >= 30) apply() }
  }

  /** [color], for text on the other person's bubble, made readable if that has a color of its own. */
  @JvmStatic
  @ColorInt
  fun readableOnReceivedBubble(@ColorInt color: Int): Int {
    val bubble = current.receivedBubble ?: return color
    return CustomTheme.readable(color, bubble, contrast = 4.5)
  }

  private fun store(settings: ThemeSettings) {
    chosen = settings
    preferences.edit {
      putString(THEME, settings.id)
      putString(OWN_THEMES, settings.own.joinToString(";") { it.serialize() })
      putBoolean(SENT_BUBBLE_FROM_SIGNAL, settings.isSentBubbleFromSignal)
    }
  }

  private fun readMaterial(): ThemePreset? = if (Build.VERSION.SDK_INT >= 31) ThemePreset.material(application) else null

  /** Takes over the system's colors if they have changed, usually because the wallpaper has. */
  @MainThread
  @RequiresApi(30)
  private fun refreshMaterial() {
    if (chosen.id != ThemePreset.MATERIAL_ID && !materialLoaded) return
    val new = readMaterial()
    materialLoaded = true
    if (new == material) return

    material = new
    if (chosen.id == ThemePreset.MATERIAL_ID) {
      apply()
      CachedInflater.from(application).clear()
    }
  }

  @MainThread
  @RequiresApi(30)
  private fun apply() {
    val lightTheme = colors(chosen, dark = false)
    val darkTheme = colors(chosen, dark = true)
    cachedLight = lightTheme
    cachedDark = darkTheme

    val light = lightTheme.colorOverrides(dark = false)
    val dark = darkTheme.colorOverrides(dark = true)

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

  /** Whether the app will be dark with [settings], as in [updateMode]. */
  fun isDarkWith(settings: ThemeSettings): Boolean = isDark(forcedMode(settings) ?: settings.mode)

  /** The mode that the theme in [settings] only comes in, or null if it follows the user's. */
  fun forcedMode(settings: ThemeSettings): SettingsValues.Theme? {
    val preset = preset(settings)
    return when {
      preset.light == null -> SettingsValues.Theme.DARK
      preset.dark == null -> SettingsValues.Theme.LIGHT
      else -> null
    }
  }

  /** Switches between light and dark if the theme needs it, and back again when that is over. */
  private fun updateMode(activity: AppCompatActivity, settings: ThemeSettings) {
    val own = settings.mode
    val forced = forcedMode(settings)
    val isEnough = forced == null || forced == own
    val new = if (isEnough) own else forced

    preferences.edit {
      putString(PREVIOUS_MODE, if (isEnough) null else own.name)
      putString(FORCED_MODE, if (isEnough) null else new.name)
    }

    if (new != SignalStore.settings.theme) {
      SignalStore.settings.theme = new
      DynamicTheme.setDefaultDayNightMode(activity)
      SplashScreenUtil.setSplashScreenThemeIfNecessary(activity, new)
    }
  }

  /** The user's own light/dark setting: the one from before it was changed for a background, unless they changed it since. */
  private fun ownMode(): SettingsValues.Theme {
    val setting = SignalStore.settings.theme
    val previous = preferences.getString(PREVIOUS_MODE, null)
    return if (previous != null && preferences.getString(FORCED_MODE, null) == setting.name) SettingsValues.Theme.valueOf(previous) else setting
  }

  private fun isDark(mode: SettingsValues.Theme): Boolean = when (mode) {
    SettingsValues.Theme.DARK -> true
    SettingsValues.Theme.LIGHT -> false
    SettingsValues.Theme.SYSTEM -> Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
  }

  private fun Context.resourcesFor(nightMode: Int): Resources {
    val config = Configuration(resources.configuration)
    config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
    return createConfigurationContext(config).resources
  }

  private object ConfigurationObserver : ComponentCallbacks {
    override fun onConfigurationChanged(newConfig: Configuration) {
      if (Build.VERSION.SDK_INT >= 30) refreshMaterial()
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() = Unit
  }

  private object ActivityObserver : Application.ActivityLifecycleCallbacks {
    /** Before the activity reads its theme, and so its first color. */
    @RequiresApi(30)
    override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
      if (chosen.id == ThemePreset.MATERIAL_ID) {
        refreshMaterial()
      }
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
