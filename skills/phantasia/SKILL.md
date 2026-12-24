---
name: phantasia
description: >-
  Model 3D scenes together with the user, live: describe a scene with a Kotlin script, check how it looks, and show it in a window, where the user walks around while you keep changing it. Use it whenever the user wants to see, build, sketch or change something in 3D — an object, a room, a landscape, a molecule, a mechanism, an animation or a shader — or mentions phantasia. Triggers on "3D", "model", "scene", "render", "let's build", "show me how it would look", "phantasia".
license: Apache-2.0
compatibility: Requires the `phantasia` and `phantasia-server` commands on the PATH, on macOS or Linux with a graphics card.
allowed-tools: Bash(phantasia:*)
metadata:
  author: xemantic
  repository: https://github.com/xemantic/phantasia
---

# phantasia — modeling in 3D with the user

You write a scene as a Kotlin script, the server executes it, and the user sees it in a window.
They tell you in their own words what to change, and see it change.

If `phantasia` is not on the PATH, tell the user, and do not try to replace it by something else.

## The loop

```shell
phantasia start                                         # returns when the server is ready, also if it was running
phantasia execute scene.kts -o scene.png                # the first, rough shapes; then look at scene.png, with your tool reading images
phantasia show                                          # once, to open the window: from now on each execute updates it
# then again and again: edit scene.kts, a single step, and
phantasia execute scene.kts -o scene.png --eye=1.5,1.2,2.0 --target=1.0,0.8,-1.0
```

With `-o`, `execute` does two things at once: the user sees the change in the window, and you get a picture of it,
from the `--eye` you choose, without moving the user. Look at the picture before the next step.

### Work in small steps

**Do not write the whole scene at once.** Add one thing, execute, look, correct, and only then add the next one:

1. The big shapes first, as plain boxes and cylinders of the right size, with the ground and a `camera`. Show them right away, so that the user can redirect you early.
2. Then one part, or one group, at a time, from the biggest to the smallest, then materials and light, and then what moves. Each step should be some 5 to 30 lines.
3. After each step look from where the new thing is seen best: close to it, with `--target` at its middle, as the default target is `0,0,0`.
   Now and then look also from the camera of the scene, leaving out `--eye`.
   Several `--eye`, each with its `--target`, or one for all, give a single picture with all the views:
   `phantasia execute scene.kts -o scene.png --eye=4,1,0 --eye=0,1,4 --eye=0,5,0.1 --target=0,1,0`, in rows, from the left to the right.
4. Fix what is wrong before you add anything: a mistake is easy to find in the last few lines, and hard in 300 new ones.

A mistake in a script is safe, as the user keeps seeing the last scene which worked.
Something half done is fine to be seen as well: watching the scene grow is a part of working together.
Only for an experiment, which could spoil what they have, use another name: `phantasia execute scene.kts --scene trial -o trial.png`.

- **Keep the scene in one `.kts` file, edit it, and execute it again.** A file is executed on its own, so it has all it needs,
  while the server forgets everything when it stops. An execution takes about a second, the first one a few.
- In the repository of phantasia itself put the file in `phantasia-scenes/drafts/`, which git ignores, and where the IDE resolves the DSL.
- **Always look at a picture before you tell the user it is done.** A script which succeeds can still show nonsense:
  something floating, hidden, inside something else, or too small to be seen.
  For another side of the same scene there is no need to execute again: `phantasia render -o back.png --eye=4,1,-3`.
- **Do not `show` after each change.** The window follows the draft on its own, while `show` takes the user away from where they went.
- `phantasia keep "red roof"` before a big change, so that you can return: `phantasia show "red roof"`.
- Tell the user shortly what changed, and what you would do next. They see the scene, so do not describe it at length.

When the script fails, the message points at the line, the scene stays as it was, and no picture is written: the file might be there from the step before.

## What the user sees

They move on their own: drag to orbit, right drag to turn the head, scroll to get closer, `W` `A` `S` `D` to walk, `E` and `Q` to go up and down, `R` to return.
Tell them this once, when the window opens, and that it has to be clicked first to be told the keys.

