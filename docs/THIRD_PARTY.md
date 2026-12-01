# Сторонние компоненты

Код Wave распространяется по MIT. Java-игру невозможно запустить на Android без прослойки,
поэтому рантайм собирается из открытых проектов. Ниже — что используется, под какой лицензией
и где взять исходники.

## Рантайм-паки (`runtime-v1`)

| Компонент | Источник | Лицензия |
| --- | --- | --- |
| JRE 8 arm64 | [PojavLauncherTeam/android-openjdk-build-multiarch](https://github.com/PojavLauncherTeam/android-openjdk-build-multiarch) | GPL-2.0 with Classpath Exception |
| JRE 21 arm64 | тот же репозиторий, `jre-21` | GPL-2.0 with Classpath Exception |
| `libgl4es_114.so` | [PojavLauncherTeam/gl4es](https://github.com/PojavLauncherTeam/gl4es) (форк [ptitSeb/gl4es](https://github.com/ptitSeb/gl4es)) | MIT |
| `libOSMesa.so`, `libvulkan_freedreno.so` | [PojavLauncherTeam/mesa](https://github.com/PojavLauncherTeam/mesa), [freedreno-builder](https://github.com/PojavLauncherTeam/freedreno-builder) | MIT |
| `liblwjgl*.so`, `lwjgl-glfw-classes.jar` | [PojavLauncherTeam/lwjgl3](https://github.com/PojavLauncherTeam/lwjgl3), [LWJGL](https://github.com/LWJGL/lwjgl3) | BSD-3-Clause |
| `libopenal.so` | OpenAL Soft | LGPL-2.0 |
| `libpojavexec*.so`, `libltw.so`, `libbytehook.so`, `libexithook.so`, `liblinkerhook.so` | [PojavLauncherTeam/PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher) | LGPL-3.0 |
| `cacio*.jar` | [PojavLauncherTeam/caciocavallo17](https://github.com/PojavLauncherTeam/caciocavallo17) | LGPL-2.1 / GPL-2.0 |
| `libfreetype.so`, `libunpack200.so` | FreeType, OpenJDK | FTL / GPL-2.0+CE |

Бинарники взяты из публичного APK PojavLauncher и упакованы без изменений кода. Исходники доступны
по ссылкам выше. Пакеты распространяются на условиях соответствующих лицензий; для LGPL-компонентов
используется динамическая загрузка, изменения не вносились.

## Загрузка во время работы

- Манифест версий, клиент, библиотеки, ассеты — с официальных серверов Mojang
  (`piston-meta.mojang.com`, `resources.download.minecraft.net`).
- Рантайм-паки — из GitHub Releases этого репозитория, с проверкой SHA1.

## Товарные знаки

Minecraft — торговая марка Mojang Synergies AB. Wave не связан с Mojang Studios или Microsoft
и не распространяет клиент игры: он скачивается с официальных серверов по учётной записи пользователя.
