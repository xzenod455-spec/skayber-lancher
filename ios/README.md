# Skayber Launcher — iOS port workspace

This directory is an initial, isolated iOS port scaffold. It does not replace or modify the Android launcher.

## Important status

The supplied source tree is an Android application (Gradle/Android SDK/NDK). SDL has UIKit/iOS source files, but the launcher itself is not an iOS app yet. In particular, the current native runtime is Android-specific:

- `app_mojo/src/main/jni/CMakeLists.txt` links Android libraries (`android`, `log`) and builds Android AWT/JVM hooks.
- `mojoexec/CMakeLists.txt` describes an Android porting utility and uses Android linker/namespace hooks.
- Java runtime packaging, filesystem access, input, graphics, and native library loading are integrated with Android APIs.

Therefore this scaffold is only the first layer: a SwiftUI host app and a porting checklist. It does **not** yet launch Minecraft Java, Forge, or Fabric. Those require an iOS-compatible Java runtime, native libraries for iOS/arm64, a graphics backend compatible with iOS, and replacements for Android-only APIs. iOS does not allow arbitrary executable/JVM native code in the same way as Android, so feasibility and App Store policy must be evaluated before promising full parity.

## Open/build

Open `SkayberLauncher.xcodeproj` in Xcode on macOS, set a unique bundle identifier, select an Apple development team, and build for an iPhone simulator/device. This scaffold is not a signed IPA.

## Porting phases

1. Port UI/navigation and preferences to SwiftUI.
2. Port account/authentication and downloads using iOS-supported APIs and storage.
3. Audit Java runtime distribution/licensing and iOS execution restrictions.
4. Replace Android JNI/AWT/runtime hooks; do not try to compile Android `.so` binaries for iOS.
5. Port rendering/input to Metal/UIKit (SDL UIKit backend may help, but is not proof that the Minecraft renderer works).
6. Validate vanilla Java first, then loader compatibility (Forge/Fabric) individually.
7. Device testing, signing, TestFlight/App Store review.

Keep Android build files and source untouched while this work proceeds.
