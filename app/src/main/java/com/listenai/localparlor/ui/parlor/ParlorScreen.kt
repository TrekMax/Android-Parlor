package com.listenai.localparlor.ui.parlor

import android.Manifest
import android.content.pm.PackageManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.listenai.localparlor.core.audio.VadState
import com.listenai.localparlor.core.model.ModelLoadMode
import com.listenai.localparlor.core.modelstore.LocalModel
import com.listenai.localparlor.ui.settings.SettingsScreen

private const val DiagnosticsPage = 0
private const val ConversationPage = 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParlorScreen(
  modifier: Modifier = Modifier,
  viewModel: ParlorViewModel = viewModel(),
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var hasRecordPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      result ->
      hasRecordPermission = result[Manifest.permission.RECORD_AUDIO] == true || hasRecordPermission
      hasCameraPermission = result[Manifest.permission.CAMERA] == true || hasCameraPermission
    }

  LaunchedEffect(Unit) {
    permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA))
  }
  LaunchedEffect(hasRecordPermission) {
    if (hasRecordPermission) {
      viewModel.start()
    }
  }
  val pagerState = rememberPagerState(initialPage = ConversationPage) { 2 }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              if (state.showSettings) "设置" else "Local Parlor",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              if (state.showSettings) "模型下载与选择" else "本地多模态语音会话",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          if (state.showSettings) {
            IconButton(onClick = viewModel::closeSettings) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
          }
        },
        actions = {
          if (!state.showSettings) {
            IconButton(onClick = viewModel::openSettings) {
              Icon(Icons.Rounded.Settings, contentDescription = "Settings")
            }
            IconButton(
              enabled = hasCameraPermission,
              onClick = viewModel::toggleCamera,
            ) {
              Icon(
                if (state.cameraEnabled && hasCameraPermission) Icons.Rounded.Videocam
                else Icons.Rounded.VideocamOff,
                contentDescription = "Camera",
              )
            }
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
      )
    },
    bottomBar = {
      if (!state.showSettings && pagerState.currentPage == ConversationPage) {
        TextInputBar(
          text = state.typedMessage,
          enabled = state.phase == ConversationPhase.Listening,
          onTextChange = viewModel::setTypedMessage,
          onSubmit = viewModel::submitTypedMessage,
          modifier =
            Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.background)
              .imePadding()
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 10.dp),
        )
      }
    },
  ) { contentPadding ->
    if (state.showSettings) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(contentPadding)
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        SettingsScreen(
          state = state,
          onDownloadUrlChange = viewModel::setDownloadUrl,
          onDownloadClick = viewModel::downloadModel,
          onSelectModel = viewModel::selectModel,
          onVadPositiveThresholdChange = viewModel::setVadPositiveSpeechThreshold,
          onVadNegativeThresholdChange = viewModel::setVadNegativeSpeechThreshold,
          onVadMinSpeechMsChange = viewModel::setVadMinSpeechMs,
          onVadRedemptionMsChange = viewModel::setVadRedemptionMs,
          modifier = Modifier.fillMaxWidth().weight(1f),
        )
      }
    } else {
      val density = LocalDensity.current
      val imeVisible = WindowInsets.ime.getBottom(density) > 0
      val bottomContentPadding = contentPadding.calculateBottomPadding()
      HorizontalPager(
        state = pagerState,
        modifier =
          Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = contentPadding.calculateTopPadding()),
      ) { page ->
        when (page) {
          DiagnosticsPage ->
            DiagnosticsPageContent(
              state = state,
              onSelectModel = viewModel::selectModel,
              onSelectLoadMode = viewModel::selectModelLoadMode,
              onOpenSettings = viewModel::openSettings,
            )
          ConversationPage ->
            ConversationPageContent(
              state = state,
              hasRecordPermission = hasRecordPermission,
              hasCameraPermission = hasCameraPermission,
              imeVisible = imeVisible,
              bottomContentPadding = bottomContentPadding,
              onToggleFacing = viewModel::toggleCameraFacing,
              onFrame = viewModel::onCameraFrame,
              onRequestPermissions = {
                permissionLauncher.launch(
                  arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                )
              },
            )
        }
      }
    }
  }
}

@Composable
private fun DiagnosticsPageContent(
  state: ParlorUiState,
  onSelectModel: (String) -> Unit,
  onSelectLoadMode: (ModelLoadMode) -> Unit,
  onOpenSettings: () -> Unit,
) {
  LazyColumn(
    modifier =
      Modifier.fillMaxSize()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = 12.dp),
    contentPadding = PaddingValues(bottom = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      ModelAndVadPanel(
        state = state,
        onSelectModel = onSelectModel,
        onSelectLoadMode = onSelectLoadMode,
        onOpenSettings = onOpenSettings,
      )
    }
  }
}

