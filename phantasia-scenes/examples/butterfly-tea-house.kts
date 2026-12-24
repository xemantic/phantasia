import com.xemantic.phantasia.*
import kotlin.math.*
import kotlin.random.Random
import org.openrndr.math.*

val rnd = Random(7)
fun r(a: Double, b: Double) = rnd.nextDouble(a, b)
fun v(x: Double, y: Double, z: Double) = Vector3(x, y, z)

val sky = Color(0xEADFCB)
val sunFrom = v(-4.0, 4.6, 5.0)
val water = -0.15

// ---------------------------------------------------------------- shapes

/** Flat triangles, each turned to face the side its hint points at. */
class Facets {
    val points = mutableListOf<Vector3>()
    val normals = mutableListOf<Vector3>()
    fun tri(a: Vector3, b: Vector3, c: Vector3, hint: Vector3) {
        val n = (b - a) cross (c - a)
        if (n.length < 1e-9) return
        val up = (n dot hint) >= 0
        points += if (up) listOf(a, b, c) else listOf(a, c, b)
        val m = n.normalized * (if (up) 1.0 else -1.0)
        repeat(3) { normals += m }
    }
    fun quad(a: Vector3, b: Vector3, c: Vector3, d: Vector3, hint: Vector3) {
        tri(a, b, c, hint); tri(a, c, d, hint)
    }
    fun mesh() = Mesh(points, normals, points.indices.toList())
}

/** Leaves scattered in a flattened ball, lit as if they were its surface, seen from both sides. */
fun leaves(center: Vector3, size: Vector3, count: Int, leaf: Double, upright: Double = 0.0): Mesh {
    val points = mutableListOf<Vector3>()
    val normals = mutableListOf<Vector3>()
    val indices = mutableListOf<Int>()
    repeat(count) {
        val z = r(-1.0, 1.0); val a = r(0.0, 2 * PI); val s = sqrt(1 - z * z)
        val out = v(cos(a) * s, z, sin(a) * s)
        val k = r(0.55, 1.0)
        val at = center + v(out.x * size.x, out.y * size.y, out.z * size.z) * k
        val along = (v(r(-1.0, 1.0), r(-0.6, 0.6), r(-1.0, 1.0)) + Vector3.UNIT_Y * upright).normalized
        val side = (along cross v(r(-1.0, 1.0), r(-1.0, 1.0), r(-1.0, 1.01))).normalized
        val l = leaf * r(0.7, 1.3)
        val n = (out + Vector3.UNIT_Y * 0.5).normalized
        val i = points.size
        val w = if (upright > 0) 0.14 else 0.4
        points += listOf(at - along * l, at + side * (l * w), at + along * l, at - side * (l * w))
        repeat(4) { normals += n }
        indices += listOf(i, i + 1, i + 2, i, i + 2, i + 3)
    }
    return Mesh(points, normals, indices)
}

fun rock(at: Vector3, size: Vector3): Mesh {
    val f = Facets()
    val rows = 7; val columns = 11
    val p = List(rows + 1) { i -> List(columns) { j ->
        val down = PI * i / rows; val a = 2 * PI * (j + 0.5 * (i % 2)) / columns
        val k = if (i == 0 || i == rows) 1.0 else r(0.82, 1.12)
        at + v(sin(down) * cos(a) * size.x, cos(down) * size.y, sin(down) * sin(a) * size.z) * k
    } }
    for (i in 0 until rows) for (j in 0 until columns) {
        val a = p[i][j]; val b = p[i][(j + 1) % columns]; val c = p[i + 1][(j + 1) % columns]; val d = p[i + 1][j]
        f.quad(a, b, c, d, a + b + c + d - at * 4.0)
    }
    return f.mesh()
}

/** A round branch through the points, getting thinner. */
fun branch(points: List<Vector3>, from: Double, to: Double): Mesh {
    val f = Facets(); val sides = 9
    val rings = points.mapIndexed { i, p ->
        val d = (points[min(i + 1, points.lastIndex)] - points[max(i - 1, 0)]).normalized
        val u = (d cross v(0.3, 0.1, 0.95)).normalized; val w = u cross d
        val k = from + (to - from) * i / points.lastIndex
        List(sides) { val a = 2 * PI * it / sides; p + (u * cos(a) + w * sin(a)) * k }
    }
    for (i in 0 until rings.lastIndex) for (j in 0 until sides) {
        val k = (j + 1) % sides
        val mid = (rings[i][j] + rings[i][k] + rings[i + 1][k] + rings[i + 1][j]) * 0.25
        f.quad(rings[i][j], rings[i][k], rings[i + 1][k], rings[i + 1][j], mid - (points[i] + points[i + 1]) * 0.5)
    }
    return f.mesh()
}

// ---------------------------------------------------------------- materials

val noise = """
    float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
    float noise(vec2 p) {
        vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
        return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
    }
    float cloud(vec2 p) { return noise(p) * 0.55 + noise(p * 2.7) * 0.3 + noise(p * 6.3) * 0.15; }
    vec3 asBackground(vec3 color) {
        float least = min(color.r, min(color.g, color.b));
        return color + (least < 0.04 ? sqrt(least / 6.25) : least + 0.04) - least;
    }
"""
val local = "void materialVertex(inout MaterialVertexInputs material) { material.local = getPosition(); }"