When they say "here", "this side", "to the left", or "what I see", look first:

```shell
phantasia look -o look.png
# scene: draft
# viewpoint: --eye=1.3,1.5,4.0 --target=0.0,0.75,0.6 --fov=40.0
# time: --time=12.5s
```

The printed options can be given to `execute` with `-o`, and to `render`, to see your change from where they are, and to `show`:

- they are lost: `phantasia show` takes them back to the camera of the scene
- they want to be somewhere: `phantasia show --eye=0,1.7,3 --target=0,1.5,0` takes them there, the scene staying the same

It fails when they closed the window: ask before you open it again, unless they want to see something.

## Describing a scene

It is measured in meters: `x` to the right, `y` up, `z` towards the viewer. The ground is usually at `y = 0`.
Start the script with all the imports it needs, also `com.xemantic.phantasia.*` and `org.openrndr.math.*`:
it runs without these two, but an IDE, where the user might read it, does not know them.
For the same reason write `val` instead of `const val`.

```kotlin
import com.xemantic.phantasia.*
import org.openrndr.math.*

fun tree(height: Double) = cylinder(radius = 0.1, height = height).moved(Vector3(0.0, height / 2, 0.0))

scene {
    background = Color(0xBFD3E0)                                // black by default
    camera = Camera(eye = Vector3(0.0, 2.0, 6.0), target = Vector3(0.0, 1.0, 0.0), fieldOfView = 45.0)
    sun = Sun(from = Vector3(-2.0, 4.0, 3.0), color = Color.WHITE, strength = 1.0) // null for soft light only
    surroundings = Surroundings.SOFT                            // the soft light, and what is reflected, see below

    part("ground", cylinder(radius = 4.0, height = 0.1)) {
        material = Material(Color(0x8A9A78), roughness = 0.9)   // from 0 of what is polished to 1 of chalk
        position = Vector3(0.0, -0.05, 0.0)                     // of its middle
    }
    group("oak") {                                              // its parts are named oak/trunk, oak/crown
        position = Vector3(1.0, 0.0, -1.0)
        rotation = around(Vector3.UNIT_Z, degrees = 5.0)
        scale = 1.5                                             // a number for a group
        part("trunk", tree(1.0)) { material = Material(Color(0x6B4A30)) }
        part("crown", sphere(radius = 0.5)) {
            position = Vector3(0.0, 1.3, 0.0)
            scale = Vector3(1.0, 0.8, 1.0)                      // a vector for a part
        }
    }
}
```

The scene has to be the last expression of the script.
Without a `camera` all the parts are seen, but each change of their extent moves it: set one when the view should stay the same.

| Shape | |
|-------|---|
| `sphere(radius)` | |
| `box(width, height, depth)` | |
| `cylinder(radius, height, axis)` | upright, or lying: `axis = Vector3.UNIT_X` |
| `cone(radius, height, top = 0.0)` | upright, cut off when it has a radius at the `top` |
| `torus(radius, thickness)` | lying flat |
| `beam(from, to, thickness)` | square, from a point to another one, for branches, legs, frames |
| `lathe(Vector2(r, y), …, smooth = false)` | an outline turned around the upright axis: vases, bottles, columns |
| `plate(outline, depth, holes, bevel)` | cut out of a sheet, facing the viewer: signs, gears, bridges, whatever is flat |
| `sweep(section, path, closed, up, scale)` | an outline going along a path: rails, frames, straps |
| `wire(path, thickness, closed)` | round, along a path: cables, handles, branches, `thickness` being also `{ part -> … }` from 0 to 1 of the length |
| `surface(nu, nv, thickness) { u, v -> Vector3(…) }` | a bent sheet: roofs, sails, fenders, leaves, see below |
| `text("ABC 123", height, depth, weight, around)` | simple capital letters, facing the viewer, `around` a circle: over its top, or along its bottom when negative |
| `Mesh(positions, normals, indices)` | anything else, see below |

