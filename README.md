# BEATIX — Android starter project

A premium dark Android music-app starter built with Kotlin, Jetpack Compose, OkHttp and AndroidX Media3.

## Open and build
1. Install Android Studio on a computer (or use a compatible cloud Android build environment).
2. Open this `BEATIX` folder as an existing Gradle project.
3. Allow Gradle sync and install Android SDK Platform 35.
4. Connect an Android phone with USB debugging enabled, or use an emulator.
5. Select **Build > Build APK(s)**. The debug APK is normally at `app/build/outputs/apk/debug/app-debug.apk`.

## Current starter features
- Premium dark BEATIX home screen
- Search through the documented Sparrow search endpoint
- Track list parsing with fallback fields
- Playback through Media3 ExoPlayer using the documented stream endpoint

## Important content and service requirements
The supplied API document describes `https://apisparrow.site` search, stream and download endpoints. Before distributing BEATIX, confirm that you have permission from the service operator and the relevant music rights-holders to stream or download every track. This starter intentionally does not implement downloading or offline copying.
The API host, its availability, terms, and response format can change. Do not treat an API key embedded in an app as a secret. If the service operator requires authentication, use a backend you control rather than shipping private credentials in the APK.

## Next development steps
- Add a proper background playback service and notification controls
- Add queue, seek bar, playlists, favourites and recent history
- Add artwork loading and polished loading/empty/error states
- Add app icon, splash screen and release signing
- Add a backend/API adapter after service permission and stability are confirmed


## Build from an Android phone (cloud build)
1. Create/sign in to a GitHub account in your phone browser.
2. Create a new repository named `BEATIX`.
3. Extract this ZIP on your phone and upload the project files/folders to the repository (including the hidden `.github` folder). A GitHub mobile browser may hide dot-folders; if so, use GitHub's web upload in desktop mode or a Git client app.
4. Open the repository's **Actions** tab and run **Build BEATIX APK** (or push to `main`).
5. When the workflow finishes, open the successful run, find **Artifacts**, and download `BEATIX-debug-apk`. Extract it and install `app-debug.apk` on your Android phone. Allow installation from that browser/file manager if Android asks.

This workflow builds the starter in GitHub's cloud; no laptop is required. GitHub account and Actions availability/limits apply.
