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
| [phantasia-api](phantasia-api) | JVM, JS, desktop native | the operations an agent calls, to describe, render and show scenes |
| [phantasia-core](phantasia-core) | JVM, JS, Wasm | the scene model, and the DSL describing a scene |
| [phantasia-filament](phantasia-filament) | JVM, Wasm | renders a scene with [Google Filament](https://github.com/google/filament), through [filament-kmp](https://github.com/Erkko68/filament-kmp) |
| [phantasia-server](phantasia-server) | JVM | executes the scripts describing scenes, and displays the scenes, on behalf of agents, not published |
| [phantasia-cli](phantasia-cli) | macOS, Linux | the `phantasia` command, by which an agent calls the server, not published |
| [phantasia-export](phantasia-export) | JVM | turns a script describing a scene into a web page, not published |
| [phantasia-demo-desktop](phantasia-demo-desktop) | JVM | a desktop application displaying a scene in a window, not published |
| [phantasia-player](phantasia-player) | Wasm | displays a scene in such a page, not published |
| [phantasia-scenes](phantasia-scenes) | JVM | scripts of scenes: the examples, and your own drafts, not published |

On macOS Filament renders with Metal, on Windows and Linux with Vulkan, in a browser with WebGL.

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
    background = Color(0x1E2430)
    camera = Camera(eye = Vector3(0.0, 2.0, 6.0))

    part("ball", sphere(radius = 1.0)) {
        material = Material(Color(0xE0263C), roughness = 0.2)
        position = Vector3(0.0, 1.0, 0.0)
    }
}
```

It is measured in meters: `x` to the right, `y` up, and `z` towards the viewer.
Each part has a name, by which people and agents can talk about it, and a shape, which is a value of its own:
`sphere(radius = 1.0)` knows nothing of the scene, so it can be kept in a `val`, and used by many parts.

There are also `box`, `cylinder`, `cone`, `torus`, `beam` from one point to another, `lathe` turning any outline,
`plate` cutting one out of a sheet, with holes, `sweep` and `wire` going along a path, and `text`.
The outlines are lists of points, made by `circle`, `rectangle`, `curve`, `band` or `cog`,
and can be joined and cut by the operations of [openrndr-shape](https://github.com/openrndr/openrndr).
Several shapes become one with `+`, or `joined()`, after being `moved`, `rotated` or `scaled`,
while parts staying on their own, but belonging together, are a group, which is placed, turned and scaled as a whole:

```kotlin
group("tree") {
    position = Vector3(2.0, 0.0, 0.0)
    rotation = around(Vector3.UNIT_Z, degrees = 5.0)
    part("trunk", cylinder(radius = 0.1, height = 1.0)) { position = Vector3(0.0, 0.5, 0.0) } // named tree/trunk
    part("crown", sphere(radius = 0.5)) { position = Vector3(0.0, 1.3, 0.0); scale = Vector3(1.0, 0.8, 1.0) }
}
```

What is left out has a sensible default:
without a `camera` all the parts are seen, without a `sun` told there is one, and `sun = null` leaves only the soft light from everywhere.

What is of metal, or polished, reflects the `surroundings`, and what moves has a `movement`:

```kotlin
surroundings = Surroundings.STUDIO
part("gear", plate(cog(teeth = 24, radius = 1.0), depth = 0.2, hole = 0.2, bevel = 0.02)) {
    material = Material(Color(0xFFD98C), roughness = 0.2, metallic = 1.0)
    movement = spinning(turns = 0.1, axis = Vector3.UNIT_Z)
}
```

and render it with a `FilamentRenderer`,
see [Main.kt](phantasia-demo-desktop/src/main/kotlin/Main.kt) for a complete example, which is started with:

```shell
./gradlew :phantasia-demo-desktop:run
```

### Shaders

For full control over how a part looks, its material can be written in the
[shading language of Filament](https://google.github.io/filament/Materials.md.html), with parameters given in Kotlin:

```kotlin
part("ball", sphere(radius = 1.0)) {
    material = ShaderMaterial(
        parameters = mapOf("tint" to Color(0xE0263C), "stripes" to 4.0),
        variables = listOf("local"),
        vertex = """
            void materialVertex(inout MaterialVertexInputs material) {
                material.local = getPosition(); // within the part, whatever its place in the scene
            }
        """,
        fragment = """
            void material(inout MaterialInputs material) {
                prepareMaterial(material);
                float stripe = step(0.5, fract(variable_local.y * materialParams.stripes));
                material.baseColor.rgb = mix(vec3(1.0), materialParams.tint, stripe);
                material.roughness = 0.3;
            }
        """
    )
}
```

Any shader can read `materialParams.time`, the seconds since the scene started, to have things change their shape:
`material.worldPosition.y += 0.1 * sin(materialParams.time);` in the `vertex` function.

It is compiled while the application runs, and a mistake is told with the line it is in:

```
The material of the part 'ball' does not compile:
fragment:4: 'nope' : unknown swizzle selection
  | float stripe = step(0.5, fract(variable_local.nope * materialParams.stripes));
