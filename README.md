<div align="center">

<img src="app/src/main/res/drawable/ic_launcher.png" alt="EdgeClaw app icon" width="148" height="148" />

# 🤖 EdgeClaw (`edgeClaw`)

**Android-native on-device AI assistant & autonomous phone-control host.**

Built on Kotlin and Jetpack Compose with local `llama.cpp` inference, Accessibility-based phone automation, floating overlay chat, skills, and scheduled tasks.

[![Kotlin](https://img.shields.io/badge/Kotlin-First-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-UI-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

[⬇️ Repository](https://github.com/padmarajkore/Egde-Claw) · [⚙️ CI / Actions](https://github.com/padmarajkore/Egde-Claw/actions)

</div>

---

## 💡 What is EdgeClaw?

EdgeClaw (`edgeClaw`) is a **single-APK** local-first AI assistant and autonomous Android phone-control agent. It combines durable multi-session chat, extensible `SKILL.md` workflows, scheduled automations, and an Accessibility-powered visual/UI control loop that can run **on-device** (`llama.cpp` GGUF), on your **local network** (LM Studio / Ollama), or via **cloud providers**.

### 🎯 Core Capabilities

| Capability | Description |
|:-----------|:------------|
| 📱 **Autonomous Phone Control** | Screenshot + AccessibilityService loop (`click`, `double_tap`, `long_press`, `type`, `swipe`, `scroll`, `drag`, `open`, `key_event`) |
| 🧠 **On-Device & Local Vision** | Built-in `llama.cpp` JNI runner (`LocalModelProvider`) for GGUF + `mmproj` models, plus LM Studio & Ollama support |
| 🫧 **Floating Chat Overlay** | Persistent floating bubble & mini chat panel (`FloatingChatService`) to trigger tasks over any app |
| 💬 **Chat Sessions** | Durable Room-backed history, SSE streaming, cancel/retry, and `/compact` context management |
| 🔧 **Typed Tools** | Built-in phone control & assistant tools with persisted tool-call/result turns |
| 📜 **SKILL.md Skills** | Bundled, local, and workspace skills with precedence, enable/disable, and `/slash` invocation |
| ⏰ **Scheduled Automations** | `once` · `interval` · `cron`, with `MAIN_SESSION` and `ISOLATED_SESSION` modes |

---

## ✨ Features

### 📸 App Preview

| Chat | Tasks | Skills | Health |
|:----:|:-----:|:------:|:------:|
| <img src="site/assets/screenshots/chat.png" alt="Chat screen" width="190" /> | <img src="site/assets/screenshots/tasks.png" alt="Tasks screen" width="190" /> | <img src="site/assets/screenshots/skills.png" alt="Skills screen" width="190" /> | <img src="site/assets/screenshots/health.png" alt="Health screen" width="190" /> |

### 🤖 Phone Control & Vision Agent
- **Accessibility Service (`AndroidClawAccessibilityService`):** Captures screenshots (Android 11+), inspects the active window node tree, and dispatches gestures (`click`, `double_tap`, `long_press`, `drag`, `swipe`, `scroll`) and text/key events.
- **Vision Navigation Loop (`MaiUiAgentRunner`):** Captures the current screen, sends task + action history to a vision model (`MAI-UI-2B` by default), parses `<thinking>` and `mobile_use` tool calls, and executes steps until completion.
- **Visual Grounding (`MaiUiGroundingService`):** Maps natural-language UI element descriptions to screen coordinates.
- **Floating Overlay (`FloatingBubbleView` / `FloatingChatPanelView`):** Run and monitor tasks from anywhere on the device without switching back to the main app.
- **In-App Control & Guide Tabs:** Dedicated **Control** and **Guide** screens for permissions, local model downloads, and setup walkthroughs.

### 🔌 Providers & Local Inference
- **On-Device GGUF (`LocalModelProvider` / `LocalModelManager`):** Downloads and runs quantized GGUF models + vision projectors (`mmproj`) directly on-device via `org.nehuatl.llamacpp.LlamaHelper` (`llama.cpp` JNI).
- **Local Network Vision Servers:**
  - `LM Studio (MAI-UI Local)`
  - `Ollama (MAI-UI Local)`
- **Cloud & Remote Providers:**
  - `OpenAI-compatible`
  - `OpenAI Codex` (device-code OAuth + Codex Responses transport)
  - `NVIDIA NIM`
  - `Claude` (native Anthropic Messages API)
  - `Gemini` (OpenAI-compatible endpoint)
  - `DeepSeek`, `MiniMax`, `GLM`, `Kimi`
  - `Fake (offline)` for deterministic local testing
- **Security & Context:** Encrypted API key and OAuth credential storage (`AndroidProviderSecretStore`), plus budgeted prompt assembly via `ContextWindowManager`.

### 📜 Skills, Tools & Scheduling
- **Skills:** Bundled, local, and workspace `SKILL.md` loading with precedence and slash invocation.
- **Automation:** `once` / `interval` / `cron` scheduling via WorkManager, exact-alarm degradation, task run history, and scheduler diagnostics.

---

## 🏗️ Tech Stack

- **Language:** Kotlin
- **UI:** Jetpack Compose + Android Views (floating overlay)
- **On-Device Inference:** `llama.cpp` JNI (`org.nehuatl.llamacpp`)
- **Phone Automation:** Android `AccessibilityService` + Overlay (`SYSTEM_ALERT_WINDOW`)
- **Persistence:** Room + DataStore
- **Background:** WorkManager
- **Networking & Serialization:** OkHttp + `kotlinx-serialization`

---

## 🚀 Getting Started

### Prerequisites
- JDK 17+
- Android SDK (API 31+, Android 11+ / API 30+ recommended for `AccessibilityService.takeScreenshot`)
- Android NDK / CMake (if building native `llama.cpp` JNI targets)

### Build & Test

```bash
export JAVA_HOME=/path/to/jdk17

# Debug build
./gradlew :app:assembleDebug

# Formatting, unit tests, and lint
./scripts/run_ktlint.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

If Gradle cannot reach Google Maven from WSL but direct `curl` downloads work:

```bash
./scripts/seed_android_build_local_maven.sh
./gradlew --offline :app:assembleDebug :app:lintDebug
```

For PATH-independent `adb` access from this repo:

```bash
./scripts/adb.sh devices -l
```

### Release Artifacts

```bash
./gradlew :app:assembleRelease
./gradlew :app:bundleRelease

# Or all packaging lanes at once
./gradlew :app:assembleQa :app:assembleRelease :app:bundleRelease
```

### 📱 Device Validation (Windows AVD from WSL)

```bash
ANDROIDCLAW_JAVA_HOME=/path/to/jdk17 \
  ./scripts/run_windows_android_test.sh \
  --avd AndroidClawApi34 \
  --test-class ai.androidclaw.app.MainActivitySmokeTest,ai.androidclaw.runtime.scheduler.TaskExecutionWorkerSmokeTest,ai.androidclaw.app.OnboardingProviderSetupSmokeTest,ai.androidclaw.feature.tasks.TasksScreenSmokeTest

ANDROIDCLAW_JAVA_HOME=/path/to/jdk17 \
  ./scripts/run_exact_alarm_regression.sh \
  --api34-avd AndroidClawApi34 \
  --api31-avd AndroidClawApi31
```

---

## 🗺️ Roadmap

| Status | Item |
|:------:|:-----|
| ✅ | AccessibilityService phone control + floating chat overlay |
| ✅ | MAI-UI-2B vision agent loop (LM Studio, Ollama, and on-device `llama.cpp` GGUF) |
| ✅ | Native Anthropic, OpenAI Codex OAuth, NVIDIA NIM, and OpenAI-compatible providers |
| ✅ | Session-summary compaction, search, and export |
| 🔲 | Faster hybrid on-device perception + small text-LLM action loop (e.g., Mirage + Qwen3/LFM2) |
| 🔲 | Baseline Profiles for startup optimization |

---

## 🤝 Contributing

Contributions, issues, and feature requests are welcome! Feel free to open an issue or submit a pull request.

## 📄 License

Apache-2.0. See [LICENSE](LICENSE).
