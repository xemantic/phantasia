import com.xemantic.phantasia.*
import org.openrndr.math.*
import kotlin.math.*
import kotlin.random.Random

// Emerald Night, in meters. It heads to -x, y = 0 is the top of the rails.

val green = Material(Color(0x376B52), roughness = 0.18)
val black = Material(Color(0x2B2C2F), roughness = 0.3)
val matte = Material(Color(0x323232), roughness = 0.6)
val red = Material(Color(0xA32A20), roughness = 0.4)
val steel = Material(Color(0xC9CBCE), roughness = 0.28, metallic = 1.0)
val brass = Material(Color(0xF2C46A), roughness = 0.22, metallic = 1.0)
val glow = Material(Color(0xFFE2A8), roughness = 0.1, emissive = 1.6)
val gilt = Material(Color(0xFFD27A), roughness = 0.35)
val sides = listOf(1.0, -1.0)

fun v(x: Double, y: Double, z: Double) = Vector3(x, y, z)
fun Mesh.at(x: Double, y: Double, z: Double) = moved(Vector3(x, y, z))
/** What is drawn as (z, y), going along x. */
fun Mesh.alongX() = rotated(around(Vector3.UNIT_Y, 90.0))
/** The same on both sides of the engine, as in a mirror. */
fun both(shape: Mesh) = shape + shape.mirrored(Vector3.UNIT_Z)
/** Made for each side, for what is to be read, so not mirrored. */
fun both(shape: (Double) -> Mesh) = sides.map(shape).joined()

val axisY = 2.75       // of the boiler
val boilerR = 0.95
val drivers = listOf(-1.9, 0.15, 2.2)
val driverR = 0.95

// --- wheels and rods

val turns = 0.3                                     // of the drivers, in a second
val speed = 2 * PI * driverR * turns
val crank = 0.33
val wheelZ = 0.78

fun tyre(radius: Double, s: Double, thick: Double = 0.075) = lathe(
    Vector2(radius - thick, -0.07), Vector2(radius + 0.03, -0.07), Vector2(radius + 0.03, -0.045),
    Vector2(radius, -0.03), Vector2(radius - 0.004, 0.07), Vector2(radius - thick, 0.07), Vector2(radius - thick, -0.07),
    sides = 128
).rotated(around(Vector3.UNIT_X, 90.0 * s)).at(0.0, 0.0, wheelZ * s)

fun spokes(radius: Double, count: Int, hub: Double, s: Double) = (List(count) {
    val a = 2 * PI * (it + 0.5) / count
    val d = v(cos(a), sin(a), 0.0)
    beam(d * (hub * 0.8) + v(0.0, 0.0, (wheelZ + 0.02) * s), d * (radius - 0.09) + v(0.0, 0.0, wheelZ * s), 0.042)
} + plate(circle(radius - 0.07), 0.1, holes = listOf(circle(radius - 0.13))).at(0.0, 0.0, wheelZ * s) +
    cylinder(hub, 0.17, axis = Vector3.UNIT_Z).at(0.0, 0.0, wheelZ * s)).joined()

/** The angle of the crank, the right side being a quarter of a turn ahead. */
fun crankAngle(seconds: Double, s: Double) = 2 * PI * turns * seconds + if (s > 0) 0.0 else PI / 2
fun pin(seconds: Double, s: Double, r: Double = crank, ahead: Double = 0.0) =
    crankAngle(seconds, s).let { Vector2(r * cos(it + ahead), r * sin(it + ahead)) }

/** A rod between two eyes, along x, its left eye at 0. */
fun rod(length: Double, height: Double, eye: Double, depth: Double = 0.06): Mesh {
    val h = height / 2
    return listOf(
        plate(rectangle(length - eye, height), depth, holes = listOf(rectangle(length - eye * 3.2, height * 0.5, corner = h * 0.4)), bevel = 0.008)
            .at(length / 2, 0.0, 0.0),
        box(length - eye * 3, height * 0.6, depth * 0.4).at(length / 2, 0.0, 0.0),   // the web of the fluting
        cylinder(eye, depth + 0.03, 32, axis = Vector3.UNIT_Z), cylinder(eye, depth + 0.03, 32, axis = Vector3.UNIT_Z).at(length, 0.0, 0.0)
    ).joined()
}
val mainRod = 2.6
fun crosshead(t: Double, s: Double) = pin(t, s).let { drivers[1] + it.x - sqrt(mainRod * mainRod - it.y * it.y) }
val eccentric = 1.65
fun link(t: Double, s: Double) = pin(t, s, 0.17, PI / 2).let { drivers[1] + it.x - sqrt(eccentric * eccentric - (it.y - 0.35).pow(2)) }
val linkX = drivers[1] - eccentric
val linkY = driverR + 0.85

// --- shapes

/** A point around the boiler, the degrees going up from the side. */
fun round(x: Double, radius: Double, degrees: Double, s: Double = 1.0) =
    (degrees * PI / 180).let { v(x, axisY + radius * sin(it), s * radius * cos(it)) }
fun rivet(at: Vector3, r: Double = 0.016) = sphere(r, sides = 10).moved(at)

/** Something facing the viewer, put on a side of the engine, to be read from there. */
fun Mesh.on(s: Double, x: Double, y: Double, z: Double) =
    (if (s > 0) this else rotated(around(Vector3.UNIT_Y, 180.0))).at(x, y, z * s)

