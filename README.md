# phantasia

A Kotlin multiplatform scene model and DSL, displayed by pluggable renderers

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/com.xemantic.phantasia/phantasia-core">](https://central.sonatype.com/artifact/com.xemantic.phantasia/phantasia-core)
[<img alt="GitHub Release Date" src="https://img.shields.io/github/release-date/xemantic/phantasia">](https://github.com/xemantic/phantasia/releases)
[<img alt="license" src="https://img.shields.io/github/license/xemantic/phantasia?color=blue">](https://github.com/xemantic/phantasia/blob/main/LICENSE)

[<img alt="GitHub Actions Workflow Status" src="https://img.shields.io/github/actions/workflow/status/xemantic/phantasia/build-main.yml">](https://github.com/xemantic/phantasia/actions/workflows/build-main.yml)
[<img alt="GitHub branch check runs" src="https://img.shields.io/github/check-runs/xemantic/phantasia/main">](https://github.com/xemantic/phantasia/actions/workflows/build-main.yml)
[<img alt="GitHub commits since latest release" src="https://img.shields.io/github/commits-since/xemantic/phantasia/latest">](https://github.com/xemantic/phantasia/commits/main/)
[<img alt="GitHub last commit" src="https://img.shields.io/github/last-commit/xemantic/phantasia">](https://github.com/xemantic/phantasia/commits/main/)

[<img alt="GitHub contributors" src="https://img.shields.io/github/contributors/xemantic/phantasia">](https://github.com/xemantic/phantasia/graphs/contributors)
[<img alt="GitHub commit activity" src="https://img.shields.io/github/commit-activity/t/xemantic/phantasia">](https://github.com/xemantic/phantasia/commits/main/)
[<img alt="GitHub code size in bytes" src="https://img.shields.io/github/languages/code-size/xemantic/phantasia">]()
[<img alt="GitHub Created At" src="https://img.shields.io/github/created-at/xemantic/phantasia">](https://github.com/xemantic/phantasia/commits)
[<img alt="kotlin version" src="https://img.shields.io/badge/dynamic/toml?url=https%3A%2F%2Fraw.githubusercontent.com%2Fxemantic%2Fphantasia%2Fmain%2Fgradle%2Flibs.versions.toml&query=versions.kotlin&label=kotlin">](https://kotlinlang.org/docs/releases.html)
[<img alt="discord users online" src="https://img.shields.io/discord/811561179280965673">](https://discord.gg/vQktqqN2Vn)
[![Bluesky](https://img.shields.io/badge/Bluesky-0285FF?logo=bluesky&logoColor=fff)](https://bsky.app/profile/xemantic.com)

## Modules

| Module | Targets | What it is |
|--------|---------|------------|
| [phantasia-core](phantasia-core) | all | the scene model, and the DSL describing a scene |
| [phantasia-filament](phantasia-filament) | JVM | renders a scene with [Google Filament](https://github.com/google/filament), through [filament-kmp](https://github.com/Erkko68/filament-kmp) |
| [phantasia-demo-desktop](phantasia-demo-desktop) | JVM | a desktop application displaying a scene in a window, not published |

On macOS Filament renders with Metal, on Windows and Linux with Vulkan.

## Usage

In `build.gradle.kts` add:

```kotlin
dependencies {
    implementation("com.xemantic.phantasia:phantasia-filament:0.1.0")
}
```

Describe a scene:

```kotlin
val scene = scene {
    background = Color(0.2f, 0.4f, 0.8f)
}
```

and render it with a `FilamentRenderer`,
see [Main.kt](phantasia-demo-desktop/src/main/kotlin/Main.kt) for a complete example, which is started with:

```shell
./gradlew :phantasia-demo-desktop:run
```

## Development

See [DEVELOPMENT.md](DEVELOPMENT.md) for the documentation conventions,
and for maintenance notes on updating the gradle wrapper and the project dependencies.