All of them but `beam`, `lathe`, `plate`, `sweep`, `wire`, `surface` and `Mesh` have their middle at `0, 0, 0`.
The round ones have 64 `sides`: tell `sides = 256` for what fills the picture, or its edge has corners, and 16 for what is tiny, or there hundreds of times.
Shapes are values: `.moved(Vector3)`, `.rotated(around(…))` and `.scaled(Vector3)` give another one, and `a + b`, or `list.joined()`, a single one.
What is the same on both sides is made once: `side + side.mirrored(Vector3.UNIT_X)`, the mirror being at `x = 0`. Letters would be mirrored too, so turn them instead.

`around(axis, degrees)` turns counterclockwise when the axis points at you:
`around(Vector3.UNIT_Z, 90.0)` has what pointed up, like the tip of a cone, point to `-x`.

### Outlines

An outline is a `List<Vector2>` of its corners, for `plate`, and the section of a `sweep`:

```kotlin
plate(rectangle(2.0, 1.0, corner = 0.1), depth = 0.2, holes = listOf(circle(0.3)), bevel = 0.02) // the bevel catches the light
plate(cog(teeth = 40, radius = 0.4), depth = 0.05, hole = 0.05).lying()                          // .lying() has it look up instead of at the viewer
plate(band(curve(Vector2(-1.0, 0.0), Vector2(0.0, 0.5), Vector2(1.0, 0.0)), width = 0.2), depth = 0.1)
sweep(rectangle(0.2, 0.02), spiral(inner = 0.1, outer = 0.5, turns = 5.0), up = Vector3.UNIT_Z)
```

- `circle(radius)`, `rectangle(width, height, corner)`, `arc(center, radius, from, to)`, `polar(radius, degrees)`, `outline.rounded(by)`, `outline.grown(by)`.
- `curve(points…, closed, steps)` is smooth, through all the points, of `Vector2`, or of `Vector3` for a path.
- `band(path, width)` is a stripe, `width` being also `{ part -> … }`.
- Gears: with radii like their numbers of teeth, as far from each other as both radii,
  the other one `.rotated(around(Vector3.UNIT_Z, meshed(angle, teeth, own, direction)))`, and turning `-teeth / own` times as fast.
- Outlines can be joined and cut: `import org.openrndr.shape.*`, then `plate(a.shape.union(b.shape).difference(c.shape), depth, bevel)`.
- A `bevel` has to be narrower than half of the thinnest place, like a tooth.
- What is drawn as seen from above, and then `.lying()`, has the upper side of the outline away from the viewer; `Vector2.lying(y)` tells where a point of it gets.

### Bent sheets

`surface` asks for the points of the middle of the sheet, `u` and `v` going from 0 to 1, in `nu` and `nv` steps, 1 being enough where it is straight:

```kotlin
surface(32, 1, thickness = 0.05) { u, v ->                  // a round roof, along z
    val angle = PI * (0.2 + 0.6 * u)
    Vector3(2.0 * cos(angle), 2.0 * sin(angle), 4.0 * v - 2.0)
}
```

It may close into a pipe, and an edge of it may be a single point, like the tip of a tent. The light rounds it, so a sharp fold is better two of them.

### Any other shape

A `Mesh` is of `List<Vector3>`, `List<Vector3>` and `List<Int>`: a normal for each position, and three indices for each triangle, counterclockwise seen from the outside.
For flat facets, like the ones of a rock, each triangle has its own positions:

```kotlin
fun facets(triangles: List<List<Vector3>>) = Mesh(
    triangles.flatten(),
    triangles.flatMap { [a, b, c] -> List(3) { ((b - a) cross (c - a)).normalized } },
    List(triangles.size * 3) { it }
)
```

- **A part is what has a name and a material.** Give a name to whatever the user could talk about.
  Hundreds of small things of the same material, like leaves, are better one part of `joined()` shapes.
