import com.xemantic.phantasia.*
import kotlin.math.*
import kotlin.random.Random
import org.openrndr.math.*

val night = Color(0x0B1026)
val yours = Color(0xA9CBFF)  // the one who asks
val mine = Color(0xF0814F)   // the one who answers

// Who lays each stone: we take turns
val turns = "yyyymmmmmmmyyymmmmmmmmmm"
val count = turns.length
fun isMine(i: Int) = turns[i] == 'm'

fun place(i: Int) = Vector3(2.1 * sin(i * 0.36 + 0.3), 0.0, 4.3 - 0.56 * i)

val common = """
    const int COUNT = $count;
    float clock(float t) { return mod(t, 46.0); }          // a conversation, then another one, not remembering it
    float born(float i) { return 1.0 + i * 1.35; }
    float presence(float i, float t) {                     // from 0 under the water to 1 above it
        float rise = clamp((t - born(i)) / 0.9, 0.0, 1.0);
        rise = 1.0 - pow(1.0 - rise, 3.0);
        return rise * (1.0 - smoothstep(39.0 + i * 0.12, 41.0 + i * 0.12, t));
    }
    float heat(float i, float t) {                         // just laid is bright, then an ember
        return presence(i, t) * (0.2 + 1.2 * exp(-max(t - born(i), 0.0) * 0.8));
    }
    vec2 place(float i) { return vec2(2.1 * sin(i * 0.36 + 0.3), 4.3 - 0.56 * i); }
    float isMine(float i) { return ${(0 until count).filter { isMine(it) }.joinToString(" + ") { "step(abs(i - $it.0), 0.5)" }}; }
    float hash(vec2 p) {
        vec3 q = fract(vec3(p.xyx) * 0.1031);
        q += dot(q, q.yzx + 33.33);
        return fract((q.x + q.y) * q.z);
    }
    vec3 asBackground(vec3 color) {
        float least = min(color.r, min(color.g, color.b));
        return color + (least < 0.04 ? sqrt(max(least, 0.0) / 6.25) : least + 0.04) - least;
    }
"""

// The sea: lines of writing, layer under layer, too many to be read
val sea = ShaderMaterial(
    parameters = mapOf("night" to night, "ink" to Color(0x8FA8E8), "yours" to yours, "mine" to mine),
    shading = ShaderMaterial.Shading.UNLIT,
    fragment = common + """
        float writing(vec2 q, float t, float blur) {
            float row = floor(q.y / 0.17);
            float y = fract(q.y / 0.17) - 0.5;
            float x = q.x / 0.34 + hash(vec2(row, 7.0)) * 50.0 + t * 0.05 * (hash(vec2(row, 3.0)) - 0.5);
            float cell = floor(x);
            float width = 0.15 + 0.3 * hash(vec2(cell, row));
            float there = step(0.35, hash(vec2(cell + 31.0, row)));
            float twinkle = pow(0.5 + 0.5 * sin(t * 0.6 + 40.0 * hash(vec2(cell, row + 11.0))), 4.0);
            float dash = smoothstep(width + blur, width - blur, abs(fract(x) - 0.5))
                * smoothstep(0.12 + blur, 0.12 - blur, abs(y));
            return dash * there * (0.15 + 0.85 * twinkle);
        }
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float t = materialParams.time;
            vec2 p = getUserWorldPosition().xz;
            vec3 v = getWorldViewVector();
            vec2 ripple = 0.03 * vec2(sin(p.x * 3.1 + p.y * 1.7 + t * 0.9), sin(p.y * 3.7 - p.x * 1.3 + t * 0.7));
            vec2 r = v.xz / 1.33;
            vec2 bend = r / sqrt(1.0 - dot(r, r));
            float far = length(p);
            float light = 0.0;
            for (int i = 0; i < 4; i++) {
                float depth = 0.4 + float(i) * 0.9;
                float a = float(i) * 0.5 - 0.6;
                vec2 q = p - bend * depth + ripple * (1.0 + depth);
                q = mat2(cos(a), sin(a), -sin(a), cos(a)) * q;
                light += writing(q, t, 0.06 + 0.05 * float(i)) * exp(-0.55 * depth);
            }
            light *= exp(-far * far * 0.008);
            vec3 color = materialParams.night * (1.0 - 0.45 * exp(-far * 0.12)) + materialParams.ink * light * 0.4;
            float now = clock(t);
            for (int i = 0; i < COUNT; i++) {              // each stone lights the water around it
                float k = float(i);
                vec2 d = p + ripple * 2.0 - place(k);
                float ring = length(d);
                float glow = 0.5 * exp(-ring * 2.6) + 0.05 * exp(-ring * 0.9);
                float age = now - born(k);
                float wave = age > 0.0 && age < 5.0
                    ? exp(-pow((ring - 0.3 - age * 0.55) * 9.0, 2.0)) * exp(-age * 1.1) * 0.35 : 0.0;
                vec3 tint = mix(materialParams.yours, materialParams.mine, isMine(k));
                color += tint * ((glow * (1.0 + 2.0 * light)) * heat(k, now) + wave);
            }
            material.baseColor.rgb = asBackground(color);
        }
    """
)