fun leafy(color: Color, other: Color) = ShaderMaterial(
    parameters = mapOf("tint" to color, "other" to other), variables = listOf("local"), doubleSided = true,
    vertex = """
        void materialVertex(inout MaterialVertexInputs material) {
            vec3 p = getPosition().xyz; float t = materialParams.time;
            material.local = getPosition();
            material.worldPosition.xyz += 0.012 * p.y * vec3(sin(t * 1.3 + p.x * 1.5), 0.3 * sin(t * 2.1 + p.z * 3.0), cos(t * 1.1 + p.z * 1.5));
        }
    """,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec3 p = variable_local.xyz;
            material.baseColor.rgb = mix(materialParams.tint, materialParams.other, smoothstep(0.25, 0.75, noise(p.xz * 5.0 + p.y * 4.0)));
            material.emissive = vec4(material.baseColor.rgb * 0.12, 0.0);
            material.roughness = 0.9;
        }
    """
)

fun glowing(color: Color, much: Double) = ShaderMaterial(
    parameters = mapOf("tint" to color, "much" to much),
    fragment = """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            material.baseColor.rgb = materialParams.tint;
            material.emissive = vec4(materialParams.tint * materialParams.much, 0.0);
            material.roughness = 0.95;
        }
    """
)

/** What is seen in the pond: a copy below the water, which no light of the scene reaches, so it has its own. */
fun mirrored(color: Color, glow: Double) = ShaderMaterial(
    parameters = mapOf("tint" to color, "sun" to sunFrom.normalized, "glow" to glow),
    shading = ShaderMaterial.Shading.UNLIT, doubleSided = true,
    vertex = """
        void materialVertex(inout MaterialVertexInputs material) {
            float t = materialParams.time; float y = getPosition().y;
            material.worldPosition.x += 0.025 * sin(y * 7.0 + t * 1.6);
        }
    """,
    fragment = """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec3 p = getUserWorldPosition();
            vec3 n = normalize(cross(dFdx(p), dFdy(p)));
            n.y = -n.y;
            float light = 0.4 + 0.5 * max(dot(n, materialParams.sun), 0.0) + materialParams.glow;
            material.baseColor.rgb = materialParams.tint * light;
        }
    """
)

val wood = Color(0x94785F); val darkWood = Color(0x6E5A4A); val plaster = Color(0xEDE2CC); val paper = Color(0xFFEBC8)
val stone = Color(0xB4B2AA); val bark = Color(0x85766A); val thatch = Color(0xA8987F); val bamboo = Color(0xB5BC82)

// ---------------------------------------------------------------- what the scene is made of

class Thing(val name: String, val shape: Mesh, val material: Material, val reflected: Color?, val glow: Double)
val things = mutableListOf<Thing>()
fun add(name: String, shape: Mesh, color: Color, roughness: Double = 0.85, material: Material? = null, reflect: Boolean = true, glow: Double = 0.0) {
    things += Thing(name, shape, material ?: Material(color, roughness), if (reflect) color else null, glow)
}

// the pond and the ground around it, in rings
val pond = v(0.6, 0.0, 4.7)
fun shore(a: Double): Double {
    val e = 1 / sqrt((cos(a) / 4.5).pow(2) + (sin(a) / 2.6).pow(2))
    return e * (1 + 0.06 * sin(3 * a + 1) + 0.035 * sin(5 * a + 0.5))
}
fun atShore(a: Double, p: Double, y: Double) = v(pond.x + cos(a) * shore(a) * p, y, pond.z + sin(a) * shore(a) * p)
fun smooth(a: Double, b: Double, x: Double) = ((x - a) / (b - a)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

fun land(x: Double, z: Double, p: Double): Double {
    val away = max(abs(x) - 3.2, max(-z - 2.6, z - 4.0)).coerceAtLeast(0.0)
    val hills = smooth(0.0, 6.0, away) * smooth(1.05, 1.8, p) * (0.35 + 0.3 * sin(x * 0.45 + 1) * cos(z * 0.4))
    return hills + (-0.3 + 0.3 * smooth(0.97, 1.07, p)) // no bottom of the pond, as it would hide the reflection
}
val rings = listOf(0.97, 0.985, 1.0, 1.015, 1.03, 1.05, 1.07, 1.1) + List(56) { 1.1 + 0.05 * it + 0.0032 * it * it }
val ground = run {
    val n = 180
    val points = rings.flatMap { p -> List(n) { j ->
        val q = atShore(2 * PI * j / n, p, 0.0); v(q.x, land(q.x, q.z, p), q.z)
    } }
    val indices = (0 until rings.lastIndex).flatMap { i -> (0 until n).flatMap { j ->
        val k = (j + 1) % n
        listOf(i * n + j, i * n + k, (i + 1) * n + k, i * n + j, (i + 1) * n + k, (i + 1) * n + j)
    } }
    val sums = MutableList(points.size) { Vector3.ZERO }
    for (t in indices.indices step 3) {
        val (a, b, c) = Triple(indices[t], indices[t + 1], indices[t + 2])
        val m = (points[b] - points[a]) cross (points[c] - points[a])
        for (i in listOf(a, b, c)) sums[i] = sums[i] + m
    }
    val down = sums[20 * n].y < 0
    Mesh(points, sums.map { (if (down) -it else it).normalized },
        if (down) indices.chunked(3).flatMap { listOf(it[0], it[2], it[1]) } else indices)
}

// the roof: a hipped skirt with a gable on top, its slopes getting steeper upwards and the corners lifted
val eave = 2.5; val w = 2.7; val d = 2.4; val gable = 1.5; val rise = 1.65; val cell = 0.1
fun slope(t: Double) = rise * (0.5 * t + 0.5 * t * t)
fun roofAt(x: Double, z: Double, inner: Boolean): Double {
    val front = d - abs(z); val side = w - abs(x)
    val k = if (inner) front else min(front, side)
    return eave + slope(k / d) + 0.22 * (abs(x) / w).pow(5) * (abs(z) / d).pow(5)
}
val roofMiddle = 0.25
val roof = run {
    val f = Facets(); val nx = (w / cell).roundToInt(); val nz = (d / cell).roundToInt()
    for (sx in listOf(-1.0, 1.0)) for (sz in listOf(-1.0, 1.0)) for (i in 0 until nx) for (j in 0 until nz) {
        // counted from the corner, so that the diagonals follow the hip
        val x0 = w - i * cell; val x1 = x0 - cell; val z0 = d - j * cell; val z1 = z0 - cell
        val inner = (x0 + x1) / 2 < gable
        fun p(x: Double, z: Double, drop: Double = 0.0) = v(sx * x, roofAt(x, z, inner) - drop, sz * z + roofMiddle)
        f.quad(p(x0, z0), p(x1, z0), p(x1, z1), p(x0, z1), Vector3.UNIT_Y)
        val t = 0.17
        f.quad(p(x0, z0, t), p(x1, z0, t), p(x1, z1, t), p(x0, z1, t), -Vector3.UNIT_Y)
        if (i == 0) f.quad(p(x0, z0), p(x0, z1), p(x0, z1, t), p(x0, z0, t), v(sx, 0.0, 0.0))
        if (j == 0) f.quad(p(x0, z0), p(x1, z0), p(x1, z0, t), p(x0, z0, t), v(0.0, 0.0, sz))
    }
    f.mesh()
}
val gables = run {
    val f = Facets(); val n = (d / cell).roundToInt()
    for (sx in listOf(-1.0, 1.0)) for (j in -n until n) {
        fun p(z: Double, inner: Boolean) = v(sx * (gable - 0.01), roofAt(gable, z, inner) - 0.02, z + roofMiddle)
        val a = j * cell; val b = a + cell
        f.quad(p(a, false), p(b, false), p(b, true), p(a, true), v(sx, 0.0, 0.0))
    }
    f.mesh()
}
val thatched = ShaderMaterial(
    parameters = mapOf("tint" to thatch, "dark" to Color(0x6F6455), "moss" to Color(0x8E9468)), variables = listOf("local"), vertex = local,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec3 p = variable_local.xyz; p.z -= 0.25;
            float front = 2.4 - abs(p.z); float side = 2.7 - abs(p.x);
            bool onSide = side < front && abs(p.x) > 1.5;
            float k = onSide ? side : front; float along = onSide ? p.z : p.x;
            float straw = noise(vec2(along * 70.0, k * 5.0));
            float course = smoothstep(0.0, 0.35, fract(k / 0.24 + 0.08 * noise(vec2(along * 9.0, 1.0))));
            vec3 c = mix(materialParams.dark, materialParams.tint, 0.35 + 0.65 * straw);
            c *= mix(0.72, 1.0, course);
            material.baseColor.rgb = mix(c, materialParams.moss, 0.6 * smoothstep(0.5, 0.75, cloud(p.xz * 1.3 + 4.0)));
            material.roughness = 1.0;
        }
    """
)
add("house/roof", roof, thatch, material = thatched)
add("house/gables", gables, plaster)
add("house/ridge", (cylinder(0.13, 3.3).rotated(around(Vector3.UNIT_Z, 90.0)).moved(v(0.0, eave + rise + 0.06, roofMiddle))) +
    List(7) { box(0.1, 0.1, 0.75).moved(v(-1.35 + 0.45 * it, eave + rise + 0.19, roofMiddle)) }.joined(), darkWood)
add("house/bargeboards", listOf(-1.0, 1.0).flatMap { sx -> listOf(-1.0, 1.0).flatMap { sz -> List(6) { i ->
    fun p(k: Int) = (1.25 * k / 6).let { z -> v(sx * (gable + 0.03), roofAt(gable, z, true) + 0.0, sz * z + roofMiddle) }
    beam(p(i), p(i + 1), 0.09)
} } }.joined(), darkWood)
add("house/rafters", List(23) { val x = -2.42 + 0.22 * it
    listOf(-1.0, 1.0).map { s -> beam(v(x, eave + 0.12, s * 1.35 + (if (s > 0) 0.05 else 0.0)), v(x, eave - 0.2, s * 2.25 + roofMiddle), 0.05) }.joined()
}.joined(), wood)

val floor = 0.5
add("house/floor", List(20) { box(0.185, 0.06, 1.06).moved(v(-1.9 + 0.2 * it, floor - 0.03, 1.95)) }.joined() +
    box(3.7, 0.14, 2.9).moved(v(0.0, floor - 0.1, 0.0)) +
    box(3.5, 0.08, 0.16).moved(v(0.0, floor - 0.02, 1.38)) +
    box(4.0, 0.12, 0.08).moved(v(0.0, floor - 0.12, 2.42)), wood)
