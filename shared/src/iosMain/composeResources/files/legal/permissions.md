# Permissions — Mandelbrot Viewer

**Effective date: 2026-12-03**

**Published at:** https://piepgras.info/legal/mandelbrot-viewer/app-store/permissions/

Everything the app on your iPhone or iPad may ask for or use, why, and what happens
if you say no.

## Asked from you

### Add to Photos (add-only access to your photo library)

**What it is:** permission to add pictures and videos to your photo library. It is
the narrower of the two photo-library permissions: the app can add, and cannot see
what is already there.

**Why it is there:** so that "Save Image" and "Save Video" in the share sheet can put
an exported picture or zoom video into Photos.

**When you are asked:** the first time you choose "Save Image" or "Save Video" for an
export, and not before. The system shows the question with this explanation: "Lets
you save a picture or video you exported to your photo library when you choose Save
Image or Save Video. The app can only add to the library; it cannot see your
photos."

**What it grants:** adding new items to your library. No access to your existing
photos, albums or their locations.

**If you refuse:** nothing else changes. You can still save an export to Files, share
it, or keep it in the app; you can change your answer at any time in Settings ›
Apps › Mandelbrot Viewer › Photos (on iOS 17: Settings › Mandelbrot Viewer ›
Photos).

## Available without asking

### Finishing an export in the background (iOS 26 and later)

**What it is:** the system's way for an app to finish a task you started after you
have switched to another app, with its progress shown by the system — on the Lock
Screen and, on iPhone, at the top of the screen — where you can also stop it.

**Why it is there:** rendering a deep zoom can take from a minute to hours, and you
should not have to keep the app on screen for all of it.

**When it is used:** only when you have started an export by tapping, and only until
the queue has nothing left to render. The system can end it — when you stop it,
when it decides the device needs the resources, or when you open the camera — and
the export then pauses until you return to the app.

**What it grants:** time to keep working. No access to any data, hardware or part of
your device.

**On earlier versions:** an export pauses while the app is in the background and
carries on when you come back.

### The Exports folder in the Files app

**What it is:** the app's Exports folder is visible in the Files app, under On My
iPhone (or On My iPad) › Mandelbrot Viewer › Exports.

**Why it is there:** so that what the app has made is as easy to find, copy and
delete as any other file — your exports are yours, not the app's.

**What it grants:** you access to the app's exports. It gives the app no access to
any of your other files.

## Never requested

Worth stating explicitly, because their absence is what the privacy policy rests
on:

- **No network access of its own.** The app contains no networking code and makes
  no network requests; nothing is uploaded, synchronised or reported. Tapping a link
  in the app — the DOI of a paper cited in the mathematics articles, the licence of
  a photograph credited there, or the address of the app's source code on the About
  screen — opens it in your browser, which does the talking; every such address is
  fixed in the app and contains nothing about you.
- **No access to your photos.** Saving to Photos is add-only (above); the app never
  reads your library.
- **No camera or microphone.** The app renders video by computing every frame itself
  and handing them to the system's own video encoder. It records nothing.
- **No notifications.** The app sends none; on iOS 26 and later the system's own
  progress display shows a running export.
- **No location, contacts, calendars, Bluetooth, local network, health data or
  tracking.** The app never asks to track you across other companies' apps and
  websites, and holds no advertising identifier.
