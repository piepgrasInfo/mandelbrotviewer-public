# Privacy Policy — Mandelbrot Viewer

**Effective date: 2026-10-03**

**Published at:** https://piepgras.info/legal/mandelbrot-viewer/privacy-policy/

Mandelbrot Viewer ("the app") is an offline fractal viewer for Android, provided
by Dr. Martin Kruse ("we"). This policy explains what the app does with your data.

The short version: nothing you do in this app leaves your device, because the app
has no way to send it anywhere. It does not request the internet permission, so
it cannot make a network request at all. There is no account, no server, no
analytics, no advertising, no crash reporting and no tracking of any kind. The
only data that exists is a handful of numbers on your own phone describing where
you were looking and what colours you liked.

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

The app stores four things, all in its own private storage on your device:

- **Saved places.** When you save a view, the app records the coordinates of the
  point you were looking at, how far you were zoomed in, the name you gave it,
  and which colours were selected. This is a file inside the app's private
  storage.
- **Settings.** The palette, colour density and shift, the detail level, the
  position you last looked at, and how fast this device rendered last time, so that
  the next export's time estimate is this phone's own rather than a number from
  somebody else's.
- **The export queue.** Exports you have queued, are rendering, or have finished are
  kept in a file so that closing the app does not lose them. Each entry describes a
  render — where in the set, at what size, in which colours — and how long it took.
  Removing an entry from the queue removes it from the file.
- **Exported images and videos.** If you export a picture or render a zoom
  animation, the file is written to the app's own external files directory. It stays
  there until you delete it: the Exports screen lists everything the app has made,
  says how much space it is using and where it is, and can copy any of it to
  anywhere you choose or remove it. Nothing there is deleted automatically.

That is the complete list. The app collects no personal data, no device
identifiers, no advertising identifier, no location, no contacts, no usage
statistics and no diagnostics. It does not profile you and has nothing to
profile you with.

## 3. Data that leaves your device

Only what you deliberately send. Exporting a picture or a video and choosing
"Share" hands the file to the app you pick — mail, a messaging app, cloud storage
— and what happens to it then is governed by that app's privacy policy, not this
one. Choosing "Save" writes it to the location you select through the Android file
picker, and "Play" opens a video in whichever player you choose.

These files are pictures and films of a fractal. None of them contains any
information about you.

The app also contains links, of three kinds: the DOI of a paper cited in the
mathematics articles, the licence of a photograph credited in the "In depth"
article, and the address of the app's source code on the About screen. Tapping
one asks Android to open that address, and Android gives it to whichever browser
you have. That browser makes the request, not this app. The site at the other
end (the paper's publisher, Creative Commons or GitHub) then knows its page was
opened, on its own terms rather than ours. Every one of these addresses is fixed
in the app and contains nothing but the page it names: no identifier, nothing
about you and nothing about what you have looked at. Using the app without
tapping a link sends nothing anywhere, and the app has no way to fetch a page
itself.

We never receive any of it. The app has no network access.

## 4. Third-party software

The app is built with Google's AndroidX and Jetpack Compose libraries and with
the Kotlin standard library and kotlinx.coroutines and kotlinx.serialization.
These are software components compiled into the app, not services: none of them
contacts a server, collects data or reports anything. They and their licences are
listed under About → Licence in the app.

There is no advertising SDK, no analytics SDK, no crash-reporting SDK, no
attribution SDK and no payment SDK in the app.

## 5. Permissions

The app asks you for one permission, to show notifications, and holds three that
Android grants at install for keeping an export running after you have switched
to another app. None of them gives the app access to any data, hardware
or part of your device: the notification permission is used for exactly one
notification, the progress of an export, and the other three only allow the
app to keep working on that export. See `permissions.md` (the
Permissions entry in the app's About screen) for the full detail, including the
one signature-level permission that Android's own support libraries add
automatically when the app is built, which grants the app nothing you would
recognise as a capability.

Saving and sharing exported images uses Android's own file picker and share
sheet, which is precisely why no storage permission is needed: you choose the
destination, and the app is given access to that one file rather than to your
storage.

## 6. Device backups

If you have Android's automatic backup switched on, your saved places and
settings are included in the backup Google makes of your device, and are restored
when you set up a new one. That backup is between you, your device and Google
under your Google account; we have no access to it and are not a party to it.
See Google's own privacy policy for how it handles device backups.

Exported images and videos are deliberately excluded from the backup: they can be
large, and the app can draw them again. Copy anything you want to keep off the
device out of the Exports screen.

## 7. Data retention and deletion

Everything the app stores lives in its private storage for as long as the app is
installed. Deleting a saved place removes it immediately, and so does deleting an
export from the Exports screen. Clearing the app's data in Android's settings
removes everything at once. Uninstalling the app removes all of it, except files
you have already copied somewhere else, which are yours and stay where you put
them.

There is nothing for us to delete, and no request you need to make of us, because
we never hold any of it.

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
