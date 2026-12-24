import com.xemantic.phantasia.*
import kotlin.math.*
import org.openrndr.math.*
import org.openrndr.shape.difference
import org.openrndr.shape.union

// A Swiss watch, 1.0 being a centimeter. The dial looks up, 12 o'clock is at -z.
// Outlines are drawn as on the dial, x to 3 o'clock and y to 12 o'clock, and then laid down.

fun v(x: Double, y: Double) = Vector2(x, y)

/** What is cut out of a sheet lying between two heights. */
fun sheet(outline: List<Vector2>, from: Double, to: Double, holes: List<List<Vector2>> = listOf(), bevel: Double = 0.004) =
    plate(outline, to - from, holes, bevel).lying().moved(Vector3(0.0, (from + to) / 2, 0.0))

fun List<Vector2>.at(middle: Vector2) = map { it + middle }

/** From along the x axis to along the direction. */
fun List<Vector2>.towards(degrees: Double) = polar(1.0, degrees).let { ahead -> map { v(ahead.x * it.x - ahead.y * it.y, ahead.y * it.x + ahead.x * it.y) } }

fun disc(radius: Double, from: Double, to: Double) = cylinder(radius, to - from, sides = 48).moved(Vector3(0.0, (from + to) / 2, 0.0))

// ---------------------------------------------------------------- materials

val STEEL = Color(0xE2E4E8); val GOLD = Color(0xFFD98C); val RHODIUM = Color(0xA9AEB8); val BLUED = Color(0x2C4796)

fun polished(color: Color = STEEL, roughness: Double = 0.12) = Material(color, roughness, metallic = 1.0)

val TURNED = 0; val SUNBURST = 1; val STRIPES = 2; val PERLAGE = 3

/** Metal with the grooves of a finish on what looks up, darker the deeper in the case it is. */
fun finished(color: Color, finish: Int, roughness: Double = 0.25) = ShaderMaterial(
    parameters = mapOf("tint" to color, "rough" to roughness, "finish" to finish),
    variables = listOf("local", "right", "front"),
    vertex = """
        void materialVertex(inout MaterialVertexInputs material) {
            mat3 model = mat3(getWorldFromModelMatrix());
            material.local = getPosition();
            material.right = vec4(model[0], 0.0);
            material.front = vec4(model[2], 0.0);
        }
    """,
    fragment = """
        float hash(float x) { return fract(sin(x * 91.17) * 4375.85); }
        void material(inout MaterialInputs material) {
            vec2 p = variable_local.xz;
            vec2 across = vec2(1.0, 0.0);   // the grooves scatter the light in this direction
            float groove = 0.0;
            float lean = 0.0;
            int finish = materialParams.finish;
            if (finish == 0) { across = normalize(p + 1e-5); groove = length(p) * 160.0; }
            if (finish == 1) { across = normalize(vec2(-p.y, p.x) + 1e-5); groove = atan(p.y, p.x) * 220.0; }
            if (finish == 2) {
                across = normalize(vec2(1.0, 0.35));
                float s = dot(p, across) / 0.15;
                lean = (fract(s) - 0.5) * 0.5; groove = s * 40.0;
            }
            if (finish == 3) {
                vec2 best = vec2(1.0, 0.0);
                vec2 cell = floor(p / 0.105);
                for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
                    vec2 c = cell + vec2(float(i), float(j));
                    vec2 o = p / 0.105 - c - vec2(0.5 + 0.5 * mod(c.y, 2.0), 0.5);
                    if (length(o) < 0.72) best = o;
                }
                across = normalize(best + 1e-5); groove = length(best) * 14.0; lean = 0.12 * sin(length(best) * 9.0);
            }
            float flat_ = step(0.97, getWorldGeometricNormalVector().y);   // the edges are polished
            float fine = 1.0 - smoothstep(0.3, 1.2, length(fwidth(p)) * 160.0);
            float scratch = (hash(floor(groove)) - 0.5) * fine;
            vec3 side = normalize(variable_right.xyz * across.x + variable_front.xyz * across.y);
            vec3 n = normalize(getWorldGeometricNormalVector() + side * (lean + 0.10 * scratch) * flat_);
            mat3 toSurface = transpose(getWorldTangentFrame());
            material.normal = toSurface * n;
            prepareMaterial(material);
            material.baseColor.rgb = materialParams.tint;
            material.metallic = 1.0;
            material.roughness = mix(0.12, materialParams.rough, flat_);
            material.anisotropy = -0.8 * flat_;
            material.anisotropyDirection = normalize(toSurface * side);
            material.ambientOcclusion = mix(0.35, 1.0, smoothstep(-0.42, 0.05, getUserWorldPosition().y));
        }
    """
)

