# Conveyer

Version 0.1. This is a small Android tool I made for moving files. I have only tried it on Android phones, and testing has been limited. It is free and open source. I do not charge for it or make money from it, and I do not promise ongoing maintenance, support, or fixes.

[简体中文说明](README.md)

## Features

- Choose source and destination folders. The app lists files in the source folder's current level.
- Select all, clear selection, and filter videos.
- Preview images and videos; video thumbnails and durations are shown when available.
- Show copy progress and result for each file.
- Copies keep the originals. After checking the destination copies, use **Delete originals of copied files** to remove the originals.
- The delete action only targets files copied successfully. Existing destination filenames are skipped and never overwritten.

## Build

Open this project in Android Studio and wait for Gradle sync. Choose **Build → Build Bundle(s) / APK(s) → Build APK(s)**. The debug APK is usually at `app/build/outputs/apk/debug/app-debug.apk`.

## Disclaimer

The software is provided “as is,” without express or implied warranties, including merchantability, fitness for a particular purpose, error-free operation, or data integrity. You use it at your own risk. The authors and contributors are not liable for data loss, device damage, or other loss arising from using or being unable to use the software, except where liability cannot be excluded by law.

I have only tried this project on my own Android phone, with limited testing. That does not mean it has been verified on all phones, Android or ColorOS versions, SD cards, cloud drives, or third-party document providers. Deleting originals cannot be undone. Verify that destination copies open correctly and keep backups of important files.

## License

This project uses the MIT License and is provided free of charge. I do not make money from it. The MIT License allows others to use, modify, and distribute the software under its terms, including for commercial purposes; it does not prevent third parties from making money from it.
