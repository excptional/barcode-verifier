# Barcode Verifier

**Live multi-barcode verification for Android.** Point the phone at a batch of products (for example
medicine containers). Every barcode visible in the camera feed is decoded, checked against the
batch's list of valid codes, and marked **on the barcode itself** with a green tick, red cross or
amber warning, frame by frame, even while the phone moves. A guidance engine tells the user how to
get better reads ("Move closer", "Hold steady", "Too dark, turn on torch", ...).

Everything in the live loop runs **on the device**. No network call is made per frame, and no
camera image ever leaves the phone.

---

## Contents

1. [What the app does](#1-what-the-app-does)
2. [Technology stack](#2-technology-stack)
3. [Solution architecture](#3-solution-architecture)
4. [How it works, step by step](#4-how-it-works-step-by-step)
5. [Domain logic in detail](#5-domain-logic-in-detail)
6. [Data model and import format](#6-data-model-and-import-format)
7. [Configuration and tuning](#7-configuration-and-tuning)
8. [Build and run](#8-build-and-run)
9. [Testing](#9-testing)
10. [Performance design](#10-performance-design)
11. [Privacy and security](#11-privacy-and-security)
12. [Known limitations](#12-known-limitations)
13. [Roadmap](#13-roadmap)
14. [Troubleshooting](#14-troubleshooting)
15. [Project structure](#15-project-structure)

---

## 1. What the app does

### The problem
In pharma, warehouse and retail checks, a worker must confirm that every item in a batch is
genuine and expected. Scanning one barcode at a time is slow, and counterfeit or duplicated codes
are easy to miss.

### The solution
1. The user imports a list of valid codes for a batch (text or CSV, one code per line).
2. The user opens the batch and scans. The camera shows a live preview.
3. All barcodes in view, any number, are read at the same time.
4. Each code is looked up in the batch list. A mark is drawn at the barcode's position.
5. The user finishes, sees a summary, and can export the scan events as CSV.

### Overlay states

| Mark | Meaning | Shape |
|---|---|---|
| Green outline, **tick** | Code is in the batch list | Check mark |
| Red outline, **cross** | Code is not in the batch list | Cross |
| Amber outline, **"!"** | Duplicate: the same value appears twice in one frame | Exclamation |
| Amber outline, **clock** | Code is in the list but its GS1 expiry date has passed | Clock hands |

Status shapes differ as well as colours, so the app works for colour-blind users.

### Live guidance hints

One hint is shown at a time, in priority order:

| Priority | Hint | Triggered by |
|---|---|---|
| 1 | Too dark, turn on the torch | Low average brightness |
| 2 | Hold steady | Fast phone motion (gyroscope), or a blurry frame with no codes |
| 3 | Tilt the phone to reduce glare | Many near-white pixels with no codes decoded |
| 4 | Move closer | Smallest decoded code is a small share of the view |
| 4 | Move back a little | A code is very large or touches the screen edge |
| 5 | Hold the phone parallel to the pack | Strong perspective skew on a decoded code |
| 5 | Some codes are not readable yet | Candidate regions exceed decoded codes (needs a candidate detector) |
| 8 | Point at the barcodes | No code seen for 2 s |
| 9 | Try rotating the phone or moving closer | No code seen for 4.5 s |

### Other features
- Batch management: import, list, delete. A demo batch is installed on first launch.
- Live counters: in view / verified / invalid / duplicate / expired.
- Haptic and sound feedback, rate-limited so many new codes do not buzz repeatedly.
- Torch toggle, tap-to-focus and pinch-to-zoom (CameraX defaults).
- Session summary with CSV export, and sessions saved to the local database.
- Settings: match GS1 by GTIN and serial or by the full string, sound, vibration, code labels,
  debug overlay.

---

## 2. Technology stack

| Area | Choice | Version |
|---|---|---|
| Language | Kotlin | 2.0.21 |
| UI | Jetpack Compose, Material 3 | Compose BOM 2024.10.01 |
| Camera | CameraX (`camera-core`, `camera2`, `lifecycle`, `view`, `mlkit-vision`) | 1.4.0 |
| Barcode decoding | ML Kit Barcode Scanning, **bundled** model (works offline) | 17.3.0 |
| Local storage | Room (with KSP) | 2.6.1 |
| Async | Kotlin coroutines and Flow | 1.9.0 |
| Dependency injection | Manual container (`AppContainer`), no framework | n/a |
| Build | Android Gradle Plugin / Gradle | 8.7.3 / 8.9 |
| Target | minSdk 26, targetSdk and compileSdk 35 | n/a |

Supported barcode formats (configurable in `BarcodeFrameAnalyzer`): **DataMatrix, Code 128,
QR Code, EAN-13.**

---

## 3. Solution architecture

### 3.1 High-level view

```mermaid
flowchart LR
    subgraph Device["Android device (everything below runs on-device)"]
        CAM[CameraX<br/>Preview + ImageAnalysis] --> AN[BarcodeFrameAnalyzer]
        AN -->|"decoded codes<br/>(view coordinates)"| SC[ScanController]
        AN -->|"frame quality<br/>(luma metrics)"| SC
        GYRO[MotionMonitor<br/>gyroscope] --> SC
        SC --> VER[Verifier<br/>HashSet + GS1 parser]
        SC --> TRK[CodeTracker<br/>smooth, hold, fade]
        SC --> HINT[HintRules + HintEngine]
        SC -->|StateFlow| UI[Compose UI<br/>Overlay, hints, counters]
        SC --> FB[Feedback<br/>haptics, sound]
        REPO[(Room database<br/>batches, codes,<br/>sessions, events)] <--> SC
    end
    BE[(Optional backend<br/>not included)] -.->|future sync| REPO
```

### 3.2 Layers

| Layer | Package | Responsibility |
|---|---|---|
| UI | `ui` | Compose screens, overlay drawing, state holder (`ScanController`) |
| Camera | `camera` | CameraX analyzer, frame-quality metrics, gyroscope, feedback |
| Domain | `domain` | Pure Kotlin logic: GS1 parsing, verification, tracking, hints, geometry. No Android types, fully unit-tested |
| Data | `data` | Room entities and DAO, repository, settings |

The domain layer has no Android dependencies, so its logic can be tested on a plain JVM.

### 3.3 Key design decisions

| Decision | Reason |
|---|---|
| All per-frame work on-device | A server round trip of 100-500 ms would make the overlay lag behind a moving phone |
| `MlKitAnalyzer` with `COORDINATE_SYSTEM_VIEW_REFERENCED` | ML Kit returns corner points already mapped to the preview view, so the overlay needs no manual rotation, crop or scale maths |
| A wrapper analyzer around `MlKitAnalyzer` | Frame-quality metrics are computed on the same frame, before `MlKitAnalyzer` closes it |
| Corner points, not bounding boxes | The outline follows the barcode when the phone tilts |
| `HashSet` lookup with a per-code verdict cache | O(1) checks, and the verdict never flips between frames |
| Tracker with hold-over and smoothing | Hides missed frames, gives a stable, AR-like feel |
| 2D screen-space overlay, no ARCore in v1 | ARCore takes over the camera; marks only need to follow codes while they are visible |
| Manual DI | The app is small, so a framework would only add build complexity |
| `ScanController` as a plain state holder | The Activity handles configuration changes itself, so no `ViewModel` is needed |

---

## 4. How it works, step by step

### 4.1 Per-frame pipeline

```mermaid
sequenceDiagram
    participant Cam as CameraX
    participant An as BarcodeFrameAnalyzer
    participant ML as ML Kit
    participant SC as ScanController
    participant UI as Compose UI

    Cam->>An: ImageProxy (1920x1080 target)
    An->>An: compute luma metrics (brightness, glare, sharpness)
    An->>ML: MlKitAnalyzer.analyze(frame)
    ML-->>An: barcodes with cornerPoints in view coordinates
    An->>SC: onFrame(detections, quality, candidateCount)
    SC->>SC: group identical values, verify, count, log events
    SC->>SC: CodeTracker.update (smooth, hold, fade)
    SC->>SC: HintRules + HintEngine
    SC-->>UI: StateFlow of ScanUiState
    UI->>UI: draw outlines, badges, hint, counters
```

1. **Capture.** CameraX delivers frames to `ImageAnalysis` with the `KEEP_ONLY_LATEST` strategy, so
   analysis never queues up behind the camera. Frames are analysed on a dedicated single-thread
   executor.
2. **Quality metrics.** `FrameQualityAnalyzer` samples the Y (luma) plane on a sparse grid (every
   6th pixel) to get average brightness, share of near-white pixels (glare) and Laplacian variance
   (sharpness). It allocates no objects.
3. **Decoding.** `MlKitAnalyzer` runs the ML Kit barcode scanner and returns every decoded barcode
   in the frame with four corner points in preview-view coordinates.
4. **Verification.** `ScanController` groups identical values, asks `Verifier` for a verdict, and
   updates counters and the event log when a code's status is new or changes.
5. **Tracking.** `CodeTracker` smooths corner positions, keeps a mark alive for 250 ms after its
   last detection, then fades it over 150 ms.
6. **Hints.** `HintRules` turns measurements into a set of active conditions. `HintEngine` shows at
   most one, with debouncing.
7. **Rendering.** `ScanUiState` is published as a `StateFlow`. `OverlayCanvas` draws on top of the
   `PreviewView`, using the same pixel coordinates.
8. **Feedback.** A new verified code gives a short tick; an invalid, duplicate or expired code gives
   a double buzz and a different tone. Feedback is limited to one event per 200 ms.

### 4.2 Threading

- `onFrame` runs on the camera analysis thread. `ScanController` guards its mutable state with a
  lock and publishes UI state through `MutableStateFlow.update`, which is thread-safe.
- Compose reads the state on the main thread. No UI work happens on the analysis thread.
- Saving a finished session runs on an application-level coroutine scope so it survives leaving
  the screen.

---

## 5. Domain logic in detail

### 5.1 Verification (`Verifier`)

- On session start, all valid codes of the batch are normalised into a `HashSet<String>`.
- **Key rule.** If "match GS1 by GTIN and serial" is on and the code is GS1 with both a GTIN and a
  serial, the key is `GTIN|serial`. Otherwise the key is the trimmed raw string. The same rule is
  applied to the imported list and to scanned values, so both sides always match.
- **Verdict:** `INVALID` if the key is not in the set. `EXPIRED` if it is in the set but the GS1
  expiry date (AI 17) is before today. Otherwise `VERIFIED`.
- Verdicts are cached per raw value (the cache is cleared if it exceeds 5000 entries).

### 5.2 GS1 parsing (`Gs1Parser`)

Handles both the raw element string (with the FNC1/GS separator, U+001D, between variable-length
fields) and the human-readable `(01)...(17)...` form. It also strips symbology identifiers such as
`]d2`.

| AI | Meaning | Kind |
|---|---|---|
| 00, 01, 02 | SSCC, GTIN, content GTIN | Fixed length (18, 14, 14) |
| 11, 12, 13, 15, 16, 17 | Dates (YYMMDD) | Fixed, 6 |
| 20 | Variant | Fixed, 2 |
| 10, 21, 22, 30, 37, 240, 241, 242, 250, 251, 253, 254, 400, 420 | Lot, serial and others | Variable, with maximum length |

A value is treated as GS1 only if it contains a GTIN (01) or SSCC (00). Plain Code 128, EAN-13 and
QR payloads return `null` and are matched on the exact string. A date with day `00` means the last
day of the month.

### 5.3 Duplicates

- The same value appearing **twice in one frame** means two physical copies, so both are marked as
  duplicates (amber "!"). This applies only when the code would otherwise be verified.
- A code seen again after it left the view keeps its earlier verdict and is **not** double-counted.
- A duplicate flag is never downgraded back to verified during a session.

### 5.4 Tracking (`CodeTracker`)

- Tracks are keyed by the raw value, or `value#index` when identical values appear together
  (ordered left to right).
- Corner positions move toward each new detection by a smoothing factor (0.6).
- A track stays at full opacity for `HOLD_MS`, then fades over `FADE_MS`, then is removed.

### 5.5 Hint engine (`HintRules` and `HintEngine`)

- `HintRules.evaluate` is a pure function that returns the set of conditions that are currently
  true, from view size, decoded corner quads, frame quality, gyroscope magnitude, candidate count
  and time since the last code.
- `HintEngine` applies behaviour rules:
  - A condition must persist for 700 ms before its hint is shown (debounce).
  - A shown hint stays for at least 1.5 s.
  - If the cause disappears, for example the code decodes, the hint clears immediately.
  - Only the highest-priority ready hint is shown.

### 5.6 Why "unreadable" codes are hard

ML Kit only reports barcodes it **successfully decodes**. A code that is visible but unreadable
produces no result, so the app cannot know it exists. The "Some codes are not readable yet" hint
and the yellow "?" mark need a candidate detector. The `CandidateDetector` interface and a no-op
implementation are provided as the extension point.

---

## 6. Data model and import format

### 6.1 Room database (`barcode.db`, version 1)

```mermaid
erDiagram
    BATCHES ||--o{ VALID_CODES : contains
    BATCHES ||--o{ SESSIONS : "scanned in"
    SESSIONS ||--o{ SCAN_EVENTS : records

    BATCHES {
        long id PK
        string name
        long createdAt
        int codeCount
    }
    VALID_CODES {
        long batchId PK
        string value PK
    }
    SESSIONS {
        long id PK
        long batchId
        long startedAt
        long endedAt
    }
    SCAN_EVENTS {
        long id PK
        long sessionId
        string value
        string status
        long timestamp
    }
```

A scan event is written the first time a code gets a status in a session, and again if its status
changes (for example verified to duplicate).

### 6.2 Import format

Plain text or CSV, **one valid code per line**. Blank lines are ignored, duplicates are removed,
and a UTF-8 BOM and surrounding quotes are stripped. Example:

```
(01)08901234567890(10)LOT-A1(17)271231(21)SN000001
(01)08901234567890(10)LOT-A1(17)271231(21)SN000002
MED-0001
RX-A1001
```

### 6.3 CSV export

The summary screen exports `timestamp,status,value` for every event, using the system file picker
(no storage permission needed).

---

## 7. Configuration and tuning

### 7.1 User settings (stored in SharedPreferences)

| Setting | Default | Effect |
|---|---|---|
| Match GS1 by GTIN + serial | On | Off means exact full-string match. Applies to the next scan |
| Sound | On | Beeps for new codes |
| Vibration | On | Haptic feedback |
| Show code labels | Off | Draws the last characters of each code under its outline |
| Debug overlay | Off | Shows fps, brightness, sharpness, glare % and gyroscope magnitude |

### 7.2 Thresholds (`domain/Models.kt`, object `Config`)

All values are starting guesses. Tune them on your own packaging and phones, using the debug overlay.

| Constant | Default | Meaning |
|---|---|---|
| `HOLD_MS` / `FADE_MS` | 250 / 150 | How long a mark stays after its last detection, and its fade time |
| `SMOOTHING` | 0.6 | 1.0 = no smoothing; lower = smoother but laggier marks |
| `DEBOUNCE_MS` | 700 | Time a condition must persist before its hint appears |
| `MIN_DISPLAY_MS` | 1500 | Minimum time a hint stays on screen |
| `DARK_LUMA` | 60 | Average brightness below this means "too dark" |
| `BLUR_SHARPNESS` | 30 | Laplacian variance below this means blurry |
| `FAST_MOTION_RAD_S` | 2.0 | Gyroscope magnitude above this means "hold steady" |
| `GLARE_FRACTION` | 0.03 | Share of near-white pixels that counts as glare |
| `MIN_CODE_REL_WIDTH` | 0.045 | Smallest code width (share of the shorter view side) before "Move closer" |
| `MAX_CODE_REL_WIDTH` | 0.60 | Largest code width before "Move back" |
| `EDGE_MARGIN_REL` | 0.01 | Distance from the screen edge that counts as clipped |
| `SKEW_RATIO` | 1.4 | Opposite-edge length ratio that counts as strong perspective skew |
| `NOTHING_FOUND_MS` / `ROTATE_AFTER_MS` | 2000 / 4500 | Time with no code before the "Point at the barcodes" and "Try rotating" hints |

---

## 8. Build and run

### Requirements
- Android Studio (Ladybug 2024.2 or newer) with JDK 17 or newer (bundled).
- A **real Android phone** (API 26+) with USB debugging. The emulator camera is not suitable.

### Steps
1. File > Open, and select this folder. Let Gradle sync finish (the first sync downloads
   dependencies).
2. Connect the phone and run the `app` configuration. Grant the camera permission.
3. Open the bundled **Sample batch (demo)**, tap **Scan**, and point the phone at a test sheet
   (see below), shown on a screen or printed.

Command-line build:

```
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```

---

## 9. Testing

### 9.1 Unit tests (pure Kotlin, no device needed)

19 tests cover the domain logic:

| Test class | Covers |
|---|---|
| `Gs1ParserTest` | Parenthesised and raw forms, separators, symbology identifiers, plain codes, dates |
| `VerifierTest` | Verified, invalid, expired, serial matching, strict full-string mode |
| `GeometryTest` | Skew ratio, edge detection |
| `CodeTrackerTest` | Hold, fade and removal, smoothing, status updates |
| `HintEngineTest` | Debounce, immediate clearing, priority, minimum display time, hint rules |

Run them with `./gradlew :app:testDebugUnitTest`.

### 9.2 Test sheets for the phone

Each sheet has a matching import list. Import the list first, then scan the sheet.

| Sheet | Import list | Contents |
|---|---|---|
| `SampleCodes/test_sheet.png` | bundled "Sample batch (demo)" | QR codes: valid, expired, invalid and a duplicate pair |
| `test_sheet_2_barcodes.png` | `batch2_codes.txt` | Code 128, EAN-13 and GS1 DataMatrix: valid, invalid, expired and a duplicate pair |
| `test_sheet_3_long_horizontal.png` | `batch3_codes.txt` | Long horizontal Code 128 (25 characters) |
| `test_sheet_4_wide_gaps.png` | `batch4_codes.txt` | Long Code 128 with large gaps between codes |

Expected results: valid = green tick, not in list = red cross, same code twice in one frame = amber
"!", expired GS1 = amber clock.

Tips: turn screen brightness up, avoid reflections, start at 20-30 cm, and test on the real
packaging as early as possible. The long Code 128 sheets are deliberately demanding (see
[Known limitations](#12-known-limitations)).

---

## 10. Performance design

- `KEEP_ONLY_LATEST` backpressure and a dedicated analysis executor.
- Analysis target of 1920x1080 at 16:9, matching the preview aspect ratio.
- Luma metrics use sparse sampling and no allocation.
- Verification is a hash lookup plus a cached verdict.
- Overlay drawing uses Compose `Canvas` with no bitmap work.
- Feedback is rate-limited.
- Target: 15-30 analysed frames per second on a mid-range phone.

---

## 11. Privacy and security

- Decoding, verification and storage are entirely on-device. The scanning loop makes no network
  calls.
- The ML Kit model is bundled, so the app works offline and sends no frames to a server.
- The only permissions are `CAMERA` and `VIBRATE`.
- `allowBackup` is off, so batch lists are not included in device backups.
- Valid-code lists and scan history are stored unencrypted in the app's private Room database. If
  your lists are sensitive, consider database encryption (for example SQLCipher) before production.
- Do not log raw barcode values in release builds.

---

## 12. Known limitations

- **Long linear barcodes can fail to decode.** A long Code 128 (about 25 characters, around 300
  bars) in portrait mode at 1080p gets very few pixels per bar, and ML Kit may not decode it. This
  has been observed on the long-code test sheets. Remedies: higher analysis resolution, zoom,
  shorter payloads, or a second decoder on a full-resolution crop.
- **No "found but unreadable" detection.** The yellow "?" mark and the "not readable yet" hint need a
  candidate detector that is not included.
- **Small DataMatrix on curved, glossy packs** can be hard for any phone camera. Test on the real
  packaging.
- **Scanning a screen** can cause moire patterns and glare. Printed sheets are more reliable.
- The whole batch is loaded into memory. This is fine up to roughly 1 million codes.
- No backend sync, authentication or multi-user features.
- Thresholds are untuned defaults.

---

## 13. Roadmap

1. **Scan reliability:** configurable analysis resolution, a zoom control, and diagnostics for
   undecoded candidates.
2. **Candidate detector:** ML Kit potential barcodes, or a TFLite model trained on your packaging,
   to power the yellow "?" mark and the unreadable-code hint.
3. **Second-chance decoder:** ZXing-cpp on full-resolution crops of candidate regions.
4. **Pending-codes view:** show valid codes not yet scanned in the session, and warn at Finish.
5. **Backend sync:** Spring Boot and PostgreSQL for downloading batches and uploading sessions
   (`Repository` is the integration point; the live loop stays on-device).
6. **Scale:** a Bloom filter in front of the Room lookup for very large batches.
7. **ARCore anchoring:** keep marks in place after a code leaves the frame.

---

## 14. Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| Overlay marks are offset from the barcodes | Coordinate mapping issue. Check portrait and landscape, and confirm the preview is `FILL_CENTER` and the analyzer reports view-referenced coordinates |
| Most barcodes do not scan | See the long-barcode limitation. Try zoom, landscape, a printed sheet, a closer distance, or simpler codes first |
| Nothing scans on a screen | Raise brightness, change angle or distance to avoid moire, or print the sheet |
| "Too dark" hint keeps appearing | Turn the torch on, or raise `DARK_LUMA` tolerance in `Config` |
| Hints flicker or feel noisy | Increase `DEBOUNCE_MS` and `MIN_DISPLAY_MS` |
| Marks lag behind the barcodes | Increase `SMOOTHING` toward 1.0, and check fps in the debug overlay |
| Gradle sync fails | Check the JDK is 17+ and that Android Studio is Ladybug or newer |
| Camera permission blocked | Open the system settings from the in-app prompt and enable Camera |

---

## 15. Project structure

```
BarcodeVerifier/
  app/src/main/java/com/example/barcodeverifier/
    BarcodeApp.kt               Application + AppContainer (db, repository, settings)
    MainActivity.kt             Screen navigation (Batches, Scan, Summary)
    camera/
      BarcodeFrameAnalyzer.kt   MlKitAnalyzer wrapper + quality metrics on the same frame
      FrameQualityAnalyzer.kt   Brightness, glare and sharpness from the luma plane
      CandidateDetector.kt      Extension point for "found but unreadable" (no-op now)
      MotionMonitor.kt          Gyroscope magnitude
      Feedback.kt               Haptics and sound, rate-limited
    domain/                     Pure Kotlin, unit-tested
      Models.kt                 Status, Hint, FrameQuality, detections, Config thresholds
      Gs1Parser.kt              GS1 element-string parser
      Verifier.kt               HashSet lookup, expiry, verdict cache
      CodeTracker.kt            Smoothing, hold-over, fade
      HintEngine.kt             HintRules and HintEngine
      Geometry.kt               Quad size, skew, edge checks
    data/
      Database.kt               Room entities, DAO, database
      Repository.kt             Import, batches, sessions, CSV summary
      Settings.kt               SharedPreferences-backed settings
    ui/
      ScanController.kt         Live pipeline state holder
      ScanScreen.kt             Camera preview, overlay, hints, permission flow
      OverlayCanvas.kt          Outlines and status badges
      BatchListScreen.kt        Batches, import, delete, settings dialog
      SummaryScreen.kt          Session summary and CSV export
  app/src/main/assets/sample_batch.csv   Demo batch (50 codes)
  app/src/test/java/.../DomainTests.kt   19 unit tests
  SampleCodes/                          Printable test sheet and notes
```
