# Janiya AI — Android App

Janiya AI is an Android personal AI assistant powered by Firebase AI Logic, Cloud Firestore, Jetpack Compose, and Android Speech/TTS APIs.

## Building the APK on GitHub (GitHub Actions)

This repository includes `.github/workflows/build-apk.yml`, which automatically builds an installable Android APK in GitHub Actions.

### 1. Push to GitHub & Add `GOOGLE_SERVICES_JSON` Secret
1. Push this project to your GitHub repository (`main` or `master` branch).
2. In AI Studio's file explorer, open `app/google-services.json` and copy its contents.
3. On GitHub, go to **Settings → Secrets and variables → Actions → New repository secret**:
   - Name: `GOOGLE_SERVICES_JSON`
   - Secret: paste the contents of `app/google-services.json` (or upload `app/google-services.json` directly into `app/` if your repo is private).

### 2. Download the APK from GitHub Actions
1. Open your repository on GitHub and click the **Actions** tab.
2. Select the **Build Janiya AI APK** workflow (or click **Run workflow** to trigger a manual build).
3. Once the workflow finishes, scroll down to **Artifacts** and download **`Janiya-AI-debug-apk`**.
4. Extract the ZIP file and install `app-debug.apk` on your Android phone.

> The workflow decodes `debug.keystore.base64` into `debug.keystore` automatically so the APK keeps the registered Firebase SHA-1 fingerprint for Google Sign-In and App Check.

### 3. Optional: Building a Signed Release APK on GitHub
To also generate a signed `app-release.apk`, add these repository secrets under **Settings → Secrets and variables → Actions**:
- `RELEASE_KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 my-upload-key.jks`) using key alias `upload`
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password

When a version tag like `v1.0.0` is pushed, the workflow also creates a GitHub Release with the APK attached.
