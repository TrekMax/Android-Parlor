package com.listenai.localparlor.core.modelstore

import android.content.Context
import android.content.SharedPreferences
import com.listenai.localparlor.BuildConfig
import com.listenai.localparlor.core.audio.VadConfig
import com.listenai.localparlor.core.audio.sanitized
import com.listenai.localparlor.core.model.ModelLoadMode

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

  var modelLoadMode: ModelLoadMode
    get() =
      prefs.getString(KEY_MODEL_LOAD_MODE, null)?.let { value ->
        runCatching { ModelLoadMode.valueOf(value) }.getOrNull()
      } ?: ModelLoadMode.Gpu
    set(value) {
      prefs.edit().putString(KEY_MODEL_LOAD_MODE, value.name).apply()
    }

  var vadConfig: VadConfig
    get() {
      val defaults = VadConfig()
      val hasSherpaVadConfig =
        prefs.getString(KEY_VAD_ENGINE_VERSION, null) == VAD_ENGINE_SHERPA_ONNX
      return VadConfig(
          sampleRate = prefs.getInt(KEY_VAD_SAMPLE_RATE, defaults.sampleRate),
          positiveSpeechThreshold =
            if (hasSherpaVadConfig) {
              prefs.getFloat(KEY_VAD_POSITIVE_THRESHOLD, defaults.positiveSpeechThreshold)
            } else {
              defaults.positiveSpeechThreshold
            },
          negativeSpeechThreshold =
            if (hasSherpaVadConfig) {
              prefs.getFloat(KEY_VAD_NEGATIVE_THRESHOLD, defaults.negativeSpeechThreshold)
            } else {
              defaults.negativeSpeechThreshold
            },
          minSpeechMs = prefs.getLong(KEY_VAD_MIN_SPEECH_MS, defaults.minSpeechMs),
          redemptionMs = prefs.getLong(KEY_VAD_REDEMPTION_MS, defaults.redemptionMs),
          preSpeechPadMs = prefs.getLong(KEY_VAD_PRE_SPEECH_PAD_MS, defaults.preSpeechPadMs),
          maxSpeechMs = prefs.getLong(KEY_VAD_MAX_SPEECH_MS, defaults.maxSpeechMs),
        )
        .sanitized()
    }
    set(value) {
      val sanitized = value.sanitized()
      prefs
        .edit()
        .putString(KEY_VAD_ENGINE_VERSION, VAD_ENGINE_SHERPA_ONNX)
        .putInt(KEY_VAD_SAMPLE_RATE, sanitized.sampleRate)
        .putFloat(KEY_VAD_POSITIVE_THRESHOLD, sanitized.positiveSpeechThreshold)
        .putFloat(KEY_VAD_NEGATIVE_THRESHOLD, sanitized.negativeSpeechThreshold)
        .putLong(KEY_VAD_MIN_SPEECH_MS, sanitized.minSpeechMs)
        .putLong(KEY_VAD_REDEMPTION_MS, sanitized.redemptionMs)
        .putLong(KEY_VAD_PRE_SPEECH_PAD_MS, sanitized.preSpeechPadMs)
        .putLong(KEY_VAD_MAX_SPEECH_MS, sanitized.maxSpeechMs)
        .apply()
    }

  companion object {
    private const val KEY_SELECTED_MODEL_PATH = "selected_model_path"
    private const val KEY_DOWNLOAD_URL = "download_url"
    private const val KEY_ACTIVE_DOWNLOAD_WORK_ID = "active_download_work_id"
    private const val KEY_MODEL_LOAD_MODE = "model_load_mode"
    private const val KEY_VAD_ENGINE_VERSION = "vad_engine_version"
    private const val VAD_ENGINE_SHERPA_ONNX = "sherpa_onnx"
    private const val KEY_VAD_SAMPLE_RATE = "vad_sample_rate"
    private const val KEY_VAD_POSITIVE_THRESHOLD = "vad_positive_threshold"
    private const val KEY_VAD_NEGATIVE_THRESHOLD = "vad_negative_threshold"
    private const val KEY_VAD_MIN_SPEECH_MS = "vad_min_speech_ms"
    private const val KEY_VAD_REDEMPTION_MS = "vad_redemption_ms"
    private const val KEY_VAD_PRE_SPEECH_PAD_MS = "vad_pre_speech_pad_ms"
    private const val KEY_VAD_MAX_SPEECH_MS = "vad_max_speech_ms"
  }
}
