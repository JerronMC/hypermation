# Hypermation V5 — change log

V5 is a full launcher refresh built on the uploaded V4 source. Existing app-launch animation, copied launcher layout, folders, widget hosting, Dynamic Island/Orb services, and stored V4 preferences are retained.

## Home screen and dock

- Hold an empty area of a home page or the dock to enter Home Edit Mode.
- In normal mode, long-press an app icon to open its action menu. In Edit Mode, long-press an icon to drag it.
- Drag app and folder icons between pages and the dock.
- **Remove** removes an item from the home layout only; the app remains installed and available in the drawer.
- **Uninstall** opens Android's system uninstall confirmation. The launcher does not uninstall silently.
- Add an installed app from the Edit Mode toolbar.
- Set dock background visibility, corner radius (15–150 dp), opacity and tint in Settings.
- Changes to the copied home layout are saved through the existing `home` preference.

## App drawer and app actions

- Search app labels and package names as you type.
- When there are no installed matches, a Play Store search shortcut appears; pressing the keyboard Search action also opens that search.
- The app action menu includes Open, Customize icon, App info, Uninstall, and Reset custom icon when applicable.
- Custom icons are selected through Android's document picker and persisted as URI permissions.
- Fast scrolling is enabled for larger app lists.

## RS animation and appearance

- Added a configurable RS launch phase (0–100%) and automatic animation-color correction.
- The launch phase controls when the app starts during the opening animation while Parallel Animation is enabled. With it disabled, launch occurs at the end.
- The full-screen animation corner setting now supports 15–150 dp, with a 25 dp default for the HyperOS preset.
- Added a finer Liquid Glass dock surface and a specular outline to the existing volume controls.
- Stale hidden icon restoration is centralized and called when zoom overlays finish, reverse, reset, or the activity resumes.

## Widgets and 3D depth

- Android AppWidgetHost widgets remain real system widgets, not screenshots or simulated cards.
- Added configurable shelf width and height and long-press options to move a widget left/right or remove it.
- Tilt now prefers the rotation-vector sensor, remaps axes for display rotation, and applies both horizontal and vertical wallpaper offsets. It falls back to the accelerometer where needed.

## Permissions

- Settings includes a guided path for Android's “App was denied access” / restricted-settings warning.
- The guide opens App info and explains how to approve restricted settings, then enable Accessibility and Notification access in Android Settings.
- Android owns these protected controls. The launcher cannot grant these permissions programmatically or bypass the restricted-settings gate.

## Compatibility notes and platform limits

- Home Edit Mode, app menus, drawer search, custom icons, dock options and RS settings are implemented by this source update.
- Widget contents, fonts and internal colors are rendered by each widget provider. The launcher can host, size and reorder widgets, but cannot safely rewrite another app's RemoteViews design.
- Widgets belonging to a different launcher are not automatically importable. Android assigns widget IDs to the host launcher; add widgets through Hypermation's **Add widget** action instead.
- Wallpaper parallax depends on the active wallpaper provider/device. The launcher now sends both-axis offsets, but a wallpaper that ignores system offsets cannot be forced to move by the launcher.
- Accessibility and notification access require explicit user approval in Android Settings, especially after sideload installation.

## Build information

- Android application version: `5.0` (`versionCode 5`)
- `compileSdk 34`, `targetSdk 34`, `minSdk 26`
- Java source compatibility: 17
- The repository's `.github/workflows/build-apk.yml` assembles the flat Java source tree into the Gradle Android layout and builds the release APK.
