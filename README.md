# Halfords Barcode Verifier

An Android warehouse tool for checking incoming orders against expected barcode lists. Scan labels with the camera, review verification results, and keep a local history of completed sessions.

## How it works

1. Sign in or create an employee account.
2. Search for an order ID, such as `ORD-1001`.
3. Start a live camera scan. Detected barcodes are checked against the order and shown with a status overlay. When available, overlays include the product name and storage placement.
4. Finish receiving to review received and missing items in the session summary.

## Features

- **Order lookup:** Searches the bundled `orders_sample.json` data for shipment and shipper details.
- **Live barcode verification:** Uses CameraX and ML Kit to scan supported barcode formats on device.
- **Scanner layout:** The camera preview occupies the area above a solid, docked control panel. Detection results outside the visible preview area are ignored.
- **Session summaries:** Shows received and missing items, completion progress, and an option to prepare a shipper message from the missing-item list.
- **Scan history:** Stores completed scan sessions locally and lets users review or delete them.
- **Home KPIs:** Displays completed scans, total sessions, verified items, and the overall completion rate.
- **Settings:** Offers system, light, and dark themes; scan quality and barcode matching options; sound, vibration, label, and debug preferences.
- **Local persistence:** Uses Room for batches, scan sessions, and saved messages. Account session state is kept in SharedPreferences.

## Visual design

The interface uses white and charcoal surfaces with grayscale tones that adapt to the selected theme. Orange is reserved for limited accents. Headings use a restrained type scale, and the scanner controls remain fixed below the camera preview.

## Technology

- Kotlin and Jetpack Compose with Material 3
- CameraX and ML Kit Barcode Scanning
- Room
- Coroutines and Flow