/** Cells of stones, or of grass, the ground passing by. */
val noise = """
    float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
    float soft(vec2 p) {
        vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
        return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
    }
"""
val asLocal = """
    void materialVertex(inout MaterialVertexInputs material) { material.local = getPosition(); }
"""
val gravel = ShaderMaterial(
    parameters = mapOf("light" to Color(0xC4BCB0), "dark" to Color(0x7C746C)), variables = listOf("local"), vertex = asLocal,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            vec2 p = variable_local.xz * 28.0; vec2 cell = floor(p);
            float near = 9.0; float next = 9.0; vec2 id = vec2(0.0); vec2 away = vec2(0.0);
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                vec2 c = cell + vec2(float(i), float(j));
                vec2 k = vec2(mod(c.x, 182.0), c.y) + 211.0;     // repeating with the tile of 6.5 m
                vec2 d = c + 0.15 + 0.7 * vec2(hash(k), hash(k + 71.0)) - p;
                float l = dot(d, d);
                if (l < near) { next = near; near = l; id = k; away = d; } else if (l < next) next = l;
            }
            float gap = smoothstep(0.02, 0.28, sqrt(next) - sqrt(near));
            vec3 n = normalize(getWorldGeometricNormalVector() + vec3(hash(id + 5.0) - 0.5 - away.x * 0.9, 0.0, hash(id + 9.0) - 0.5 - away.y * 0.9));
            material.normal = transpose(getWorldTangentFrame()) * n;
            prepareMaterial(material);
            material.baseColor.rgb = mix(materialParams.dark, materialParams.light, hash(id)) * mix(0.25, 1.0, gap);
            material.roughness = 0.95;
        }
    """
)
val grass = ShaderMaterial(
    parameters = mapOf("light" to Color(0xA3A66A), "dark" to Color(0x66783F), "haze" to Color(0xC9D3D8), "speed" to speed), variables = listOf("local"), vertex = asLocal,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec2 at = variable_local.xz;
            vec2 p = at - vec2(materialParams.time * materialParams.speed, 0.0);
            float far = length(at);
            float fine = mix(soft(p * vec2(22.0, 30.0)) * 0.6 + soft(p * 60.0) * 0.4, 0.5, smoothstep(12.0, 45.0, far));
            float patches = soft(p * 0.35) * 0.6 + soft(p * 1.3) * 0.4;
            vec3 color = mix(materialParams.dark, materialParams.light, clamp(patches * 0.8 + fine * 0.9 - 0.35, 0.0, 1.0)) * (0.55 + 0.7 * fine);
            float haze = smoothstep(35.0, 180.0, far);
            material.baseColor.rgb = color * (1.0 - haze);
            material.emissive = vec4(materialParams.haze * haze, 0.0);
            material.roughness = 1.0;
        }
    """
)

/** A puff of steam, growing and fading as it gets older. */
val steam = noise + """
    void material(inout MaterialInputs material) {
        prepareMaterial(material);
        float age = fract(materialParams.time / materialParams.life + materialParams.phase);
        float facing = clamp(dot(normalize(variable_outward.xyz), getWorldViewVector()), 0.0, 1.0);
        vec2 p = variable_local.xy * 2.2 + materialParams.phase * 57.0;
        float cloud = soft(p + variable_local.z) * 0.6 + soft(p * 2.3 - variable_local.z) * 0.4;
        float alpha = smoothstep(0.1, 1.0, facing * (0.45 + 0.9 * cloud)) * smoothstep(0.0, 0.04, age) * pow(1.0 - age, 1.4) * 0.55;
        vec3 color = mix(vec3(0.62, 0.64, 0.67), vec3(0.97), clamp(variable_outward.y * 0.5 + 0.55, 0.0, 1.0));
        material.baseColor = vec4(color * alpha, alpha);
    }
"""
val steamGrowing = """
    void materialVertex(inout MaterialVertexInputs material) {
        float age = fract(materialParams.time / materialParams.life + materialParams.phase);
        vec3 p = getPosition().xyz;
        material.local = vec4(p, 0.0);
        material.outward = vec4(p, 0.0);
        material.worldPosition.xyz -= p * (1.0 - mix(0.2, 1.0, pow(age, 0.7)));
    }
"""

// --- ballast: a tile of it, repeating, for the ground to pass by

val tile = 6.5
val sleeperGap = 0.65
fun ballast(): Mesh {
    val nx = 90; val nz = 64
    val random = Random(7)
    val xs = Array(nx) { DoubleArray(nz + 1) { (random.nextDouble() - 0.5) * 0.06 } }
    val zs = Array(nx) { DoubleArray(nz + 1) { (random.nextDouble() - 0.5) * 0.06 } }
    val ys = Array(nx) { DoubleArray(nz + 1) { random.nextDouble() * 0.04 } }
    fun point(i: Int, j: Int): Vector3 {
        val k = i % nx
        val z = -2.7 + 5.4 * j / nz + zs[k][j]
        val slope = ((abs(z) - 1.75) / 0.8).coerceIn(0.0, 1.0)
        return v(tile * i / nx + xs[k][j], -0.27 - 0.5 * slope + ys[k][j], z)
    }
    val p = ArrayList<Vector3>(); val n = ArrayList<Vector3>()
    for (i in 0 until nx) for (j in 0 until nz) {
        val a = point(i, j); val b = point(i, j + 1); val c = point(i + 1, j + 1); val d = point(i + 1, j)
        for (t in listOf(listOf(a, b, c), listOf(a, c, d))) {
            val normal = ((t[1] - t[0]) cross (t[2] - t[0])).normalized
            p += t; repeat(3) { n += normal }
        }
    }
    return Mesh(p, n, List(p.size) { it })
}