@Composable
private fun ConversationPageContent(
  state: ParlorUiState,
  hasRecordPermission: Boolean,
  hasCameraPermission: Boolean,
  imeVisible: Boolean,
  bottomContentPadding: Dp,
  onToggleFacing: () -> Unit,
  onFrame: (android.graphics.Bitmap) -> Unit,
  onRequestPermissions: () -> Unit,
) {
  val turns = conversationTurnsNewestFirst(state.turns)
  val listState = rememberLazyListState()
  LaunchedEffect(turns.firstOrNull()?.id) {
    if (turns.isNotEmpty()) {
      listState.animateScrollToItem(0)
    }
  }

  Column(
    modifier =
      Modifier.fillMaxSize()
        .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    CameraStage(
      state = state,
      cameraAvailable = hasCameraPermission,
      compact = imeVisible,
      onToggleFacing = onToggleFacing,
      onFrame = onFrame,
    )
    StatusHeader(state = state)
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxWidth().weight(1f),
      contentPadding = PaddingValues(bottom = bottomContentPadding + 4.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      items(turns, key = { it.id }) { turn ->
        ConversationTurnCard(turn = turn)
      }
      if (!hasRecordPermission) {
        item {
          Button(
            onClick = onRequestPermissions,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Rounded.Mic, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("启用语音会话")
          }
        }
      }
    }
  }
}

@Composable
private fun StatusHeader(state: ParlorUiState) {
  val color = phaseColor(state.phase)
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(Modifier.size(12.dp).background(color, CircleShape))
      Icon(phaseIcon(state.phase), contentDescription = null, tint = color)
      Column(Modifier.weight(1f)) {
        Text(
          state.phase.label,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          state.statusText,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        "${(state.amplitude * 100).toInt()}%",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun ModelAndVadPanel(
  state: ParlorUiState,
  onSelectModel: (String) -> Unit,
  onSelectLoadMode: (ModelLoadMode) -> Unit,
  onOpenSettings: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(Modifier.fillMaxWidth()) {
      ModelSelector(
        state = state,
        onSelectModel = onSelectModel,
        onSelectLoadMode = onSelectLoadMode,
        onOpenSettings = onOpenSettings,
      )
      HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
      )
      VadDebugPanel(state = state)
    }
  }
}

@Composable
private fun ModelSelector(
  state: ParlorUiState,
  onSelectModel: (String) -> Unit,
  onSelectLoadMode: (ModelLoadMode) -> Unit,
  onOpenSettings: () -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  val selectedModel = state.models.firstOrNull { it.path == state.selectedModelPath }
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        Icons.Rounded.Psychology,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          "当前模型",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          selectedModel?.name ?: "未选择模型",
          style = MaterialTheme.typography.bodyLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Box {
        TextButton(enabled = state.models.isNotEmpty(), onClick = { expanded = true }) {
          Text("选择")
          Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
          state.models.forEach { model ->
            DropdownMenuItem(
              text = { ModelMenuItem(model = model) },
              leadingIcon = {
                if (model.path == state.selectedModelPath) {
                  Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                }
              },
              onClick = {
                expanded = false
                onSelectModel(model.path)
              },
            )
          }
        }
      }
      IconButton(onClick = onOpenSettings) {
        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
      }
    }
    Text(
      "加载方式",
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      ModelLoadMode.entries.forEach { mode ->
        FilterChip(
          selected = state.modelLoadMode == mode,
          onClick = { onSelectLoadMode(mode) },
          label = { Text(mode.label) },
        )
      }
    }
  }
}