// ---------------------------------------------------------------- the going train

/** How many times faster than a real one it goes: the second hand turns once in 2 seconds, the minute hand in 2 minutes. */
val pace = 30.0
/** Turns in a second, clockwise, of what turns once in a minute. */
val second = -pace / 60

class Wheel(val teeth: Int, val radius: Double, val at: Vector2, val turns: Double, val angle: Double = 0.0) {
    /** One turned by this one, its teeth being in the gaps of this one. */
    fun turning(own: Int, direction: Double): Wheel {
        val other = radius * own / teeth
        return Wheel(own, other, at + polar(radius + other, direction), -turns * teeth / own, meshed(angle, teeth, own, direction))
    }
    /** Another one on the same arbor. */
    fun with(teeth: Int, radius: Double) = Wheel(teeth, radius, at, turns)
    val outline get() = cog(teeth, radius).towards(angle)
}

// from the second hand in the middle down to the barrel with the spring
val fourthPinion = Wheel(8, 0.062, Vector2.ZERO, second)
val thirdWheel = fourthPinion.turning(60, 10.0)
val thirdPinion = thirdWheel.with(8, 0.062)
val secondWheel = thirdPinion.turning(64, 115.0)
val secondPinion = secondWheel.with(12, 0.081)
val barrel = secondPinion.turning(84, 180.0)
val fourthWheel = fourthPinion.with(40, 0.36)
val escapePinion = fourthWheel.turning(8, 215.0)

/** The openings between the spokes of a wheel. */
fun openings(count: Int, inner: Double, outer: Double, spoke: Double) = List(count) {
    fun edge(radius: Double, side: Int) = polar(radius, 360.0 * it / count + side * (180.0 / count - spoke / 2 / radius * 180 / PI))
    val [a, b, c, d] = listOf(edge(inner, -1), edge(outer, -1), edge(outer, 1), edge(inner, 1))
    fun bow(radius: Double, from: Vector2, to: Vector2) = List(9) { step -> (from + (to - from) * (step / 8.0)).normalized * radius }
    (listOf(a) + bow(outer, b, c) + bow(inner, d, a).dropLast(1)).rounded(0.012)
}

fun spoked(wheel: Wheel, y: Double) = wheel.radius.let { r ->
    sheet(wheel.outline, y - 0.013, y + 0.013, openings(5, 0.075, r - 1.15 * 2 * r / wheel.teeth - 0.045, 0.036))
}

// ---------------------------------------------------------------- the escapement, at the speed of a real one: 5 ticks in a second

fun tick(seconds: Double) = floor(seconds * 5) + ((seconds * 5).mod(1.0) / 0.2).coerceAtMost(1.0).let { it * it * (3 - 2 * it) }
fun swing(seconds: Double) = 2.4 * sin(seconds * 5 * PI)
fun turned(degrees: Double) = Pose(rotation = around(Vector3.UNIT_Y, degrees))

val balanceAt = v(-0.05, -0.78)
val escapeAt = escapePinion.at
val toBalance = (balanceAt - escapeAt).let { atan2(it.y, it.x) * 180 / PI }
val forkAt = escapeAt + polar(0.26, toBalance)

