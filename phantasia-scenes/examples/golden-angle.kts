// Golden angle: each light knows only its own number, the spirals are nobody's decision.
import com.xemantic.phantasia.*
import kotlin.math.*
import org.openrndr.math.*

val night = Color(0x0D1430)

val exact = """
    vec3 asBackground(vec3 color) {
        float least = min(color.r, min(color.g, color.b));
        return color + (least < 0.04 ? sqrt(least / 6.25) : least + 0.04) - least;
    }
"""

val COUNT = 987
val SIDE = 32
val CELL = 0.3

// a drop, pointing up, its widest part low
fun drop(): Mesh {
    val around = 12
    val rings = 9
    val positions = mutableListOf<Vector3>()
    val normals = mutableListOf<Vector3>()
    val indices = mutableListOf<Int>()
    for (i in 0..rings) {
        val v = PI * i / rings
        val r = 0.06 * sin(v) * (1.0 - 0.45 * cos(v))
        for (j in 0..around) {
            val a = 2.0 * PI * j / around
            positions += Vector3(r * cos(a), 0.1 * cos(v), r * sin(a))
            normals += Vector3(sin(v) * cos(a), cos(v), sin(v) * sin(a)).normalized
        }
    }
    val row = around + 1
    for (i in 0 until rings) for (j in 0 until around) {
        val a = i * row + j
        // no slivers at the tips, where one side of the square is a point
        if (i > 0) indices += listOf(a, a + 1, a + row)
        if (i < rings - 1) indices += listOf(a + 1, a + row + 1, a + row)
    }
    return Mesh(positions, normals, indices)
}

// All the drops are one mesh, laid out on a grid, so that the shader reads the number of a drop from its cell.
fun drops(): Mesh {
    val one = drop()
    return List(COUNT) { n ->
        one.moved(Vector3((n % SIDE - SIDE / 2) * CELL, 0.0, (n / SIDE - SIDE / 2) * CELL))
    }.joined()
}

val field = """
    const float GOLDEN = 2.39996323;
    const float CELL = 0.3;
    vec2 cellOf(vec3 p) { return floor(p.xz / CELL + 0.5); }
    float numberOf(vec2 cell) { return (cell.y + 16.0) * 32.0 + cell.x + 16.0; }
    // how much a drop is lit, when every few of the arms of one family of spirals are
    float arms(float n, float family, float before, float lit, float t) {
        float turn = fract(n * before / family) * lit;
        return pow(0.5 + 0.5 * cos(6.2831853 * (turn - t * 0.09)), 3.0);
    }
    // the same drops belong to 21, 34 and 55 arms at once: attention goes from one family to the next one
    float attention(float n, float t) {
        float phase = mod((t + 24.0) / 14.0, 3.0);
        float a = arms(n, 21.0, 8.0, 3.0, t);
        float b = arms(n, 34.0, 13.0, 2.0, t);
        float c = arms(n, 55.0, 21.0, 5.0, t);
        float ab = smoothstep(0.65, 1.0, phase);
        float bc = smoothstep(1.65, 2.0, phase);
        float ca = smoothstep(2.65, 3.0, phase);
        return a * (1.0 - ab + ca) + b * (ab - bc) + c * (bc - ca);
    }
    // every 42 seconds the golden angle slips to 8/21 of a turn, a mere 0.4 degree, and comes back
    float slip(float t) {
        float u = mod(t + 30.0, 42.0);
        return smoothstep(0.0, 10.0, u) * (1.0 - smoothstep(13.0, 23.0, u));
    }
    vec3 placeOf(float n, float t) {
        float r = 0.155 * sqrt(n + 0.5);
        float a = n * (GOLDEN - 0.00636791 * slip(t));
        return vec3(r * cos(a), 0.3 + 1.5 * exp(-r * r / 3.5), r * sin(a));
    }
"""

fun lights(mirror: Double) = ShaderMaterial(
    shading = ShaderMaterial.Shading.UNLIT,
    doubleSided = true,
    parameters = mapOf(
        "mirror" to mirror,
        "inner" to Color(0xFFD98A), "middle" to Color(0xF0668A), "outer" to Color(0x5A6BE0)
    ),
    variables = listOf("info", "normal"),
    vertex = field + """
        void materialVertex(inout MaterialVertexInputs material) {
            vec3 p = getPosition().xyz;
            vec2 cell = cellOf(p);
            float n = numberOf(cell);
            float far = sqrt(n / 987.0);
            vec3 local = p - vec3(cell.x * CELL, 0.0, cell.y * CELL);
            float lit = attention(n, materialParams.time);
            vec3 q = placeOf(n, materialParams.time) + local * mix(0.55, 1.1, far) * mix(0.7, 1.25, lit);
            q.y += 0.12 * lit;
            q.y *= materialParams.mirror;
            if (materialParams.mirror < 0.0) { // the water is never entirely still
                float t = materialParams.time;
                q.x += 0.035 * sin(q.z * 5.0 + q.y * 9.0 + t * 1.6);
                q.z += 0.035 * sin(q.x * 4.0 - q.y * 7.0 + t * 1.3);
            }
            material.worldPosition.xyz += q - p;
            material.info = vec4(far, local.y / 0.1, lit, 0.0);
            material.normal = vec4(normalize(local * vec3(270.0, 100.0, 270.0)) * vec3(1.0, materialParams.mirror, 1.0), 0.0);
        }
    """,
    fragment = """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            float far = clamp(variable_info.x, 0.0, 1.0);
            vec3 c = mix(materialParams.inner, materialParams.middle, smoothstep(0.05, 0.55, far));
            c = mix(c, materialParams.outer, smoothstep(0.5, 1.0, far));
            float facing = abs(dot(normalize(variable_normal.xyz), getWorldViewVector()));
            c *= mix(0.25, 1.0, facing) * mix(1.15, 0.6, clamp(variable_info.y * 0.5 + 0.5, 0.0, 1.0));
            float lit = clamp(variable_info.z, 0.0, 1.0);
            c = mix(c * 0.3, c * 1.3 + vec3(0.16, 0.12, 0.08), lit);
            c *= materialParams.mirror < 0.0 ? 0.6 : 1.0;
            material.baseColor = vec4(c, 1.0);
        }
    """
)

scene {
    background = night
    camera = Camera(eye = Vector3(0.0, 6.2, 9.8), target = Vector3(0.0, 0.3, 0.0), fieldOfView = 42.0)
    sun = Sun(from = Vector3(-3.0, 4.0, -2.0), color = Color(0x9FB4FF), strength = 0.25)

    part("water", cylinder(radius = 60.0, height = 0.02)) {
        position = Vector3(0.0, -0.01, 0.0)
        material = ShaderMaterial(
            shading = ShaderMaterial.Shading.UNLIT,
            blending = ShaderMaterial.Blending.FADE,
            parameters = mapOf("night" to night, "deep" to Color(0x070A1C)),
            fragment = exact + """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float r = length(getUserWorldPosition().xz);
                    vec3 c = mix(materialParams.deep, materialParams.night, smoothstep(4.0, 40.0, r));
                    float alpha = mix(0.72, 1.0, smoothstep(6.0, 25.0, r));
                    material.baseColor = vec4(asBackground(c) * alpha, alpha);
                }
            """
        )
    }

    val drops = drops()
    part("lights", drops) { material = lights(mirror = 1.0) }
    part("reflections", drops) { material = lights(mirror = -1.0) }
}