add("house/tatami", listOf(-0.87, 0.87).flatMap { x -> listOf(-0.9, 0.0, 0.9).map { z ->
    box(1.7, 0.04, 0.87).moved(v(x, floor + 0.01, z)) } }.joined(), Color(0xD2CB98))
add("house/tatami-borders", listOf(-1.33, -0.47, 0.43, 1.33).map { z -> box(3.4, 0.045, 0.04).moved(v(0.0, floor + 0.012, z)) }.joined(), Color(0x5C6650))
val posts = listOf(-1.75, 1.75).flatMap { x -> listOf(-1.4, 1.4).map { z -> v(x, 0.0, z) } }
add("house/posts", (posts.map { beam(v(it.x, 0.0, it.z), v(it.x, 2.75, it.z), 0.12) } +
    listOf(-1.75, -0.6, 0.6, 1.75).map { x -> beam(v(x, -0.6, 2.4), v(x, floor - 0.05, 2.4), 0.11) } +
    listOf(-1.75, 1.75).map { x -> beam(v(x, floor - 0.05, 2.4), v(x, 2.5, 2.4), 0.1) } +
    listOf(-1.4, 1.4, 2.4).map { z -> beam(v(-1.95, 2.42, z), v(1.95, 2.42, z), 0.11) } +
    listOf(-1.75, 1.75).map { x -> beam(v(x, 2.42, -1.5), v(x, 2.42, 2.5), 0.1) }).joined(), darkWood)
add("house/walls", box(3.4, 2.25, 0.07).moved(v(0.0, 1.5, -1.4)) +
    box(0.07, 2.25, 2.7).moved(v(-1.75, 1.5, 0.0)) + box(0.07, 2.25, 2.7).moved(v(1.75, 1.5, 0.0)) +
    box(3.4, 0.2, 0.05).moved(v(0.0, 2.36, 1.4)), plaster, 0.95)
add("house/wall-timbers", listOf(-1.79, 1.79).flatMap { x -> listOf(0.55, 2.3).map { y -> beam(v(x, y, -1.4), v(x, y, 1.4), 0.07) } }.joined() +
    beam(v(-1.75, 2.26, 1.4), v(1.75, 2.26, 1.4), 0.07), darkWood)

// sliding screens, the two in the middle being open
val screens = listOf(v(-1.28, 0.0, 1.38), v(1.28, 0.0, 1.38), v(-1.1, 0.0, 1.32), v(1.1, 0.0, 1.32))
add("house/screens", screens.map { box(0.84, 1.68, 0.012).moved(it + v(0.0, 1.38, 0.0)) }.joined(), paper, material = glowing(paper, 0.35), glow = 0.35)
add("house/screen-frames", screens.map { s ->
    (listOf(-0.42, 0.42).map { x -> box(0.035, 1.7, 0.035).moved(v(x, 1.38, 0.0)) } +
        listOf(-0.21, 0.0, 0.21).map { x -> box(0.014, 1.7, 0.024).moved(v(x, 1.38, 0.0)) } +
        List(8) { box(0.84, 0.014, 0.024).moved(v(0.0, 0.8 + 0.2 * it, 0.0)) } +
        box(0.84, 0.2, 0.03).moved(v(0.0, 0.64, 0.0))).joined().moved(s)
}.joined(), darkWood)

// the round window, its lattice being a Penrose tiling: five-fold, and never repeating however far it is continued
fun penrose(radius: Double, rounds: Int): List<Pair<Vector2, Vector2>> {
    val golden = (1 + sqrt(5.0)) / 2
    class Half(val thin: Boolean, val a: Vector2, val b: Vector2, val c: Vector2)
    fun ray(i: Int) = Vector2(cos(PI * i / 10), sin(PI * i / 10)) * (radius * 1.25)
    var halves = List(10) { i ->
        val b = ray(2 * i - 1); val c = ray(2 * i + 1)
        if (i % 2 == 0) Half(true, Vector2.ZERO, c, b) else Half(true, Vector2.ZERO, b, c)
    }
    repeat(rounds) { halves = halves.flatMap { h ->
        if (h.thin) {
            val p = h.a + (h.b - h.a) / golden
            listOf(Half(true, h.c, p, h.b), Half(false, p, h.c, h.a))
        } else {
            val q = h.b + (h.a - h.b) / golden; val o = h.b + (h.c - h.b) / golden
            listOf(Half(false, o, h.c, h.a), Half(false, q, o, h.b), Half(true, o, q, h.a))
        }
    } }
    // the third side of each half is inside of a rhomb, so it is not drawn
    return halves.flatMap { listOf(it.a to it.b, it.a to it.c) }
        .distinctBy { [a, b] -> val m = (a + b) * 0.5; (m.x * 1e4).roundToInt() to (m.y * 1e4).roundToInt() }
        .mapNotNull { [a, b] -> // cut by the frame
            val [i, o] = if (a.length < b.length) a to b else b to a
            if (i.length >= radius) null else if (o.length <= radius) i to o else {
                var low = 0.0; var high = 1.0
                repeat(30) { val m = (low + high) / 2; if ((i + (o - i) * m).length < radius) low = m else high = m }
                i to i + (o - i) * low
            }
        }
}
val turned = around(Vector3.UNIT_Z, 90.0)
add("house/round-window", cylinder(0.55, 0.02).rotated(turned).moved(v(1.785, 1.5, 0.1)), paper, material = glowing(paper, 0.55), glow = 0.4)
add("house/round-window-frame", torus(0.56, 0.07).rotated(turned).moved(v(1.79, 1.5, 0.1)) +
    penrose(radius = 0.55, rounds = 4).map { [a, b] -> beam(v(1.8, 1.5 + a.y, 0.1 + a.x), v(1.8, 1.5 + b.y, 0.1 + b.x), 0.013) }.joined(), darkWood)

// inside
add("inside/scroll", box(0.5, 1.1, 0.01).moved(v(0.0, 1.55, -1.34)), Color(0xF7F1E2))
add("inside/scroll-edges", listOf(0.98, 2.12).map { y -> box(0.58, 0.05, 0.03).moved(v(0.0, y, -1.33)) }.joined() + 
    sphere(0.09).scaled(v(1.0, 1.0, 0.05)).moved(v(0.018, 1.698, -1.332)), Color(0xA04838))

/**
 * The painting is a chemical reaction (Gray and Scott): two substances spreading and eating each other,
 * started at the sun, the feed changing from the top to the bottom. The amount of ink goes into the depth of a mesh,
 * a fraction of a millimeter, where the shader reads it back, as if it was a texture.
 */
