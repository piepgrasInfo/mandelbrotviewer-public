# Contributing to Mandelbrot Viewer

Thanks for looking. Issues and pull requests are welcome.

## Licensing of contributions

Mandelbrot Viewer is licensed under the **MIT License**. Contributions are
accepted under the same licence, so what you send is what everyone downstream
receives, on the same terms. There is no copyright assignment and no CLA to
sign.

Sign off each commit with the [Developer Certificate of
Origin](https://developercertificate.org/). The sign-off asserts that you wrote
the patch or otherwise have the right to submit it under the MIT License:

```bash
git commit -s -m "..."
```

That appends a `Signed-off-by:` line. Please don't paste in code whose licence
you can't account for. Nothing can be merged that the MIT License cannot carry:
no GPL, LGPL or AGPL code, which would impose copyleft on everything downstream,
and nothing under proprietary or non-commercial terms. A new image, photograph or
other asset that is not your own work needs its licence and source in
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md), and a credit wherever the app
shows it if its licence asks for one.

## Getting set up

```bash
./gradlew :shared:testAndroidHostTest # unit tests, the engine included - run after any change
./gradlew :app:lintDebug            # Android lint
./gradlew :app:assembleDebug        # build the APK
```

You need JDK 17+ (the Gradle daemon toolchain requests JDK 25) and the Android
SDK for API 37, with its path in `local.properties`.

## What a good change looks like

- **The engine stays platform-free.** `fractal/` has no Android imports. That is
  what lets it run under the JVM tests in seconds, and it is where every
  numerical decision lives.
- **Engine changes are checked against `ExactMandelbrot`**, which iterates in
  `BigDecimal` and is right at any depth. The direct kernel is not a referee for
  the perturbed one. A handful of pixels drifting at 10^100 is the set's own
  chaotic sensitivity. A *blotch* is a bug.
- **Rebasing stays.** Perturbation glitches are handled by rebasing onto a
  reference that starts at zero, which is exact. Please don't replace it with
  glitch detection and secondary references. A Julia frame rebases onto the
  critical orbit, not the centre orbit, and `JuliaEngineTest` has a test whose
  only job is to fail if that is "simplified".
- **Video export changes run the device test.** `VideoExportInstrumentedTest`
  is the only check that a frame lands in the encoder's buffer the right way up
  and unsheared. CI has no device, and the unit tests can't see it.
- **The app stays offline.** It holds no `INTERNET` permission, and the privacy
  policy rests on that. A change that adds a permission, a library, a link out of
  the app or a new kind of stored data has to update `legal/` in the same pull
  request. After that, run `python3 scripts/render_legal_docs.py`.
- **Lint stays at zero errors.** `./gradlew :app:lintDebug`.
- **User-facing strings go in `res/values/strings.xml`**, never inline, and a
  counted string is a `<plurals>`. German and Russian translations are welcome
  but not required. Untranslated strings fall back to English.

## Pull requests

Describe what the change does and why, and say what you ran. If a PR changes the
perturbation kernel, the reference orbit or the video encoder, say so explicitly
in its description. Those are the places where a mistake looks plausible on
screen rather than failing loudly.

Maintainer review can take a while: this is a spare-time project.
