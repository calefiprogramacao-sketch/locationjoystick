# Update Available Check

A small home-screen badge tells the user a newer release exists on GitHub. Tapping it opens Settings, App update, or the release page in the browser when the build has no such screen. Dismissing it acknowledges that version. The badge stays hidden until an even newer release appears.

Key files: the app module's update popup and view model, the update check repository in `:core:data`, and the version helpers in `:core:common`.

## Behaviour

- The check runs when Home comes on screen, at most once per `CHECK_INTERVAL_MS`. A check at app start alone is not enough: the app stays open for days, and the badge then shows up late. The time of the last attempt is written before the request, so a failed or offline check waits too.
- The check asks GitHub for the latest release tag. A failure of any kind is silent: the app stays quiet when offline.
- The badge shows only when the latest version is newer than the running one, and differs from the dismissed version. Version comparison ignores a leading prefix and any pre-release suffix. This fork ships many builds of one version, so its build number decides between equal versions (`isNewerVersion`).
- A tap that opens App update does not dismiss the badge: the user may cancel the install. In a Privacy Mode copy the release page would be wrong, because its APK installs the original beside the copy.
- The release link is built from the version. Nothing stores a second copy of the URL.
- Shown on the home screen only, opposite the What's New badge ([whats-new.md](whats-new.md)). Both use the same pill badge, stay clear of safe-drawing insets on the sides and bottom, and stack vertically when they would overlap on narrow screens.
- No settings toggle. The check state is per device and is not part of the exported settings.

## Installing the update

The GitHub build also has Settings, App update. It downloads and installs the release in place, in the original and in a Privacy Mode copy. See [privacy-mode.md](privacy-mode.md).

Only releases of this fork are read. A copy accepts only the fork's release certificate (`RELEASE_SIGNER_SHA256`). The stored origin of a copy does not work here: a copy made by the upstream app carries the upstream certificate, and would refuse every release of the fork. A new signing key for the releases needs a build that trusts it first.

For newer fork builds, App update reads the fork's notes file once, from the newest release's tag, because that copy lists every build before it. A failed fetch shows no fork notes and no error, and the website notes still show.

Installing an update kills the app, so the user would see nothing when it ends. Android tells the new version that it replaced the old one, and `AppUpdatedReceiver` posts a notification that opens the app. It never asks for the notification permission: without it, the update works the same and stays silent. A phone that restricts autostart may hold the broadcast back, and then no notice shows.

## Not yet

Play Store installs open the GitHub release page. A Play Store link is planned. Nothing here hardcodes a Play Store URL.