val escapeWheel = sheet(
    List(15) { tooth -> listOf(0.0 to 0.145, 0.45 to 0.150, 0.80 to 0.198, 0.92 to 0.200, 0.96 to 0.150).map { [share, r] -> polar(r, (tooth + share) * 24) } }.flatten(),
    -0.201, -0.179, openings(4, 0.035, 0.118, 0.026), bevel = 0.003
)
val forkHalf = listOf(
    v(0.270, 0.012), v(0.305, 0.038), v(0.280, 0.046), v(0.235, 0.016), v(0.050, 0.018), v(0.0, 0.040),
    v(-0.050, 0.110), v(-0.080, 0.125), v(-0.100, 0.100), v(-0.055, 0.050), v(-0.040, 0.0)
)
val fork = (forkHalf + forkHalf.dropLast(1).reversed().map { v(it.x, -it.y) }).towards(toBalance)
val pallets = listOf(1.0, -1.0).map { side ->
    sheet(listOf(v(-0.125, 0.092 * side), v(-0.082, 0.075 * side), v(-0.070, 0.100 * side), v(-0.112, 0.118 * side)).towards(toBalance), -0.206, -0.170, bevel = 0.003)
}.joined()
val balanceWheel = sheet(circle(0.35, points = 128), -0.13, -0.08, openings(3, 0.05, 0.305, 0.036)) + List(12) {
    beam(polar(0.34, 30.0 * it + 15).lying(-0.105), polar(0.382, 30.0 * it + 15).lying(-0.105), 0.032)
}.joined()

/** Wound up and unwound by the balance, its outer end being held: the only thing changing its shape, so by a shader. */
val breathing = ShaderMaterial(
    parameters = mapOf("tint" to Color(0x4468C0)),
    vertex = """
        void materialVertex(inout MaterialVertexInputs material) {
            vec3 p = getPosition().xyz;
            float a = 2.4 * sin(materialParams.time * 15.70796) * (1.0 - smoothstep(0.045, 0.235, length(p.xz)));
            mat3 turn = mat3(cos(a), 0.0, -sin(a), 0.0, 1.0, 0.0, sin(a), 0.0, cos(a));
            material.worldPosition.xyz += turn * p - p;
            material.worldNormal = turn * material.worldNormal;
        }
    """,
    fragment = """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            material.baseColor.rgb = materialParams.tint;
            material.metallic = 1.0;
            material.roughness = 0.25;
        }
    """
)

// ---------------------------------------------------------------- bridges, jewels, screws

val bridgeTop = 0.02
/** A curved stripe through the points, x, y and how wide it is there, with a boss and a hole for each jewel. */
fun bridge(jewels: List<Vector2>, vararg path: Vector3): Mesh {
    val line = curve(path.toList())
    val widths = line.map { it.z }
    val stripe = band(line.map { v(it.x, it.y) }) { widths[(it * widths.lastIndex).roundToInt()] }
    val whole = jewels.fold(stripe.shape) { shape, it -> shape.union(circle(0.115).at(it).shape) }
    val drilled = jewels.fold(whole) { shape, it -> shape.difference(circle(0.05).at(it).shape) }
    return plate(drilled, 0.055, bevel = 0.012).lying().moved(Vector3(0.0, bridgeTop - 0.0275, 0.0))
}
fun Vector2.wide(width: Double) = Vector3(x, y, width)

val chaton = lathe(v(0.045, 0.0), v(0.066, 0.0), v(0.066, 0.006), v(0.060, 0.011), v(0.050, 0.011), v(0.045, 0.004), sides = 48)
val ruby = lathe(v(0.012, -0.01), v(0.049, -0.01), v(0.046, 0.006), v(0.036, 0.013), v(0.022, 0.012), v(0.012, 0.004), smooth = true, sides = 48)

/** Its head with a slot. */
fun screw(degrees: Double, radius: Double = 0.05): Mesh {
    val half = arc(Vector2.ZERO, radius, 9.0, 171.0)
    return sheet(half.towards(degrees), 0.0, 0.024, bevel = 0.006) + sheet(half.towards(degrees + 180), 0.0, 0.024, bevel = 0.006) + disc(radius * 0.96, 0.0, 0.010)
}

// ---------------------------------------------------------------- the dial and the hands

val dialTop = 0.085

/** Of 12 hours, or 60 minutes, clockwise from the top. */
fun clock(share: Double) = 90 - 360 * share

/** A bar pointing outwards. */
fun baton(degrees: Double, from: Double, to: Double, width: Double, aside: Double = 0.0) =
    rectangle(to - from, width).at(v((from + to) / 2, aside)).towards(degrees)

/** For each hour, the one at the top being double. */
fun <T> hours(each: (degrees: Double, aside: Double) -> T) = (1..11).map { each(clock(it / 12.0), 0.0) } + listOf(-0.045, 0.045).map { each(90.0, it) }

