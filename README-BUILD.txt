CAMERA — v1 (source)
====================
App name (exactly): Camera
Package: com.umrani.camera
Version: 1.0 (versionCode 1)
Min Android: 10 (API 29) · Target/Compile SDK: 36

100% serverless: no account, no backend, no internet features. Everything
(photos, videos, AI/OCR, settings, Hidden Album PIN hash) stays on the phone.
There is NO logo and NO splash screen — the app opens directly on the camera.


HOW TO BUILD ON A WINDOWS LAPTOP
--------------------------------
Option A — Android Studio (easiest)
1. Install Android Studio (it includes the JDK — "jbr" — and the Android SDK).
2. Unzip Camera-v1-source.zip anywhere, e.g. D:\CameraApp
3. Android Studio → Open → select the CameraApp folder.
4. Let it download Gradle + dependencies (internet needed this first time).
5. Build → Build App Bundle(s) / APK(s) → Build APK(s).
   APK appears in:  app\build\outputs\apk\debug\app-debug.apk
6. Copy the APK to the phone and install it (allow "install from this
   source" if Android asks).

Option B — Command line (no Android Studio UI)
1. Install Android Studio once (for its JDK + SDK), or a standalone JDK 21
   and the Android command-line tools with platform android-36.
2. Open Command Prompt in the CameraApp folder and set:
     set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr
     set ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk
3. Build a debug APK:
     gradlew.bat assembleDebug
   APK: app\build\outputs\apk\debug\app-debug.apk
4. Build a release APK (debug-signed in v1 so it builds without a keystore):
     gradlew.bat assembleRelease
   APK: app\build\outputs\apk\release\app-release.apk

Uninstall any older test build of "Camera" (same package) before installing
a new one if Android complains about a signature mismatch.


WHAT V1 INCLUDES (19 screens incl. the main camera)
---------------------------------------------------
1.  Main Camera — iPhone-style: full-screen preview, top flash / chevron /
    Live / timer icons, zoom pills 0.5/1x/2/3 (only inside the hardware zoom
    range), mode strip SLO-MO · VIDEO · PHOTO · PORTRAIT · PANO, big white
    shutter, last-photo thumbnail, camera flip. Tap-to-focus with a YELLOW
    square + sun exposure slider, long-press AE/AF LOCK, pinch zoom,
    volume keys act as shutter, QuickTake (hold shutter in Photo = video,
    release stops), timer 3s/10s, grid + horizon level overlays, ratio
    guides (4:3 / Square / 16:9), Photographic Styles (Standard / Vibrant /
    Warm / Cool / Mono) with a live preview tint and the real colour matrix
    baked into the saved photo, Live Photo (photo + 2.5s motion clip),
    hidden swipe-up strip (Night, Live, Grid, Level, Torch, ratio, EV,
    timer, filters, PRO and DOC shortcuts), subtle haptics with a settings
    ON/OFF switch.
2.  Video Recording — part of the main camera (Recorder/MediaStore, red
    timer, audio only if the mic permission was granted). SLO-MO asks
    Camera2 for the highest AE FPS range the hardware advertises
    (best-effort — the device decides what it can really deliver).
3.  Pro Camera — ISO, shutter, EV, manual focus and white-balance presets
    (labelled with approximate Kelvin) through Camera2 interop, ranges read
    from the device itself; REAL live luminance histogram computed from the
    preview analysis stream.
4.  Panorama Guide — guide line/arrow/frame + guided capture (automatic
    stitching is NOT in v1 and is not claimed).
5.  Document Scan — edge-guide capture, on-device OCR (ML Kit, offline),
    and a real PDF export (PdfDocument) to Documents/Camera.
6.  Gallery — grid of this app's captures only (MediaStore Pictures/Camera).
7.  Photo Viewer — in-app only (never opens an external gallery): swipe
    between photos, pinch/double-tap zoom, swipe down to close, swipe up
    for info, Favorite / Edit / Share / Delete (Trash) / Hide actions.
8.  Video Player — in-app player (SurfaceView + MediaPlayer) with seek,
    0.5x/1x/2x speed and mute.
9.  Albums — All / Photos / Videos / Favorites.
10. Gallery Search — by file name or date text.
11. Memories — captures grouped by month.
12. Photo Editor — Auto Enhance, exposure/contrast/saturation/warmth/
    sharpness(approx.) sliders, Styles with intensity, crop ratios, rotate,
    Portrait blur slider (whole-copy, best-effort, labelled in the UI),
    Revert, Save-as-Copy (the original is never overwritten).
13. Video Editor — player + speed + mute + save-quality/clip info.
    Trim EXPORT is not in v1 (needs a transcoder) and the screen says so —
    nothing is faked.
14. Live Photo Effects — Loop plays the saved motion clip on repeat;
    Bounce and Long Exposure are labelled honestly for v1.
15. Photo Info — date, size, dimensions + EXIF (camera, ISO, exposure,
    focal length, location if the photo carries it).
16. Hidden Album — PIN gate (SHA-256 hash stored on-device), unhide action.
17. Trash — restore, or delete permanently from MediaStore.
18. Settings — Grid, Level, Mirror front camera, Preserve settings,
    Haptics, Lens correction (all persisted on-device).
19. About/Help — feature list + the hardware-gating note.

HARDWARE-GATED (hidden/disabled when the phone cannot do it)
-------------------------------------------------------------
Zoom ratios outside the lens range, Portrait bokeh (CameraX Extensions),
Night extension, SLO-MO high FPS ranges, Pro ISO/shutter/focus ranges,
manual focus on fixed-focus lenses, OCR availability. The app reads the
device's own CameraCharacteristics and never claims a feature the hardware
does not report.

NOT IN V1 (honest list)
-----------------------
RAW/DNG capture, panorama stitching, subject-aware portrait segmentation
in the editor (blur is whole-copy), video trim export, Bounce playback,
markup/drawing in the photo editor.

BUILD STATUS ON THE DEVELOPMENT VM
----------------------------------
The source was statically verified (XML/resource checks, Kotlin parse with
zero syntax errors, internal import cross-check). A full Gradle build could
NOT be completed on the development VM because its sandbox network resets
Java/TLS downloads (the known VM issue) — the APK is therefore UNVERIFIED
until it is built once on the laptop with the steps above. First laptop
build also downloads Gradle 9.1.0 + all dependencies, so it needs internet
and can take a while; later builds are fast.
