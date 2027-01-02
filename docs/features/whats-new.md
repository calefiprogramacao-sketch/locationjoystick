# What's New Popup

An optional badge on the home screen lets users review this version's changes. Closing the badge acknowledges the version without opening the modal. It stays hidden until the next version.

Key files: the what's-new popup and view model in the app module, and the what's-new repository in `:core:data`.

## Behaviour

- The badge compares the running version with the locally acknowledged version. It appears only on the home screen and works offline.
- Opening it acknowledges the version and reads that version's changelog. The entries are grouped by category and scope, the same way as the wiki.
- Missing or invalid packaged content shows an inline error. The full changelog link stays available, but it needs a browser and a network connection.
- Dismissing the badge without opening it reads no changelog content.
- All fork builds share one version constant, so a fork build compares its full installed version name instead and reads its own notes file. The badge shows only when that file has an entry for the build. The dialog also lists the earlier builds, because a user may skip some, and never a later one. Its changelog link opens the fork's releases.

## Single source of truth

`docs/wiki/changelog/<version>.json` is the only authored source for upstream release notes. The same JSON feeds the wiki's changelog page and the in-app popup. Nothing is written twice. The JSON schema is defined by the parser in code.

The fork's notes live in `docs/wiki/changelog/mod/builds.json`, one entry list per build. They stay out of the version files because those belong to the upstream release flow and the wiki page, and carry no translations. The fork's file has English and Brazilian Portuguese. The wiki generator does not read the subfolder.

The data is packaged into the app as an asset, so the popup needs no network fetch and no second list to maintain.

The GitHub APK's App update screen also lists the notes of every newer release. Those versions are not in the installed APK, so the screen reads the same JSON from the website, and the fork's file from GitHub ([update-check.md](update-check.md)). The GitHub release list supplies the version numbers, because the website has no index of versions. Offline, the screen shows no notes.

## Storage

The acknowledgement is per device. It is not exported as app data. Fork builds reuse the same storage key with the full installed version name.

## Maintaining the changelog

Write the entry in the same commit as the user-visible change, not at release time. Waiting until release loses entries: the release PR opens on its own and can merge before anyone writes the notes. For fork builds, also add the entry for the next build to `docs/wiki/changelog/mod/builds.json` (in both English and Brazilian Portuguese) in the same commit. A fork build with no entry there shows no badge.

1. Pick the next release version, not the version constant in the app. Release tooling bumps that constant when it merges the release change, so until then it still names the version already shipped. The bump follows the commit types since the last tag: a breaking change bumps major, a `feat` bumps minor, a `fix` bumps patch. A `feat` after a patch-only file means renaming that file to the minor version.
2. Write one entry per user-visible change, in plain user language.
3. Run the changelog target to regenerate the wiki changelog page. Never edit the generated page by hand.
4. Never edit the JSON of a version that has a git tag, because that text already reached users. Adding a JSON that was missing at its tag is allowed.

`make lint` runs `scripts/check_changelog.py`. It fails when the newest tagged JSON changed after its tag, or when a `feat` or `fix` since that tag has no JSON for the next version. CI runs `make lint`, so a missing file blocks the release PR and never the tagged build. The check runs `git fetch --tags` first, because stale local tags pick the wrong next version. Offline, it uses the local tags.

Release tooling controls version bumps. No app-side list or link needs updating for a new release.
