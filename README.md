# Item Report

Android app for recording items with photos and exporting the list as a PDF or Excel report.

## What each item records

| Field | Notes |
| --- | --- |
| Unique ID | Generated in sequence per report (0001, 0002, ...). Each report can have its own prefix, e.g. `WH-0001`. |
| Photos | One or many per item, from the camera or gallery. Optional date and time printed on each photo. |
| Item name | Required. |
| Short description | |
| Area it was used in | |
| Quantity | |
| Dimensions | Length x Width x Height, with unit. |
| Weight | With unit. |
| Storage location | Aisle, rack, shelf. |
| Condition | With the date and time it was recorded. |
| QR code | Generated automatically; holds the item ID, item name and capture date. |

## Export

Open a report and tap **Export**. The export screen sets up the report and remembers the choices:

- **File type** - PDF, Excel with pictures in cells (Excel 365 / 2021+), or Excel with floating pictures.
- **Photo quality** - full resolution, compressed (1600 px) or smallest (1000 px).
- **Photo size** - small, medium, large or full width (PDF).
- **Heading** - report title and an optional second line.
- **Fields and columns** - leave out, rename or reorder.

When an item has several photos, the export screen asks how to show it:

- **Repeat the item for every photo** - 33 photos give 33 entries, numbered "1 of 33" and so on. If the
  quantity equals the number of photos, each entry shows quantity 1 so totals stay correct.
- **Show the item once with all its photos** - photos are placed together (extra columns in Excel).

With full quality, photos are embedded at full resolution (the original JPEG bytes, not a re-compressed copy), so
zooming into the PDF or enlarging the picture in Excel shows full detail. The file can then be
shared, opened, or saved to the phone.

## Getting the APK

Every push to `main` builds the app with GitHub Actions and publishes it under **Releases**.
Download `ItemReport.apk` from the latest release on the phone and open it to install
(Android will ask to allow installs from the browser the first time).

All builds are signed with the key in `keystore/`, so a newer APK installs over an older one and
keeps the saved reports.

## Building locally

Open the folder in Android Studio, or run `./gradlew assembleRelease`.
Requires JDK 17. Minimum Android version: 8.0.
