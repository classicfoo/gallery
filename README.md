# Gallery

A native, offline Android photo gallery based on the Familiar grid prototype.
Three-column date groups, optional four-column compact grid, album folders,
filename/date/folder search, app-local favourites, long-press multi-selection,
photo details, swipe/zoom viewer, Android share sheet and external editor.
Recycled grid rows and cached asynchronous thumbnails keep navigation responsive.
Android 14+ photo access can be limited to selected images or granted in full.

No network permission, account, uploads, or copying of the photo library.
Images only; cloud-only photos and videos are not included in this first version.
Android 11+ system trash/restore prompts are used; Android 10 does not support
this reversible operation here. Trash retention is handled by Android. Editing
uses a separately installed editor. Favourites are stored locally in the app.
Permissions and on-device behaviour should be tested before relying on it.

Builds and signed debug APK releases are produced on GitHub Actions for Obtainium.
UI outlines are based on Lucide icons (license included).

From 0.1.1, Gallery handles Android VIEW intents for local image files and
content URIs and advertises the APP_GALLERY category. Other apps can open
a photo directly in its own read-only viewer, which returns to the calling
app via Back. Manufacturer-specific default gallery settings may differ.

Android 10 (including EMUI on the P30 Pro) uses a private, ten-day local
recovery bin from v0.1.3. The original unredacted bytes are copied and hashed
before requesting removal of a MediaStore item; cancellation or an uncertain
result retains a copy if the original cannot be verified. Only confirmed
removals are automatically expired, checked periodically by JobScheduler
and when opening the app. No expiry of unfinished operations. Restoration
writes and verifies an original byte-for-byte in MediaStore before removing
the private copy. Android may require a confirmation per image. Original
photo metadata permission is requested to prevent EXIF redaction. Uninstall
or clearing app data removes the private recovery copies. Android 11+
continues to use the system-managed trash with its own retention period.

0.1.5 removes redundant in-app delete confirmations and success notifications.
On Android 10 only, the Gallery menu offers optional one-time legacy
shared-storage write access. The newer Android permission model remains
unchanged. The user approves the permission using Android's dialog; if the
device does not grant legacy access, its per-file authorization is still
required. No all-files special permission, target SDK downgrade, or root.
The same verified ten-day recovery bin is used in either mode.

0.1.12 uses a fixed-touch-coordinate photo viewport, focal-point anchored
pinch zoom, GPU-friendly bitmap rendering and frame-synchronised drawing.
Double-tap and fit-scale swipe navigation are retained.

0.1.15 adopts the C Fast motion prototype: 120 ms native photo arrival,
tab and selection feedback, ripple controls and immediate grid reflow on
deletion. The viewer chrome stays in place across photo changes. Animation
never delays the trash queue, image decode or touch gestures; touching a
photo cancels its arrival animation. System animation-off settings are
respected. Existing preview caching and fixed-coordinate zoom are retained.