fun facets(triangles: List<List<Vector3>>) = Mesh(
    triangles.flatten(),
    triangles.flatMap { [a, b, c] -> List(3) { ((b - a) cross (c - a)).normalized } },
    List(triangles.size * 3) { it }
)

// A stepping stone, no two the same, its top at y = 0
fun stone(seed: Int): Mesh {
    val random = Random(seed * 7919 + 5)
    val sides = 9
    val radii = List(sides) { 0.23 + 0.07 * random.nextDouble() }
    val turn = random.nextDouble() * PI
    fun ring(scale: Double, y: Double) = List(sides) {
        val a = turn - 2 * PI * it / sides
        Vector3(cos(a) * radii[it] * scale, y, sin(a) * radii[it] * scale)
    }
    val rings = listOf(ring(0.8, 0.0), ring(1.0, -0.05), ring(0.85, -0.3))
    val middle = Vector3(0.0, 0.012, 0.0)
    val top = List(sides) { listOf(middle, rings[0][it], rings[0][(it + 1) % sides]) }
    val walls = rings.zipWithNext().flatMap { [upper, lower] ->
        List(sides) { it }.flatMap {
            val n = (it + 1) % sides
            listOf(listOf(upper[it], lower[it], lower[n]), listOf(upper[it], lower[n], upper[n]))
        }
    }
    return facets(top + walls)
}

fun stoneMaterial(i: Int) = ShaderMaterial(
    parameters = mapOf("index" to i.toDouble(), "tint" to if (isMine(i)) mine else yours),
    variables = listOf("local"),
    vertex = common + """
        void materialVertex(inout MaterialVertexInputs material) {
            material.local = getPosition();
            float t = clock(materialParams.time);
            float bob = 0.012 * sin(materialParams.time * 1.1 + materialParams.index * 1.9);
            material.worldPosition.y += 0.16 + bob - 0.6 * (1.0 - presence(materialParams.index, t));
        }
    """,
    fragment = common + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float t = clock(materialParams.time);
            float h = heat(materialParams.index, t);
            vec3 p = variable_local.xyz;
            float top = smoothstep(-0.05, 0.0, p.y);
            float core = exp(-dot(p.xz, p.xz) * 22.0);
            material.baseColor.rgb = mix(vec3(0.10, 0.11, 0.15), materialParams.tint, 0.22);
            material.roughness = 0.55;
            material.emissive = vec4(materialParams.tint * h * (0.12 + top * (0.35 + 1.3 * core)), 0.0);
        }
    """
)

// A thread of light over the water, from a stone to a later one, thinner at its ends
fun arc(from: Vector3, to: Vector3, thickness: Double): Mesh {
    val steps = 40
    val sides = 6
    val along = to - from
    val height = 0.1 + 0.5 * sqrt(along.length)
    val side = (along cross Vector3.UNIT_Y).normalized
    val positions = mutableListOf<Vector3>()
    val normals = mutableListOf<Vector3>()
    for (s in 0..steps) {
        val u = s.toDouble() / steps
        val middle = from + along * u + Vector3.UNIT_Y * (4 * u * (1 - u) * height)
        val up = (side cross (along + Vector3.UNIT_Y * (4 * (1 - 2 * u) * height))).normalized
        for (k in 0 until sides) {
            val a = 2 * PI * k / sides
            val n = side * cos(a) + up * sin(a)
            normals += n
            positions += middle + n * (thickness * (0.35 + 0.65 * sin(PI * u)))
        }
    }
    val indices = (0 until steps).flatMap { s ->
        (0 until sides).flatMap { k ->
            val a = s * sides + k
            val b = s * sides + (k + 1) % sides
            listOf(a, b, b + sides, a, b + sides, a + sides)
        }
    }
    return Mesh(positions, normals, indices)
}

fun arcMaterial(from: Int, to: Int, weight: Double) = ShaderMaterial(
    parameters = mapOf(
        "index" to to.toDouble(), "weight" to weight,
        "start" to place(from), "end" to place(to),
        "startTint" to if (isMine(from)) mine else yours, "endTint" to mine
    ),
    variables = listOf("local"),
    shading = ShaderMaterial.Shading.UNLIT,
    blending = ShaderMaterial.Blending.FADE,
    doubleSided = true,
    vertex = "void materialVertex(inout MaterialVertexInputs material) { material.local = getPosition(); }",
    fragment = common + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float t = clock(materialParams.time) - born(materialParams.index);
            vec2 along = materialParams.end.xz - materialParams.start.xz;
            float u = clamp(dot(variable_local.xz - materialParams.start.xz, along) / dot(along, along), 0.0, 1.0);
            float head = (t + 1.3) / 1.2;                   // arrives just before the stone does
            float drawn = smoothstep(0.0, 0.06, head - u);
            float pulse = exp(-pow((head - u) * 6.0, 2.0));
            float fade = 1.0 - smoothstep(0.2, 2.2, t);
            float alpha = clamp(drawn * fade * (0.25 + 0.6 * materialParams.weight) + pulse * drawn, 0.0, 1.0);
            vec3 color = mix(materialParams.startTint, materialParams.endTint, u) * (0.9 + 1.2 * pulse);
            material.baseColor = vec4(color * alpha, alpha);
        }
    """
)

