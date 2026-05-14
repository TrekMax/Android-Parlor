package com.listenai.localparlor.core.modelstore

import android.content.Context
import android.content.SharedPreferences
import com.listenai.localparlor.BuildConfig

class ModelSettingsStore(context: Context) {
  private val prefs: SharedPreferences =
    context.getSharedPreferences("model_settings", Context.MODE_PRIVATE)

  var selectedModelPath: String?
    get() = prefs.getString(KEY_SELECTED_MODEL_PATH, null)?.takeIf { it.isNotBlank() }
    set(value) {
      prefs.edit().putString(KEY_SELECTED_MODEL_PATH, value.orEmpty()).apply()
    }

  var downloadUrl: String
    get() =
      prefs.getString(KEY_DOWNLOAD_URL, null)?.takeIf { it.isNotBlank() }
        ?: BuildConfig.DEFAULT_MODEL_URL
    set(value) {
      prefs.edit().putString(KEY_DOWNLOAD_URL, value.trim()).apply()
    }

  var activeDownloadWorkId: String?
    get() = prefs.getString(KEY_ACTIVE_DOWNLOAD_WORK_ID, null)?.takeIf { it.isNotBlank() }
    set(value) {
      prefs.edit().putString(KEY_ACTIVE_DOWNLOAD_WORK_ID, value.orEmpty()).apply()
    }

  companion object {
    private const val KEY_SELECTED_MODEL_PATH = "selected_model_path"
    private const val KEY_DOWNLOAD_URL = "download_url"
    private const val KEY_ACTIVE_DOWNLOAD_WORK_ID = "active_download_work_id"
  }
}