scene {
    background = Color(0xC9D3D8)
    camera = Camera(eye = v(-14.5, 4.0, 14.5), target = v(1.3, 2.1, 0.0), fieldOfView = 38.0)
    sun = Sun(from = v(-3.5, 5.0, 5.0), color = Color(0xFFF1DC), strength = 1.0)
    surroundings = Surroundings { d ->              // a hazy day, with a brighter band for the metal and the paint
        val up = d.y.coerceIn(0.0, 1.0)
        if (d.y < 0) Vector3(0.34, 0.32, 0.28) * (1.0 + d.y * 0.4)
        else Vector3(1.15, 1.15, 1.12) * (1 - up) + Vector3(0.62, 0.75, 0.95) * up +
            Vector3(1.0, 0.97, 0.9) * (3.0 * panel(d, from = v(-0.5, 0.75, 0.8), width = 1.6, height = 0.3))
    }

    group("track") {
        part("grass", box(400.0, 0.1, 400.0)) {
            material = grass; position = v(0.0, -0.74, 0.0)
        }
        part("rails", both { s ->
            listOf(box(110.0, 0.045, 0.07).at(0.0, -0.0225, 0.755 * s), box(110.0, 0.12, 0.02).at(0.0, -0.09, 0.755 * s),
                box(110.0, 0.02, 0.14).at(0.0, -0.15, 0.755 * s)).joined()
        }) { material = Material(Color(0xB3A79C), roughness = 0.35, metallic = 1.0) }
        group("passing") {
            movement = Movement { t -> Pose(position = v((speed * t) % tile, 0.0, 0.0), rotation = around(Vector3.UNIT_Y, 0.0)) }
            val stones = ballast()
            part("ballast", List(16) { stones.at((it - 8) * tile, 0.0, 0.0) }.joined()) {
                material = gravel
            }
            part("sleepers", List(160) { box(0.26, 0.2, 2.6).at((it - 80) * sleeperGap, -0.26, 0.0) }.joined()) {
                material = Material(Color(0x6E5A48), roughness = 0.9)
            }
            part("chairs", List(160) { i -> both { s -> box(0.16, 0.05, 0.3).at((i - 80) * sleeperGap, -0.145, 0.755 * s) } }.joined()) {
                material = Material(Color(0x6B5246), roughness = 0.8)
            }
        }
    }

    // --- running gear
    for ((i, x) in drivers.withIndex()) group("driver${i + 1}") {
        position = v(x, driverR, 0.0)
        movement = spinning(turns = turns, axis = Vector3.UNIT_Z)
        part("tyres", both { s -> tyre(driverR, s) }) { material = steel }
        part("spokes", both { s ->
            val a = if (s > 0) 0.0 else 90.0
            val weight = arc(Vector2.ZERO, driverR - 0.1, 145.0, 215.0)
            listOf(spokes(driverR, 18, 0.17, s),
                plate(weight, 0.09).at(0.0, 0.0, (wheelZ + 0.02) * s).rotated(around(Vector3.UNIT_Z, a)),
                (cylinder(0.13, 0.17, axis = Vector3.UNIT_Z).at(crank, 0.0, 0.0) + box(crank, 0.22, 0.17).at(crank / 2, 0.0, 0.0))
                    .at(0.0, 0.0, (wheelZ + 0.015) * s).rotated(around(Vector3.UNIT_Z, a))).joined()
        }) { material = black }
        part("backs", both { s -> plate(circle(driverR - 0.06), 0.02, holes = listOf(circle(driverR - 0.24))).at(0.0, 0.0, (wheelZ - 0.055) * s) }) { material = red }
        part("axle", both { s ->
            cylinder(0.09, 0.3, axis = Vector3.UNIT_Z).at(0.0, 0.0, 0.74 * s) +
                cylinder(0.055, if (i == 1) 0.5 else 0.3, 32, axis = Vector3.UNIT_Z).at(crank, 0.0, (if (i == 1) 1.0 else 0.9) * s)
                    .rotated(around(Vector3.UNIT_Z, if (s > 0) 0.0 else 90.0))
        }) { material = steel }
    }
    for ((i, p) in listOf(-5.6 to 0.48, -3.9 to 0.48, 5.0 to 0.55).withIndex()) group("wheels${i + 1}") {
        position = v(p.first, p.second, 0.0)
        movement = spinning(turns = turns * driverR / p.second, axis = Vector3.UNIT_Z)
        part("tyres", both { s -> tyre(p.second, s, 0.06) }) { material = steel }
        part("spokes", both { s -> spokes(p.second, 10, 0.12, s) }) { material = black }
        part("hubs", both { s -> cylinder(0.06, 0.24, 32, axis = Vector3.UNIT_Z).at(0.0, 0.0, 0.79 * s) }) { material = brass }
    }
    for (s in sides) group(if (s > 0) "motion near" else "motion far") {
        part("coupling rod", rod(drivers[2] - drivers[0], 0.13, 0.11).at(drivers[0], driverR, 0.98 * s) +
            cylinder(0.11, 0.09, 32, axis = Vector3.UNIT_Z).at(drivers[1], driverR, 0.98 * s)) {
            material = steel
            movement = Movement { t -> pin(t, s).let { Pose(position = v(it.x, it.y, 0.0), rotation = around(Vector3.UNIT_Z, 0.0)) } }
        }
        part("main rod", rod(mainRod, 0.15, 0.12)) {
            material = steel
            movement = Movement { t ->
                val p = pin(t, s)
                Pose(position = v(crosshead(t, s), driverR, 1.1 * s), rotation = around(Vector3.UNIT_Z, asin(p.y / mainRod) * 180 / PI))
            }
        }
        part("piston", listOf(box(0.34, 0.3, 0.12), cylinder(0.04, 2.2, axis = Vector3.UNIT_X).at(-1.2, 0.0, 0.0), cylinder(0.07, 0.2, 32, axis = Vector3.UNIT_Z)).joined()) {
            material = steel
            movement = Movement { t -> Pose(position = v(crosshead(t, s), driverR, 1.13 * s), rotation = around(Vector3.UNIT_Z, 0.0)) }
        }
        part("guides", listOf(0.18, -0.18).map { box(2.3, 0.055, 0.1).at(-3.0, driverR + it, 1.13 * s) }.joined()) { material = steel }
        part("eccentric rod", rod(eccentric, 0.07, 0.06, 0.04)) {
            material = steel
            movement = Movement { t ->
                val p = pin(t, s, 0.17, PI / 2)
                Pose(position = v(link(t, s), driverR + 0.35, 1.2 * s), rotation = around(Vector3.UNIT_Z, asin((p.y - 0.35) / eccentric) * 180 / PI))
            }
        }
        part("return crank", beam(v(crank, 0.0, 0.0), v(0.0, 0.17, 0.0), 0.07).at(0.0, 0.0, 1.2 * s)
            .rotated(around(Vector3.UNIT_Z, if (s > 0) 0.0 else 90.0)) ) {
            material = steel
            position = v(drivers[1], driverR, 0.0)
            movement = spinning(turns = turns, axis = Vector3.UNIT_Z)
        }
        part("expansion link", plate(band(curve(Vector2(0.0, -0.5), Vector2(0.06, -0.15), Vector2(0.0, 0.25)), width = 0.09), 0.07)) {
            material = steel
            position = v(linkX, linkY, 1.17 * s)
            movement = Movement { t -> Pose(position = Vector3.ZERO, rotation = around(Vector3.UNIT_Z, asin((link(t, s) - linkX) / 0.55) * 180 / PI)) }
        }
        part("valve rod", cylinder(0.03, 3.1, 24, axis = Vector3.UNIT_X).at(linkX - 1.55, linkY - 0.2, 1.12 * s)) {
            material = steel
            movement = Movement { t -> Pose(position = v((link(t, s) - linkX) * 0.4, 0.0, 0.0), rotation = around(Vector3.UNIT_Z, 0.0)) }
        }
    }
    part("cylinders", both { s ->
        listOf(cylinder(0.34, 1.05, 96, axis = Vector3.UNIT_X).at(-4.7, driverR, 1.13 * s), cylinder(0.37, 0.07, 96, axis = Vector3.UNIT_X).at(-4.18, driverR, 1.13 * s), cylinder(0.37, 0.07, 96, axis = Vector3.UNIT_X).at(-5.22, driverR, 1.13 * s),
            cylinder(0.19, 1.25, axis = Vector3.UNIT_X).at(-4.7, linkY - 0.2, 1.08 * s), box(0.95, 0.75, 0.5).at(-4.7, 1.3, 1.05 * s)).joined()
    }) { material = black }
    // --- boiler
    group("boiler") {
        part("barrel", cylinder(boilerR, 7.0, 192, axis = Vector3.UNIT_X).at(-0.4, axisY, 0.0)) { material = green }
        part("bands", listOf(-3.3, -2.0, -0.7, 0.6, 1.9).flatMap { x ->
            listOf(-0.055, 0.055).map { cylinder(boilerR + 0.006, 0.022, 192, axis = Vector3.UNIT_X).at(x + it, axisY, 0.0) }
        }.joined()) { material = brass }
        part("dome", listOf(
            surface(4, 24, thickness = 0.09) { u, w -> round(-1.3 + 1.7 * u, boilerR + 0.05, 112.0 - 44.0 * w) },
            surface(4, 24, thickness = 0.09) { u, w -> round(-1.12 + 1.34 * u, boilerR + 0.12, 105.0 - 30.0 * w) }).joined()) { material = green }
        part("safety valves", listOf(0.13, -0.13).map { z ->
            lathe(Vector2(0.0, 0.0), Vector2(0.09, 0.0), Vector2(0.09, 0.07), Vector2(0.06, 0.09), Vector2(0.06, 0.22), Vector2(0.075, 0.24), Vector2(0.05, 0.29), Vector2(0.0, 0.29), sides = 32)
                .at(2.5, axisY + boilerR - 0.02, z)
        }.joined()) { material = brass }
        part("handrails", both { s ->
            val a = -14.0
            wire(listOf(round(-5.45, 1.09, a, s), round(2.85, 1.09, a, s)), thickness = 0.045)
        }) { material = black }
        part("handrail posts", both { s ->
            List(8) { val x = -5.2 + it * 1.13; wire(listOf(round(x, 0.93, -14.0, s), round(x, 1.09, -14.0, s)), thickness = 0.035) + rivet(round(x, 1.09, -14.0, s), 0.036) }.joined()
        }) { material = steel }
        part("washout plugs", both { s -> listOf(-2.65, -1.35, 1.25).map { rivet(round(it, boilerR, 38.0, s), 0.035) }.joined() }) { material = brass }
    }
    group("smokebox") {
        part("drum", listOf(cylinder(boilerR + 0.03, 1.7, 192, axis = Vector3.UNIT_X).at(-4.75, axisY, 0.0), cylinder(boilerR + 0.05, 0.08, 192, axis = Vector3.UNIT_X).at(-3.94, axisY, 0.0),
            cylinder(boilerR + 0.05, 0.08, 192, axis = Vector3.UNIT_X).at(-5.56, axisY, 0.0)).joined()) { material = black }
        part("rivets", listOf(-3.94, -5.56, -4.35).flatMap { x -> List(56) { rivet(round(x, boilerR + if (x == -4.35) 0.03 else 0.05, it * 360.0 / 56)) } }.joined()) { material = black }
        part("door", sphere(1.0, sides = 128).scaled(v(0.42, boilerR, boilerR)).at(-5.58, axisY, 0.0)) { material = black }
        part("deflectors", both(
            surface(28, 24, thickness = 0.05) { u, w ->
                val x = -4.0 - 2.3 * u
                val flare = max(0.0, (u - 0.3) / 0.7)
                val low = 2.0 + 10.0 * flare; val high = 58.0 - 14.0 * flare
                round(x, 1.05 + 0.34 * flare.pow(1.5), low + (high - low) * w)
            }
        )) { material = black }
        part("deflector stays", both { s ->
            wire(listOf(round(-5.55, 0.95, 25.0, s), round(-6.05, 1.3, 28.0, s)), thickness = 0.03) +
                wire(listOf(round(-4.4, 0.95, 40.0, s), round(-4.4, 1.05, 40.0, s)), thickness = 0.05)
        }) { material = steel }
        part("chimney", lathe(Vector2(0.55, -0.12), Vector2(0.47, 0.02), Vector2(0.37, 0.09), Vector2(0.33, 0.16), Vector2(0.33, 0.33), Vector2(0.42, 0.36), Vector2(0.43, 0.46),
            Vector2(0.39, 0.49), Vector2(0.32, 0.49), Vector2(0.27, 0.3), Vector2(0.27, 0.0), sides = 96).at(-4.75, axisY + boilerR, 0.0)) { material = black }
        part("chimney inside", cylinder(0.28, 0.02).at(-4.75, axisY + boilerR + 0.2, 0.0)) { material = Material(Color(0x050505), roughness = 1.0) }
        fun lamp(at: Vector3, r: Double) = lathe(Vector2(0.0, -0.16), Vector2(r * 0.8, -0.14), Vector2(r, -0.05), Vector2(r, 0.05), Vector2(r * 0.84, 0.05), Vector2(r * 0.8, 0.0), Vector2(0.0, -0.02), sides = 48)
            .rotated(around(Vector3.UNIT_Z, 90.0)).moved(at)
        val low = v(-6.08, axisY, 0.0); val high = v(-5.72, axisY + 1.12, 0.0)
        part("lamps", lamp(low, 0.17) + lamp(high, 0.15)) { material = brass }
        part("lamp glass", sphere(1.0, sides = 48).scaled(v(0.04, 0.138, 0.138)).moved(low + v(-0.01, 0.0, 0.0)) + sphere(1.0, sides = 48).scaled(v(0.04, 0.12, 0.12)).moved(high + v(-0.01, 0.0, 0.0))) {
            material = glow; castsShadow = false
        }
        part("lamp housing", listOf(box(0.34, 0.05, 0.3).at(-5.64, axisY + 0.95, 0.0), box(0.24, 0.3, 0.32).at(-5.56, axisY + 1.12, 0.0),
            box(0.44, 0.04, 0.38).at(-5.64, axisY + 1.3, 0.0), cylinder(0.2, 0.18, axis = Vector3.UNIT_X).at(-5.95, axisY, 0.0)).joined()) { material = black }
        part("door dogs", List(4) { cylinder(0.05, 0.12, 24, axis = Vector3.UNIT_X).moved(v(-5.97, axisY, 0.0) + v(0.0, 0.26 * sin(PI / 4 + it * PI / 2), 0.26 * cos(PI / 4 + it * PI / 2))) }.joined()) { material = steel }
        part("saddle", plate(listOf(Vector2(-0.8, 1.35), Vector2(0.8, 1.35), Vector2(0.62, 1.75), Vector2(0.7, 2.15), Vector2(-0.7, 2.15), Vector2(-0.62, 1.75)), 1.2).alongX().at(-4.75, 0.0, 0.0)) { material = black }
    }
    // --- firebox, with the slanted sides carrying the name
    group("firebox") {
        val half = List(13) { val a = PI / 2 - it * (PI / 2 - 0.12) / 12; Vector2(1.0 * cos(a), axisY + 1.0 * sin(a)) } + listOf(Vector2(1.38, 1.5), Vector2(1.38, 1.35))
        val outline = (half + half.reversed().map { Vector2(-it.x, it.y) }.dropLast(1)).reversed()
        part("casing", plate(outline, 1.28, bevel = 0.02).alongX().at(3.54, 0.0, 0.0)) { material = green }
        part("bands", listOf(3.0, 4.08).map { plate(outline.grown(0.007), 0.024).alongX().at(it, 0.0, 0.0) }.joined()) { material = brass }
        val a = Vector2(0.993, axisY + 0.12); val b = Vector2(1.38, 1.5)
        val tilt = atan2(b.x - a.x, a.y - b.y) * 180 / PI
        /** On the slope, so far down from its upper end. */
        fun Mesh.slanted(s: Double, x: Double, down: Double, out: Double = 0.0): Mesh {
            val d = (b - a).normalized
            val p = a + d * down + Vector2(-d.y, d.x) * out
            return rotated(around(Vector3.UNIT_X, -tilt)).on(s, x, p.y, p.x)
        }
        part("portholes", both { s -> listOf(3.27, 3.81).map { cylinder(0.1, 0.03, axis = Vector3.UNIT_Z).slanted(s, it, 0.42) }.joined() }) { material = Material(Color(0x101214), roughness = 0.08) }
        part("porthole rims", both { s -> listOf(3.27, 3.81).map { torus(0.115, 0.04).rotated(around(Vector3.UNIT_X, 90.0)).slanted(s, it, 0.42) }.joined() }) { material = steel }
        part("name plate", both { s -> plate(rectangle(1.06, 0.25, corner = 0.04), 0.03).slanted(s, 3.54, 1.02, 0.012) }) { material = black }
        part("name", both { s ->
            (text("EMERALD NIGHT", height = 0.088, depth = 0.014) + plate(rectangle(1.03, 0.22, corner = 0.03), 0.014, holes = listOf(rectangle(1.005, 0.195, corner = 0.025))))
                .slanted(s, 3.54, 1.02, 0.03)
        }) { material = Material(Color(0xF4F1E6), roughness = 0.4); castsShadow = false }
    }
    group("cab") {
        fun side(from: Double, to: Double, holes: List<List<Vector2>> = listOf()) =
            both { s -> plate(listOf(Vector2(4.18, from), Vector2(6.35, from), Vector2(6.35, to), Vector2(4.18, to)), 0.05, holes = holes).at(0.0, 0.0, 1.36 * s) }
        fun window(x: Double) = rectangle(0.62, 0.66, corner = 0.06).map { it + Vector2(x, 3.16) }
        part("lower sides", side(1.35, 2.68)) { material = green }
        part("upper sides", side(2.68, 3.66, listOf(window(4.8), window(5.65)))) { material = black }
        part("window frames", both { s -> listOf(4.8, 5.65).map { plate(rectangle(0.68, 0.72, corner = 0.08), 0.03, holes = listOf(rectangle(0.6, 0.64, corner = 0.06))).at(it, 3.16, 1.39 * s) }.joined() }) { material = brass }
        part("waist", both { s -> box(2.17, 0.03, 0.02).at(5.265, 2.68, 1.39 * s) }) { material = brass }
        val arch = arc(Vector2(0.0, 2.05), 2.12, 50.0, 130.0)
        part("front", plate(listOf(Vector2(-1.36, 1.4), Vector2(1.36, 1.4)) + arch, 0.05,
            holes = listOf(-1.0, 1.0).map { s -> rectangle(0.3, 0.42, corner = 0.05).map { it + Vector2(1.13 * s, 3.3) } }).alongX().at(4.2, 0.0, 0.0)) { material = black }
        part("roof", surface(2, 32, thickness = 0.07) { u, w -> val a = (48.0 + 84.0 * w) * PI / 180; v(3.95 + 2.75 * u, 2.05 + 2.16 * sin(a), 2.16 * cos(a)) }) { material = black }
        part("roof ribs", listOf(4.0, 5.2, 6.62).map { x -> surface(1, 32, thickness = 0.09) { u, w -> val a = (48.0 + 84.0 * w) * PI / 180; v(x + 0.05 * u, 2.05 + 2.17 * sin(a), 2.17 * cos(a)) } }.joined()) { material = black }
        part("ventilator", box(0.7, 0.07, 0.8).at(5.35, 4.25, 0.0)) { material = black }
        part("floor", box(2.6, 0.08, 2.66).at(5.4, 1.4, 0.0)) { material = matte }
        part("backhead", plate(circle(0.95), 0.2).alongX().at(4.32, 2.65, 0.0)) { material = matte }
        part("gauges", listOf(-0.45, 0.0, 0.45).map { cylinder(0.12, 0.06, 32, axis = Vector3.UNIT_X).at(4.45, 3.15, it) }.joined() + wire(listOf(v(4.5, 2.7, -0.6), v(4.62, 2.7, 0.0), v(4.5, 2.7, 0.6)), thickness = 0.035)) { material = brass }
        part("fire door", box(0.06, 0.32, 0.45).at(4.45, 2.15, 0.0)) {
            material = Material(Color(0xFF7A2A), roughness = 0.1, emissive = 1.2); castsShadow = false
        }
        part("handrails", both { s -> listOf(4.12, 6.4).map { wire(listOf(v(it, 1.6, 1.42 * s), v(it, 3.0, 1.42 * s)), thickness = 0.035) }.joined() }) { material = steel }
        part("number", both { s -> text("10194", height = 0.26, depth = 0.02).on(s, 5.3, 2.32, 1.392) }) { material = gilt; castsShadow = false }
        part("number shade", both { s -> text("10194", height = 0.26, depth = 0.01).on(s, 5.3 + 0.018 * s, 2.302, 1.388) }) { material = red; castsShadow = false }
        part("steps", both { s -> listOf(box(0.5, 0.04, 0.3).at(6.05, 0.95, 1.25 * s), box(0.5, 0.04, 0.3).at(6.05, 0.55, 1.25 * s), box(0.04, 0.9, 0.24).at(5.8, 0.97, 1.27 * s), box(0.04, 0.9, 0.24).at(6.3, 0.97, 1.27 * s)).joined() }) { material = black }
        part("sill", both { s -> box(3.45, 0.12, 0.1).at(4.63, 1.32, 1.33 * s) }) { material = black }
        part("trailing truck", both { s -> plate(listOf(Vector2(4.2, 0.4), Vector2(5.8, 0.4), Vector2(5.9, 1.0), Vector2(5.5, 1.25), Vector2(4.5, 1.25), Vector2(4.1, 1.0)), 0.06).at(0.0, 0.0, 0.64 * s) }) { material = matte }
    }
    group("frame") {
        part("beams", both { s -> plate(listOf(Vector2(-7.0, 0.85), Vector2(-3.2, 0.7), Vector2(6.4, 0.7), Vector2(6.4, 1.35), Vector2(3.6, 1.35), Vector2(3.2, 1.9), Vector2(-5.4, 1.9), Vector2(-5.9, 1.2), Vector2(-7.0, 1.2)), 0.06).at(0.0, 0.0, 0.58 * s) }) { material = matte }
        part("belly", box(7.4, 0.7, 1.1).at(-0.4, 1.7, 0.0)) { material = matte }
        part("running boards", both { s -> box(8.4, 0.05, 0.75).at(-1.25, 2.1, 1.02 * s) }) { material = black }
        part("board edges", both { s -> box(8.4, 0.09, 0.02).at(-1.25, 2.06, 1.4 * s) }) { material = Material(Color(0x6A3B2C), roughness = 0.35) }
        part("splashers", both { s ->
            // arches above the drivers, as the set has them
            val top = drivers.flatMap { x -> List(17) { val a = -1.0 + it / 8.0; Vector2(x - a * -0.98, 2.12 + 0.36 * sqrt(max(0.0, 1 - a * a * 0.96))) } }
            plate((listOf(Vector2(drivers[0] - 1.0, 2.1)) + top + Vector2(drivers[2] + 1.0, 2.1)).reversed(), 0.3).at(0.0, 0.0, 1.0 * s)
        }) { material = black }
        part("buffer beam", box(0.12, 0.42, 2.6).at(-7.02, 1.03, 0.0) + box(1.3, 0.05, 2.5).at(-6.4, 1.25, 0.0)) { material = black }
        part("beam lining", listOf(box(0.01, 0.012, 2.5).at(-7.085, 1.2, 0.0), box(0.01, 0.012, 2.5).at(-7.085, 0.86, 0.0)).joined()) { material = brass; castsShadow = false }
        part("fenders", both(
            surface(28, 6, thickness = 0.06) { u, w ->
                val z = 0.78 - 0.1 * u + (0.5 - w) * (0.52 - 0.1 * u)
                v(-5.45 - 1.5 * u, 2.05 - 0.75 * max(0.0, sin(u * PI / 2)).pow(1.2), z)
            }
        )) { material = black }
        part("fender lining", both { s ->
            listOf(1.0, -1.0).map { e -> wire(List(29) { val u = 0.03 + 0.94 * it / 28; v(-5.45 - 1.5 * u, 2.088 - 0.75 * max(0.0, sin(u * PI / 2)).pow(1.2), (0.78 - 0.1 * u) * s + e * (0.205 - 0.05 * u)) }, thickness = 0.016) }.joined()
        }) { material = brass; castsShadow = false }
        part("front steps", listOf(box(0.5, 0.16, 0.62).at(-6.1, 1.34, 0.0), box(0.4, 0.3, 0.62).at(-5.75, 1.4, 0.0)).joined()) { material = green }
        part("oil cups", both { s -> lathe(Vector2(0.0, 0.0), Vector2(0.06, 0.0), Vector2(0.06, 0.05), Vector2(0.1, 0.1), Vector2(0.1, 0.17), Vector2(0.0, 0.2), sides = 32).at(-5.62, 2.03, 0.42 * s) }) { material = brass }
        part("buffers", both { s -> cylinder(0.12, 0.3, axis = Vector3.UNIT_X).at(-7.2, 1.03, 0.87 * s) + cylinder(0.16, 0.05, axis = Vector3.UNIT_X).at(-7.09, 1.03, 0.87 * s) }) { material = black }
        part("buffer heads", both { s -> cylinder(0.07, 0.2, axis = Vector3.UNIT_X).at(-7.42, 1.03, 0.87 * s) + sphere(1.0).scaled(v(0.05, 0.23, 0.23)).at(-7.53, 1.03, 0.87 * s) }) { material = steel }
        part("coupling", wire(curve(v(-7.05, 1.0, 0.0), v(-7.3, 1.0, 0.0), v(-7.42, 1.07, 0.0), v(-7.34, 1.14, 0.0)), thickness = 0.07) +
            listOf(0.0, 1.0, 2.0).map { torus(0.075, 0.025).scaled(v(1.0, 1.0, 1.0)).rotated(around(if (it == 1.0) Vector3.UNIT_X else Vector3.UNIT_Z, 90.0)).at(-7.3, 0.9 - 0.13 * it, 0.0) }.joined()) { material = steel }
        part("plough", both(
            surface(6, 8, thickness = 0.04) { u, w -> v(-7.75 + 0.85 * u + 0.28 * w * w, 0.12 + 0.42 * w, 1.3 * u) } +
                beam(v(-7.1, 0.9, 0.5), v(-7.2, 0.4, 0.5), 0.07)
        )) { material = black }
        part("bogie", both { s -> plate(listOf(Vector2(-6.0, 0.35), Vector2(-3.5, 0.35), Vector2(-3.5, 0.62), Vector2(-4.3, 0.78), Vector2(-5.2, 0.78), Vector2(-6.0, 0.62)), 0.06).at(0.0, 0.0, 0.62 * s) }) { material = matte }
    }
    group("tender") {
        part("tank", plate(rectangle(6.5, 2.7, corner = 0.12), 1.75, bevel = 0.02).lying().at(10.25, 2.2, 0.0)) { material = green }
        part("frame", listOf(box(6.7, 0.22, 2.6).at(10.25, 1.2, 0.0), box(6.0, 0.4, 0.9).at(10.25, 0.95, 0.0), box(0.12, 0.42, 2.6).at(13.6, 1.05, 0.0)).joined()) { material = matte }
        part("rivets", both { s -> listOf(1.42, 2.98).flatMap { y -> List(52) { rivet(v(7.15 + it * 6.2 / 51, y, 1.352 * s), 0.014) } }.joined() +
            listOf(8.6, 12.0).flatMap { x -> List(14) { rivet(v(x, 1.5 + it * 0.108, 1.352 * s), 0.014) } }.joined() }) { material = green }
        part("coping", both(surface(2, 12, thickness = 0.05) { u, w -> v(7.05 + 4.3 * u, 3.05 + 0.5 * w, 1.3 - 0.32 * w * w) }) + both { s -> List(7) { box(0.03, 0.04, 0.05).at(7.05 + it * 4.3 / 6, 3.09, 1.32 * s) }.joined() }) { material = black }
        part("bulkheads", listOf(7.08, 11.33).map { plate(listOf(Vector2(-1.3, 3.0), Vector2(1.3, 3.0), Vector2(1.2, 3.35), Vector2(0.98, 3.55), Vector2(-0.98, 3.55), Vector2(-1.2, 3.35)), 0.05).alongX().at(it, 0.0, 0.0) }.joined()) { material = black }
        part("front", box(0.1, 1.9, 2.5).at(6.98, 2.2, 0.0)) { material = black }
        val random = Random(3)
        val coal = List(1100) {
            val x = random.nextDouble(7.2, 11.2); val z = random.nextDouble(-1.0, 1.0)
            val heap = 3.12 + 0.55 * (1 - z * z) * (1 - ((x - 9.1) / 2.6).pow(2))
            sphere(1.0, sides = 6).scaled(v(random.nextDouble(0.07, 0.14), random.nextDouble(0.05, 0.1), random.nextDouble(0.07, 0.13)))
                .rotated(around(v(random.nextDouble(), random.nextDouble(), 1.0), random.nextDouble(0.0, 180.0))).at(x, heap, z)
        }.joined()
        part("coal", coal + box(4.2, 0.2, 2.2).at(9.2, 3.08, 0.0)) { material = Material(Color(0x1B1B1D), roughness = 0.42) }
        part("deck", box(2.0, 0.05, 2.5).at(12.4, 3.1, 0.0) + cylinder(0.55, 1.8, axis = Vector3.UNIT_X).scaled(v(1.0, 0.5, 1.5)).at(12.4, 3.08, 0.0) +
            lathe(Vector2(0.0, 0.0), Vector2(0.27, 0.0), Vector2(0.27, 0.13), Vector2(0.3, 0.14), Vector2(0.3, 0.18), Vector2(0.0, 0.22), sides = 48).at(12.2, 3.34, 0.0)) { material = black }
        part("tail lamp", box(0.2, 0.26, 0.2).at(13.3, 3.25, 0.7)) { material = black }
        part("tail glass", sphere(0.08).at(13.41, 3.27, 0.7)) {
            material = Material(Color(0xE02818), roughness = 0.1, emissive = 1.0)
        }
        part("letters", both { s -> listOf("L", "R", "T", "S").mapIndexed { i, c -> text(c, height = 0.36, depth = 0.02).on(s, 10.25 + (i - 1.5) * 0.95 * s, 2.35, 1.356) }.joined() }) { material = gilt; castsShadow = false }
        part("letter shades", both { s -> listOf("L", "R", "T", "S").mapIndexed { i, c -> text(c, height = 0.36, depth = 0.01).on(s, 10.25 + ((i - 1.5) * 0.95 + 0.025) * s, 2.325, 1.352) }.joined() }) { material = red; castsShadow = false }
        part("handrails", both { s -> listOf(6.98, 13.4).map { wire(listOf(v(it, 1.5, 1.42 * s), v(it, 2.9, 1.42 * s)), thickness = 0.035) }.joined() }) { material = steel }
        for ((b, middle) in listOf(8.65, 11.95).withIndex()) {
            part("bogie${b + 1}", both { s ->
                val o = listOf(Vector2(-1.15, 0.38), Vector2(-0.45, 0.38), Vector2(-0.25, 0.25), Vector2(0.25, 0.25), Vector2(0.45, 0.38), Vector2(1.15, 0.38), Vector2(1.15, 0.66), Vector2(0.4, 0.88), Vector2(-0.4, 0.88), Vector2(-1.15, 0.66))
                (listOf(plate(o, 0.08, holes = listOf(-0.32, 0.0, 0.32).map { x -> rectangle(0.2, 0.26, corner = 0.05).map { it + Vector2(x, 0.56) } }, bevel = 0.01),
                    box(1.1, 0.06, 0.16).at(0.0, 0.93, 0.0)) +
                    listOf(-0.65, 0.65).map { x -> box(0.3, 0.32, 0.16).at(x, 0.5, 0.04) + cylinder(0.1, 0.1, 32, axis = Vector3.UNIT_Z).at(x, 0.5, 0.14) }).joined().on(s, middle, 0.0, 1.0)
            }) { material = black }
            part("springs${b + 1}", both { s -> listOf(-0.32, 0.0, 0.32).flatMap { x -> List(5) { torus(0.055, 0.025, sides = 20).at(middle + x, 0.47 + it * 0.045, 1.0 * s) } }.joined() }) { material = steel }
            for ((i, x) in listOf(middle - 0.65, middle + 0.65).withIndex()) group("wheels${b * 2 + i + 1}") {
                position = v(x, 0.5, 0.0)
                movement = spinning(turns = turns * driverR / 0.5, axis = Vector3.UNIT_Z)
                part("tyres", both { s -> tyre(0.5, s, 0.06) }) { material = steel }
                part("spokes", both { s -> spokes(0.5, 10, 0.12, s) } + cylinder(0.07, 1.6, 32, axis = Vector3.UNIT_Z)) { material = black }
            }
        }
        part("drawbar", box(1.0, 0.12, 0.3).at(6.8, 1.0, 0.0)) { material = matte }
        part("buffers", both { s -> cylinder(0.12, 0.3, axis = Vector3.UNIT_X).at(13.8, 1.03, 0.87 * s) + cylinder(0.07, 0.2, axis = Vector3.UNIT_X).at(14.0, 1.03, 0.87 * s) + sphere(1.0).scaled(v(0.05, 0.23, 0.23)).at(14.12, 1.03, 0.87 * s) }) { material = steel }
    }
    // --- steam, left behind as the engine moves on
    group("steam") {
        val life = 5.0; val count = 34
        val random = Random(11)
        val puff = sphere(radius = 1.15, sides = 32)
        for (i in 0 until count) {
            val phase = i.toDouble() / count
            val dx = random.nextDouble(-0.35, 0.35); val dz = random.nextDouble(-0.5, 0.5); val dy = random.nextDouble(-0.4, 0.5)
            part("puff${i + 1}", puff) {
                position = v(-4.75, axisY + boilerR + 0.2, 0.0)
                castsShadow = false
                material = ShaderMaterial(
                    parameters = mapOf("phase" to phase, "life" to life), variables = listOf("local", "outward"),
                    vertex = steamGrowing, fragment = steam,
                    shading = ShaderMaterial.Shading.UNLIT, blending = ShaderMaterial.Blending.FADE
                )
                movement = Movement { t ->
                    val age = (t / life + phase) % 1.0
                    Pose(position = v(speed * life * age.pow(1.35) * 1.15 + dx * age, 3.9 * age.pow(0.55) + dy * age, dz * age), rotation = around(Vector3.UNIT_Y, 0.0))
                }
            }
        }
    }
}