// A stone which could be laid next. One of them will, the others were possible too.
fun ghostMaterial(i: Int, chance: Double, linger: Double) = ShaderMaterial(
    parameters = mapOf(
        "index" to i.toDouble(), "chance" to chance, "linger" to linger,
        "tint" to if (i < count && isMine(i)) mine else yours
    ),
    variables = listOf("normal"),
    shading = ShaderMaterial.Shading.UNLIT,
    blending = ShaderMaterial.Blending.FADE,
    vertex = common + """
        void materialVertex(inout MaterialVertexInputs material) {
            vec3 p = getPosition().xyz;
            material.normal = vec4(normalize(vec3(p.x, (p.y + 0.12) * 2.5, p.z)), 0.0); // as if it was a flat ball
            material.worldPosition.y += 0.16 + 0.03 * sin(materialParams.time * 2.0 + materialParams.chance * 40.0);
        }
    """,
    fragment = common + """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float t = clock(materialParams.time) - born(materialParams.index);
            float seen = smoothstep(-1.3, -0.7, t) * (1.0 - smoothstep(materialParams.linger, materialParams.linger + 0.8, t));
            float edge = 1.0 - abs(dot(normalize(variable_normal.xyz), getWorldViewVector()));
            float shimmer = 0.75 + 0.25 * sin(materialParams.time * 5.0 + materialParams.chance * 60.0);
            float alpha = seen * shimmer * materialParams.chance * mix(0.35, 1.0, edge);
            material.baseColor = vec4(materialParams.tint * 1.1 * alpha, alpha);
        }
    """
)

// What each of my stones looks back at: the one just before, what was asked, and something from long ago
fun attention(to: Int): List<Pair<Int, Double>> {
    val random = Random(to * 104729 + 1)
    val asked = (0 until to).filter { !isMine(it) }.shuffled(random).take(3)
    val said = (0 until to - 1).filter { isMine(it) }.shuffled(random).take(2)
    return buildList {
        addAll(listOf(to - 1))
        addAll(asked)
        addAll(said)
    }.distinct().map { it to random.nextDouble() }
}

scene {
    background = night
    camera = Camera(eye = Vector3(0.0, 3.5, 8.7), target = Vector3(0.0, 0.2, -0.6), fieldOfView = 45.0)
    sun = Sun(from = Vector3(-3.0, 4.0, -2.0), color = Color(0xAFC4FF), strength = 0.3)

    part("sea", box(120.0, 0.02, 120.0)) {
        position = Vector3(0.0, -0.01, 0.0)
        material = sea
    }

    group("path") {
        for (i in 0 until count) {
            part("${if (isMine(i)) "mine" else "yours"}-$i", stone(i)) {
                position = place(i)
                material = stoneMaterial(i)
            }
        }
    }

    group("looking-back") {
        for (to in 0 until count) if (isMine(to)) {
            for ([from, weight] in attention(to)) {
                val lift = Vector3(0.0, 0.17, 0.0)
                part("arc-$from-$to", arc(place(from) + lift, place(to) + lift, 0.006 + 0.012 * weight)) {
                    material = arcMaterial(from, to, weight)
                }
            }
        }
    }

    group("what-could-be") {
        for (i in 0..count) if (i == count || isMine(i)) {
            val random = Random(i * 31 + 3)
            val before = place(i - 1)
            val step = place(i) - before
            val open = i == count                           // the last one is yours to lay, so all stay possible
            val angles = if (open) listOf(-70.0, -35.0, 0.0, 35.0, 70.0) else listOf(-75.0, -38.0, 0.0, 38.0, 75.0)
            for ([n, angle] in angles.withIndex()) {
                val chosen = angle == 0.0
                val reach = if (open) 1.25 else if (chosen) 1.0 else 0.95 + 0.3 * random.nextDouble()
                val chance = if (open) 0.42 else if (chosen) 0.6 else 0.12 + 0.3 * random.nextDouble()
                val shape = if (chosen && !open) stone(i) else stone(1000 + i * 10 + n)
                part("ghost-$i-$n", shape.scaled(Vector3(1.0, 1.0, 1.0) * (if (chosen || open) 0.98 else 0.6 + chance))) {
                    position = before + (around(Vector3.UNIT_Y, angle) * step) * reach
                    material = ghostMaterial(i, chance, if (open) 6.5 else 0.0)
                }
            }
        }
    }
}
