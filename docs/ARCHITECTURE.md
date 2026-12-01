# Архитектура

## Поток запуска

```
Kotlin UI → WaveCore.native* (JNI) → Rust
  nativeInit(root)                    создаёт структуру каталогов
  nativeManifest(force)               GET piston-meta.mojang.com, кэш 6 ч
  nativeInstall(id, callback)         клиент + библиотеки + ассеты (SHA1), прогресс в UI
  nativeInstallRuntime(manifest, …)   JRE + нативы по runtime.json
  nativeLaunch(id, account, settings) java.library.path, classpath, аргументы, spawn
```

Каталог данных (`filesDir`):

```
versions/<id>/<id>.json|.jar|installed.json|natives/
libraries/<maven-путь>
assets/indexes/*.json, assets/objects/<xx>/<hash>
runtime/<component-id>/…, runtime/downloads/…
logs/<version>-<timestamp>.log, logs/.last_exit, logs/.last_log
game/                      рабочая папка Minecraft
```

## Rust-ядро

| Модуль | Ответственность |
| --- | --- |
| `http.rs` | ureq-агент, keep-alive, повторы, потоковая загрузка, SHA1, атомарная запись |
| `manifest.rs` | `version_manifest_v2.json`, кэш и офлайн-фолбэк |
| `version.rs` | разбор `version.json`, `inheritsFrom`, правила `os`/`features`, maven-пути |
| `installer.rs` | установка версии, фильтрация библиотек под `linux/aarch64`, ассеты |
| `runtime.rs` | выбор JRE (наименьшая подходящая ≥ требуемой), tar.xz/zip, нативы |
| `launch.rs` | подстановки `${auth_player_name}`, modern/legacy аргументы, окружение, лог |
| `accounts.rs` | UUID v3 от `OfflinePlayer:<ник>` (проверено тестом) |
| `jni_api.rs` | JNI-символы, проброс ошибок в `IllegalStateException`, троттлинг прогресса |

Сборка: `crate-type = ["cdylib", "rlib"]` — `.so` для Android и обычные тесты на хосте.

## JNI-контракт

`com.reverfyx.wave.core.WaveCore`:

```kotlin
external fun nativeInit(root: String): String
external fun nativeManifest(force: Boolean): String
external fun nativeInstalled(): String
external fun nativeInstall(version: String, progress: Progress): String
external fun nativeUninstall(version: String): String
external fun nativeInstallRuntime(manifestJson: String, javaMajor: Int, renderer: String, progress: Progress): String
external fun nativeLaunch(version: String, accountJson: String, settingsJson: String, runtimeJson: String): String
external fun nativeDefaultSettings(ramMb: Int): String
external fun nativeOfflineAccount(name: String): String
```

`Progress.onProgress(stage, done, total)` вызывается из Rust; частые апдейты троттлятся до ~8/с.
Ошибки возвращаются исключением, успех — JSON-строкой.

## UI

- Один `WaveViewModel`, состояние — `StateFlow<UiState>`.
- Нижняя навигация: Играть / Версии / Настройки / Аккаунт; консоль — отдельный экран.
- Тема: тёмный фон `#05070D`, мятный `#35E0C0`, синий `#5B8CFF`, карточки 24 dp.
- Никаких тяжёлых зависимостей: только Compose, без Hilt/Room/Navigation.

## Рантайм

`runtime.json` описывает компоненты:

- `kind=jre` — архив JRE, выбирается по `javaMajor`;
- `kind=libs` — нативы и jars, попадающие в `java.library.path` и classpath;
- `replaces` — префиксы maven-координат, которые заменяются Android-сборками (например, `org.lwjgl:lwjgl-glfw`).

JRE и нативы берутся из открытых сборок PojavLauncher (см. `THIRD_PARTY.md`) и хостятся в нашем релизе
`runtime-v1`; SHA1 фиксируются в `runtime.json`.
