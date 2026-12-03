# Permissions — Mandelbrot Viewer

**Effective date: 2026-10-03**

**Published at:** https://piepgras.info/legal/mandelbrot-viewer/permissions/

Every permission the installed app holds, why it is there, and what happens if you
refuse it.

## Requested from you

### `android.permission.POST_NOTIFICATIONS` (Android 13 and later)

**What it is:** permission to show you notifications.

**Why it is there:** creating a video can take anything from a minute to hours,
and you should not have to keep the app on screen for all of it. While an export
is running, the app shows one notification: how far it has got, roughly how long
is left, and a button to cancel. If you were in another app when it finished, one
line tells you the export is ready. Nothing else is ever notified — no reminders,
no news, no promotions.

**When you are asked:** the first time you create a video, and not before.

**What it grants:** the ability to post notifications. No data, no hardware.

**If you refuse:** the export still runs, and the app still keeps working
after you switch away. You just do not see the progress or the cancel button
outside the app, and are not told when it is done.

## Granted at install

### `android.permission.FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` (Android 14) and `FOREGROUND_SERVICE_MEDIA_PROCESSING` (Android 15 and later)

**What they are:** "normal" permissions, granted automatically, that let an app
tell Android it is in the middle of something you asked for and should not be
stopped when you leave it. Android requires the second or third one, depending on
the version, to name the kind of work being done: here, processing media.

**Why they are there:** exports. Android ends an app that is still busy
five minutes after you have switched away from it, and an export ended that
way is an unplayable file. Holding a foreground service, with the notification
described above, is the one way an app is allowed to keep going. Android's own
rules limit this kind of work to six hours a day.

**What they grant:** the right to keep running, with a visible notification,
while an export is running — and nothing else. They give the app no access
to any data, hardware or part of your device, and nothing runs unless you have
started an export.

**If you refuse:** they are not refusable. If you would rather the app did not
work in the background, cancel the export, or simply do not start one.

### `info.piepgras.mandelbrotviewer.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`

**What it is:** a permission the app defines for itself, at *signature* protection
level, meaning only an app signed with the same key could ever hold it — in
practice, only this app.

**Why it is there:** it is not written in the app's own manifest. Android's own
support libraries (AndroidX Core) add it automatically when the app is built, and
use it to make sure the broadcast receivers they register internally are not
reachable by other apps. It exists to *close* a door, not to open one.

**What it grants:** nothing you would recognise as a capability. It gives access
to no data, no hardware and no part of your device. It is listed here only because
the installed app really does hold it, and a list that covered only hand-written
permissions would be misleading.

**If you refuse:** it is not refusable, and there is nothing to refuse.

## Permissions the app deliberately does not have

Worth stating explicitly, because their absence is what the privacy policy rests
on:

- **No `INTERNET`.** The app cannot make a network request. This is not a promise
  about our intentions; it is enforced by Android, which refuses network access to
  an app that has not declared this permission. Every claim in the privacy policy
  about data not leaving your device follows from it.

  If the app ever gains the ability to send anything over a network, this document
  and the privacy policy change in the same commit.

  The app can ask Android to open a page, and does so only when you tap a link:
  the DOI of a paper cited in the mathematics articles, the licence of a
  photograph credited there, or the address of the app's source code on the
  About screen. Opening a page is not the same as fetching one: Android hands
  the address to your browser, and that app does the talking. This app still
  cannot make a network request, and every address it hands over is fixed in the
  app and contains nothing about you.
- **No storage permissions.** Saving an exported picture or video uses Android's
  file picker, sharing one uses the share sheet, and playing a video hands it to a
  player you pick. In every case you choose the destination and the app is handed
  access to that single file. It never gains access to your storage, your photo
  library or anything else you have not pointed it at.
- **No camera or microphone for video.** The app renders video by computing every
  frame itself and handing them to Android's own encoder. It records nothing.
- **No location, camera, microphone, contacts, or advertising identifier.**
