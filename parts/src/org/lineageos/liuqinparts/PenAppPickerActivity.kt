// Copyright (C) 2026 The LineageOS Project
//
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.liuqinparts

import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.UserHandle
import android.util.DisplayMetrics
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.widget.SelectorWithWidgetPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment

class PenAppPickerActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.pen_action_open_app)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(
                    com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                    PenAppPickerFragment(),
                )
                .commit()
        }
    }

    companion object {
        const val EXTRA_ACTIVATE = "org.lineageos.liuqinparts.extra.ACTIVATE_PEN_APP"
    }
}

class PenAppPickerFragment : SettingsBasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        val activateGesture =
            requireActivity().intent.getBooleanExtra(PenAppPickerActivity.EXTRA_ACTIVATE, false)
        val selectedApp = GestureSettings.penApp(context) ?: PenAppSelection.lastApp(context)
        preferenceScreen = preferenceManager.createPreferenceScreen(context)

        val launcherApps = context.getSystemService(LauncherApps::class.java)
        val apps = launcherApps.getActivityList(null, UserHandle.of(context.userId))
        var checked: SelectorWithWidgetPreference? = null
        for (app in apps.sortedBy { it.label.toString() }) {
            val component = app.componentName
            val row = SelectorWithWidgetPreference(context)
            row.title = app.label
            row.icon = app.getIcon(DisplayMetrics.DENSITY_DEVICE_STABLE)
            row.isPersistent = false
            row.isChecked = component == selectedApp
            if (row.isChecked) checked = row
            row.setOnClickListener {
                if (!activateGesture || GestureSettings.setPenApp(context, component)) {
                    PenAppSelection.remember(context, component)
                    checked?.isChecked = false
                    row.isChecked = true
                    checked = row
                }
            }
            preferenceScreen.addPreference(row)
        }
    }
}
