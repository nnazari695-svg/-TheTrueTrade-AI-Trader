# Release notes

Play's "What's new" text, one file per listing locale. The developer changelog is `CHANGELOG.md` in the repo root.

```
unreleased/<locale>.txt        notes for the next release
v<versionName>/<locale>.txt    notes for a released version, e.g. v4.1.0/en-GB.txt
```

- At most 500 characters per file. Plain text: an optional one-line summary, a blank line, then `• ` bullets. No version number.
- Only what users notice, in plain words. No library names or refactors.
- File names match the locale folders under the Play listing metadata folder. Keep every locale in step.
- No notes under the listing's `changelogs/` folders: `fastlane pull` deletes them.

## Workflow

1. While developing, add user-visible changes to `unreleased/<locale>.txt` and every change to `## [Unreleased]` in `CHANGELOG.md`.
2. In the version bump commit: `git mv release-notes/unreleased release-notes/v<versionName>`, rename `## [Unreleased]` to `## [<versionName>] - <YYYY-MM-DD>` with a `versionCode <N>` line, start a new empty `## [Unreleased]`, and check every file is at most 500 characters.
3. `fastlane internal` uploads `v<versionName>/<locale>.txt` as that build's notes (the Fastfile's `release_notes` setting). It stops if the folder is missing.
