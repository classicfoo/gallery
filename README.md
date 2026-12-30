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