fun react(nx: Int, ny: Int, a: DoubleArray, b: DoubleArray, a2: DoubleArray, b2: DoubleArray) { // on its own, as the JVM never compiles the huge body of a script
    for (y in 1 until ny - 1) {
        val h = y.toDouble() / ny
        val feed = 0.030 + 0.025 * (1 - h); val kill = 0.0605 + 0.0015 * (1 - h)
        for (x in 1 until nx - 1) {
            val i = y * nx + x
            val margin = if (min(min(x, nx - 1 - x), min(y, ny - 1 - y)) < 9) 0.03 else 0.0 // left empty
            val u = a[i]; val w = b[i]; val eaten = u * w * w
            val la = 0.2 * (a[i - 1] + a[i + 1] + a[i - nx] + a[i + nx]) + 0.05 * (a[i - nx - 1] + a[i - nx + 1] + a[i + nx - 1] + a[i + nx + 1]) - u
            val lb = 0.2 * (b[i - 1] + b[i + 1] + b[i - nx] + b[i + nx]) + 0.05 * (b[i - nx - 1] + b[i - nx + 1] + b[i + nx - 1] + b[i + nx + 1]) - w
            a2[i] = u + 0.5 * la - eaten + feed * (1 - u)
            b2[i] = w + 0.25 * lb + eaten - (kill + margin + feed) * w
        }
    }
}
val painting = run {
    val nx = 130; val ny = 290; val size = nx * ny
    var a = DoubleArray(size) { 1.0 }; var b = DoubleArray(size)
    var a2 = a.copyOf(); var b2 = b.copyOf()
    for (y in 0 until ny) for (x in 0 until nx) {
        val q = hypot(x - 70.0, y - 185.0)
        if (q < 32 && q > 27) b[y * nx + x] = 0.5 + r(-0.1, 0.1)
    }
    repeat(14000) {
        react(nx, ny, a, b, a2, b2)
        val t = a; a = a2; a2 = t; val s = b; b = b2; b2 = s
    }
    val points = List(size) { i -> v(-0.235 + 0.47 * (i % nx) / (nx - 1), 1.02 + 1.06 * (i / nx) / (ny - 1), 0.002 * b[i]) }
    Mesh(points, List(size) { Vector3.UNIT_Z }, (0 until ny - 1).flatMap { y -> (0 until nx - 1).flatMap { x ->
        val i = y * nx + x; listOf(i, i + 1, i + nx + 1, i, i + nx + 1, i + nx)
    } })
}
val ink = ShaderMaterial(
    parameters = mapOf("paper" to Color(0xF7F1E2), "ink" to Color(0x2B2A33)), variables = listOf("local"), vertex = local,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec3 p = variable_local.xyz;
            float much = smoothstep(0.17, 0.24, (p.z + 1.3345) / 0.002);
            much *= 0.45 + 0.55 * smoothstep(0.25, 0.7, cloud(p.xy * 9.0));
            vec3 c = mix(materialParams.paper, materialParams.ink, much);
            material.baseColor.rgb = c;
            material.emissive = vec4(c * 0.35, 0.0);
            material.roughness = 1.0;
        }
    """
)
add("inside/painting", painting.moved(v(0.0, 0.0, -1.3345)), Color(0xF7F1E2), material = ink, reflect = false)
add("inside/table", box(0.95, 0.05, 0.6).moved(v(0.0, floor + 0.3, 0.1)) +
    listOf(-0.4, 0.4).flatMap { x -> listOf(-0.23, 0.23).map { z -> box(0.05, 0.27, 0.05).moved(v(x, floor + 0.155, 0.1 + z)) } }.joined(), Color(0x8A5A42), 0.35)
val bowl = lathe(Vector2(0.0, 0.0), Vector2(0.03, 0.0), Vector2(0.055, 0.03), Vector2(0.06, 0.075), Vector2(0.053, 0.075), Vector2(0.045, 0.03), Vector2(0.0, 0.015), smooth = true)
add("inside/tea-bowls", bowl.moved(v(-0.25, floor + 0.326, 0.2)) + bowl.moved(v(0.28, floor + 0.326, 0.05)), Color(0x7C9C98), 0.3)
add("inside/teapot", sphere(0.095).scaled(v(1.0, 0.8, 1.0)).moved(v(0.02, floor + 0.4, 0.08)) + sphere(0.018).moved(v(0.02, floor + 0.485, 0.08)) +
    beam(v(0.1, floor + 0.39, 0.08), v(0.17, floor + 0.46, 0.08), 0.022) +
    torus(0.075, 0.012).rotated(around(Vector3.UNIT_X, 90.0)).moved(v(0.02, floor + 0.49, 0.08)), Color(0x55555A), 0.4)
add("inside/cushions", listOf(-0.85, 0.85).map { x -> sphere(0.3).scaled(v(1.0, 0.16, 1.0)).moved(v(x, floor + 0.07, 0.1)) }.joined(), Color(0x8C4A52), 0.95)

// ---------------------------------------------------------------- the garden

add("garden/step", box(0.9, 0.22, 0.42).moved(v(-2.45, 0.11, 1.55)), stone, 0.95)
add("garden/stepping-stones", List(8) { i ->
    val x = -3.0 - 0.62 * i; val z = 1.6 - 0.9 * sin(i * 0.5) + 0.12 * (i % 2)
    rock(v(x, 0.0 + 0.012 * i, z), v(r(0.26, 0.33), 0.07, r(0.22, 0.3)))
}.joined(), stone, 0.95)

val shoreRocks = List(46) { i ->
    val a = 2 * PI * (i + r(-0.3, 0.3)) / 46
    val big = if (rnd.nextDouble() < 0.25) 1.7 else 1.0
    val s = r(0.13, 0.24) * big
    a to rock(atShore(a, 1.01, -0.1), v(s * r(1.0, 1.4), s * r(0.6, 0.9), s))
}.filter { [a, _] ->
    val q = atShore(a, 1.0, 0.0)
    !(q.z < 3.0 && abs(q.x) < 2.0) && !(abs(q.x + 2.5) < 0.6)
}
add("garden/shore-rocks", shoreRocks.map { it.second }.joined(), Color(0xA8A69E), 0.95)
add("garden/big-rocks", rock(v(3.6, 0.1, 1.7), v(0.55, 0.5, 0.42)) + rock(v(4.25, 0.05, 2.05), v(0.35, 0.28, 0.3)) +
    rock(v(-4.7, 0.15, 3.0), v(0.5, 0.42, 0.4)), Color(0x9E9C96), 0.95)

// a stone lantern
val lantern = v(3.05, 0.02, 2.05)
add("lantern/stone", (lathe(Vector2(0.0, 0.0), Vector2(0.24, 0.0), Vector2(0.24, 0.08), Vector2(0.1, 0.14), Vector2(0.085, 0.62), Vector2(0.2, 0.7), Vector2(0.2, 0.76), Vector2(0.0, 0.76)) +
    listOf(-0.11, 0.11).flatMap { x -> listOf(-0.11, 0.11).map { z -> box(0.055, 0.26, 0.055).moved(v(x, 0.88, z)) } }.joined() +
    lathe(Vector2(0.0, 1.0), Vector2(0.32, 1.0), Vector2(0.33, 1.05), Vector2(0.16, 1.14), Vector2(0.06, 1.22), Vector2(0.07, 1.28), Vector2(0.0, 1.37))).moved(lantern), stone, 0.95)
add("lantern/light", box(0.2, 0.24, 0.2).moved(lantern + v(0.0, 0.88, 0.0)), Color(0xFFD08A), material = glowing(Color(0xFFD08A), 1.3), glow = 0.8)

// an arched bridge over the narrow end of the pond
val bridgeX = -2.5; val z0 = 2.0; val z1 = 7.3
fun arch(t: Double) = v(bridgeX, 0.08 + 0.62 * sin(PI * t), z0 + (z1 - z0) * t)
add("bridge/planks", List(30) { i ->
    val a = arch(i / 30.0); val b = arch((i + 1) / 30.0)
    box(1.0, 0.05, 0.165).rotated(around(Vector3.UNIT_X, -atan2(b.y - a.y, b.z - a.z) * 180 / PI)).moved((a + b) * 0.5)
}.joined(), Color(0xAA8C70))
add("bridge/rails", listOf(-0.5, 0.5).flatMap { x ->
    List(16) { i -> val o = v(x, 0.0, 0.0)
        beam(arch(i / 16.0) + o + v(0.0, -0.06, 0.0), arch((i + 1) / 16.0) + o + v(0.0, -0.06, 0.0), 0.1) +
            beam(arch(i / 16.0) + o + v(0.0, 0.55, 0.0), arch((i + 1) / 16.0) + o + v(0.0, 0.55, 0.0), 0.06)
    } + List(6) { i -> val p = arch(0.02 + 0.96 * i / 5) + v(x, 0.0, 0.0); beam(p - v(0.0, 0.25, 0.0), p + v(0.0, 0.66, 0.0), 0.08) }
}.joined(), Color(0xB05A44), 0.6)

// a maple
val maple = v(3.9, 0.05, -0.6)
fun curve(vararg p: Vector3) = List(13) { i ->
    val t = i / 12.0 * p.lastIndex; val k = min(t.toInt(), p.lastIndex - 1); val f = t - k
    val a = p[max(k - 1, 0)]; val b = p[k]; val c = p[k + 1]; val e = p[min(k + 2, p.lastIndex)]
    (b * 2.0 + (c - a) * f + (a * 2.0 - b * 5.0 + c * 4.0 - e) * (f * f) + (b * 3.0 - a - c * 3.0 + e) * (f * f * f)) * 0.5
}

/**
 * Grown by space colonization (Runions, Lane, Prusinkiewicz 2007): the crown is a cloud of buds wanting light,
 * each pulling the closest twig towards itself, until it is reached. Nobody has drawn a single branch.
 */
class Tree(buds: List<Vector3>, start: List<Vector3>, step: Double, reach: Double, kill: Double) {
    val nodes = start.toMutableList()
    val parent = MutableList(start.size) { it - 1 }
    val children: List<List<Int>>
    val radius: DoubleArray

    init {
        val left = buds.toMutableList()
        val closest = MutableList(left.size) { -1 }
        val distance = MutableList(left.size) { Double.MAX_VALUE }
        var seen = 0
        for (round in 0 until 400) {
            for (n in seen until nodes.size) for (b in left.indices) {
                val l = (left[b] - nodes[n]).length
                if (l < distance[b]) { distance[b] = l; closest[b] = n }
            }
            seen = nodes.size
            for (b in left.indices.reversed()) if (distance[b] < kill) {
                left.removeAt(b); closest.removeAt(b); distance.removeAt(b)
            }
            val pull = mutableMapOf<Int, Vector3>()
            for (b in left.indices) if (distance[b] < reach) {
                val n = closest[b]
                pull[n] = (pull[n] ?: Vector3.ZERO) + (left[b] - nodes[n]).normalized
            }
            for ([n, sum] in pull) {
                val to = nodes[n] + (sum.normalized + v(r(-0.25, 0.25), r(-0.2, 0.2), r(-0.25, 0.25))).normalized * step
                nodes += to; parent += n
            }
            if (pull.isEmpty() || nodes.size > 6000) break
        }
        children = List(nodes.size) { mutableListOf<Int>() }.also { all -> parent.forEachIndexed { i, p -> if (p >= 0) all[p] += i } }
        // da Vinci: a branch is as thick as all it carries together
        radius = DoubleArray(nodes.size)
        for (i in nodes.indices.reversed()) radius[i] =
            if (children[i].isEmpty()) 0.0055 else children[i].sumOf { radius[it].pow(2.1) }.pow(1 / 2.1)
    }

    val tips get() = nodes.indices.filter { radius[it] < 0.0115 }

    /** Each branch follows its thickest child, the others starting branches of their own. */
    fun wood(): Mesh {
        val f = Facets()
        fun tube(chain: List<Int>, first: Double) {
            val sides = if (radius[chain[1]] > 0.04) 9 else if (radius[chain[1]] > 0.012) 5 else 3
            val rings = chain.mapIndexed { i, n ->
                val d = (nodes[chain[min(i + 1, chain.lastIndex)]] - nodes[chain[max(i - 1, 0)]]).normalized
                val u = (d cross v(0.31, 0.12, 0.94)).normalized; val w = u cross d
                val k = if (i == 0) first else radius[n]
                List(sides) { val a = 2 * PI * it / sides; nodes[n] + (u * cos(a) + w * sin(a)) * k }
            }
            for (i in 0 until rings.lastIndex) for (j in 0 until sides) {
                val k = (j + 1) % sides
                val mid = (rings[i][j] + rings[i][k] + rings[i + 1][k] + rings[i + 1][j]) * 0.25
                f.quad(rings[i][j], rings[i][k], rings[i + 1][k], rings[i + 1][j], mid - (nodes[chain[i]] + nodes[chain[i + 1]]) * 0.5)
            }
        }
        val starts = mutableListOf(-1 to 0)
        while (starts.isNotEmpty()) {
            val [from, first] = starts.removeLast()
            val chain = mutableListOf<Int>()
            if (from >= 0) chain += from
            var n = first
            while (true) {
                chain += n
                val next = children[n].maxByOrNull { radius[it] } ?: break
                children[n].forEach { if (it != next) starts += n to it }
                n = next
            }
            if (chain.size > 1) tube(chain, radius[first])
        }
        return f.mesh()
    }
}

// the crown in flat layers, as gardeners like it, empty close to the trunk
val layers = listOf(
    v(-0.95, 2.35, 0.55) to v(0.95, 0.26, 0.85), v(1.05, 2.45, 0.3) to v(0.9, 0.25, 0.85), v(0.3, 2.6, -0.95) to v(0.9, 0.26, 0.75),
    v(0.15, 2.2, 1.1) to v(0.8, 0.22, 0.6), v(-0.5, 2.95, -0.35) to v(0.85, 0.24, 0.75), v(0.2, 3.4, 0.05) to v(0.75, 0.24, 0.65)
)
val buds = layers.flatMap { [c, s] -> List(430) {
    generateSequence { v(r(-1.0, 1.0), r(-0.6, 1.0), r(-1.0, 1.0)) }.first { it.length < 1.0 }.let { c + v(it.x * s.x, it.y * s.y, it.z * s.z) }
} }
val grown = Tree(buds, curve(v(0.0, -0.1, 0.0), v(0.13, 0.5, 0.0), v(-0.1, 1.0, 0.05), v(0.0, 1.45, 0.05)), step = 0.06, reach = 1.6, kill = 0.1)
add("maple/trunk", grown.wood().moved(maple), bark, 0.95)

/** The outline of a leaf of the Japanese maple: seven lobes, in polar coordinates. */
val palm = List(7) { i -> val a = (i - 3) * 0.72; listOf((a - 0.36) to (if (i == 0) 0.12 else 0.3), a to (1.0 - 0.075 * (i - 3) * (i - 3))) }.flatten() + (3.36 * 0.8 to 0.12)
fun palmLeaf(f: Facets, at: Vector3, along: Vector3, side: Vector3, up: Vector3, s: Double) {
    val p = palm.map { [a, l] -> at + along * (cos(a) * l * s) + side * (sin(a) * l * s) - up * (0.22 * l * l * s) }
    for (i in 0 until p.lastIndex) f.tri(at, p[i], p[i + 1], up)
}
val red = Color(0xD8503A)
val mapleLeaves = Facets().also { f -> grown.tips.forEach { n -> repeat(4) {
    val a = r(0.0, 2 * PI)
    val up = v(r(-0.45, 0.45), 1.0, r(-0.45, 0.45)).normalized
    val along = (v(cos(a), -0.25, sin(a)) - up * (v(cos(a), -0.25, sin(a)) dot up)).normalized
    palmLeaf(f, maple + grown.nodes[n] + v(r(-0.09, 0.09), r(-0.04, 0.06), r(-0.09, 0.09)), along, along cross up, up, r(0.06, 0.1))
} } }.mesh()
add("maple/leaves", mapleLeaves, red, material = leafy(red, Color(0xEE8A48)))

// a pine trained into clouds
val pine = v(-4.6, 0.2, -0.6)
val pads = listOf(v(-0.75, 1.5, 0.35) to 0.62, v(0.85, 1.95, 0.25) to 0.68, v(-0.45, 2.55, -0.15) to 0.6, v(0.45, 3.1, 0.1) to 0.52, v(0.05, 3.65, 0.0) to 0.42)
val pineTrunk = curve(v(0.0, -0.2, 0.0), v(0.35, 0.9, 0.05), v(-0.15, 1.9, 0.0), v(0.2, 2.8, 0.0), v(0.05, 3.6, 0.0))
add("pine/trunk", (branch(pineTrunk, 0.17, 0.04) + pads.map { [p, _] ->
    val from = pineTrunk.minBy { abs(it.y - (p.y - 0.25)) }
    branch(curve(from, (from + p) * 0.5 - v(0.0, 0.1, 0.0), p - v(0.0, 0.08, 0.0)), 0.06, 0.03)
}.joined()).moved(pine), bark, 0.95)
val green = Color(0x5E7F56)
add("pine/clouds", pads.map { [p, s] ->
    leaves(pine + p, v(s, 0.23, s * 0.9), 1300, 0.09, upright = 0.9) }.joined(), green, material = leafy(green, Color(0x7E9A62)))
add("pine/cloud-hearts", pads.map { [p, s] -> sphere(1.0).scaled(v(s * 0.8, 0.15, s * 0.7)).moved(pine + p) }.joined(), Color(0x4F6B4A), 1.0)

// bamboo behind the house
val stalks = List(44) { v(r(-3.6, 3.3), 0.0, r(-4.6, -3.1)) to r(3.8, 5.6) }
add("bamboo/stalks", stalks.map { [p, h] ->
    val lean = v(r(-0.3, 0.3), h, r(-0.2, 0.3))
    branch(List(7) { p + lean * (it / 6.0) }, 0.045, 0.02)
}.joined(), bamboo, 0.5)
val bambooGreen = Color(0x9BAE66)
add("bamboo/leaves", stalks.map { [p, h] -> leaves(p + v(0.0, h * 0.78, 0.0), v(0.55, h * 0.26, 0.5), 170, 0.13) }.joined(), bambooGreen, material = leafy(bambooGreen, Color(0xBCC47C)))

// clipped bushes, and reeds at the water
val bush = Color(0x7F9A5C)
val bushes = listOf(v(2.75, 0.1, -1.6) to 0.55, v(5.1, 0.15, 0.7) to 0.6, v(-3.1, 0.1, -1.3) to 0.5, v(-5.6, 0.25, 1.1) to 0.6, v(4.7, 0.1, 1.35) to 0.38)
add("garden/bushes", bushes.map { [p, s] -> leaves(p, v(s, s * 0.75, s), 1500, 0.05) }.joined(), bush, material = leafy(bush, Color(0x9CB06C)))
add("garden/bush-hearts", bushes.map { [p, s] -> sphere(s * 0.85).scaled(v(1.0, 0.75, 1.0)).moved(p) }.joined(), Color(0x647C4C), 1.0)
val reedPlaces = listOf(0.12, 0.3, 5.75, 3.35, 3.0, 2.1).map { atShore(it, 0.985, -0.2) }
val reeds = Facets().also { f -> reedPlaces.forEach { p -> repeat(34) {
    val a = r(0.0, 2 * PI); val q = p + v(r(-0.2, 0.2), 0.0, r(-0.2, 0.2)); val h = r(0.45, 0.85)
    val out = v(cos(a), 0.0, sin(a)); val side = v(-sin(a), 0.0, cos(a)) * 0.014
    val m = q + v(0.0, h * 0.65, 0.0) + out * (h * 0.12); val t = q + v(0.0, h, 0.0) + out * (h * 0.38)
    f.quad(q - side, q + side, m + side, m - side, out * -1.0 + Vector3.UNIT_Y); f.tri(m - side, m + side, t, out * -1.0 + Vector3.UNIT_Y)
} } }.mesh()
add("garden/reeds", reeds, bush, material = leafy(Color(0x86A05C), Color(0xA9B56C)))
add("garden/irises", reedPlaces.flatMap { p -> List(4) {
    leaves(p + v(r(-0.22, 0.22), r(0.7, 0.92), r(-0.22, 0.22)), v(0.05, 0.05, 0.05), 16, 0.05) } }.joined(), Color(0x8A78C8), material = leafy(Color(0x8A78C8), Color(0xB09CE0)))

// on the water, and in it
fun onPond() = generateSequence { v(r(-3.4, 4.6), water, r(2.7, 6.9)) }.first {
    val a = atan2(it.z - pond.z, it.x - pond.x)
    hypot(it.x - pond.x, it.z - pond.z) < 0.85 * shore(a) && abs(it.x - bridgeX) > 0.7
}
fun pad(at: Vector3, s: Double): Mesh {
    val f = Facets(); val from = r(0.0, 6.0); val c = at + v(0.0, 0.014, 0.0)
    fun p(i: Int) = (from + 0.25 + 5.8 * i / 20).let { at + v(cos(it) * s, 0.02, sin(it) * s) }
    repeat(20) { f.tri(c, p(it), p(it + 1), Vector3.UNIT_Y) }
    return f.mesh()
}
val lilies = listOf(v(2.9, water, 4.6), v(3.25, water, 4.95), v(2.65, water, 5.1), v(3.45, water, 4.4), v(-0.9, water, 6.0), v(-0.5, water, 6.25), v(-1.1, water, 6.4), v(3.0, water, 4.2))
add("pond/lily-pads", lilies.map { pad(it, r(0.16, 0.25)) }.joined(), Color(0x7FA062), 0.5, reflect = false)
add("pond/lotus", listOf(lilies[0], lilies[4]).map { c -> Facets().also { f ->
    for ([n, tilt, l] in listOf(Triple(9, 0.35, 0.15), Triple(7, 0.75, 0.14), Triple(5, 1.15, 0.12))) repeat(n) { i ->
        val a = 2 * PI * i / n + tilt; val o = v(cos(a), 0.0, sin(a)); val s = v(-sin(a), 0.0, cos(a)) * 0.035
        val b = c + v(0.0, 0.03, 0.0); val m = b + (o * cos(tilt) + Vector3.UNIT_Y * sin(tilt)) * (l * 0.55); val t = b + (o * cos(tilt * 1.2) + Vector3.UNIT_Y * sin(tilt * 1.2)) * l
        for (h in listOf(1.0, -1.0)) { val k = (Vector3.UNIT_Y - o * 0.2) * h; f.tri(b, m - s, m + s, k); f.tri(m - s, m + s, t, k) }
    } }.mesh() }.joined(), Color(0xF6C4CC), 0.7, reflect = false)
val fallen = Facets().also { f -> repeat(46) {
    val p = onPond() + v(0.0, 0.012, 0.0); val a = r(0.0, 6.28); val l = v(cos(a), 0.0, sin(a)) * 0.05; val s = v(-sin(a), 0.0, cos(a)) * 0.03
    f.quad(p - l, p + s, p + l, p - s, Vector3.UNIT_Y)
} }.mesh()
add("pond/fallen-leaves", fallen, red, 0.8, reflect = false)
add("garden/fallen-leaves", Facets().also { f -> repeat(170) {
    val a = r(0.0, 6.28); val k = 2.1 * sqrt(rnd.nextDouble()); val c = maple + v(cos(a) * k, 0.0, sin(a) * k)
    val p = v(c.x, land(c.x, c.z, 1.5) + 0.03, c.z); val b = r(0.0, 6.28)
    val l = v(cos(b), 0.0, sin(b)) * 0.055; val s = v(-sin(b), 0.0, cos(b)) * 0.035
    f.quad(p - l, p + s, p + l, p - s, Vector3.UNIT_Y)
} }.mesh(), red, 0.8, reflect = false)

val koi = run {
    val body = sphere(1.0).scaled(v(0.24, 0.04, 0.06))
    val tail = Facets().also { it.quad(v(-0.2, 0.0, 0.0), v(-0.36, 0.0, 0.08), v(-0.31, 0.0, 0.0), v(-0.36, 0.0, -0.08), Vector3.UNIT_Y) }.mesh()
    val fins = Facets().also { for (s in listOf(-1.0, 1.0)) it.tri(v(0.1, 0.0, 0.04 * s), v(0.0, 0.0, 0.13 * s), v(0.02, 0.0, 0.04 * s), Vector3.UNIT_Y) }.mesh()
    body + tail + fins
}
fun fish(center: Vector3, radius: Double, speed: Double, phase: Double, color: Color) = ShaderMaterial(
    parameters = mapOf("middle" to center, "radius" to radius, "speed" to speed, "phase" to phase, "spots" to color),
    variables = listOf("local"), shading = ShaderMaterial.Shading.UNLIT, doubleSided = true,
    vertex = """
        void materialVertex(inout MaterialVertexInputs material) {
            vec3 p = getPosition().xyz; material.local = getPosition();
            float t = materialParams.time;
            p.z += 0.12 * (0.25 - p.x) * sin(t * 5.0 + p.x * 9.0 + materialParams.phase);
            float a = t * materialParams.speed + materialParams.phase;
            vec3 o = vec3(cos(a), 0.0, sin(a)); vec3 f = vec3(-sin(a), 0.0, cos(a));
            vec3 q = materialParams.middle + o * vec3(materialParams.radius, 0.0, materialParams.radius * 0.6) + f * p.x - o * p.z + vec3(0.0, p.y, 0.0);
            material.worldPosition.xyz += q - getPosition().xyz;
        }
    """,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float s = smoothstep(0.45, 0.52, noise(variable_local.xz * 11.0 + materialParams.phase * 3.0));
            material.baseColor.rgb = mix(vec3(0.95, 0.9, 0.82), materialParams.spots, s);
        }
    """
)


