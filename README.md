# Gallery

A simple, private photo and video gallery for Android.

## Features

- **Photos**: every photo and video on the phone, newest first, grouped by day (Today, Yesterday, Sat, 12 Dec…)
- A fast-scroll handle that shows the month while you drag through a long library
- **Albums**: every folder with photos in it (Camera, Screenshots, WhatsApp Images…), plus all **Videos** in one place
- Full-screen viewer: swipe between photos, pinch or double-tap to zoom, with full detail on large photos
- Videos play in the viewer, with play/pause and a seek bar
- Select many photos with a long press (or a whole day at once) to share or delete them together
- **Bin** (Android 11 and newer): deleted items go to Android's bin first, where you can restore them or delete them for good. Android empties it after 30 days
- Details: date, size, resolution, length and folder
- Edit in another app, or **Set as** wallpaper or contact photo
- Opens photos and videos from file managers and other apps (**Open with**), and the camera's photo preview
- Works with Android 14's "allow only some photos" choice
- Light and dark theme with Material You colours

## Privacy

No ads, no analytics, no tracking and no logging.

- The app has **no internet permission**, so it can't send anything anywhere. The build removes that permission even if a library asks for it.
- Photos are read through Android's own media library (MediaStore). The app never copies them and keeps no database of its own.
- Thumbnails are Android's own, cached by Android, not by the app.
- Deleting and restoring always go through Android's confirmation dialog (Android 11 and newer), or the app's own (Android 10).
- Android backup and device-to-device transfer are turned off.
- Only `content://` links are accepted from other apps, never direct file paths.

## Limitations

- Android 10 has no bin, so deleting there is permanent (the app asks first).
- Photos can't be edited inside the app; **Edit** hands them to an editor app.
- No hidden folders, favourites, locations or search yet (see the plan below).

## Plan

Phase 2 (all on the phone, no internet):

- Group by place, using a small built-in list of world cities instead of an online map service
- Search by place, date, folder and file type
- Favourites

## Download / build

The app is built by GitHub Actions ([`.github/workflows/android.yml`](.github/workflows/android.yml)) on every push to `main`, or manually from the **Actions** tab (**Android Build** → **Run workflow**).
Only a release build is made: minified, without logging, and not debuggable.
It is signed with the Gallery release key, stored only as GitHub Actions secrets (`GALLERY_KEYSTORE_BASE64`, `GALLERY_KEYSTORE_PASSWORD`, `GALLERY_KEY_ALIAS`), so every new build installs as an update.
The newest signed APK is always at https://github.com/jayveerraj/Gallery/releases/latest/download/Gallery.apk

To build it yourself you need JDK 21 and the Android SDK:

```sh
./gradlew app:assembleRelease
```

## Credits

The day grouping, folder albums and bin follow the approach of [Fossify Gallery](https://github.com/FossifyOrg/Gallery) (GPL-3.0).
Photos are loaded with [Coil](https://github.com/coil-kt/coil), zoomed with [Telephoto](https://github.com/saket/telephoto) and videos played with [Media3](https://github.com/androidx/media) (all Apache-2.0).

## License

GPL-3.0, see [LICENSE](LICENSE).