@Composable
private fun ModelMenuItem(model: LocalModel) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(model.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(
      formatBytes(model.sizeBytes),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun CameraStage(
  state: ParlorUiState,
  cameraAvailable: Boolean,
  compact: Boolean,
  onToggleFacing: () -> Unit,
  onFrame: (android.graphics.Bitmap) -> Unit,
) {
  val borderColor = phaseColor(state.phase)
  val sizeModifier =
    if (compact) {
      Modifier.fillMaxWidth().height(156.dp)
    } else {
      Modifier.fillMaxWidth().aspectRatio(16f / 9f)
    }
  Box(
    modifier =
      sizeModifier
        .clip(RoundedCornerShape(8.dp))
        .border(3.dp, borderColor, RoundedCornerShape(8.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant),
  ) {
    if (state.cameraEnabled && cameraAvailable) {
      CameraPreview(
        enabled = true,
        facing = state.cameraFacing,
        onFrame = onFrame,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          Icons.Rounded.VideocamOff,
          contentDescription = null,
          modifier = Modifier.size(42.dp),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          "仅语音",
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = MaterialTheme.typography.titleMedium,
        )
      }
    }
    if (cameraAvailable) {
      AssistChip(
        onClick = onToggleFacing,
        enabled = state.cameraEnabled,
        label = { Text(state.cameraFacing.label) },
        leadingIcon = { Icon(Icons.Rounded.Cameraswitch, contentDescription = null) },
        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
      )
    }
    Waveform(
      values = state.waveform,
      color = borderColor,
      modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(54.dp),
    )
  }
}

@Composable
private fun VadDebugPanel(state: ParlorUiState) {
  val amplitudePercent = (state.amplitude.coerceIn(0f, 1f) * 100).toInt()
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        Icons.Rounded.GraphicEq,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
      Text(
        "VAD 调试",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        "${state.vadState.label()} · ${state.vadEvent}",
        modifier = Modifier.weight(1f),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        "$amplitudePercent%",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    LinearProgressIndicator(
      progress = { state.amplitude.coerceIn(0f, 1f) },
      modifier = Modifier.fillMaxWidth(),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        "唤醒 ${(state.vadConfig.positiveSpeechThreshold * 100).formatPercent()}%",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        "结束 ${(state.vadConfig.negativeSpeechThreshold * 100).formatPercent()}%",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        "转换 ${state.vadTransition}",
        modifier = Modifier.weight(1f),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Text(
      if (state.inputSuppressed) "输入抑制：开启" else "输入抑制：关闭",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun TranscriptPanel(state: ParlorUiState) {
  AnimatedVisibility(visible = state.currentTranscript.isNotBlank() || state.currentReply.isNotBlank()) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(8.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
      Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.currentTranscript.isNotBlank()) {
          AssistChip(
            onClick = {},
            label = { Text(state.currentTranscript) },
            leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
          )
        }
        if (state.currentReply.isNotBlank()) {
          Text(
            state.currentReply,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TextInputBar(
  text: String,
  enabled: Boolean,
  onTextChange: (String) -> Unit,
  onSubmit: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val focusRequester = remember { FocusRequester() }
  val focusManager = LocalFocusManager.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val context = LocalContext.current
  val view = LocalView.current
  @Suppress("DEPRECATION")
  fun showKeyboard() {
    if (!enabled) return
    focusRequester.requestFocus()
    view.post {
      val inputMethodManager = context.getSystemService(InputMethodManager::class.java)
      fun requestShow() {
        keyboardController?.show()
        inputMethodManager?.showSoftInput(view, InputMethodManager.SHOW_FORCED)
      }
      requestShow()
      view.postDelayed(::requestShow, 160L)
      view.postDelayed(::requestShow, 360L)
    }
  }
  fun submitText() {
    if (!enabled || text.isBlank()) return
    keyboardController?.hide()
    focusManager.clearFocus()
    onSubmit()
  }
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = text,
        onValueChange = onTextChange,
        modifier =
          Modifier.weight(1f)
            .heightIn(min = 56.dp)
            .focusRequester(focusRequester)
            .onFocusChanged { focusState ->
              if (focusState.isFocused) {
                showKeyboard()
              }
            },
        enabled = enabled,
        singleLine = true,
        placeholder = {
          Text(
            "输入文字对话",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = RoundedCornerShape(8.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions =
          KeyboardActions(
            onSend = {
              submitText()
            }
          ),
      )
      IconButton(enabled = enabled && text.isNotBlank(), onClick = ::submitText) {
        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
      }
    }
  }
}

@Composable
private fun ConversationTurnCard(turn: ConversationTurn) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surface,
  ) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      if (turn.transcript.isNotBlank()) {
        Text(
          "你：${turn.transcript}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (turn.reply.isNotBlank()) {
        Text(turn.reply, style = MaterialTheme.typography.bodyLarge)
      }
      if (turn.imageAttached) {
        Text(
          "已附当前画面",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.tertiary,
        )
      }
    }
  }
}

@Composable
private fun Waveform(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier.background(Color.Black.copy(alpha = 0.18f))) {
    if (values.isEmpty()) return@Canvas
    val gap = size.width / values.size
    values.forEachIndexed { index, value ->
      val barHeight = (size.height * value.coerceIn(0.04f, 1f)).coerceAtLeast(4f)
      val x = index * gap + gap / 2
      drawLine(
        color = color.copy(alpha = 0.82f),
        start = Offset(x, size.height / 2 - barHeight / 2),
        end = Offset(x, size.height / 2 + barHeight / 2),
        strokeWidth = gap.coerceAtMost(8f) * 0.55f,
        cap = StrokeCap.Round,
      )
    }
    drawRect(
      color = Color.Transparent,
      size = Size(size.width, size.height),
    )
  }
}

private fun phaseColor(phase: ConversationPhase): Color =
  when (phase) {
    ConversationPhase.Loading -> Color(0xFF6C7A00)
    ConversationPhase.Listening -> Color(0xFF16855A)
    ConversationPhase.Thinking -> Color(0xFFB76000)
    ConversationPhase.Speaking -> Color(0xFF1769AA)
    ConversationPhase.Disconnected -> Color(0xFFC2412D)
  }

private fun phaseIcon(phase: ConversationPhase) =
  when (phase) {
    ConversationPhase.Loading -> Icons.Rounded.Psychology
    ConversationPhase.Listening -> Icons.Rounded.Mic
    ConversationPhase.Thinking -> Icons.Rounded.Psychology
    ConversationPhase.Speaking -> Icons.Rounded.RecordVoiceOver
    ConversationPhase.Disconnected -> Icons.Rounded.CloudOff
  }

private fun VadState.label(): String =
  when (this) {
    VadState.Idle -> "Idle"
    VadState.PossibleSpeech -> "Possible"
    VadState.Speech -> "Speech"
  }

internal fun conversationTurnsNewestFirst(turns: List<ConversationTurn>): List<ConversationTurn> =
  turns.asReversed()

private fun Float.formatPercent(): String = "%.1f".format(this)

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
