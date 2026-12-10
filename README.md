# GAME UPDATES

An Android app that lists every game on [github.com/fahmed0168-netizen](https://github.com/fahmed0168-netizen),
shows the latest release of each one, and lets you download and install the update from inside the app.

Built for the Infinix Hot 5 (Android 7, 2 GB RAM). Small on purpose: one screen, no libraries,
about 37 KB.

## What it does

- On launch it asks GitHub for your public repos and their releases.
- For each game it picks the **newest release that carries an APK**, so MAZEBOUND shows the
  `-mobile-` release and not the Windows one.
- Games with a phone build get a **DOWNLOAD** button. The APK is downloaded into the app's own
  folder, checked as a real APK, and then handed to the Android installer. Nothing is installed
  without your tap.
- Games without an APK get **PLAY** (opens the game's GitHub Pages page in the browser) or
  **RELEASE PAGE** (opens the release page) when there is no browser build.
- A **NEW** badge appears next to a game whose latest version changed since you last tapped it.
- The last list is cached, so the app opens instantly and only re-checks GitHub when the cache is
  more than 10 minutes old or when you press REFRESH.

Repos that are tools rather than games (`keyboard-manager`, `cmd-blocks`) are left out. Anything
new you publish as a public repo with a release shows up on its own.

## Installing

1. Tap the APK link and download it.
2. Open the file. Android 7 will say the app can't install from this source: go to
   **Settings > Security > Unknown sources** and allow it, then tap INSTALL again. The app asks
   for this itself the first time you install a game.
3. Allow installs once and it will not ask again.

## Why the download trusts its own roots

Android 7.0 shipped in 2016. GitHub's download host
(`release-assets.githubusercontent.com`) now presents a Let's Encrypt chain that ends at
ISRG Root X1, which only reached Android in 7.1.1, so the phone's own trust store answers
"Trust anchor for certification path not found" on the second hop of every download.

The app therefore uses the system trust store first and, only if that fails, a small bundled set
of public roots (`assets/roots/`, ISRG Root X1 and X2). Hostname checking is unchanged. The
download is then checked before it is offered for install: its byte length and its SHA-256 must
match the release the list came from, and it must be a real APK archive.

## GitHub rate limit

The app uses GitHub's public API without a login, which allows 60 requests an hour per address.
A refresh costs one request per repo (about 14). If you hit the limit the app says so and keeps
showing the cached list.

## Building

No gradle. `build.sh` uses the Android SDK build-tools directly:

```
BT=/path/to/build-tools AJ=/path/to/android.jar ./build.sh
```

It compiles the resources with `aapt2`, compiles the Java with `javac` (Java 8 target), converts
with `d8`, aligns with `zipalign` and signs with `apksigner`.

`keystore.jks` (alias `gameupdates`, store and key password `gameupdates`) is the key this app is
signed with. **Keep using it for every later version** or Android will refuse to install the
update over the old app. It is a local build key, not a Play Store key.