```

### With an agent

The [skill](skills/phantasia/SKILL.md) teaches an agent, like Claude Code, to model with you: you tell what you have in mind, and see it in a window.
It needs two commands on the `PATH`, which are built with:

```shell
./gradlew :phantasia-server:installDist :phantasia-cli:linkReleaseExecutableMacosArm64
ln -s "$PWD/phantasia-server/build/install/phantasia-server/bin/phantasia-server" ~/.local/bin/phantasia-server
ln -s "$PWD/phantasia-cli/build/bin/macosArm64/releaseExecutable/phantasia.kexe" ~/.local/bin/phantasia
ln -s "$PWD/skills/phantasia" ~/.claude/skills/phantasia
```

The command can be used by hand as well, see `phantasia --help`:

```shell
phantasia start
phantasia execute scene.kts
phantasia show
phantasia export -o scene.html
```

There are scenes to start from in [phantasia-scenes/examples](phantasia-scenes/examples).
Your own ones can go to `phantasia-scenes/drafts`, which git ignores, and where the IDE resolves the DSL, as long as they import it.

For live coding, have the scripts executed each time you save them, the window following:

```shell
phantasia show
phantasia watch phantasia-scenes/drafts phantasia-scenes/examples
```

The window shows the script saved last. A mistake is told in the terminal, the scene staying as it was, and Control and C ends the watching.
Given a file instead of a directory, it is executed also at once.

An exported scene is a web page of a single file, which needs neither phantasia nor a web server, only a recent browser.
Its scripts are compiled to WebAssembly, and executed there, so they can use only what Kotlin has on every platform, nothing of `java.*`.
The user gets around in it with the same mouse and keys as in the [window of the server](#server), and on a touch screen by dragging with one finger, and pinching with two.

### Server

The server keeps the scenes its Kotlin scripts evaluate to, renders them, and shows them to the user in a window:

```shell
./gradlew :phantasia-server:installDist
phantasia-server/build/install/phantasia-server/bin/phantasia-server
```

It listens on a Unix domain socket in the home directory of the user,
as whoever connects to it can execute any code.
Each operation of [Phantasia.kt](phantasia-api/src/commonMain/kotlin/Phantasia.kt) is a path, taking its parameters as JSON:

```shell
curl --unix-socket ~/.phantasia/server.sock http://localhost/execute \
  -d '{"script": "scene { background = Color(0x3366CC) }"}'
curl --unix-socket ~/.phantasia/server.sock http://localhost/show -d '{}'
```

In the window the user can look around:

| Input | What it does |
|-------|--------------|
| drag | orbits around what is looked at |
| right drag, or Control and drag | turns the head |
| scroll | gets closer, or farther away |
| `W` `A` `S` `D`, or the arrows | walks |
| `E` and `Q`, or Page Up and Page Down | goes up and down |
| Shift | walks faster |
| `R` | returns to the camera of the scene |

They stay where they went while scripts change the scene, and `look` tells where that is.
`show` takes them back to the camera of the scene, or to another viewpoint, without changing the scene:

```shell
curl --unix-socket ~/.phantasia/server.sock http://localhost/show \
  -d '{"viewpoint": {"eye": {"x": 1, "y": 2, "z": 4}, "target": {"x": 0, "y": 1, "z": 0}}}'
```

The graphics API is chosen with `--backend metal`, `vulkan` or `opengl`, by default the one Filament prefers on the platform.

## Development

See [DEVELOPMENT.md](DEVELOPMENT.md) for the documentation conventions,
and for maintenance notes on updating the gradle wrapper and the project dependencies.
