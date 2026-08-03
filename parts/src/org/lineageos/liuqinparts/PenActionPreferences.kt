// Copyright (C) 2026 The LineageOS Project
//
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.liuqinparts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.preference.PreferenceCategory
import com.android.settingslib.widget.SelectorWithWidgetPreference

internal object PenAppSelection {
    private const val LAST_APP = "last_stylus_tap_app"

    private fun preferences(context: Context) =
        context.getSharedPreferences("stylus_tap", Context.MODE_PRIVATE)

    fun lastApp(context: Context): ComponentName? =
        preferences(context).getString(LAST_APP, null)?.let(ComponentName::unflattenFromString)

    fun remember(context: Context, app: ComponentName) {
        preferences(context).edit().putString(LAST_APP, app.flattenToString()).apply()
    }
}

internal class PenActionPreferences(fragment: GestureFragment) {
    private val context: Context = fragment.requireContext()
    private val wake = SelectorWithWidgetPreference(context)
    private val openApp = SelectorWithWidgetPreference(context)
    private var target: ComponentName? = null

    init {
        val category = PreferenceCategory(context)
        category.setTitle(R.string.pen_action_category)
        fragment.preferenceScreen.addPreference(category)
        category.dependency = GestureSettings.PEN

        wake.setTitle(R.string.pen_action_wake)
        wake.isPersistent = false
        wake.setOnClickListener {
            if (openApp.isChecked) {
                target?.let { PenAppSelection.remember(context, it) }
                setActiveApp(null)
            }
        }
        category.addPreference(wake)

        openApp.setTitle(R.string.pen_action_open_app)
        openApp.isPersistent = false
        openApp.setOnClickListener {
            val app = target
            if (app == null) openAppPicker(activate = true)
            else if (!openApp.isChecked) setActiveApp(app)
        }
        openApp.setExtraWidgetOnClickListener { openAppPicker(activate = openApp.isChecked) }
        openApp.setExtraWidgetContentDescription(context.getString(R.string.pen_choose_app))
        category.addPreference(openApp)
    }

    fun update(app: ComponentName?) {
        val saved = app ?: PenAppSelection.lastApp(context)
        val pm = context.packageManager
        val label =
            saved?.let { Intent.makeMainActivity(it).resolveActivityInfo(pm, 0)?.loadLabel(pm) }
        target = saved.takeIf { label != null }
        wake.isChecked = app == null
        openApp.isChecked = app != null
        openApp.summary =
            label
                ?: context.getText(
                    if (app == null) R.string.pen_choose_app_summary else R.string.unavailable
                )
    }

    private fun setActiveApp(app: ComponentName?) {
        if (GestureSettings.setPenApp(context, app)) update(app)
    }

    private fun openAppPicker(activate: Boolean) {
        context.startActivity(
            Intent(context, PenAppPickerActivity::class.java)
                .putExtra(PenAppPickerActivity.EXTRA_ACTIVATE, activate)
        )
    }
}
