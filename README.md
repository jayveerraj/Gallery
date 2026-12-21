# Gallery

A simple, private photo and video gallery for Android.

## Features

- **Photos**: every photo and video on the phone, newest first, grouped by day (Today, Yesterday, Sat, 12 Dec…)
- A fast-scroll handle that shows the month while you drag through a long library
- **Albums**: every folder with photos in it (Camera, Screenshots, WhatsApp Images…), plus all **Videos** and your **Favourites** in one place
- **Places**: photos grouped by the town, state or country they were taken in, found on the phone without the internet (no map)
- **Search** by place, year, month, folder, file name, videos or favourites. Every word must match, so `goa 2024 videos` finds only the videos taken in Goa in 2024
- **Favourites**: one tap on the heart in the viewer
- Full-screen viewer: swipe between photos, pinch or double-tap to zoom, with full detail on large photos
- Videos play in the viewer, with play/pause and a seek bar
- Select many photos with a long press (or a whole day at once) to share or delete them together
- **Bin** (Android 11 and newer): deleted items go to Android's bin first, where you can restore them or delete them for good. Android empties it after 30 days
- Details: date, place, size, resolution, length and folder
- Edit in another app, or **Set as** wallpaper or contact photo
- Opens photos and videos from file managers and other apps (**Open with**), and the camera's photo preview
- Works with Android 14's "allow only some photos" choice
- Light and dark theme with Material You colours

## Privacy

No ads, no analytics, no tracking and no logging.

- The app has **no internet permission**, so it can't send anything anywhere. The build removes that permission even if a library asks for it.
- Photos are read through Android's own media library (MediaStore). The app never copies them and keeps no database of its own.
- Thumbnails are Android's own, cached by Android, not by the app.
- **Places without the internet**: the app reads the GPS position saved in each photo and looks it up in a list of about 160,000 towns built into the app ([GeoNames](https://www.geonames.org), see [`scripts/places.py`](scripts/places.py)). No map service or online lookup is used. Positions are remembered in the app's private storage, so each photo is read only once.
- Favourites are kept in the app's private storage.
- Deleting and restoring always go through Android's confirmation dialog (Android 11 and newer), or the app's own (Android 10).
- Android backup and device-to-device transfer are turned off.
- Only `content://` links are accepted from other apps, never direct file paths.

## Limitations

- Android 10 has no bin, so deleting there is permanent (the app asks first).
- Photos can't be edited inside the app; **Edit** hands them to an editor app.
- Places only work for photos and videos that saved their location (the camera's location setting). The first time, finding places in a large library takes a while; later only new photos are read.
- Places are named after the nearest town of at least 1,000 people, so a photo from a small village may show the next town's name.
- Favourites belong to this app: other gallery apps don't see them, and reinstalling the app clears them.
- No hidden folders yet.

## Updating the list of places

```sh
python scripts/places.py
```

This downloads the newest GeoNames data and rewrites `app/src/main/assets/places.bin.gzip`.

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
Place names come from [GeoNames](https://www.geonames.org) (CC BY 4.0).
Photos are loaded with [Coil](https://github.com/coil-kt/coil), zoomed with [Telephoto](https://github.com/saket/telephoto) and videos played with [Media3](https://github.com/androidx/media) (all Apache-2.0).

## License

GPL-3.0, see [LICENSE](LICENSE).