/** Two slopes meeting in a ridge, as the bevel meets itself in the middle, pointing at 12. */
fun dauphine(length: Double, tail: Double, width: Double, height: Double): Mesh {
    val tip = Vector3(0.0, 0.0, -length); val end = Vector3(0.0, 0.0, tail)
    val left = Vector3(-width / 2, 0.0, 0.0); val right = Vector3(width / 2, 0.0, 0.0); val up = Vector3(0.0, height, 0.0)
    val triangles = listOf(
        listOf(end, up, left), listOf(left, up, tip), listOf(end, right, up), listOf(right, tip, up), listOf(end, left, tip), listOf(end, tip, right)
    )
    return Mesh(triangles.flatten(), triangles.flatMap { [a, b, c] -> List(3) { ((b - a) cross (c - a)).normalized } }, List(triangles.size * 3) { it })
}

/** What the watch shows when the scene starts: 10:08:36. */
val shownMinutes = 10 * 60 + 8.6
fun Mesh.showing(turns: Double) = rotated(around(Vector3.UNIT_Y, -360 * (turns % 1.0)))

// ---------------------------------------------------------------- the case, the crystal and the strap

val lug = sweep(
    rectangle(0.30, 0.30, corner = 0.04),
    curve(listOf(Vector3(0.0, -0.10, 1.55), Vector3(0.0, -0.11, 1.95), Vector3(0.0, -0.24, 2.30), Vector3(0.0, -0.45, 2.52))),
    scale = { v(1.0, 1.45 - 0.75 * it) }
)

/** Nearly nothing but what it reflects. */
val sapphire = ShaderMaterial(
    blending = ShaderMaterial.Blending.TRANSPARENT,
    fragment = """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            material.baseColor = vec4(0.0, 0.0, 0.0, 0.02);
            material.roughness = 0.0;
            material.reflectance = 0.6;
        }
    """
)

/** From the lugs, along the z axis, down to the table. */
class Strap(val length: Double, val pointed: Boolean) {
    val path = List(121) { val t = it / 120.0; val s = (t * length / 1.5).coerceAtMost(1.0); Vector3(0.0, -0.28 - 0.38 * s * s * (3 - 2 * s), 2.13 + length * t) }
    fun narrowed(part: Double): Double {
        val left = (1 - part) * length / 0.7
        return (1 - 0.17 * part) * if (pointed && left < 1) sqrt(1 - (1 - left).pow(2.4)).coerceAtLeast(0.03) else 1.0
    }
    val shape = sweep(rectangle(1.98, 0.17, corner = 0.07), path, scale = { v(narrowed(it), 1.0) })
    /** On its surface, or lower than it. */
    fun on(part: Double, aside: Double, above: Double): Vector3 = path[(part * 120).toInt()].let { at ->
        val next = path[min((part * 120).toInt() + 1, 120)]
        at + (next - at) * (part * 120 % 1.0) + Vector3(aside * 0.99 * narrowed(part), 0.085 + above, 0.0)
    }
    val stitches = (length / 0.11).toInt().let { count ->
        (2..<count - (if (pointed) 7 else 2)).flatMap { listOf(-0.885, 0.885).map { side ->
            beam(on(it.toDouble() / count, side, -0.008), on((it + 0.62) / count, side, -0.008), 0.028)
        } }.joined()
    }
}
val lower = Strap(4.6, pointed = true)
val upper = Strap(3.4, pointed = false)

val leather = ShaderMaterial(
    parameters = mapOf("tint" to Color(0x8A6048)),
    variables = listOf("local"),
    vertex = "void materialVertex(inout MaterialVertexInputs material) { material.local = getPosition(); }",
    fragment = """
        vec2 random2(vec2 p) { return fract(sin(vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)))) * 43758.5453); }
        float grain(vec2 p) {
            vec2 cell = floor(p); float first = 8.0; float next = 8.0;
            for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
                vec2 c = vec2(float(i), float(j));
                float d = length(c + random2(cell + c) - fract(p));
                if (d < first) { next = first; first = d; } else if (d < next) { next = d; }
            }
            return smoothstep(0.0, 0.35, next - first);
        }
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec2 p = variable_local.xz;
            float g = mix(grain(p * 21.0), 1.0, smoothstep(0.02, 0.06, fwidth(p.x)));
            material.baseColor.rgb = materialParams.tint * (0.6 + 0.4 * g) * (1.0 - 0.35 * smoothstep(0.80, 1.0, abs(p.x)));
            material.roughness = mix(0.8, 0.5, g);
        }
    """
)

