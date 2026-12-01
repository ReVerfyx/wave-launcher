# Wave Launcher

<p align="center">
  <b>Лаунчер Minecraft для Android с ядром на Rust и интерфейсом в духе Bedrock.</b><br>
  Не перекрашенный Pojav: своя логика загрузки, установки, аккаунтов и запуска.
</p>

<p align="center">
  <a href="../../actions"><img alt="CI" src="https://github.com/ReVerfyx/wave-launcher/actions/workflows/android.yml/badge.svg"></a>
  <img alt="License" src="https://img.shields.io/badge/license-MIT-35E0C0">
  <img alt="Android" src="https://img.shields.io/badge/Android-8.0%2B-5B8CFF">
  <img alt="arm64" src="https://img.shields.io/badge/ABI-arm64--v8a-8A6BFF">
</p>

## Что это

Wave — лаунчер для Java Edition на Android. Ядро (манифесты, скачивание, проверка SHA1, установка,
сборка classpath, запуск JVM, оффлайн-аккаунты, настройки) написано на **Rust** и общается с UI через JNI.
Интерфейс — **Kotlin + Jetpack Compose**: тёмный, компактный, с нижней навигацией и крупными кнопками,
без «растянутого» десктопного вида.

## Возможности (0.1.0)

- Список **всех версий** из официального манифеста Mojang: от старых альф и бет до релизов и снапшотов.
- Установка версии: клиент, библиотеки, ассеты, индекс ресурсов, проверка SHA1, кэш.
- **Оффлайн-аккаунты**: ник → UUID v3 (`OfflinePlayer:<ник>`), как в Java Edition.
- Запуск JVM: аргументы modern/legacy, classpath, natives, `-Xmx/-Xms`, свои JVM-аргументы.
- Настройки: память (0.5–8 ГБ), рендер (Auto / GL4ES / ANGLE / Zink), масштаб разрешения,
  своё разрешение, версия Java (Auto/8/17/21), URL своего манифеста компонентов.
- Менеджер компонентов: Java-рантайм и GL-мост качаются один раз, проверяются по SHA1,
  распаковываются атомарно, можно указать своё зеркало.
- Консоль с логом игры и кнопкой «поделиться».
- Материалы интерфейса: градиенты, стеклянные карточки, адаптивная иконка.

## Статус

`0.1.0-alpha`. Установка, скачивание и настройка работают. Запуск игры зависит от компонентов рантайма
(JRE + Android-LWJGL + GL-мост) и **требует проверки на реальном устройстве**; Microsoft-вход, Forge/Fabric
и менеджер модов — следующие этапы (см. [ROADMAP](docs/ROADMAP.md)).

## Установка

1. Скачай APK из [Releases](../../releases) (сборка GitHub Actions, debug-подпись).
2. Разреши установку из неизвестных источников.
3. Открой Wave → «Аккаунт» → добавь ник → «Версии» → скачай нужную → «Играть».

APK только для **arm64-v8a**, Android **8.0+**.

## Сборка

Нужны: JDK 17, Android SDK 34, NDK 26.1, Rust stable + target `aarch64-linux-android`, Gradle 8.9.

```bash
rustup target add aarch64-linux-android
cargo install cargo-ndk
echo "ANDROID_NDK_HOME=\$ANDROID_SDK_ROOT/ndk/26.1.10909125" >> ~/.bashrc

cargo ndk -t arm64-v8a -o android/app/src/main/jniLibs build --release --manifest-path rust/Cargo.toml
cd android && gradle :app:assembleRelease
```

Подробнее — [docs/BUILD.md](docs/BUILD.md).

## Архитектура

```
rust/                     ядро (cdylib для JNI + тесты на хосте)
  manifest.rs             манифест версий Mojang, кэш
  version.rs              version.json, правила ОС/фич, наследование, classpath
  installer.rs            установка клиента, библиотек, ассетов
  runtime.rs              компоненты: JRE, нативы, jars, распаковка tar.xz/zip
  launch.rs               аргументы JVM/игры, окружение, запуск процесса, лог
  accounts.rs             оффлайн-аккаунты (UUID v3)
  jni_api.rs              мост в Kotlin, прогресс через колбэк

android/                  Kotlin + Compose
  core/                   модели, JNI-обёртка
  data/                   SharedPreferences
  WaveViewModel.kt        состояние и действия
  ui/                     тема, экраны, компоненты
```

Подробнее — [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Компоненты рантайма

В `android/app/src/main/assets/runtime.json` описаны компоненты: `jre8`, `jre21`, `native-arm64`
(JRE 8/21, GL4ES, OSMesa/Zink, LWJGL-нативы, caciocavallo). Файлы лежат в релизе `runtime-v1`,
проверяются по SHA1. Своё зеркало задаётся в настройках полем «Свой манифест компонентов».

## Лицензия и сторонний код

Наш код — **MIT** ([LICENSE](LICENSE)). Java-рантайм и нативные библиотеки — отдельные проекты
со своими лицензиями (OpenJDK GPLv2+CE, PojavLauncher LGPL-3.0, LWJGL BSD-3, GL4ES MIT, Mesa MIT).
Полный список и ссылки на исходники — [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md).

Minecraft — торговая марка Mojang Synergies AB. Проект не связан с Mojang Studios и Microsoft.

## Зеркала

Серверы для раздачи файлов подключаются через манифест компонентов и настройки приложения.
**Пароли, ключи и приватные данные в репозиторий не попадают** — только публичные URL и SHA1.
