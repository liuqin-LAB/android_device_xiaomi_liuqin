// Copyright (C) 2026 The LineageOS Project
//
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.liuqinparts

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_INTENT_ACTION
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_INTENT_TARGET_CLASS
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_INTENT_TARGET_PACKAGE
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_KEY
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_SCREEN_TITLE
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_SUMMARY_ON
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_TITLE
import android.provider.SearchIndexablesContract.INDEXABLES_RAW_COLUMNS
import android.provider.SearchIndexablesContract.INDEXABLES_XML_RES_COLUMNS
import android.provider.SearchIndexablesContract.NON_INDEXABLES_KEYS_COLUMNS
import android.provider.SearchIndexablesProvider
import com.android.settingslib.drawer.EntriesProvider.METHOD_GET_DYNAMIC_SUMMARY
import com.android.settingslib.drawer.TileUtils.META_DATA_PREFERENCE_KEYHINT
import com.android.settingslib.drawer.TileUtils.META_DATA_PREFERENCE_SUMMARY

class ConfigPanelSearchIndexablesProvider : SearchIndexablesProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_GET_DYNAMIC_SUMMARY) return super.call(method, arg, extras)
        val key = extras?.getString(META_DATA_PREFERENCE_KEYHINT)
        val entry = GestureEntries.all.firstOrNull { it.key == key } ?: return null
        val context = requireNotNull(context)
        val summary =
            when {
                !GestureSettings.enabled(context, entry.key, context.userId) ->
                    context.getString(R.string.gesture_off)
                entry.key == GestureSettings.PEN -> {
                    val action =
                        if (GestureSettings.penApp(context) == null) {
                            R.string.pen_action_wake
                        } else {
                            R.string.pen_action_open_app
                        }
                    context.getString(
                        R.string.gesture_action_summary,
                        context.getString(R.string.gesture_on),
                        context.getString(action),
                    )
                }
                else -> context.getString(R.string.gesture_on)
            }
        return Bundle().apply { putString(META_DATA_PREFERENCE_SUMMARY, summary) }
    }

    override fun queryXmlResources(projection: Array<String?>?): Cursor =
        MatrixCursor(INDEXABLES_XML_RES_COLUMNS)

    override fun queryNonIndexableKeys(projection: Array<String?>?): Cursor =
        MatrixCursor(NON_INDEXABLES_KEYS_COLUMNS)

    override fun queryRawData(projection: Array<String?>?): Cursor =
        MatrixCursor(INDEXABLES_RAW_COLUMNS).apply {
            val providerContext = requireNotNull(context)
            GestureEntries.all.forEach { entry ->
                val row = arrayOfNulls<Any>(INDEXABLES_RAW_COLUMNS.size)
                row[COLUMN_INDEX_RAW_TITLE] = providerContext.getString(entry.title)
                row[COLUMN_INDEX_RAW_SUMMARY_ON] = providerContext.getString(entry.summary)
                row[COLUMN_INDEX_RAW_KEY] = entry.key
                row[COLUMN_INDEX_RAW_SCREEN_TITLE] = providerContext.getString(entry.title)
                row[COLUMN_INDEX_RAW_INTENT_ACTION] = "android.intent.action.MAIN"
                row[COLUMN_INDEX_RAW_INTENT_TARGET_PACKAGE] = providerContext.packageName
                row[COLUMN_INDEX_RAW_INTENT_TARGET_CLASS] =
                    "${providerContext.packageName}.${entry.activity}"
                addRow(row)
            }
        }

    companion object {
        fun summaryUri(key: String): Uri =
            Uri.parse("content://org.lineageos.liuqinparts/$METHOD_GET_DYNAMIC_SUMMARY/$key")
    }
}
