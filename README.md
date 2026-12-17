# 📱 Universal Screen Translator

Translate English text on your Android screen into Hindi with a floating bubble.

![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![ML Kit](https://img.shields.io/badge/ML%20Kit-On--Device-4285F4)

![UI design mockup](docs/ui-mockup.svg)

*Design mockup, not a screenshot of the running app.*

## ✨ Features
- Draggable floating bubble with edge snapping
- Screen captured only when you tap
- Text detection with ML Kit OCR
- Tap a text block to translate it
- On-device English → Hindi translation, offline after model download
- Copy original or translated text

## ⚙️ How it works
`Tap bubble → Capture one frame → OCR → Select text → Translate → Popup`

## 🛠️ Tech stack
Kotlin · XML + ViewBinding · Coroutines · MediaProjection · Foreground Service · WindowManager · ML Kit

## 📂 Project structure
| File | Role |
|---|---|
| `MainActivity.kt` | Permissions, model download, start/stop |
| `ScreenCaptureService.kt` | Screen capture and popup |
| `TranslationManager.kt` | OCR and translation |
| `Overlays.kt` | Floating bubble and text selection |

## 🚀 Getting started
```bash
git clone https://github.com/jaybarade/ScreenTranslator.git
```
1. Open the folder in Android Studio (JDK 17) and sync Gradle.
2. Run on a real device.
3. Allow **Display over other apps**.
4. Download the Hindi model, then tap **Start translator**.
5. Tap the **अ** bubble, then tap an outlined text block.

Long-press the bubble to stop.

## 🔒 Privacy
- OCR and translation run on your device.
- The app cannot detect sensitive text, so do not scan passwords or OTPs.
- Protected (`FLAG_SECURE`) screens are not bypassed.

## 🗺️ Roadmap
- [ ] AccessibilityService text reading
- [ ] Translation history
- [ ] Settings screen
- [ ] More languages
- [ ] Translate all text

## 👤 Author
[Jay Barade](https://github.com/jaybarade)
