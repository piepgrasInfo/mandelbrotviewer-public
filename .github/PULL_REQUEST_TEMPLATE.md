**What this changes, and why**

**How it was checked**
- [ ] `./gradlew :app:testDebugUnitTest`
- [ ] `./gradlew :app:lintDebug` still reports 0 errors
- [ ] Engine changes: checked against `ExactMandelbrot`, not against the direct kernel
- [ ] Video export changes: `./gradlew :app:connectedDebugAndroidTest` on a device
- [ ] New user-visible strings are in `values/`, `values-de/` and `values-ru/`, same keys in the same order
- [ ] A new permission, library, link or stored data is described in `legal/`

Commits are signed off (`git commit -s`) - see CONTRIBUTING.md.
