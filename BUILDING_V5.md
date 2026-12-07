# Building Hypermation V5

The project keeps its original flat source layout. The checked-in GitHub Actions workflow performs the source-to-Gradle layout step automatically.

## GitHub Actions

1. Upload/push the contents of this project to a GitHub repository.
2. Open **Actions** and select **Build APK**.
3. Run the workflow with **Run workflow**, or push to the `main` / `master` branch.
4. When the job succeeds, open its run and download the `hypermation-apk` artifact.

## Android Studio

The flat project is prepared for the included GitHub workflow. To open it in Android Studio, first arrange the sources as the workflow does:

- `app/src/main/java/com/hypermation/launcher/*.java`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/xml/accessibility_config.xml`
- `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png`
- `app/build.gradle` copied from `app.gradle`

Keep the root Gradle files (`build.gradle`, `settings.gradle`, `gradle.properties`) unchanged. Install Android SDK Platform 34 and Build Tools 34.0.0, then build `:app:assembleRelease` with JDK 17 and Gradle 8.7.

## Signing-key caution

The existing project contains its original release keystore configuration. Keep that keystore and its passwords private; anyone with the signing key may be able to produce updates signed as the same app. Do not publish the keystore in a public repository.