- All numbers are `Double`: `1.0`, not `1`. A color is `Color(0xRRGGBB)`, see below for more.
- Use `Random(seed)` from `kotlin.random`, so that things do not jump with each execution.
- Put a loop computing a lot, like a simulation, in a `fun` of its own: directly in the script it may run 20 times slower.
- Two surfaces at exactly the same place flicker: have one of them a millimeter higher.
- What has a material looks a bit darker, and more saturated, than its color, which only the `background` has exactly: take lighter ones, and look.
- For the night lower the `strength` of the sun, 1 being a clear day, to some 0.3, and make it bluish, and also the `surroundings`: `Surroundings.SOFT.copy(strength = 0.3)`.
- `castsShadow = false` for a part which is tiny, like a print or stitches, or a light itself.
- A lamp, a screen, or embers: `Material(Color(0xFFE2A8), emissive = 1.6)`, 1 being the color itself in the dark, and brighter where other light falls on it. It lights nothing around.
- There are no textures, no lamps besides the sun, and no transparency but the one of a shader.
- A warning about shapes turned inside out, or with the wrong normals, is told by `execute`: fix the order of the indices of the `Mesh`.
- For what is small, like jewelry, take 1.0 for a centimeter, and tell so in a comment.

## Colors, noise and more, from OPENRNDR

