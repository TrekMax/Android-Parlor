# Local Parlor

Local Parlor 是一个参考 `parlor` 与 Google AI Edge `gallery` 构建的 Android 本地语音对话 App。项目使用 Kotlin、Compose、CameraX、LiteRT-LM 与 Android TTS，目标是在手机本机完成语音采集、画面采集、模型理解和语音播报。

## 当前能力

- 免按键语音交互：`AudioRecord` 持续采集，`SherpaOnnxVad` 自动判断说话开始和结束。
- 摄像头辅助理解：摄像头打开时，说话结束会抓取最近一帧并随音频提交给模型。
- 语音转写展示：模型先转写音频，界面先显示用户原话，再展示回答。
- 对话式回答：LiteRT-LM 接收音频、可选画面和短提示，回答保持短、自然、口语化。
- 语音播报回复：回复文本按句切分后交给 Android TTS 队列，尽早开始播放。
- 状态反馈：界面区分 `Loading` / `Listening` / `Thinking` / `Speaking` / `Disconnected`，并通过状态点、摄像头边框、波形和文字反馈阶段。
- VAD 调试：主页显示实时音量、阈值、状态转换和输入抑制状态；录音链路输出状态转换日志。
- 回声抑制：AI 播放和播放后 1200ms 冷却期间抑制 VAD 输入，降低误触发。
- 确定性查询：内置当前时间/日期和当前天气查询，天气使用 Open-Meteo。
- 单会话限制：进程内只允许一个活跃语音会话，第二个会话会进入 `Disconnected`。
- 模型管理：设置页可配置 `.litertlm` 下载源、触发后台下载并查看进度；主页可选择本地模型和加载方式。
- 输入方式：主页底部支持文本输入；摄像头预览位于顶部并支持前后切换。

## 模型配置

默认会在 App 外部私有目录的 `models/` 下查找 `.litertlm` 文件。首次启动如果没有可用模型，主页会提示进入设置页下载或放入本地模型。设置页下载由 WorkManager 后台任务执行，下载中断后会保留 `.part` 文件；下载源支持 HTTP Range 时可断点续传。设置页默认下载源为：

```text
https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm
```

部署者可以通过 Gradle property 或环境变量覆盖：

```bash
LOCAL_MODEL_DIR=/sdcard/Android/data/com.listenai.localparlor/files/models \
DEFAULT_TTS_VOICE_NAME=your_android_tts_voice \
./gradlew assembleDebug
```

可配置项：

- `LOCAL_MODEL_DIR`：本地 `.litertlm` 文件或目录。
- `DEFAULT_MODEL_URL`：设置页默认模型下载地址。
- `DEFAULT_TTS_VOICE_NAME`：Android TTS 固定音色名称。
- `TTS_VOICE_DESCRIPTION`：音色描述，保留给本地 TTS 后端使用。
- `TTS_REFERENCE_AUDIO` / `TTS_REFERENCE_TEXT`：参考音频和文本配置，保留给本地 TTS 后端使用。

主页加载方式支持 `GPU`、`CPU`、`自动切换`，默认 `GPU`。`自动切换` 会先尝试 GPU，失败后降级到 CPU。

## VAD 配置

设置页提供 Sherpa ONNX VAD 的唤醒阈值、结束阈值、最短语音时长和静音结束时长。配置会保存到本机偏好设置，并在录音器重建后生效。调试时可结合主页 VAD 面板和 Logcat 中的 `VoiceActivityRecorder` 日志观察状态转换。

## 常用命令

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Agent 协作规范位于 `.agents/README.md`，固定命令位于 `.agents/commands/`。
