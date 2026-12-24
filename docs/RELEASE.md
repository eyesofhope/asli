# Releasing Asli

**Status: checklist and reference, 24 Dec 2026.** Nothing here has been published yet. Items marked
**owner** need a decision, credential or account that only the owner can provide.

## Version

- App: `versionCode` / `versionName` in `app/build.gradle.kts` (currently `2` / `0.2.0`). Increment
  both for every Play upload.
- Backend: `VERSION` in `backend/main.py` (currently `0.2.0`). It is reported by `/health`,
  `/v1/stats` and the root endpoint.

## Signing a release

The release build is minified (`isMinifyEnabled = true`) and resource-shrunk. If a keystore is
configured it is also signed; without one the APK is left unsigned.

1. **Create the upload key once** (owner — keep the keystore and passwords safe and backed up;
   losing the upload key means going through Play App Signing key reset):

   ```powershell
   & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore asli-upload.jks -alias asli `
     -keyalg RSA -keysize 4096 -validity 10000
   ```

2. **Give Gradle the credentials** in one of two ways (both are git-ignored / out of the repo):

   `keystore.properties` in the repository root:

   ```properties
   storeFile=../asli-upload.jks
   storePassword=...
   keyAlias=asli
   keyPassword=...
   ```

   or environment variables: `ASLI_KEYSTORE`, `ASLI_KEYSTORE_PASSWORD`, `ASLI_KEY_ALIAS`,
   `ASLI_KEY_PASSWORD`.

3. **Build with the production backend URL** (must be HTTPS; release builds have no cleartext
   exception):

   ```powershell
   ./gradlew :app:assembleRelease -PasliBackend=https://api.example.com --console=plain
   ```

   APK: `app/build/outputs/apk/release/app-release.apk`. Mapping file for deobfuscating crash
   reports: `app/build/outputs/mapping/release/mapping.txt` (keep it per version).

4. **Verify** the signature and that it is not debuggable:

   ```powershell
   & "$env:ANDROID_HOME\build-tools\37.0.0\apksigner.bat" verify --verbose --print-certs `
     app/build/outputs/apk/release/app-release.apk
   ```

   Or build an Android App Bundle for Play: `./gradlew :app:bundleRelease ...` →
   `app/build/outputs/bundle/release/app-release.aab`.

### What has been verified so far

- `:app:assembleRelease` succeeds with R8 and resource shrinking; signed with a local keystore via
  the environment variables, `apksigner verify` passes.
- A minified release APK was installed on the Android 16 emulator (`Pixel_7_Pro`, API 36) and a
  typed barcode lookup (Parle-G, 8901719134845) returned the expected score and warnings.
- **R8 keep rule needed for ML Kit:** the first minified release crashed on the scan screen because
  R8 shrank the ML Kit component registrars. `app/proguard-rules.pro` now keeps every
  `com.google.firebase.components.ComponentRegistrar` (`<init>()` and `getComponents()`). Re-test
  camera scanning and label OCR on a real device after any dependency upgrade.
- Only a local debug keystore has been used so far; the real upload key has not been created.

### Release-mode behaviour

- Default `BACKEND_URL` for release is empty: the app uses the offline catalogue and queries Open
  Food Facts directly; label sharing is hidden because there is no review queue. Pass
  `-PasliBackend=https://...` to enable the backend and sharing.
- `android:allowBackup="false"`: local history, health concerns and saved labels do not go to
  Google cloud backup.
- The app has no analytics or crash-reporting SDK. Crash reporting is on the "Not done" list.

## Pre-release checklist

- [ ] **Thresholds (owner / reviewer):** re-check whether FSSAI has notified final front-of-pack
      limits; update `Scoring.kt`, tests and the "Thresholds" text if so. Current numbers are
      provisional (see `HANDOFF.md`).
- [ ] **Additive table (owner / reviewer):** have a nutritionist or food-safety professional review
      `Additives.kt` and its sources before public release.
- [ ] **Privacy note (owner / legal):** fill in the `TODO` in `docs/PRIVACY.md` (operator/entity,
      hosting region, retention period for submissions, contact email), have it reviewed and host
      it at a public URL (Google Play requires one).
- [ ] **Backend (owner):** deploy with persistent storage; set a long random `ASLI_ADMIN_TOKEN`,
      `ASLI_CONTACT_EMAIL`, `ASLI_TRUST_PROXY=1` behind the proxy; confirm HTTPS and test lookup,
      submission, moderation and rate limits against the deployed URL.
- [ ] **App:** build with `-PasliBackend=https://…`; bump version; run through the flows on a
      physical phone, including live camera scanning of barcodes and label OCR.
- [ ] **Store listing:** upload `fastlane/metadata/android/en-US/` text (already drafted), app
      icon, feature graphic and at least two phone screenshots (light + dark, product result and
      scan screen).
- [ ] **Play Console:** create the app (`in.asli.app`), complete content rating, target audience and
      ads ("no ads") declarations, and Data safety.
- [ ] **Back up** the upload key, `keystore.properties` and `mapping.txt` securely outside the repo.

## Play Console notes

### Data safety (suggested answers — confirm against the current Play form)

The app has no account, no ads and no analytics/crash SDK, and disables Android cloud backup.
Use the code and `docs/PRIVACY.md` as the source of truth when filling the form:

| Data type | Displayed in app? | Answer |
|---|---|---|
| Health info (concerns you tick) | Yes | **Not collected** — stays on the device, never sent (also no cloud backup). |
| Photos (barcode/label camera or gallery) | Yes | **Not collected** — processed on-device by bundled ML Kit, never uploaded. |
| Barcode you look up | No | Sent to the backend / Open Food Facts only to fetch product data; not linked to an identity. If the form treats the barcode as collection, declare it as app activity / other actions, not linked to the user, not used for tracking. |
| Label submission (optional) | Yes | **Collected**: user-generated content you choose to send (barcode, product name, brand, quantity, ingredients, drink flag, nutrition numbers); not linked to an identity; stored for review and published if approved. Not used for advertising or tracking. |
| Scan history / saved labels | Yes | **Not collected** — on-device only, no cloud backup. |

Security practices: data is encrypted in transit (HTTPS to the backend and Open Food Facts);
the optional label submission is not tied to an account or name. Do not claim "no data collected"
without checking the label-submission and barcode-lookup rows against the form's current wording.

### Content

- Not medical advice; no diagnosis or treatment claims. Scores describe food composition.
- "Asli community (reviewed)" labels should be kept clearly separate from Open Food Facts data.
- Open Food Facts attribution (ODbL) is shown in the You screen ("Data"), the backend root and the
  README; the two OFL font licence texts are bundled in `app/src/main/assets/licenses/` and
  available under You → "Font licences". Keep both if the UI or assets are reworked, and mention
  Open Food Facts in the store listing.
