# Shaders

A `ShaderMaterial` is written in the shading language of Filament, which is GLSL with a few conventions.
The full reference is [Filament Materials](https://google.github.io/filament/Materials.md.html).

```kotlin
part("ball", sphere(radius = 1.0)) {
    material = ShaderMaterial(
        parameters = mapOf("tint" to Color(0xE0263C), "stripes" to 4.0),
        variables = listOf("local"),
        vertex = """
            void materialVertex(inout MaterialVertexInputs material) {
                material.local = getPosition();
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

- `prepareMaterial(material)` has to be called in the `fragment` function, before anything is set.
- `parameters` are read as `materialParams.name`: `Double` is a `float`, `Int` an `int`, `Boolean` a `bool`,
  `Vector2`, `Vector3`, `Vector4` a `vec2`, `vec3`, `vec4`, and `Color` a `vec3`.
- `materialParams.time` is always there: the seconds since the scene started. Do not use `getUserTime()`, which `render --time` does not change.
- `variables` are at most 4 `vec4`, set in the `vertex` function as `material.name`, and read in the `fragment` one as `variable_name`.
- `getPosition()` is the point within the shape, before the part is placed. Move `material.worldPosition` to move the surface.
- In the `vertex` function `mat3(getWorldFromModelMatrix())` turns a direction of the shape into one of the scene, as the part, and its groups, are turned.
- In the `fragment` function there are `material.baseColor`, `.roughness`, `.metallic`, `.emissive`,
  `getWorldNormalVector()`, `getWorldViewVector()` towards the eye, and `getUserWorldPosition()`, the point in the scene.
- Take `getWorldViewVector()`, and not the difference of `getWorldCameraPosition()` and `getUserWorldPosition()`: they are not of the same space.
- `shading = ShaderMaterial.Shading.UNLIT` has the `baseColor` seen without any light.
  It has neither `getWorldNormalVector()` nor `material.worldNormal`: when it needs a normal, compute it from `getPosition()`, and pass it as a variable.
- `blending = ShaderMaterial.Blending.FADE` with `baseColor.a` below 1 lets what is behind through, and casts no shadow.
  **The color has to be multiplied by the alpha**, `vec4(color * alpha, alpha)`, or it is far too bright in front of other parts.
- Colors in a shader are of linear light, not `0xRRGGBB` ones: pass a `Color` as a parameter instead of converting by hand.
- `doubleSided = true` for a thin surface seen from both sides, like a sail.
- Functions shared by many shaders are kept in a Kotlin `val` with their text, put in front of each source: `vertex = wind + """…"""`.

A mistake is told with its line. Shaders of the same source, differing only in the values of parameters, are compiled once, so share the source.

**Check what moves at several times:** `phantasia render -o a.png --time 0s`, then `--time 0.7s`, `--time 1.4s`.

## Recipes

Swaying in the wind, more at the top. All parts of a thing have to use the same function, or they come apart:

```glsl
vec3 sway(vec3 p, float t) {
    float lean = 0.02 * p.y * p.y * (1.0 + 0.7 * sin(t * 1.3));
    return vec3(lean, 0.0, 0.3 * lean * sin(t * 1.7 + p.x));
}
void materialVertex(inout MaterialVertexInputs material) {
    material.worldPosition.xyz += sway(getPosition().xyz, materialParams.time);
}
```

A part placed elsewhere in the thing, like an apple on a branch, gets its place as a parameter, and is moved by `sway(materialParams.place, …)` as a whole.

What spins, swings, or floats as a whole needs no shader: give it a `movement`, which can be together with any material.
A shader moving the points adds to it: turn the directions it computes by `mat3(getWorldFromModelMatrix())`.

Noise, for stone, wood, grass, clouds, rust: do not write your own, there are functions of `orx-shader-phrases` to put in front of the source.
`simplex12(vec2)` and `simplex13(vec3)` are smooth, from -1 to 1, and `fhash12Phrase` has `fhash12(vec2)`, `fhash13Phrase` has `fhash13(vec3)`, a random number from 0 to 1 for each place, like for each stone:

```kotlin
import org.openrndr.extra.shaderphrases.noise.*

val marble = ShaderMaterial(
    parameters = mapOf("light" to Color(0xF2EEE6), "dark" to Color(0x6F7278)),
    variables = listOf("local"),
    vertex = "void materialVertex(inout MaterialVertexInputs material) { material.local = getPosition(); }",
    fragment = simplex13 + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec3 p = variable_local.xyz * 2.0;
            float cloudy = simplex13(p) * 0.6 + simplex13(p * 2.3) * 0.3 + simplex13(p * 5.1) * 0.1; // finer and weaker
            float vein = 1.0 - abs(sin(p.x * 2.0 + cloudy * 4.0));
            material.baseColor.rgb = mix(materialParams.light, materialParams.dark, pow(vein, 6.0));
            material.roughness = 0.2;
        }
    """
)
```

Put each of these in front only once: the second `simplex13` does not compile. The numbers of the lines in a message count the ones of the functions as well, so go by the line it cites.

Glowing, when a plain `Material` with `emissive` is not enough: `material.emissive = vec4(materialParams.tint * 2.0, 0.0);`. It lights nothing around.
For a lamp to be seen on other things, have their shaders add its light as `emissive`,
by a shared function of `getUserWorldPosition()` and the place of the lamp, fading with the distance.

The exact color of the `background`, e.g. for a sea or a ground fading into it at the horizon, `UNLIT`, or as `emissive`:

```glsl
vec3 asBackground(vec3 color) { // what the tone mapping takes away, given back
    float least = min(color.r, min(color.g, color.b));
    return color + (least < 0.04 ? sqrt(least / 6.25) : least + 0.04) - least;
}
```

Metal is `material.metallic = 1.0; material.roughness = 0.2;`, reflecting the `surroundings` of the scene: a plain `Material` can do it too.
Brushed metal, here in circles around the upright axis, like the sunburst of a dial, has its grooves scatter the light across them:

```glsl
void material(inout MaterialInputs material) {  // with the variable "side" set in the vertex function, see below
    prepareMaterial(material);
    material.baseColor.rgb = materialParams.tint;
    material.metallic = 1.0;
    material.roughness = 0.25;
    material.anisotropy = -0.8;                 // across the direction told, and positive along it
    material.anisotropyDirection = normalize(transpose(getWorldTangentFrame()) * normalize(variable_side.xyz));
}
```

```glsl
void materialVertex(inout MaterialVertexInputs material) {
    vec3 p = getPosition().xyz;
    material.side = vec4(mat3(getWorldFromModelMatrix()) * vec3(p.x, 0.0, p.z), 0.0); // vec3(-p.z, 0.0, p.x) for rays from the middle
}
```

To tilt the normal, like for scratches, set `material.normal = transpose(getWorldTangentFrame()) * n;`, `n` being the one in the scene, *before* `prepareMaterial(material)`.
What is deep within something is darker by `material.ambientOcclusion`, from 0 to 1.

Clear glass, like of a watch or a window, nothing but what it reflects, with `blending = TRANSPARENT`, which keeps the reflections whole:

```glsl
void material(inout MaterialInputs material) {
    prepareMaterial(material);
    material.baseColor = vec4(0.0, 0.0, 0.0, 0.02);
    material.roughness = 0.0;
}
```

Soap, or milky glass, with `blending = FADE`:

```glsl
void material(inout MaterialInputs material) {
    prepareMaterial(material);
    float edge = 1.0 - abs(dot(getWorldNormalVector(), getWorldViewVector()));
    float alpha = mix(0.08, 0.7, edge * edge);
    material.baseColor = vec4(vec3(0.9, 0.97, 1.0) * alpha, alpha);
    material.roughness = 0.05;
}
```

Glass which bends what is behind it has no support: the shader has to compute what each ray meets,
knowing the rest of the scene on its own, as constants in its source.
It is possible for a ball among simple shapes, `UNLIT`, by `refract` at both surfaces, once for each of several colors for a rainbow at the edges.
Tell the user it is a bigger piece of work, and that it has to be changed together with the scene.