val table = ShaderMaterial(
    parameters = mapOf("tint" to Color(0x4A4D55), "far" to Color(0x15171B)),
    fragment = """
        vec3 asBackground(vec3 color) {
            float least = min(color.r, min(color.g, color.b));
            return color + (least < 0.04 ? sqrt(least / 6.25) : least + 0.04) - least;
        }
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float near = 1.0 - smoothstep(2.0, 9.5, length(getUserWorldPosition().xz));
            material.baseColor.rgb = materialParams.tint * near;
            material.reflectance = 0.0;
            material.roughness = 0.8;
            material.ambientOcclusion = near;
            material.emissive = vec4(asBackground(materialParams.far) * (1.0 - near), 0.0);
        }
    """
)

scene {
    background = Color(0x15171B)
    camera = Camera(eye = Vector3(0.9, 6.2, 4.4), target = Vector3(0.1, -0.1, 0.1), fieldOfView = 36.0)
    sun = Sun(from = Vector3(-2.5, 5.0, 1.2), color = Color(0xFFF4E4), strength = 0.6)
    surroundings = Surroundings.STUDIO

    part("table", cylinder(radius = 10.0, height = 0.1)) { material = table; position = Vector3(0.0, -0.80, 0.0) }

    group("case") {
        part("body", lathe(
            v(1.70, -0.50), v(1.78, -0.50), v(1.98, -0.40), v(2.02, -0.36), v(2.02, 0.10), v(1.98, 0.14), v(1.76, 0.14), v(1.76, -0.44), v(1.70, -0.44), v(1.70, -0.50), sides = 256
        )) { material = polished(roughness = 0.35) }
        val rounding = arc(v(1.80, 0.19), 0.15, 0.0, 90.0, points = 12)
        part("bezel", lathe(v(1.76, 0.12), v(1.95, 0.12), *rounding.toTypedArray(), v(1.76, 0.33), v(1.76, 0.12), smooth = true, sides = 256)) { material = polished() }
        part("back", disc(1.74, -0.50, -0.44)) { material = polished(roughness = 0.4) }
        val lugs = listOf(-1.17, 1.17).map { lug.moved(Vector3(it, 0.0, 0.0)) }.joined()
        part("lugs", lugs + lugs.rotated(around(Vector3.UNIT_Y, 180.0))) { material = polished(roughness = 0.2) }
    }
    group("crown") {
        position = Vector3(2.02, -0.14, 0.0)
        rotation = around(Vector3.UNIT_Z, -90.0)
        part("tube", disc(0.12, -0.02, 0.12)) { material = polished() }
        part("knob", sheet(cog(36, 0.26), 0.10, 0.36, bevel = 0.004) + lathe(v(0.0, 0.40), v(0.15, 0.395), v(0.22, 0.36), v(0.23, 0.34), smooth = true)) { material = polished() }
    }

    val floor = -0.32
    part("mainplate", lathe(v(0.0, -0.42), v(1.74, -0.42), v(1.74, floor), v(0.0, floor), sides = 256)) { material = finished(Color(0x6E737C), PERLAGE) }

    group("barrel") {
        position = barrel.at.lying()
        movement = spinning(barrel.turns)
        part("teeth", sheet(barrel.outline, -0.295, -0.255)) { material = finished(GOLD, TURNED) }
        part("drum", lathe(
            v(0.0, -0.26), v(0.52, -0.26), v(0.52, -0.182), v(0.512, -0.175), v(0.48, -0.175), v(0.475, -0.182), v(0.12, -0.182), v(0.115, -0.170), v(0.0, -0.170), sides = 128
        )) { material = finished(GOLD, SUNBURST) }
    }
    fun wheels(name: String, big: Wheel, y: Double, small: Wheel, smallY: Double) = group(name) {
        position = big.at.lying()
        movement = spinning(big.turns)
        part("wheel", spoked(big, y)) { material = finished(GOLD, TURNED) }
        part("pinion", sheet(small.outline, smallY - 0.045, smallY + 0.045) + disc(0.03, y - 0.02, y + 0.022) + disc(0.018, floor, 0.0)) { material = polished() }
    }
    wheels("second wheel", secondWheel, -0.135, secondPinion, -0.275)
    wheels("third wheel", thirdWheel, -0.215, thirdPinion, -0.145)
    wheels("fourth wheel", fourthWheel, -0.085, fourthPinion, -0.215)

    group("escape wheel") {
        position = escapeAt.lying()
        movement = Movement { turned(12 * tick(it)) }
        part("wheel", escapeWheel) { material = polished() }
        part("pinion", sheet(escapePinion.outline, -0.135, -0.055) + disc(0.018, floor, 0.0)) { material = polished() }
    }
    group("fork") {
        position = forkAt.lying()
        movement = Movement { turned(7.5 * cos(PI * tick(it))) }
        part("lever", sheet(fork, -0.202, -0.178) + disc(0.022, floor, -0.15)) { material = polished() }
        part("pallets", pallets) { material = Material(Color(0xA80E34), roughness = 0.05) }
    }
    group("balance") {
        position = balanceAt.lying()
        group("oscillator") {
            movement = Movement { turned(swing(it) * 180 / PI) }
            part("wheel", balanceWheel) { material = polished(GOLD, 0.2) }
            part("staff", disc(0.018, floor, 0.0) + disc(0.055, -0.175, -0.155)) { material = polished() }
        }
        val strip = sweep(rectangle(0.0045, 0.024), spiral(0.045, 0.235, turns = 9.0, points = 480), up = Vector3.UNIT_Z)
        part("hairspring", strip.lying().moved(Vector3(0.0, -0.055, 0.0))) { material = breathing }
    }

    group("bridges") {
        val finish = finished(RHODIUM, STRIPES)
        part("barrel bridge", bridge(
            listOf(barrel.at, secondWheel.at), polar(1.5, 152.0).wide(0.42), barrel.at.wide(0.20), secondWheel.at.wide(0.18), polar(1.5, 38.0).wide(0.42)
        )) { material = finish }
        part("center bridge", bridge(
            listOf(thirdWheel.at, Vector2.ZERO, escapeAt), polar(1.5, -4.0).wide(0.40), thirdWheel.at.wide(0.16), Vector2.ZERO.wide(0.14), escapeAt.wide(0.15), polar(1.5, 207.0).wide(0.40)
        )) { material = finish }
        part("balance cock", bridge(listOf(balanceAt), polar(1.5, -52.0).wide(0.55), v(0.42, -0.92).wide(0.22), balanceAt.wide(0.18))) { material = finish }
        val jewelsAt = listOf(barrel.at, secondWheel.at, thirdWheel.at, escapeAt, balanceAt)
        fun List<Vector2>.each(shape: Mesh) = map { shape.moved(it.lying(bridgeTop)) }.joined()
        part("chatons", jewelsAt.each(chaton)) { material = polished(GOLD) }
        part("rubies", jewelsAt.each(ruby)) { material = Material(Color(0xA80E34), roughness = 0.05) }
        val screwsAt = listOf(
            barrel.at * 0.42 + polar(1.5, 152.0) * 0.58, secondWheel.at * 0.42 + polar(1.5, 38.0) * 0.58, thirdWheel.at * 0.45 + polar(1.5, -4.0) * 0.55,
            escapeAt * 0.42 + polar(1.5, 207.0) * 0.58, v(0.36, -0.905), v(0.62, -1.0)
        )
        part("screws", screwsAt.mapIndexed { i, it -> screw(i * 53.0 + 20).moved(it.lying(bridgeTop)) }.joined()) { material = polished(BLUED, 0.2) }
    }

    group("dial") {
        part("plate", lathe(v(1.20, 0.05), v(1.70, 0.05), v(1.70, dialTop), v(1.20, dialTop), v(1.20, 0.05), sides = 256)) { material = finished(Color(0x2F5596), SUNBURST) }
        part("inner ring", lathe(v(1.17, 0.045), v(1.215, 0.045), v(1.215, 0.095), v(1.195, 0.100), v(1.17, 0.080), v(1.17, 0.045), sides = 256)) { material = polished() }
        part("flange", lathe(v(1.645, 0.06), v(1.755, 0.06), v(1.755, 0.325), v(1.735, 0.325), v(1.645, 0.09), v(1.645, 0.06), sides = 256)) { material = polished(Color(0xA8B4CC), 0.35) }
        val print = Material(Color(0xF4F4F0), roughness = 0.6)
        part("minute track", List(60) { sheet(baton(clock(it / 60.0), 1.505, 1.565, if (it % 5 == 0) 0.018 else 0.008), dialTop - 0.01, dialTop + 0.002, bevel = 0.0) }.joined()) {
            material = print; castsShadow = false
        }
        part("lettering", text("SWISS   MADE", height = 0.036, depth = 0.004, around = -1.605).lying().moved(Vector3(0.0, dialTop, 0.0))) { material = print; castsShadow = false }
        part("indices", hours { degrees, aside -> sheet(baton(degrees, 1.25, 1.47, 0.062, aside), dialTop - 0.045, dialTop + 0.045, bevel = 0.018) }.joined()) { material = polished() }
        part("lume", hours { degrees, aside -> sheet(baton(degrees, 1.285, 1.435, 0.016, aside), dialTop + 0.03, dialTop + 0.048, bevel = 0.0) }.joined()) {
            material = Material(Color(0xE4F2DC), roughness = 0.8); castsShadow = false
        }
    }
    group("hands") {
        fun hub(radius: Double, from: Double, to: Double) = lathe(v(0.0, from), v(radius, from), v(radius, to - 0.008), v(radius - 0.008, to), v(0.0, to))
        part("hour", (dauphine(0.98, 0.20, 0.15, 0.030).moved(Vector3(0.0, 0.145, 0.0)) + hub(0.085, 0.0, 0.168)).showing(shownMinutes / 720)) {
            material = polished(roughness = 0.2); movement = spinning(second / 720)
        }
        part("minute", (dauphine(1.46, 0.24, 0.115, 0.028).moved(Vector3(0.0, 0.190, 0.0)) + hub(0.065, 0.16, 0.215)).showing(shownMinutes / 60)) {
            material = polished(roughness = 0.2); movement = spinning(second / 60)
        }
        val needle = sheet(listOf(v(-0.011, -0.36), v(0.011, -0.36), v(0.010, 0.0), v(0.0035, 1.54), v(-0.0035, 1.54), v(-0.010, 0.0)), 0.232, 0.244, bevel = 0.0)
        val weight = sheet(circle(0.062).at(v(0.0, -0.40)), 0.230, 0.246, listOf(circle(0.040).at(v(0.0, -0.40))))
        part("second", (needle + weight + hub(0.042, 0.20, 0.258)).showing(shownMinutes)) { material = Material(Color(0xE0402A), roughness = 0.2); movement = spinning(second) }
        part("cap", hub(0.022, 0.25, 0.268)) { material = polished() }
    }

    group("strap") {
        val back = around(Vector3.UNIT_Y, 180.0)
        part("leather", lower.shape + upper.shape.rotated(back)) { material = leather }
        part("stitches", lower.stitches + upper.stitches.rotated(back)) { material = Material(Color(0xEFE3C8), roughness = 0.9); castsShadow = false }
        part("holes", List(6) { cylinder(0.05, 0.02).moved(lower.on(0.52 + it * 0.055, 0.0, -0.006)) }.joined()) { material = Material(Color(0x120B07), roughness = 1.0); castsShadow = false }
        val bar = cylinder(0.045, 2.1).rotated(around(Vector3.UNIT_Z, 90.0))
        part("spring bars", listOf(-2.20, 2.20).map { bar.moved(Vector3(0.0, -0.28, it)) }.joined()) { material = polished() }
    }
    group("buckle") {
        position = Vector3(0.0, -0.66, -5.62)
        part("frame", sheet(rectangle(2.05, 0.80, corner = 0.2), -0.06, 0.07, listOf(rectangle(1.76, 0.54, corner = 0.09)), bevel = 0.025)) { material = polished() }
        part("pin", wire(listOf(Vector3(0.0, 0.05, 0.30), Vector3(0.0, 0.10, -0.38)), thickness = 0.08)) { material = polished() }
    }
    part("crystal", lathe(
        *List(13) { val r = 1.74 * it / 12; v(r, 0.445 - 0.1 * (r / 1.74).pow(2)) }.toTypedArray(), v(1.748, 0.335), v(1.752, 0.31), smooth = true, sides = 256
    )) { material = sapphire }
}
