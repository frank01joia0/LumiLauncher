# LumiLauncher

A minimalist Android launcher inspired by Windows Phone: thin type, an accent color you pick, and nothing blinking for your attention.

▶ [Demo video](demo/lumilauncher-demo-en.mp4), recorded from the browser preview with sample data.

## Features

- **Start screen** with a clock and your favorite apps as text, with missed-call and unread-message counters.
- **App list** with search, letter tiles that jump to an A–Z grid, and icons that follow the accent color.
- **Built-in phone, messages and notes** in the same style. They work with plain permissions or, if you want, as the default dialer and SMS app (with their own call screen).
- **Built-in browser** powered by [GeckoView](https://mozilla.github.io/geckoview/) (Firefox's engine), with the address bar at the bottom like Internet Explorer on Windows Phone: tabs, favorites, recent pages, downloads and sharing. It can also be your default browser.
- **Windows Phone animations**: turnstile, feather, sliding pivots and the tilt effect on touch.
- **20 Windows Phone accent colors**, or any color of your own.
- **Optional wallpaper**, with a dark veil so text stays readable.
- **Dialer tones and haptics** that respect silent and vibrate modes.
- **14 languages**, chosen during the intro, with "system language" as the default: Portuguese (Brazil), English, Spanish, French, German, Italian, Dutch, Polish, Turkish, Russian, Ukrainian, Japanese, Chinese (Simplified) and Korean.
- **Intro** on first launch, which you can watch again later.

Companion keyboard in the same style: [LumiKeyboard](https://github.com/frank01joia0/LumiKeyboard) (preview), with autocorrect, emoji, and Portuguese, English and Spanish.

## Install

Download the APK from [Releases](../../releases) and install it. On first launch, the intro asks for your language, then whether LumiLauncher should be your home screen and, if you want, your phone and SMS app.

Requires Android 8.0 or newer on a 64-bit ARM phone (arm64, nearly every phone from the last several years). The APK is about 95 MB, mostly the browser engine.

## Try it in the browser

Open `launcher.html` (launcher), `call.html` (call screen) or `browser.html` (browser bar, with pages in an iframe) in a browser. Without Android behind them, they use sample data.

## Build

Needs JDK 17 and the Android SDK (`ANDROID_HOME`, default `~/Android/Sdk`). The Gradle wrapper downloads Gradle, GeckoView and any missing SDK packages on the first run.

```bash
android/build.sh
```

This produces `LumiLauncher.apk` in the project root, signed with the Android debug key.

The app is a WebView that loads `launcher.html`, plus a Java bridge (`android/src/com/lumilauncher/MainActivity.java`) for the app list, icons, contacts, calls, SMS and wallpaper. The browser (`BrowserActivity.java`) shows pages in GeckoView, one session per tab, with `browser.html` drawn on top as the address bar.

## Translations

All strings live in [`i18n.js`](i18n.js), one block per language. To add a language, copy the `en` block, translate it and add its name to `LANG_NAMES`. Missing keys fall back to English. Corrections from native speakers are very welcome.

## Credits

- [Selawik](https://github.com/microsoft/Selawik) font by Microsoft, under the SIL Open Font License (`fonts/OFL.txt`).
- [GeckoView](https://mozilla.github.io/geckoview/) by Mozilla, under the Mozilla Public License 2.0, included in the APK as a library.

Windows Phone is a trademark of Microsoft. This project is not affiliated with Microsoft.

## License

Copyright (C) 2026 frank01joia0 and LumiLauncher contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License** as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version (`GPL-3.0-or-later`). It is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY. See [`LICENSE`](LICENSE) for the full text.

Fonts keep their own license, listed above. The first published version (commit `c17aa07`) was released under the MIT License.