// ---------------------------------------------------------------- the cranes

/**
 * They leave the teapot as steam, one after another, nearly at the same place, and enter the Lorenz attractor
 * at its saddle point, where the smallest difference decides between the left and the right wing of the butterfly.
 *
 * The shader integrates the differential equation for each of them, in each frame, from the beginning of its flight:
 * nothing is stored. A mesh has only positions, so the number of a crane is the cell of a tiny grid it is folded in.
 */
val cranes = 1500; val across = 40; val tiny = 0.01; val apart = 0.04
val crane = Facets().also { f ->
    val nose = v(0.32, 0.02, 0.0); val rear = v(-0.32, 0.02, 0.0); val back = v(0.0, 0.16, 0.0); val belly = v(0.0, -0.1, 0.0)
    for (s in listOf(-1.0, 1.0)) {
        val o = v(0.0, 0.0, s); val hip = v(0.0, 0.0, 0.09 * s)
        f.tri(nose, back, hip, o); f.tri(rear, back, hip, o); f.tri(nose, belly, hip, o); f.tri(rear, belly, hip, o)
        val tip = v(-0.12, 0.12, 0.95 * s) // a wing, creased in the middle
        f.tri(v(0.22, 0.05, 0.05 * s), v(0.0, 0.13, 0.06 * s), tip, Vector3.UNIT_Y); f.tri(v(-0.24, 0.05, 0.05 * s), v(0.0, 0.13, 0.06 * s), tip, Vector3.UNIT_Y)
    }
    val head = v(0.68, 0.42, 0.0)
    f.tri(v(0.2, 0.04, 0.035), v(0.3, 0.0, -0.035), head, v(0.0, 0.0, 1.0)); f.tri(head, v(0.62, 0.35, 0.0), v(0.84, 0.32, 0.0), v(0.0, 0.0, 1.0))
    f.tri(v(-0.2, 0.04, 0.035), v(-0.3, 0.0, -0.035), v(-0.78, 0.38, 0.0), v(0.0, 0.0, 1.0))
}.mesh()
val flock = List(cranes) { crane.scaled(v(tiny, tiny, tiny)).moved(v(apart * (it % across), 0.0, apart * (it / across))) }.joined()

