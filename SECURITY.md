# Security policy

## Reporting a vulnerability

Please report security problems privately to **apps@piepgras.info** rather than
opening a public issue. Include enough to reproduce it. A crafted file, an
`adb shell am` command line or a short proof of concept is ideal.

You should get an acknowledgement within about a week. This is a spare-time
project with no security team behind it, so please be patient with the
timeline for a fix. You will be told what is happening either way. There is no
bug bounty.

If you would like credit in the release notes, say so and name how you want to
be credited.

## What is in scope

The app has no server, no account and no network access, so its attack surface
is what other apps on the same device can reach, and the files it reads back:

- **The `FileProvider`** (`file_paths.xml`, `ExportStore.kt`). Anything that lets
  another app read a file it was not handed, or reach the app's private storage
  through a share or save.
- **The foreground service and its notification actions**
  (`VideoExportService.kt`). Anything that lets another app start, stop or steer
  an export.
- **The files the app parses**: saved places (`BookmarkStore.kt`), the export
  queue (`ExportQueue.kt`, `JobSpec.kt`) and the preferences. These are in
  private storage, but they are restored from device backups. Anything that
  makes a crafted file execute code, or crash the app in a way it cannot
  recover from on the next start, is in scope.
- **Anything that would let the app make a network request** despite holding no
  `INTERNET` permission, or hand the browser an address that was not fixed in
  the app.

## What is out of scope

- Findings that need physical access to an unlocked device, or root.
- A render that is slow, large or long at extreme settings. Deep zooms are
  expensive by nature, and the app shows an estimate before it starts.
- Missing hardening that has no demonstrable impact. A report should say what an
  attacker can actually do.
- Social engineering, and anything requiring a malicious Play Store listing.
