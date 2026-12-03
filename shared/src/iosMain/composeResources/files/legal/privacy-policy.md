# Privacy Policy — Mandelbrot Viewer

**Effective date: 2026-12-03**

**Published at:** https://piepgras.info/legal/mandelbrot-viewer/app-store/privacy-policy/

Mandelbrot Viewer ("the app") is an offline fractal viewer for iPhone and iPad,
provided by Dr. Martin Kruse ("we"). This policy explains what the app does with
your data.

The short version: nothing you do in this app leaves your device unless you send
it somewhere yourself. The app contains no networking code, so it makes no network
requests at all. There is no account, no server, no analytics, no advertising, no
crash reporting and no tracking of any kind. The only data that exists is a handful
of numbers on your own device describing where you were looking and what colours
you liked, and the pictures and videos you choose to make.

You do not have to take our word for any of this. The app is open-source software
and its complete source code is published at
https://github.com/piepgrasInfo/mandelbrotviewer-public, so every statement in this
policy can be checked against the code itself.

## 1. Who is responsible

- **Provider:** Dr. Martin Kruse
- **Contact:** apps@piepgras.info
- **Website:** https://piepgras.info
- **Postal address:** see https://piepgras.info/imprint/

For the purposes of the EU General Data Protection Regulation (GDPR) there is no
controller-side processing to describe: none of the data below ever reaches us,
and we have no means of obtaining it.

## 2. Data stored on your device

The app stores four things, all on your device:

- **Saved places.** When you save a view, the app records the coordinates of the
  point you were looking at, how far you were zoomed in, the name you gave it,
  which colours and detail level were selected, and when you saved it. This is a
  file in the app's own storage.
- **Settings.** The palette, colour density and shift, the detail level, the
  position you last looked at (in the Mandelbrot set and in a Julia set), whether
  the status panel is shown, whether you have held the export queue, and how fast
  this device rendered last time, so that the next export's time estimate is
  this device's own rather than a number from somebody else's.
- **The export queue.** Exports you have queued, are rendering, or have finished are
  kept in a file so that closing the app does not lose them. Each entry describes a
  render — where in the set, at what size, in which colours — when it was queued, how
  long it took, and, if it failed, why.
  Removing an entry from the queue removes it from the file.
- **Exported images and videos.** If you export a picture or render a zoom
  animation, the file is written to the app's Exports folder, which you can also
  open in the Files app (On My iPhone or On My iPad › Mandelbrot Viewer ›
  Exports). It stays there until you delete it: the Exports screen lists everything
  the app has made, says how much space it is using and where it is, and can save
  any of it anywhere you choose or remove it. Nothing there is deleted
  automatically — except an unfinished file: while a picture or video is being
  written, it sits in the same folder under a name ending in ".part", and the app
  removes it if the export fails or is cancelled, or the next time it starts.

While a video is being rendered, the app also keeps working files in its temporary
folder: the parts of the video written so far, and, if the app is in the background
and cannot encode, the frames it has rendered meanwhile. They contain nothing but
the picture being rendered, and they are deleted when the export finishes, fails or
is cancelled, or at the latest the next time the app starts.

That is the complete list. The app collects no personal data, no device
identifiers, no advertising identifier, no location, no contacts, no usage
statistics and no diagnostics. It does not profile you and has nothing to
profile you with.

## 3. Data that leaves your device

Only what you deliberately send. Exporting a picture or a video and choosing
"Share" hands the file to the app you pick in the share sheet — mail, a messaging
app, cloud storage — and what happens to it then is governed by that app's privacy
policy, not this one. Choosing "Save Image" or "Save Video" there adds it to your
photo library (see section 5), and "Save" writes it to the location you select in
the Files picker. "Play" and "Open" show the file inside the app.

These files are pictures and films of a fractal. None of them contains any
information about you.

The app also contains links, of three kinds: the DOI of a paper cited in the
mathematics articles, the licence of a photograph credited in the "In depth"
article, and the address of the app's source code on the About screen. Tapping
one opens that address in your browser. That browser makes the request, not this
app. The site at the other end (the paper's publisher, Creative Commons or GitHub)
then knows its page was opened, on its own terms rather than ours. Every one of
these addresses is fixed in the app and contains nothing but the page it names: no
identifier, nothing about you and nothing about what you have looked at. Using the
app without tapping a link sends nothing anywhere, and the app has no way to fetch
a page itself.

We never receive any of it. The app has no network access of its own.

## 4. Third-party software

The app is built with Compose Multiplatform by JetBrains, the Kotlin standard
library, kotlinx.coroutines and kotlinx.serialization, and the Skia graphics
library. These are software components compiled into the app, not services: none of
them contacts a server, collects data or reports anything. They and their licences
are listed under About → Licence in the app. Video encoding, picture encoding,
sharing and saving use the system's own frameworks on your device.

There is no advertising SDK, no analytics SDK, no crash-reporting SDK, no
attribution SDK and no payment SDK in the app, and no third party receives any data
from it. The app's privacy details on the App Store say the same: Data Not
Collected.

## 5. Permissions

The app asks for one permission, and only when you first need it: adding to your
photo library, the first time you choose "Save Image" or "Save Video" in the share
sheet. It is add-only access — the app can put an exported picture or video into
your library and cannot see, read or change anything already in it. You can
withdraw it at any time in Settings › Apps › Mandelbrot Viewer › Photos (on iOS 17:
Settings › Mandelbrot Viewer › Photos); saving to Files and sharing keep working
without it.

On iOS 26 and later, an export you have started can continue while you use other
apps, under the system's own progress display, where you can also stop it. On
earlier versions the export pauses while the app is in the background and carries
on when you come back. Neither gives the app access to any data. See the
Permissions document (the Permissions entry in the app's About screen) for the full
detail.

## 6. Device backups

Your saved places, settings and export queue are part of the backup your device
makes — to iCloud or to your computer, whichever you use — and are restored when you
set up a new device from that backup. That backup is between you, your device and
Apple or your computer; we have no access to it and are not a party to it. See
Apple's privacy policy for how iCloud Backup handles it.

Exported images and videos are deliberately excluded from the backup: they can be
large, and the app can draw them again. Save anything you want to keep somewhere
else from the Exports screen, or copy it in the Files app.

## 7. Data retention and deletion

Everything the app stores stays on your device for as long as the app is installed.
Deleting a saved place removes it immediately, and so does deleting an export from
the Exports screen (or from the Exports folder in the Files app). Deleting the app
removes all of it, except files you have already saved or shared somewhere else,
which are yours and stay where you put them.

There is nothing for us to delete, and no request you need to make of us, because
we never hold any of it. The one consent the app asks for — adding to your photo
library — is withdrawn in Settings, as described in section 5.

## 8. Children

The app is not directed at children and collects no data from anyone, including
children. It contains no advertising, no purchases, no chat and no user-generated
content, and nothing in it can be shared with a stranger.

## 9. Your rights under the GDPR

The GDPR gives you rights of access, rectification, erasure, restriction,
portability and objection against a controller who processes your personal data.
We process none: no personal data reaches us. Those rights therefore have nothing
to attach to in respect of this app, which is the strongest form the answer can
take rather than an evasion of it.

If you believe otherwise, write to apps@piepgras.info and we will explain in
detail what the app does, or correct it.

## 10. Changes to this policy

This policy may be updated when the app changes. The effective date above is
revised when it is, and material changes are noted in the app's release notes.
Because the app's data practices are "none", a change here would mean a real
change in the app, and it would be described.

## 11. Contact

Dr. Martin Kruse — apps@piepgras.info — https://piepgras.info