val butterfly = v(-4.4, 2.25, 3.3) // where its saddle point is
val spread = 0.058                 // meters for a unit of the equation
fun flying(mirrored: Boolean) = ShaderMaterial(
    parameters = mapOf("saddle" to butterfly, "spread" to spread, "count" to cranes.toDouble(), "mirror" to (if (mirrored) 1.0 else 0.0), "water" to water,
        "sun" to sunFrom.normalized, "white" to Color(0xFFF8EA), "red" to Color(0xE2442F), "gold" to Color(0xF0B040), "blue" to Color(0x35568C)),
    variables = listOf("local", "crane"), shading = ShaderMaterial.Shading.UNLIT, doubleSided = true,
    vertex = """
        float random(float n) { return fract(sin(n * 12.9898) * 43758.5453); }

        const float WAY = 0.16;   // the part of a flight before the attractor
        const float SPAN = 4.5;   // how long the attractor is followed, in its own time
        const float FLIGHT = 60.0; // seconds

        vec3 lorenz(vec3 p) { return vec3(10.0 * (p.y - p.x), p.x * (40.0 - p.z) - p.y, p.x * p.y - 2.6667 * p.z); }
        vec3 advance(vec3 p, float h) { return p + h * lorenz(p + 0.5 * h * lorenz(p)); }
        vec3 placed(vec3 p) { // its wings spread for who looks from the garden
            return materialParams.saddle + materialParams.spread * ((0.643 * p.x + 0.766 * p.y) * vec3(0.625, 0.0, -0.78) + vec3(0.0, p.z, 0.0) + (0.643 * p.y - 0.766 * p.x) * vec3(0.78, 0.0, 0.625));
        }
        vec3 curve(vec3 a, vec3 b, vec3 c, vec3 d, float f) {
            return 0.5 * (2.0 * b + (c - a) * f + (2.0 * a - 5.0 * b + 4.0 * c - d) * f * f + (3.0 * b - a - 3.0 * c + d) * f * f * f);
        }
        vec3 way(float k, vec3 end) { // from the spout, through the door, below the eaves, and over the pond
            vec3 a = vec3(0.17, 0.96, 0.08); vec3 b = vec3(0.25, 1.4, 0.45); vec3 c = vec3(0.15, 1.6, 1.5); vec3 d = vec3(-0.4, 1.6, 3.1); vec3 e = vec3(-2.2, 1.85, 4.2);
            float s = clamp(k, 0.0, 1.0) * 5.0;
            if (s < 1.0) return curve(vec3(-0.05, 0.7, 0.05), a, b, c, s);
            if (s < 2.0) return curve(a, b, c, d, s - 1.0);
            if (s < 3.0) return curve(b, c, d, e, s - 2.0);
            if (s < 4.0) return curve(c, d, e, end, s - 3.0);
            return curve(d, e, end, end + vec3(-0.3, 0.6, -0.6), s - 4.0);
        }
        vec3 flight(float life, vec3 start, vec3 drift, out vec3 ahead) {
            if (life < WAY) {
                float k = life / WAY;
                vec3 here = way(k, placed(start)) + drift * k * k * (1.0 - k) * 6.0;
                ahead = way(k + 0.004, placed(start)) - way(k - 0.004, placed(start));
                return here;
            }
            float h = 0.0125; float left = (life - WAY) / (1.0 - WAY) * SPAN;
            vec3 p = start;
            for (int i = 0; i < 361; i++) {
                if (left <= h) break;
                p = advance(p, h); left -= h;
            }
            p = advance(p, left);
            ahead = placed(lorenz(p)) - materialParams.saddle;
            return placed(p);
        }
        void materialVertex(inout MaterialVertexInputs material) {
            vec3 at = getPosition().xyz; float t = materialParams.time;
            vec2 cell = floor(at.xz / 0.04 + 0.5);
            float n = cell.x + 40.0 * cell.y;
            vec3 p = (at - vec3(cell.x * 0.04, 0.0, cell.y * 0.04)) / 0.01;
            float r1 = random(n + 1.0); float r2 = random(n + 77.7); float r3 = random(n + 311.3);

            float life = fract(n / materialParams.count + t / FLIGHT);
            // the unstable direction of the saddle, to one side or to the other
            float s = (r1 < 0.5 ? -1.0 : 1.0) * (0.4 + 1.6 * r2);
            vec3 start = vec3(s, 2.55 * s, r3 * 1.5);
            vec3 drift = (vec3(r2, r3, r1) - 0.5) * vec3(0.35, 0.25, 0.35);

            vec3 ahead; vec3 here = flight(life, start, drift, ahead);
            ahead = length(ahead) > 1e-6 ? normalize(ahead) : vec3(0.0, 0.0, 1.0);
            ahead = normalize(ahead * vec3(1.0, 0.75, 1.0) + vec3(1e-4, 0.0, 0.0));
            vec3 side = normalize(cross(ahead, vec3(0.0, 1.0, 0.0)));
            vec3 up = cross(side, ahead);

            p.y += abs(p.z) * 0.75 * sin(t * (5.0 + 3.0 * r2) + r1 * 6.28);
            float size = 0.115 * (0.75 + 0.5 * r3) * mix(0.12, 1.0, smoothstep(0.0, 0.8 * WAY, life)) * smoothstep(0.0, 0.01, life) * smoothstep(1.0, 0.97, life);
            vec3 q = here + size * (ahead * p.x + up * p.y + side * p.z);
            q.y = mix(q.y, 2.0 * materialParams.water - q.y, materialParams.mirror);
            material.worldPosition.xyz += q - at;
            material.local = vec4(p, life);
            material.crane = vec4(r1, r2, r3, n);
        }
    """,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec3 at = getUserWorldPosition();
            vec3 n = normalize(cross(dFdx(at), dFdy(at)));
            if (dot(n, getWorldViewVector()) < 0.0) n = -n;
            if (materialParams.mirror > 0.5) n.y = -n.y;
            float light = 0.55 + 0.6 * max(dot(n, materialParams.sun), 0.0);
            float kind = fract(variable_crane.x * 7.31 + variable_crane.z);
            vec3 c = kind < 0.55 ? materialParams.white : kind < 0.8 ? materialParams.red : kind < 0.92 ? materialParams.gold : materialParams.blue;
            c = mix(materialParams.white, c, smoothstep(0.05, 0.15, variable_local.w)); // steam at first
            material.baseColor.rgb = c * light * (materialParams.mirror > 0.5 ? 0.85 : 1.0);
        }
    """
)

val pondWater = ShaderMaterial(
    parameters = mapOf("deep" to Color(0x4E7468), "sky" to sky),
    shading = ShaderMaterial.Shading.UNLIT, blending = ShaderMaterial.Blending.FADE,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec2 p = getUserWorldPosition().xz; float t = materialParams.time;
            float n = noise(p * vec2(3.0, 9.0) + vec2(t * 0.25, t * 0.5)) + noise(p * vec2(5.0, 14.0) - vec2(t * 0.3, t * 0.4)) - 1.0;
            float ring = 0.0;
            for (int i = 0; i < 2; i++) {
                float k = fract(t * 0.16 + float(i) * 0.5);
                float r = length(p - (i == 0 ? vec2(1.4, 4.2) : vec2(-0.5, 5.0)));
                ring += (1.0 - k) * smoothstep(0.05, 0.0, abs(r - k * 1.3)) * smoothstep(0.0, 0.1, k);
            }
            float grazing = pow(1.0 - abs(getWorldViewVector().y), 2.0);
            float alpha = clamp(mix(0.75, 0.25, grazing) + n * 0.12, 0.0, 1.0);
            vec3 c = mix(materialParams.deep, materialParams.sky, clamp(0.08 + max(n, 0.0) * 0.25 + ring * 0.35, 0.0, 1.0));
            alpha = clamp(alpha + ring * 0.2, 0.0, 1.0);
            material.baseColor = vec4(c * alpha, alpha);
        }
    """
)
val mossy = ShaderMaterial(
    parameters = mapOf("moss" to Color(0x93A56A), "light" to Color(0xB3BA7E), "earth" to Color(0xA08F74), "sky" to sky),
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec3 p = getUserWorldPosition();
            vec3 c = mix(materialParams.moss, materialParams.light, smoothstep(0.3, 0.7, cloud(p.xz * 1.1)));
            c *= 0.82 + 0.36 * noise(p.xz * 38.0);
            c = mix(c, materialParams.earth, 0.75 * smoothstep(0.62, 0.75, cloud(p.xz * 0.8 + 9.0)));
            c = mix(materialParams.earth * 0.6, c, smoothstep(-0.12, -0.01, p.y));
            float fog = smoothstep(7.0, 19.0, length(p.xz - vec2(0.0, 1.5)));
            material.baseColor.rgb = c * (1.0 - fog);
            material.emissive = vec4(asBackground(materialParams.sky) * fog, 0.0);
            material.roughness = 1.0;
        }
    """
)
fun haze(color: Color, low: Double, high: Double) = ShaderMaterial(
    parameters = mapOf("tint" to color, "sky" to sky, "low" to low, "high" to high), shading = ShaderMaterial.Shading.UNLIT, doubleSided = true,
    fragment = noise + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float k = smoothstep(materialParams.low, materialParams.high, getUserWorldPosition().y);
            material.baseColor.rgb = asBackground(mix(materialParams.sky, materialParams.tint, k));
        }
    """
)
fun mountains(away: Double, height: Double, seed: Int) = Facets().also { f -> // all around
    fun p(i: Int, y: Double) = (2 * PI * i / 240).let { v(cos(it) * away, y, sin(it) * away) }
    fun top(i: Int) = (2 * PI * i / 240).let {
        height * (0.55 + 0.25 * sin(it * 5 + seed) + 0.14 * sin(it * 11 + seed * 2) + 0.05 * sin(it * 29))
    }
    repeat(240) { f.quad(p(it, -1.0), p(it + 1, -1.0), p(it + 1, top(it + 1)), p(it, top(it)), -p(it, 0.0)) }
}.mesh()

