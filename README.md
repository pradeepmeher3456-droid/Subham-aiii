# Subham AI 3.0
More Than an Assistant. Your Intelligent Personal World.

Build and install: see HOW-TO-BUILD.md.

## Modules
| Module | Files |
|---|---|
| AI Brain | assets/ai.js, java/AiClient.java |
| Voice Engine | assets/voice.js, java/MainActivity.java |
| Memory Engine | assets/memory.js |
| Personal Manager | assets/manager.js |
| Automation and Notification Manager | assets/automation.js, java/Reminders, ReminderReceiver, BootReceiver |
| Study Manager | assets/study.js |
| Device Integration | java/MainActivity.java, NotificationService.java |
| Environment Engine | assets/scene.js |
| Security Manager | java/SecureStore.java, BackupCrypto.java |
| Dashboard and Settings | assets/views.js, more.js |
| Core and shell | assets/core.js, app.js |

The modules are separate files that share one app; they are not separate Gradle modules.

## API configuration
In the app: More > Settings > AI connection. Pick a provider, paste its key, Save.
- **Gemini** (free tier): key from aistudio.google.com/apikey. Default model gemini-3.8-flash.
- **Claude** (paid): key from the Claude Console. Default model claude-haiku-5-5.
- **OpenAI-compatible** (usually paid): enter the full https chat-completions address, the key and the model name.

Keys are encrypted with Android Keystore. Never put a key in the source or on GitHub.

## Backend
No server of your own is needed. The app calls the AI provider you choose, and Open-Meteo for weather
(its free service is for non-commercial use). There is no account or cloud sync.

## GitHub
Keep the repository **private**: app/personal.keystore signs your debug builds.
.github/workflows/build.yml builds the APK and attaches it to a Release on every upload.

## Release build (needs a computer or your own CI setup)
1. Create a key once and keep it safe:
   keytool -genkeypair -keystore release.keystore -alias subham -keyalg RSA -keysize 2048 -validity 10000
2. Set RELEASE_STORE (full path), RELEASE_ALIAS=subham and RELEASE_PASSWORD.
3. Run: gradle assembleRelease   (Gradle 8.11.1, JDK 17, Android SDK 35)
A release build has a different signature, so uninstall the debug app first (back up your data).

## Tests
node tests/logic.test.js
