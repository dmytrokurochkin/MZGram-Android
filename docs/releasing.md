# Releasing MZGram for Android

A release is a git tag on a commit of the `w-ext` branch. The tag starts `.github/workflows/mzgram-ext-release.yml`, which builds, checks and publishes it; the channel bot then posts it.

## Versions

- `vX.Y.Z`: stable release, for example `v1.0.11`;
- `vX.Y.Z-beta.N`: beta, published as a GitHub prerelease, N from 1 to 99.

Y and Z go up to 99. The tag gives the Android `versionCode`:

```
code = X * 1000000 + Y * 10000 + Z * 100 + (N for a beta, 99 for stable)
versionCode = code * 10 + 9
```

`v1.0.10` is 10010999, `v1.0.11` is 10011999. The workflow refuses a tag whose code is not above every other release tag, so `versionCode` never goes down.

`versionName` stays `APP_VERSION_NAME` from `gradle.properties` plus the commit (`13.3.1-abc1234`): Telegram's servers see its first part as the app version, so a release does not change it.

### Push builds

Push builds of `w-ext` (`mzgram-ext.yml`) take `MZGRAM_VERSION_CODE` from `gradle.properties`, the code of the coming release without the 99: `1001100` builds 10011009. That is above `v1.0.10` (so a push build installs over the last release) and below `v1.0.11` (so the release installs over a push build).

After a release, raise it to the next version in the same commit series: after `v1.0.11` set `MZGRAM_VERSION_CODE=1001200`. Until then the push build fails its check "versionCode is not above v1.0.11".

## How the installed MZGram updates

The updater of MZGram 1.0.10 (and of this branch) reads `/releases/latest` of `dmytrokurochkin/MZGram-Android`:

- it skips drafts, prereleases and tags that are not `vX.Y.Z`;
- it offers the release when the tag's code is above its own `versionCode / 10`;
- it downloads `MZGram-Android-X.Y.Z-<abi>.apk` for one of the phone's ABIs, else `MZGram-Android-X.Y.Z.apk`, plus `SHA256SUMS`, all from `https://github.com/dmytrokurochkin/MZGram-Android/releases/download/<tag>/`;
- it checks the SHA-256 and the package `org.mzgram.messenger`; Android checks the signing certificate.

So the release holds `MZGram-Android-X.Y.Z-arm64-v8a.apk`, `MZGram-Android-X.Y.Z-rotation.lineage` and `SHA256SUMS`. MZGram is for arm64 phones only: a phone without arm64 finds no APK for it and is not offered the update.

The workflow checks before publishing: signed with the MZGram key, package name, `versionCode`, arm64-v8a native code only, and the signing certificate equal to the one of the last stable release (the APK of that release is downloaded and compared). If the MZGram key is ever rotated on purpose, that last check has to change with it.

## Notes

`.github/release_notes/X.Y.Z.md` is required for a release. It holds a Ukrainian and an English block, each with `###` sections:

```markdown
## 🇺🇦 Українською

### 🆕 Нове
- ...

### 🧩 Плагіни
- ...

### 🛠 Виправлено
- ...

## 🇬🇧 English

### 🆕 New
- ...

### 🧩 Plugins
- ...

### 🛠 Fixed
- ...
```

The workflow adds a bilingual `## Встановлення / Install` block with the APK name, the base Telegram version and the signing certificate.

The channel bot (`dmytrokurochkin/mzgram-release-bot`) posts the APK and `SHA256SUMS` with the Ukrainian block as the caption, each section folded in an expandable quote, then a "🇬🇧 English changelog" link to a telegra.ph page with the English block, then the links row. The caption holds 1024 characters: keep the Ukrainian block short, about 15 short lines. The bot cuts what does not fit and tells the admin. No names of other apps, projects or people in the notes.

## Steps

1. Write `.github/release_notes/X.Y.Z.md` and commit it to `w-ext`.
2. Wait for the push build (`MZGram`) to be green and check that build on a phone.
3. Optionally run the release workflow by hand without publishing: Actions, `MZGram release`, Run workflow on `w-ext`, tag `vX.Y.Z`. The artifact holds the release files and `notes.md`. A push to `w-ext` that changes the release workflow runs it the same way.
4. Tag the checked commit and push the tag:

   ```
   git tag vX.Y.Z <commit>
   git push mz vX.Y.Z
   ```

5. The workflow publishes the release as a draft, checks that every file is in it, then makes it public. The bot posts it within 10 minutes.
6. Raise `MZGRAM_VERSION_CODE` in `gradle.properties` to the next version and push.

The signing secrets (`ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) and the Telegram API secrets (`TELEGRAM_API_ID`, `TELEGRAM_API_HASH`) are the same as for the push build. Without the signing secrets the workflow stops: a release must install over the installed MZGram.
