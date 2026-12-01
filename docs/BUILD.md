# Сборка

## Версии инструментов

| Инструмент | Версия |
| --- | --- |
| JDK | 17 (Temurin) |
| Gradle | 8.9 |
| Android Gradle Plugin | 8.6.1 |
| Kotlin | 2.0.21 |
| compileSdk / targetSdk | 34 |
| minSdk | 26 |
| NDK | 26.1.10909125 |
| Rust | stable, target `aarch64-linux-android` |

## Локальная сборка

```bash
# 1. Rust target и cargo-ndk
rustup target add aarch64-linux-android
cargo install cargo-ndk --locked
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/26.1.10909125"

# 2. Нативная библиотека → jniLibs
cargo ndk -t arm64-v8a -o android/app/src/main/jniLibs \
  build --release --manifest-path rust/Cargo.toml

# 3. APK
cd android
gradle :app:assembleRelease
```

Результат: `android/app/build/outputs/apk/release/app-release.apk`.

Если `ANDROID_SDK_ROOT` не задан, создай `android/local.properties`:

```properties
sdk.dir=/path/to/android-sdk
```

## Тесты ядра

```bash
cargo test --manifest-path rust/Cargo.toml
```

## Подпись

Без переменных окружения release подписывается debug-ключом (APK устанавливается, но не подходит для Play).
Для своей подписи:

```bash
export WAVE_KEYSTORE=/abs/path/wave.jks
export WAVE_KEYSTORE_PASSWORD=...
export WAVE_KEY_ALIAS=wave
export WAVE_KEY_PASSWORD=...
```

CI использует секреты `WAVE_KEYSTORE_BASE64`, `WAVE_KEYSTORE_PASSWORD`, `WAVE_KEY_ALIAS`,
`WAVE_KEY_PASSWORD`.

## CI

`.github/workflows/android.yml`:

1. `cargo test` на Ubuntu;
2. установка SDK/NDK, `cargo ndk build --release`;
3. `gradle :app:assembleRelease`;
4. APK в артефактах; на тегах `v*` — GitHub Release.
