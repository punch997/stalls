# Stalls

A small Android browser app that opens only the second-hand listings at facebook.com/marketplace and your chats with sellers, and hides listings with nudity in their pictures.

**Unofficial.** Not made by, connected to or endorsed by Meta. Facebook is a trademark of Meta, named here only to say which website the app opens. It may stop working at any time, and that website's own rules still apply to you. Use it at your own risk.

## Install
1. Install [Obtainium](https://github.com/ImranR98/Obtainium/releases).
2. In Obtainium choose **Add app**, paste this page's address, then **Add** and **Install**.

Obtainium then tells you about new versions. You can also download the APK under **Releases** yourself. Needs Android 13 or newer and a 64-bit ARM phone (nearly all of them).

## Privacy
- You sign in on the website itself, with your own account. The app has no server, collects nothing, and never sends your login anywhere else; it stays on your phone.
- Its only permission is internet access. It can't see your other apps, contacts, location, camera or microphone. Photos come through Android's picker, only the ones you choose.
- Pictures are checked on the phone itself and are not uploaded anywhere.
- The website still sees what you do on it, as in any browser.

## Good to know
- No notifications. Videos are not shown, because they can't be checked.
- The picture check makes mistakes both ways. To see what it blocks, hold the app's icon and choose "Highlight blocked"; "Hide blocked" switches back.

## Building
`ANDROID_HOME=/path/to/Android/Sdk ./build.sh`. An app you build is signed with your own key, so uninstall the released one first (that signs you out).

- `Main.java` `page()` and `page.js` `allowed()`: the only paths that open. Keep both lists the same.
- The page first gets a blank 3x9 picture; the app downloads and checks the photo, then calls `__stallsReady(url)` and page.js asks again. Never wait inside `shouldInterceptRequest`: WebView then holds back every photo. Blocked ones become a blank 3x7 picture, which page.js recognises.
- `Guard.java`: the picture check and its limits (lower = stricter). Results are remembered in `cache/verdicts-4`; change that name when models or limits change.
- See the scores: `adb shell setprop log.tag.guard DEBUG`, then `adb logcat -s guard`.

## Licence
GNU AGPL version 3 (`LICENSE`): you may use, change and share it, but always pass on the source code with it. The parts made by others are listed in `assets/licences/README.txt`.