A `Color` is the `ColorRGBa` of [OPENRNDR](https://openrndr.org), so whatever it has for colors works, and wherever a material takes a color, it takes one of any model.
These are there without any `@file:DependsOn`, also in an exported page:

```kotlin
import org.openrndr.color.*                                 // rgb, ColorHSLa, mix
import org.openrndr.extra.color.palettes.*                  // rangeTo, colorSequence, analogous, triadic
import org.openrndr.extra.color.spaces.*                    // ColorOKLCHa, ColorOKLABa, ColorOKHSVa
import org.openrndr.extra.color.tools.*                     // shiftHue, saturate, mixedWith
import org.openrndr.extra.easing.*                          // easeCubicInOut(t), for a movement
import org.openrndr.extra.noise.*                           // simplex, fbm, poissonDiskSampling
import org.openrndr.extra.shaderphrases.noise.*             // noise for shaders, see references/shaders.md

val same = listOf(Color(0x3366CC), rgb(51, 102, 204), rgb("3366CC"))   // as in a style sheet
val leaf = ColorOKLCHa(0.7, 0.15, 140.0)                    // lightness, chroma, hue: evenly bright for each hue
val leaves = List(5) { ColorOKLCHa(0.6 + 0.05 * it, 0.13, 125.0 + 8 * it) }
val sunset = Color(0x2B2D5B)..Color(0xFF9A5A)               // sunset.color(0.3) is one in between
val other = Color(0x3366CC).shiftHue<OKHSV>(30.0).saturate<OKHSV>(0.8)

fun hill(x: Double, z: Double) = 0.4 * simplex(7, x * 0.5, z * 0.5) + 0.1 * simplex(8, x * 2.0, z * 2.0) // the seed first, from -1 to 1
```

- **`rgb` of whole numbers is another color than of fractions**: `rgb(0.2, 0.4, 0.8)`, and `Color(0.2, 0.4, 0.8)`, are amounts of light, and look much brighter than `0x3366CC`.
- Take `ColorOKLCHa` for many colors which belong together: the same lightness and chroma, and another hue. `background` and `sun` need `.toRGBa()`.
- What draws by itself in OPENRNDR, like a `Drawer`, a `ColorBuffer`, or a `Filter`, has no window here, and fails.

### Looking up what there is

Do not guess a name or a parameter, neither of OPENRNDR, nor of phantasia:

```shell
phantasia api simplex                                       # the full names with it
phantasia api org.openrndr.extra.noise.simplex              # the signatures
phantasia api com.xemantic.phantasia.Mesh                   # a class, with all the extensions there are for it
```

## Metal, and what is polished

`Material(Color(0xE2E4E8), roughness = 0.12, metallic = 1.0)` is steel, `0xFFD98C` gold. Metal is only what it reflects, so choose the `surroundings`:

- `Surroundings.SOFT`, the default, has nothing in it to be seen: metal is dull.
- `Surroundings.STUDIO` is a dark room with bright panels, for a product, a machine, or jewelry. It is brighter, so take a sun of a `strength` of some 0.6.
- `Surroundings.SKY` is a clear day outside.
- Your own, telling the light from each direction, `panel` being a window or a lamp:

```kotlin
surroundings = Surroundings { direction ->
    Vector3(0.2, 0.2, 0.3) + Vector3(1.0, 0.8, 0.6) * (15.0 * panel(direction, from = Vector3(-1.0, 1.0, 0.5), width = 1.0, height = 0.4))
}
```

They are not seen themselves, only reflected. Round edges, by a `bevel`, or a `smooth` lathe, are what makes metal shine.

## What moves

A part, or a group with all in it, has a `movement`, telling where it is after so many seconds, relative to its `position` and `rotation`:

```kotlin
group("wheel") {
    position = Vector3(0.0, 1.0, 0.0)
    movement = spinning(turns = 0.5, axis = Vector3.UNIT_Z)     // in a second, counterclockwise when the axis points at you
    part("rim", torus(radius = 0.5, thickness = 0.1)) { rotation = around(Vector3.UNIT_X, 90.0) }
}
part("float", sphere(radius = 0.2)) {
    movement = Movement { seconds -> Pose(position = Vector3(0.0, 0.1 * sin(seconds), 0.0), rotation = around(Vector3.UNIT_Z, 5 * sin(seconds))) }
}
```

- It turns around the `position` of the part, or of the group. Groups can move within groups, like a moon.
- It has to depend on the seconds only, as each time is asked for on its own, also by `render --time`.
- It moves what is rigid. What bends, like a flag, or grass in the wind, is moved by a shader.
- Teeth, or spokes, passing more often than some 25 times in a second seem to stand still, or to go backwards.

## What looks special

Anything more than a color, and what changes its shape, is a `ShaderMaterial`: read [references/shaders.md](references/shaders.md) before writing the first one.
It has recipes for swaying, glowing, brushed metal, patterns and glass.

## Giving it away

`phantasia export -o scene.html` writes a web page of a single file, some 2 MB, which opens in a recent browser without anything else, also from a disk.
The user gets around there as in the window, with the mouse and the keys, and on a touch screen by dragging, and by pinching to get closer. It takes some 15 seconds.

The page executes the script again, compiled for the web, so it has to do without `java.*` and `@file:DependsOn`: use `kotlin.math`, `kotlin.random`, `kotlin.time`.
The message tells the line of what is not there. What takes seconds to execute has whoever opens the page wait as well, some 3 times longer.
Only a browser tells whether the page works: open it, if you can, or ask the user to.

## Commands

| Command | |
|---------|---|
| `start`, `stop` | the server; `stop` forgets all the scenes, so ask first, unless you started it |
| `execute FILE [--scene NAME]` | `-` for the standard input |
| `execute FILE -o FILE.png [--eye --target --fov] [--time 1.5s] [--size 1024x768]` | the same, and then `render` of the scene, also with several `--eye` |
| `execute -e 'CODE'` | in a session remembering declarations, for a quick question: `box(1.0, 2.0, 3.0).positions.size` |
| `watch PATH… [--scene NAME]` | for the user editing scripts on their own: executes each one saved, and does not end, so do not wait for it |
| `render [SCENE] -o FILE [--eye --target --fov] [--time 1.5s] [--size 1024x768]` | for you |
| `show [SCENE] [--eye --target --fov]` | for the user |
| `look -o FILE` | what the user sees |
| `api NAME [--page 2]` | what a script can use: a full name for its signature, a part of a name to search |
| `export [SCENE] -o FILE.html [--title TEXT]` | a web page of a single file, for whoever has no phantasia |
| `keep NAME [--from SCENE]`, `scenes`, `scripts [SCENE]` | |

The scene is `draft` where it is left out.
Exit status: `1` when something was refused, telling why, `3` when the server is not running.
