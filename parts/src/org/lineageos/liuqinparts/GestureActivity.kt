// Copyright (C) 2026 The LineageOS Project
//
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.liuqinparts

import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.preference.SwitchPreferenceCompat
import androidx.preference.TwoStatePreference
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.widget.IllustrationPreference
import com.android.settingslib.widget.MainSwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment

data class GestureEntry(
    val activity: String,
    val key: String,
    val title: Int,
    val summary: Int,
    val illustration: Int,
)

object GestureEntries {
    val all =
        listOf(
            GestureEntry(
                "DoubleTapActivity",
                GestureSettings.DOUBLE_TAP,
                R.string.double_tap_title,
                R.string.double_tap_summary,
                R.raw.double_tap_tablet,
            ),
            GestureEntry(
                "PickupActivity",
                GestureSettings.PICKUP,
                R.string.pickup_title,
                R.string.pickup_summary,
                R.raw.lift_tablet,
            ),
            GestureEntry(
                "PenWakeActivity",
                GestureSettings.PEN,
                R.string.pen_wake_title,
                R.string.pen_wake_summary,
                R.raw.stylus_tap_tablet,
            ),
        )
}

class GestureActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val entry =
            GestureEntries.all.firstOrNull {
                intent.component?.className?.endsWith(".${it.activity}") == true
            }
                ?: run {
                    finish()
                    return
                }
        setTitle(entry.title)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(
                    com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                    GestureFragment().apply {
                        arguments = Bundle().apply { putString("key", entry.key) }
                    },
                )
                .commit()
        }
    }
}

class GestureFragment : SettingsBasePreferenceFragment() {
    private lateinit var entry: GestureEntry
    private lateinit var illustration: IllustrationPreference
    private lateinit var toggle: TwoStatePreference
    private var penActions: PenActionPreferences? = null
    private val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                updatePreferences()
            }
        }

    override fun onCreatePreferences(state: Bundle?, rootKey: String?) {
        entry = GestureEntries.all.first { it.key == requireArguments().getString("key") }
        val context = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(context)
        illustration =
            IllustrationPreference(context).apply {
                lottieAnimationResId = entry.illustration
                setContentDescription(entry.summary)
            }
        preferenceScreen.addPreference(illustration)
        toggle =
            if (entry.key == GestureSettings.DOUBLE_TAP) SwitchPreferenceCompat(context)
            else MainSwitchPreference(context)
        toggle.key = entry.key
        toggle.setTitle(
            if (entry.key == GestureSettings.PEN) R.string.pen_tap_enabled else entry.title
        )
        toggle.setSummary(entry.summary)
        toggle.isIconSpaceReserved = false
        toggle.isPersistent = false
        toggle.setOnPreferenceChangeListener { _, value ->
            GestureSettings.set(context, entry.key, value as Boolean)
        }
        preferenceScreen.addPreference(toggle)
        if (entry.key == GestureSettings.PEN) {
            penActions = PenActionPreferences(this)
        }
    }

    private fun updatePreferences() {
        val context = requireContext()
        toggle.isChecked = GestureSettings.enabled(context, entry.key, context.userId)
        penActions?.let { actions ->
            val app = GestureSettings.penApp(context)
            actions.update(app)
            illustration.lottieAnimationResId =
                if (app == null) entry.illustration else R.raw.stylus_tap_tablet_open_app
        }
    }

    override fun onResume() {
        super.onResume()
        updatePreferences()
        val uri = Settings.System.getUriFor(entry.key)
        val resolver = requireContext().contentResolver
        resolver.registerContentObserver(uri, false, observer)
        if (penActions != null) {
            resolver.registerContentObserver(
                Settings.Secure.getUriFor(GestureSettings.PEN_APP),
                false,
                observer,
            )
        }
    }

    override fun onPause() {
        requireContext().contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }
}
