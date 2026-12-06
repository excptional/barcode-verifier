# Barcode Verifier (native Android)

Live multi-barcode verification: every barcode visible in the camera feed is decoded, checked
against the batch's valid-code list, and marked on screen (green tick / red cross / amber) at the
barcode's position, frame by frame. A guidance engine shows live hints ("Move closer", "Hold
steady", "Too dark", ...). Everything in the live loop runs on-device; no network is used.

## Stack
Kotlin, Jetpack Compose, CameraX (+ MlKitAnalyzer), ML Kit Barcode Scanning (bundled, offline),
Room. Manual DI (AppContainer). minSdk 26, targetSdk/compileSdk 35.

## Build & run
1. Install Android Studio (Ladybug 2024.2 or newer) with JDK 17+ (bundled).
2. File > Open > select this folder. Let Gradle sync finish (first sync downloads dependencies).
3. Connect a REAL phone (USB debugging on). The emulator camera is not suitable for testing.
4. Run the `app` configuration. Grant the camera permission.
5. Open the bundled "Sample batch (demo)", tap Scan, and point the phone at
   `SampleCodes/test_sheet.png` (on a screen or printed).
6. Unit tests: ./gradlew :app:testDebugUnitTest

## How it works
CameraX -> BarcodeFrameAnalyzer (ML Kit multi-barcode + luma quality metrics, same frame)
-> ScanController: Verifier (HashSet) -> CodeTracker (smoothing, 250 ms hold, fade)
-> HintRules/HintEngine -> ScanUiState -> OverlayCanvas + hint banner + counters.

## Behaviour notes
- GS1 codes (DataMatrix / GS1-128 / QR) are matched by GTIN+serial by default (Settings).
  Plain codes match on the exact string. Expiry (AI 17) in the past -> amber clock.
- The same value seen twice in ONE frame = duplicate (amber "!"). Seeing a code again after it left
  the view is NOT a duplicate; it keeps its earlier verdict and is not double-counted.
- Import format: text/CSV, one valid code per line.

## Tuning (all thresholds in domain/Models.kt > Config)
Turn on Settings > Debug overlay to see fps, brightness (luma), sharpness, glare %, gyro.
Adjust DARK_LUMA, BLUR_SHARPNESS, FAST_MOTION_RAD_S, GLARE_FRACTION, MIN_CODE_REL_WIDTH,
SKEW_RATIO, SMOOTHING on your real packaging and phones. Defaults are starting guesses.

## Known limitations / next steps
- "Found but unreadable" (yellow ?) needs a CandidateDetector (interface + NoOp provided in
  camera/CandidateDetector.kt). Plug in a TFLite detector trained on your packs, or ZXing-cpp on crops.
- Whole batch is loaded into memory (fine up to ~1M codes). For more, put a Bloom filter in front.
- Backend sync (Spring Boot + PostgreSQL) is not included; Repository is the place to add it.
- ARCore anchoring (keep marks after a code leaves the frame) is a later phase.
