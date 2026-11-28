# Spectrum 3D

A rotating 3D coordinate plane for charting the family. X is autism, Y is ADHD, Z is OCD, each
slider runs 1 to 10, and the cube slowly turns under a true isometric camera. Positive octant
only — nobody in this household is being plotted below zero.

Every axis carries a photo of its own. Tap a slider's thumbnail and either take a photo on the
spot or pick one from your files; the picture then sits on that axis as evidence.

## What it looks like

![Spectrum 3D](docs/screenshots/main.png)

The plotted point hangs inside the box with dashed drop-lines to the floor and to both far walls,
so you can read all three values off the wireframe no matter how far it has rotated. Drag anywhere
on the cube to steer it: sideways to orbit, up and down to change the elevation, and a flick keeps
spinning after you let go.

## Install

Open **[Spectrum3D-1.0.apk](https://github.com/PraxisOG/spectrum3d/releases/download/v1.0/Spectrum3D-1.0.apk)**
on the phone — or grab it from the [release page](../../releases), where there is also a
`Spectrum3D-1.0-debug.apk` with logging if you want to watch it work. Android asks you to allow
installing from that source once; that is the whole ceremony. Android 10 and up, any modern phone.

The app needs **no permissions at all** — not storage, not camera. Photos you take go to
`Pictures/Spectrum 3D` through the camera app, and photos you pick are copied into the app's own
storage, so a reading keeps its picture even if the original file later moves or gets deleted.

## Using it

| Control | What it does |
| --- | --- |
| Three sliders | X autism, Y ADHD, Z OCD, 1 to 10. Values persist between runs. |
| Thumbnail on each row | Add, view or remove that axis's photo (camera or files). |
| Drag the cube | Orbit and tilt. Flick to give it a spin. |
| `RESET` | All three readings back to 5. |
| `SHUFFLE` | Random reading, for when somebody insists on going next. |
| `ROTATE: ON/OFF` | Stop or resume the slow turn. |

Built for the household's whole range of screens, including a folded-out foldable, and it keeps its
rotation angle through a screen rotation instead of restarting.

## Build it yourself

Android SDK with platform 37 and build-tools, a JDK 17 or newer, then:

```bash
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # unsigned unless you add keystore.properties
```

To produce an installable release build, put a `keystore.properties` next to
`settings.gradle.kts` (it is gitignored, so nothing secret can end up in the repo):

```properties
storeFile=/absolute/path/to/spectrum3d-release.jks
storePassword=...
keyAlias=spectrum3d
keyPassword=...
```

Without it `assembleRelease` still succeeds and hands you an unsigned APK, which is what CI wants.

There is a GitHub Actions recipe for all of this at `tools/ci-build.yml`, but it is not wired up: the
credential that published this repo has no `workflow` scope, and GitHub will not let such a token
write anything under `.github/workflows`. The header of that file says how to turn it on. Until then
the build is a local affair, and `./gradlew testDebugUnitTest assembleDebug` is the whole of it.

## Keeping the colours straight

Axis colours, grid lines, ink and the dark outline under the readings all live in `colors.xml`, and
the custom `View` reads them from there instead of carrying its own copies — it used to, and the grid
lines quietly drifted from `59` to `5C` between the two. The unit-test preview carries its own hex
strings because a JVM test cannot inflate resources; `GeometryPreviewTest` is the place to update if
you change one.

## How the cube works

No OpenGL, no game engine, no third-party libraries at all — one custom `View` and hand-written
projection maths, which is why the APK is tiny and the build takes seconds.

The projection lives in `IsoProjector`: no Android imports, no display, just maths, so it can be
tested on a plain JVM. The camera rotates about the vertical axis with a fixed elevation of 35.264°,
the isometric angle, and the projection is orthographic, so parallel edges stay parallel and the cube
never swells as it turns. Of the six faces only those whose outward normals point away from the camera
are drawn, so the grid always ends up behind the point and there is no z-buffer. `IsoProjectorTest`
pins down the properties that would otherwise be a visual guess: which walls are far at every angle
through a full turn (including the pair that goes exactly edge-on at 0, 90, 180 and 270 degrees), the
isometric angle keeping the three visible edges equal in length and symmetric, the viewport fit
holding every corner on screen at every angle, and axis labels that cannot hang off an edge.

The scale is derived rather than tuned by eye: a turning cube sweeps a box about 14.1 units wide and
16.3 tall for a 10-unit cube, so the view divides its width by 17.5 and its height by 19 and keeps
a couple of percent spare at every angle.

Everything else is ordinary framework Android: `SeekBar`s for the sliders, `MediaStore` for the
camera, `ACTION_OPEN_DOCUMENT` for the file picker, `SharedPreferences` for the readings.

## Seeing it without a phone

`GeometryPreviewTest` dumps the same draw calls the app makes — wall grids, axes, ticks, drop lines,
marker — into a JSON file, and `tools/render_preview.py` rasterises them with Pillow:

```bash
./gradlew testDebugUnitTest -Dspectrum3d.previewDir=build/geometry-preview
python3 tools/render_preview.py build/geometry-preview docs/screenshots
```

The picture at the top of this file came from that path, so it is the shipped projection maths rather
than an artist's impression. It is a render and not a screen grab: the headless emulator on the
machine that builds this has a broken GPU emulation stack, where `surfaceflinger` aborts inside
`mapper.ranchu.so` with `Assertion failed: !rcEnc->featureInfo()->hasReadColorBufferDma` and takes
`screencap` down with it. So the geometry is unit tested and the pixels are not. If you install it and
something looks off, open an issue.

## Provenance

Written as a family joke. If it turns out to be quietly useful for explaining somebody's profile to
somebody else, that is a bonus.
