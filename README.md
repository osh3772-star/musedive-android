# MuseDive KR (fork)

[MuseDive for Android](https://github.com/notef-neighbor/musedive-android)의 포크입니다. 뮤즈가 가젯 연결로 폰을 조종하는 원본 구조는 그대로 두고, 다음을 더했습니다.

- **안전 게이트**: 되돌릴 수 없을 수 있는 탭과 엔터는 폰의 확인 카드에서 사용자가 직접 눌러야 실행됩니다. 한국어 위험 단어 규칙이 하한이고, TypeSafe Jev(키를 넣은 경우)가 "되돌리기 어려운가", "시킨 일인가"를 판단해 확인을 추가합니다. `phone.tap`, `phone.type`, `phone.key`, `phone.run`의 모든 단계가 같은 게이트를 지납니다.
- **비밀 입력 거부**: 비밀번호 칸과 이름이 인증번호·카드번호인 칸에는 입력하지 않습니다.
- **금융 앱 기본 차단**: 토스, 카카오페이, 카카오뱅크, 주요 은행, 삼성 월렛 등은 처음부터 차단돼 있습니다(자세히에서 해제 가능).
- **한국어 화면**과 `user_request` 도구 인자(사용자 말을 Jev에 전달).
- 원본과 함께 설치되도록 앱 ID가 `star.osh3772.musedive`입니다. 페어링은 원본과 따로 해야 합니다.

빌드는 `.github/workflows/build.yml`(GitHub Actions)이 하고, 시험판 릴리스로 올립니다.

---

# MuseDive for Android

[日本語](README.ja.md)

Talk to Muse and let it use your Android phone. MuseDive registers the phone with your own Muse as a gadget
("MuseDive Android") and carries out Muse's `phone.*` commands through an Android accessibility service: it reads
the on-screen text, taps, swipes, types (Japanese and emoji included) and opens apps.

**[Get MuseDive for Android on GitHub Releases](https://github.com/notef-neighbor/musedive-android/releases)** · [Design](docs/DESIGN.md) · [Tools](docs/API-REFERENCE.md)

This independent community project requires your own Muse. No ESP32 board is needed. Our tested same-phone setup uses a Mac and USB once. See below for a community report about pairing without a Mac. See [Pair with Muse](#pair-with-muse). The app is under development. Check the active screen before asking Muse to perform sensitive actions.

**Privacy.** When requested, screen content, screenshots and voice input can be sent to your Muse on Meta's servers. The latest uploaded screen image stays in your Muse until replaced. Exclude sensitive apps in Details. Pause in the notification or disable MuseDive in Android accessibility settings to stop control. Keep pairing files and SDK tokens private.

## Build from source

For the animated avatar, install Android NDK 27.2.12479018 and see [avatar](avatar/README.md). The debug APK and the published APK have different signing keys. Switching between them requires a fresh install and pairing.

Requirements: JDK 17 or newer (`JAVA_HOME` set, or `java` on `PATH`), Android SDK with platform android-36
(`local.properties` with `sdk.dir=…`, or `ANDROID_HOME`).

```sh
./gradlew test assembleDebug
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`. The wrapper downloads its pinned Gradle version; dependency
versions are pinned in `gradle/libs.versions.toml`.

## Install

For the signed build, download the APK from Releases, compare its SHA-256 against the release checksum, then open the APK on your phone. The following debug instructions are for developers.

Android 8.0 (API 26) or later. Screenshots for Muse need Android 11, the keyboard-independent typing method
Android 13.

- With a USB cable and developer options on: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- Or copy the APK to the phone and open it (allow "Install unknown apps" for the file manager when asked).

On Android 13 and later, an app installed outside Google Play cannot turn on its accessibility service until you
allow it: Settings › Apps › MuseDive › ⋮ › **Allow restricted settings**. The setup screen says so at that step.

## Set up (in the app)

1. **Welcome**.
2. **What MuseDive reads, and why**: read it and tap **Agree** (nothing is turned on before this).
3. **Accessibility**: turn on MuseDive in Settings › Accessibility.
4. **Microphone** and 5. **Notifications**: allow both.
6. **Keep running in the background**: choose "Don't optimise" / "Unrestricted" for MuseDive.
7. **Pair with Muse** (next section).
8. **Your Muse avatar**. Tap Muse to talk or hold to hide without disconnecting. Drag to either side to
   leave just the face visible. Tap the face to restore it. The **MUSE** Quick Settings tile and the home
   screen switch show or hide Muse without starting the microphone. You can also talk using the notification,
   the optional accessibility shortcut or the digital assistant.
9. **Start**: the link starts and stays on, with a notification showing its state, **Talk**, **Pause** and
   **Quit** (and **Stop** while Muse is working).

Press the talk button, speak, and Muse acts on the phone; the screen you are on stays as it is. When Muse finishes
you get "Muse" with its last answer, or "Done ✓". **Details** shows each setup item, the pairing, the last
commands (name, result and how long each took; never screen text) and the list of apps MuseDive must never read or touch.

New voice requests share one dedicated Muse side chat on this installation. Restarting the app or reconnecting keeps the same chat. Clearing app data or reinstalling starts a new one. Existing main chat messages stay where they are.

**PayPay** — When MuseDive detects a PayPay window, it turns off its own accessibility service and stops the link. If PayPay still shows a restriction, reopen it. After payment, tap the notification or go to Settings → Accessibility → MuseDive to turn it back on.

## Pair with Muse

**Muse on this phone.** Connect the phone to a trusted Mac by USB for the first setup. Follow the [Mac relay instructions](mac-relay/README.md) to register through Muse on this phone without transferring a pairing file.

### No Mac? Ask Muse about your setup (advanced)

One user reported pairing without a Mac after giving Muse SSH and Android Debug Bridge (ADB) access. We have not reproduced this. The host, connection method and commands are unknown. This is not a built-in pairing mode or a confirmed phone-only setup.

Start by asking Muse **without granting access**:

> Can you help me pair MuseDive on Android without a Mac? First explain what devices and permissions you need, what each command does, and how to revoke access. Wait for my approval before making changes.

SSH and ADB can give broad control over a computer and phone. Only use devices you control. Review each step, keep debugging off the public internet and never paste private keys, SDK tokens or pairing files into chat. Verify the linked Muse in MuseDive. Even if setup fails, revoke temporary SSH access, remove ADB authorizations and turn off any debugging you enabled.

### Pairing file

The pairing script lives in MuseDive for iPhone's repository,
[github.com/notef-neighbor/musedive-iphone](https://github.com/notef-neighbor/musedive-iphone). It needs a Mac
with Bluetooth and `swiftc` (Xcode or the Xcode Command Line Tools: `xcode-select --install`). In a clone of that
repository:

```sh
git clone https://github.com/notef-neighbor/musedive-iphone.git && cd musedive-iphone
bash Scripts/muse-pair.sh --token-file /path/to/sdk-token --out ~/muse-pairing-android.json
```

Add the gadget in the Muse app when the script asks, then copy the file to the phone (for example
`adb push ~/muse-pairing-android.json /sdcard/Download/`) and choose it in **Pair with Muse › Choose pairing file**.
MuseDive checks it with Muse, keeps it encrypted with the Android Keystore and offers to delete the copy. Use a
new file for this phone: reusing the iPhone's file makes the two phones keep pushing each other off Muse. Never
commit or share the file; it holds Muse tokens.

**Bluetooth (built, untested).** When the Muse app runs on another phone or tablet: paste your Muse SDK token,
tap **Start Bluetooth pairing**, then add a gadget in the Muse app on the other device.

## Tests

```sh
./gradlew test                       # protocol, commands, plans and cues on the JVM
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest   # on an emulator (android-35 image)
```

The instrumented tests turn on the accessibility service themselves and drive a debug-only test screen: reading
texts and bounds, password fields, taps, typing Japanese and emoji, Enter, swipes, keys, screenshots, plans,
opening apps and Home. Run them on an emulator, not on your own phone (they change accessibility settings).

## Layout

See [docs/STRUCTURE.md](docs/STRUCTURE.md).

## License

Apache License 2.0 ([LICENSE](LICENSE)). Parts are translated from Meta's Muse Gadget SDK; see [NOTICE](NOTICE)
and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
