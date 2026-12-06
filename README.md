# Mandelbrot Viewer

An app for exploring the Mandelbrot set, and the Julia set of any point in it.
Pinch to zoom far past the point where ordinary floating point gives up, colour
it how you like, keep the places you find, export a picture, and render a zoom
between two views as an MP4.

Everything runs on the device. The app makes no network requests at all, and it
has no account, analytics, ads or crash reporting.

- **Website and legal documents:** https://piepgras.info/apps/mandelbrot-viewer/
- **Licence:** [MIT](LICENSE)

| The whole set | Seahorse Valley | A hundred decades down |
| --- | --- | --- |
| ![The Mandelbrot set at the starting view](art/screenshots.en-US/01_whole_set.png) | ![Seahorse Valley, one of the built-in landmarks](art/screenshots.en-US/02_seahorse_valley.png) | ![A spiral far below the depth a double can resolve](art/screenshots.en-US/04_deep_zoom.png) |

## How the deep zoom works

A 64-bit double can no longer tell neighbouring pixels apart at about 10^13
magnification. Past that, the centre of the view is carried as a `BigDecimal`
at whatever precision the zoom needs, and every pixel is iterated as a small
offset from one high-precision reference orbit (perturbation). The offsets stay
in double range at any depth, so the picture stays sharp down to a view about
10^-295 across.

The perturbation "glitch" is handled by **rebasing** rather than by glitch
detection and secondary references. When the offset outgrows the value it is an
offset from, the reference index restarts at zero, which is an exact identity.
One reference orbit therefore renders the whole frame. Julia sets go down the
same path with a second, critical orbit to rebase onto, because a Julia
reference orbit does not start at zero. Every frame of a zoom animation is drawn
against the orbit of its destination, computed once.

The comments in `fractal/` explain each of these decisions where it is made.
The app's own "In depth" mathematics article explains them for a reader rather
than a programmer, with animated figures drawn by the same engine.

## Layout

One code base, two apps. `:shared` is a Kotlin Multiplatform module with all the code,
resources and unit tests, and the UI in Compose Multiplatform; `:app` is the Android
application around it, and `iosApp/` the iPhone and iPad application (a SwiftUI shell
generated with XcodeGen from `iosApp/project.yml`). Platform code lives in `androidMain`
and `iosMain`, behind small interfaces the shared code defines.

| Package | What it is |
| --- | --- |
| `fractal/` | The engine: viewport, iteration kernels (direct and perturbed), reference orbits, the zoom path for animations, the progressive multi-core renderer, palettes. Plain Kotlin with **no Android imports**, so it is tested on the JVM in seconds. |
| top level | The viewer, places, exports and the export queue: one queue at process scope, pictures and videos alike, with pause, reorder and resume. The render loops are shared; each platform writes the files. On Android the queue runs under a foreground service and the video encoder is MediaCodec into an MP4 muxer (H.264 everywhere, H.265 and AV1 where the device has an encoder). On iOS it is AVAssetWriter with VideoToolbox (H.264 and H.265), writing in segments so that leaving the app never breaks an open file, and the queue carries on in the background on iOS 26 and later. |
| `ui/` | Compose screens, including the Markdown reader for the legal texts and the two mathematics articles. |
| `legal/` | The in-app Permissions screen's catalogue, held to the manifest by a test. |

`legal/` at the repository root holds the privacy policy, terms of service and
permissions explanation as Markdown - the Android app's, and in `legal/ios/` the
iPhone app's own set. `python3 scripts/render_legal_docs.py` renders them to HTML and
copies each set, with this repository's `LICENSE` and `THIRD-PARTY-NOTICES.md`, into
the app that ships it.

## Building

Requires JDK 17 or newer and the Android SDK with API 37. The Gradle daemon
toolchain asks for JDK 25 and downloads it if it is missing. Put the SDK path in
`local.properties`:

```properties
sdk.dir=/path/to/Android/Sdk
```

```bash
./gradlew :app:compileDebugKotlin     # compile
./gradlew :shared:testAndroidHostTest # unit tests, engine included
./gradlew :app:lintDebug              # Android lint, kept at zero errors
./gradlew :app:assembleDebug          # build the debug APK
```

A release build is signed only if a `keystore.properties` is present. See
[`keystore.properties.example`](keystore.properties.example). Without one, the
release variant builds unsigned.

### The one test that needs a device

`VideoExportInstrumentedTest` encodes a known picture with each codec the
device has an encoder for, decodes it back and checks the colours are in the
right corners. It has to run on a device because the encoder chooses the input
buffer layout. A frame written with the wrong row strides muxes perfectly and
plays back sheared, and no JVM test can see that. Run it after touching the
video export:

```bash
./gradlew :app:connectedDebugAndroidTest
```

Note that `connectedDebugAndroidTest` compiles the instrumented tests and the
four commands above do not.

### The iPhone and iPad app

Needs macOS with Xcode 27 and [XcodeGen](https://github.com/yonaskolb/XcodeGen). The
Xcode project is generated, never committed:

```bash
./gradlew :shared:iosSimulatorArm64Test   # the shared tests on the iOS Simulator
cd iosApp && xcodegen generate             # then build the MandelbrotViewer scheme
```

Xcode's build runs Gradle for the Kotlin framework itself. `ci/ios.sh build` does the device
build on a Mac, and `.github/workflows/ios-simulator.yml` runs the tests on GitHub's macOS
runner, including a UI walk through every screen.

### Checking the engine

The direct kernel cannot referee the perturbed one, because it is what
perturbation replaces. Check against `ExactMandelbrot` in the test sources,
which iterates in `BigDecimal` and is correct at any depth. To look at what the
renderer actually produces:

```bash
./gradlew :shared:testAndroidHostTest --tests '*RenderSamplesTest*' -Pmandelbrot.samples=true
# PNGs land in app/build/render-samples/
```

## Licence

Mandelbrot Viewer is released under the **MIT License**. See [LICENSE](LICENSE).
You may use, copy, modify, merge, publish, distribute, sublicense and sell it,
including inside commercial and closed-source work, provided the copyright
notice and the licence text travel with every substantial copy. The app shows
both, with the third-party notices, under About → Licence.

It is provided "as is", **without warranty of any kind**. See the licence text.

[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) lists the libraries the app
builds on and their own licences.

### Photographs

The nine portraits of mathematicians in
`shared/src/commonMain/composeResources/files/math/img/people/` are **not** MIT-licensed. One is in the
public domain and eight are CC BY-SA, each credited in the app where it appears.
A fork that keeps them must keep the credits. A fork that would rather not can
delete them. [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) has the
photographer, licence and source of each.

### The published app's own terms

`legal/terms-of-service.md` is written for this licence. Section 4 points at the
MIT License and says that where the terms and the licence disagree, the licence
wins. There is no separate EULA.

### Name and artwork

The MIT License is a copyright licence and grants **no trademark rights**. The
name "Mandelbrot Viewer", and the launcher icon and store artwork *as
identifiers of this app*, are not licensed for branding a redistributed build.
Fork freely. The artwork files are as MIT-licensed as the rest. But publish
your fork under its own name and its own icon, so that nobody installs your
version thinking it is this one, and so that support requests reach whoever can
actually answer them.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Security reports go to
apps@piepgras.info rather than the issue tracker. See [SECURITY.md](SECURITY.md).

---

© piepgras.info · Contact: apps@piepgras.info
