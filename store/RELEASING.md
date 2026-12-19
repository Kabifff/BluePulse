# Releasing Blue Pulse, and F-Droid

## A release

1. In `app/build.gradle.kts`, raise `versionCode` by 1 and set `versionName` (like `1.2.0`). Use
   the same version for `APP_VERSION` in `bluepulse_windows/bluepulse_desktop.py` and `VERSION` in
   `bluepulse_windows/installer/bluepulse.nsi`.
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters at most),
   which F-Droid shows as "What's new".
3. Merge to `main`. The Release workflow sees the new version, tags the commit `v<versionName>`,
   builds the APK and the Windows files, and publishes them on the Releases page.

F-Droid watches those tags: once Blue Pulse is listed, it builds each new version itself, signs it
with its own key, and publishes it a day or two later. Its copies can't update copies installed
from GitHub, or the other way round, because the signing keys differ.

## Submitting to F-Droid

Files:
- `fdroid/com.stpaulmesh.bluepulse.yml`: the build recipe. It builds `v1.1.1`, the first version
  made for F-Droid, so that tag must exist first (merging the change that added this file makes it).
- `fastlane/metadata/android/en-US/`: store text, icon and screenshots. F-Droid reads them from the
  repo. The screenshots are the real screens drawn with made-up devices; after changing a screen,
  draw them again with
  `./gradlew :app:testDebugUnitTest --tests '*StoreScreenshots*' -Pbp.shots`.

1. On GitLab, fork https://gitlab.com/fdroid/fdroiddata and copy `fdroid/com.stpaulmesh.bluepulse.yml`
   to `metadata/com.stpaulmesh.bluepulse.yml`.
2. Commit with the message `New App: com.stpaulmesh.bluepulse` and open a merge request. Its
   pipeline runs F-Droid's checks and a test build; answer the reviewers' questions there.

F-Droid asks for apps to have been developed in public for about six months, so a submission
before mid-June 2027 may be asked to wait.