/** Below the water as in a mirror, the normals not mattering. */
fun Mesh.inWater() = Mesh(positions.map { v(it.x, 2 * water - it.y, it.z) }, normals, indices.chunked(3).flatMap { listOf(it[0], it[2], it[1]) })

scene {
    background = sky
    camera = Camera(eye = v(5.6, 2.7, 10.6), target = v(-0.65, 1.95, 0.9), fieldOfView = 46.0)
    sun = Sun(from = sunFrom, color = Color(0xFFE6C4), strength = 1.0)
    part("ground", ground) { material = mossy }
    part("mountains-far", mountains(50.0, 13.0, 1)) { material = haze(Color(0xD3CCC4), 0.0, 9.0) }
    part("mountains-near", mountains(40.0, 7.0, 4)) { material = haze(Color(0xBFC0B4), 0.0, 6.0) }
    group("pond") {
        part("water", Facets().also { f -> repeat(120) {
            f.tri(v(pond.x, water, pond.z), atShore(2 * PI * it / 120, 1.03, water), atShore(2 * PI * (it + 1) / 120, 1.03, water), Vector3.UNIT_Y)
        } }.mesh()) { material = pondWater }
        part("koi-red", koi) { material = fish(v(1.5, water - 0.07, 4.9), 1.1, 0.22, 0.0, Color(0xE0502C)) }
        part("koi-gold", koi) { material = fish(v(1.2, water - 0.08, 5.0), 0.75, 0.28, 2.4, Color(0xF0A030)) }
        part("koi-black", koi) { material = fish(v(1.7, water - 0.09, 5.1), 1.35, 0.17, 4.2, Color(0x4A4644)) }
        part("koi-young", koi.scaled(v(0.7, 0.7, 0.7))) { material = fish(v(1.0, water - 0.07, 4.7), 0.95, 0.25, 5.3, Color(0xE8683C)) }
    }
    group("cranes") {
        part("flock", flock) { material = flying(mirrored = false) }
        part("flock-in-water", flock) { material = flying(mirrored = true) }
    }
    things.groupBy { it.name.substringBefore("/") }.forEach { [name, all] ->
        group(if (name == "pond") "on-water" else name) {
            all.forEach { part(it.name.substringAfter("/"), it.shape) { material = it.material } }
        }
    }
    group("reflection") {
        things.filter { it.reflected != null }.forEach {
            part(it.name.replace("/", "-"), it.shape.inWater()) { material = mirrored(it.reflected!!, it.glow) }
        }
    }
}
