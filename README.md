# BarcodeVerifier — Warehouse Order Verification System

**Live multi-barcode verification and order management for Android.** Point the phone at a batch of warehouse products. Every barcode visible in the camera feed is decoded, verified against expected order items, and marked **on the barcode itself** with a green tick, red cross, or warning badge displaying **Product Name and Placement Details (Aisle, Shelf, Bin)**.

---

## Major Feature Overhaul & Redesign Highlights

1. **Authentication System (Login & Register)**:
   - Secure authentication flow requiring Employee ID, Name, Email, and Password registration or Login before accessing the Home screen.
   - **Show/Hide Password Feature**: Toggle visibility button on all password input fields.
   - **Keyboard Navigation**: `Next` action on intermediate fields and `Go`/`Done` on final action buttons.
   - Persistent session state maintained via SharedPreferences.

2. **JSON Order Asset Loading**:
   - Integrated `orders_sample.json` into app assets (`app/src/main/assets/orders_sample.json`), providing rich order datasets with shipper details, box numbers, product names, categories, and exact storage placement (Aisle, Shelf, Bin, Store Section).

3. **Home Screen & Order ID Search**:
   - Home screen featuring user profile info, "Start Scan" search action, and Batch Library with batch deletion.
   - Order ID search screen supporting instant lookup (e.g. `ORD-1001`, `ORD-1002`).

4. **Scan Screen UI & Layout**:
   - **Floating Top Suggestion Banner**: Positioned at the top with generous margins below the status bar so hints and suggestions never get cut off.
   - **Docked Bottom Control Panel**: Non-floating solid bottom panel taking complete screen width with zoom controls and actions (**Return**, **Torch**, **Received**).
   - **Overlay Badges**: Professional badges drawn directly on detected barcode bounding boxes showing **Product Name** and **Placement Details (Aisle, Shelf, Bin)**.

5. **Session Summary, Received vs Missing, & Scan History**:
   - **Summary Screen**: Tracks received vs missing items, omitting raw barcode IDs and missing item placements.
   - **Scan History**: Completed sessions stored in Room database with deletion support.

6. **Notify to Shipper Feature**:
   - Integrated **"Notify to Shipper"** message composer with auto-populated shipper details and pre-filled missing item lists.

7. **Dedicated Full-Page Settings (`SettingsScreen`)**:
   - Replaced settings dialog with a dedicated full-page settings screen.
   - **App Theme Selection**: Support for **System Default**, **Light Theme**, and **Mat Black (Dark)**.
   - Scan quality settings, debug overlay options, and secure **Log Out** with confirmation dialog.

8. **Modern Material 3 UI Styling**:
   - Clean system sans-serif typography (`FontFamily.Default`).
   - Sleek `12.dp` rounded corners across cards and inputs.
   - **Zero Shadows & Thin Outlines**: All drop shadows removed (`elevation = 0.dp`) and replaced with crisp thin outline borders (`BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)`).

---

## Technology Stack

- **Kotlin** & **Jetpack Compose** (Material 3)
- **CameraX** & **ML Kit Barcode Scanning** (bundled offline model)
- **Room Database** (local persistence for batches, sessions, and messages)
- **Coroutines & Flow** for asynchronous operations
