package com.listenai.localparlor.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.listenai.localparlor.core.audio.VadConfig
import com.listenai.localparlor.core.modelstore.LocalModel
import com.listenai.localparlor.core.modelstore.ModelDownloadState
import com.listenai.localparlor.ui.parlor.ParlorUiState

@Composable
fun SettingsScreen(
  state: ParlorUiState,
  onDownloadUrlChange: (String) -> Unit,
  onDownloadClick: () -> Unit,
  onSelectModel: (String) -> Unit,
  onVadPositiveThresholdChange: (Float) -> Unit,
  onVadNegativeThresholdChange: (Float) -> Unit,
  onVadMinSpeechMsChange: (Long) -> Unit,
  onVadRedemptionMsChange: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      DownloadSection(
        downloadUrl = state.downloadUrl,
        downloadState = state.downloadState,
        onDownloadUrlChange = onDownloadUrlChange,
        onDownloadClick = onDownloadClick,
      )
    }
    item {
      VadConfigSection(
        config = state.vadConfig,
        onPositiveThresholdChange = onVadPositiveThresholdChange,
        onNegativeThresholdChange = onVadNegativeThresholdChange,
        onMinSpeechMsChange = onVadMinSpeechMsChange,
        onRedemptionMsChange = onVadRedemptionMsChange,
      )
    }
    item {
      Text(
        "本地模型",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    }
    if (state.models.isEmpty()) {
      item {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
          Text(
            "暂无可用 .litertlm 模型",
            modifier = Modifier.padding(14.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else {
      items(state.models, key = { it.path }) { model ->
        ModelRow(
          model = model,
          selected = model.path == state.selectedModelPath,
          onSelect = { onSelectModel(model.path) },
        )
      }
    }
  }
}

@Composable
private fun DownloadSection(
  downloadUrl: String,
  downloadState: ModelDownloadState,
  onDownloadUrlChange: (String) -> Unit,
  onDownloadClick: () -> Unit,
) {
  val isDownloading =
    downloadState is ModelDownloadState.Queued || downloadState is ModelDownloadState.Running
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        "模型下载",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      OutlinedTextField(
        value = downloadUrl,
        onValueChange = onDownloadUrlChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("下载源 URL") },
        minLines = 2,
        maxLines = 4,
      )
      Button(
        onClick = onDownloadClick,
        enabled = downloadUrl.isNotBlank() && !isDownloading,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(Icons.Rounded.CloudDownload, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text(if (isDownloading) "下载任务已提交" else "下载模型")
      }
      DownloadProgress(downloadState)
    }
  }
}

@Composable
private fun DownloadProgress(downloadState: ModelDownloadState) {
  when (downloadState) {
    ModelDownloadState.Idle -> {
      Text(
        "等待下载",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    is ModelDownloadState.Queued -> {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      Text(
        "等待网络后继续下载",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    is ModelDownloadState.Running -> {
      val progress = downloadState.fraction
      if (progress == null) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      } else {
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth(),
        )
      }
      val total = downloadState.totalBytes?.let(::formatBytes) ?: "未知大小"
      val percent = progress?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
      Text(
        "${formatBytes(downloadState.downloadedBytes)} / $total$percent",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    is ModelDownloadState.Completed -> {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
          Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Text("下载完成：${downloadState.model.name}", style = MaterialTheme.typography.bodyMedium)
      }
    }
    is ModelDownloadState.Failed -> {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
          Icons.Rounded.ErrorOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
        )
        Text(
          downloadState.message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}

@Composable
private fun VadConfigSection(
  config: VadConfig,
  onPositiveThresholdChange: (Float) -> Unit,
  onNegativeThresholdChange: (Float) -> Unit,
  onMinSpeechMsChange: (Long) -> Unit,
  onRedemptionMsChange: (Long) -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        "VAD 配置",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      FloatSliderRow(
        label = "唤醒阈值",
        value = config.positiveSpeechThreshold,
        valueText = "${(config.positiveSpeechThreshold * 100).formatOneDecimal()}%",
        valueRange = 0.005f..0.18f,
        onValueChange = onPositiveThresholdChange,
      )
      FloatSliderRow(
        label = "结束阈值",
        value = config.negativeSpeechThreshold,
        valueText = "${(config.negativeSpeechThreshold * 100).formatOneDecimal()}%",
        valueRange = 0.001f..0.12f,
        onValueChange = onNegativeThresholdChange,
      )
      LongSliderRow(
        label = "最短语音",
        value = config.minSpeechMs,
        valueText = "${config.minSpeechMs} ms",
        valueRange = 40f..1_000f,
        onValueChange = onMinSpeechMsChange,
      )
      LongSliderRow(
        label = "静音结束",
        value = config.redemptionMs,
        valueText = "${config.redemptionMs} ms",
        valueRange = 100f..2_000f,
        onValueChange = onRedemptionMsChange,
      )
    }
  }
}

@Composable
private fun FloatSliderRow(
  label: String,
  value: Float,
  valueText: String,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label, style = MaterialTheme.typography.bodyMedium)
      Text(
        valueText,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Slider(
      value = value.coerceIn(valueRange.start, valueRange.endInclusive),
      valueRange = valueRange,
      onValueChange = onValueChange,
    )
  }
}

@Composable
private fun LongSliderRow(
  label: String,
  value: Long,
  valueText: String,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Long) -> Unit,
) {
  FloatSliderRow(
    label = label,
    value = value.toFloat(),
    valueText = valueText,
    valueRange = valueRange,
    onValueChange = { onValueChange(it.toLong()) },
  )
}

@Composable
private fun ModelRow(
  model: LocalModel,
  selected: Boolean,
  onSelect: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    color =
      if (selected) MaterialTheme.colorScheme.primaryContainer
      else MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Psychology,
        contentDescription = null,
        tint =
          if (selected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          model.name,
          style = MaterialTheme.typography.bodyLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          "${formatBytes(model.sizeBytes)} · ${model.path}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(onClick = onSelect, enabled = !selected) {
        Text(if (selected) "已选择" else "选择")
      }
    }
  }
}

private fun formatBytes(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val units = listOf("KB", "MB", "GB")
  var value = bytes.toDouble() / 1024.0
  var index = 0
  while (value >= 1024.0 && index < units.lastIndex) {
    value /= 1024.0
    index += 1
  }
  return "%.1f %s".format(value, units[index])
}

private fun Float.formatOneDecimal(): String = "%.1f".format(this)
