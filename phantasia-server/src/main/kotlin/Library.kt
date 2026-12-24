/*
 * Copyright 2026 Kazimierz Pogoda / Xemantic
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.xemantic.phantasia.server

import com.xemantic.kotlin.introspection.KotlinIntrospector
import java.io.File
import java.lang.reflect.Modifier
import java.net.URLClassLoader
import java.util.jar.JarFile

/** What the scripts are meant to use, out of all which is on the classpath, like the server itself, and the compiler. */
internal class Library {

    private val classpath = System.getProperty("java.class.path").split(File.pathSeparator).map(::File)

    private val files = classpath.filter { file -> LIBRARIES.any { it in file.path } }

    // also with what draws, which some signatures are of, though it is of no use for a scene, so its names are not told
    private val classes = URLClassLoader(
        (files + classpath.filter { "openrndr-" in it.name || "kotlinx-" in it.name }).distinct().map { it.toURI().toURL() }.toTypedArray(),
        OnlyKotlin
    )

    private val introspector = KotlinIntrospector(classes)

    /**
     * The full names of all there is, with what to ask the introspector for, which is not the same for what is outside of classes:
     * it knows a function `surface` only as the one of `SurfaceKt`, and searches the classes only.
     */
    private val names: Map<String, Set<String>> = buildMap<String, MutableSet<String>> {
        fun add(name: String, known: String) = getOrPut(name) { mutableSetOf() }.add(known)
        files.flatMap(::classNames).forEach { name ->
            try {
                val type = Class.forName(name, false, classes)
                if (!Modifier.isPublic(type.modifiers)) return@forEach
                when (type.getAnnotation(Metadata::class.java)?.kind) {
                    CLASS -> type.canonicalName?.let { add(it, it) }
                    FILE, FILES -> type.topLevelNames().forEach { add("${type.packageName}.$it", "$name.$it") }
                }
            } catch (_: LinkageError) {
                // of a library which is not there, so nothing a script could use either
            }
        }
    }

    /** @throws IllegalArgumentException if there is nothing like that. */
    fun lookUp(query: String, page: Int): String {
        require(query.isNotBlank()) { "There is nothing to look up" }
        require(page > 0) { "The page is not positive: $page" }
        signatures(query, page)?.let { return it }
        val [exact, similar] = names.keys.filter { it.substringAfterLast('.').contains(query.substringAfterLast('.'), ignoreCase = true) }
            .sorted().partition { it.substringAfterLast('.') == query }
        // no need to ask again when it is clear what is meant
        exact.singleOrNull()?.let { name -> signatures(name, page)?.let { return it } }
        val found = exact + similar
        require(found.isNotEmpty()) { "Nothing there is named like '$query'" }
        val pages = found.chunked(NAMES)
        val index = page.coerceAtMost(pages.size)
        return pages[index - 1].joinToString("\n", prefix = "// names with \"$query\" [page $index/${pages.size}]\n")
    }

    // a class, and a function named like it, are both there, like the ones of Material
    private fun signatures(name: String, page: Int): String? =
        (names[name] ?: setOf(name)).mapNotNull { known -> introspector.resolve(known, page, SIGNATURES)?.removePrefix("// $known") }
            .mapNotNull { told ->
                val lines = told.lines()
                val open = lines.drop(1).filterNot { line -> HIDDEN.any { line.trimStart().startsWith(it) } }
                // the name to import, and not the one of the file
                if (open.isEmpty()) null else (listOf("// $name${lines.first()}") + open).joinToString("\n")
            }
            .joinToString("\n").ifEmpty { null }

    private fun classNames(file: File): List<String> =
        (if (file.isDirectory) file.walk().filter { it.isFile }.map { it.relativeTo(file).invariantSeparatorsPath }.toList()
        else JarFile(file).use { jar -> jar.entries().asSequence().map { it.name }.toList() })
            .filter { it.endsWith(".class") && !it.startsWith("META-INF/") && it != "module-info.class" }
            .map { it.removeSuffix(".class").replace('/', '.') }

}

/** Of the functions, and the properties, of a file. */
private fun Class<*>.topLevelNames(): Set<String> {
    // a synthetic one might be inline with a reified type, while the others have a $ in their names
    val methods = methods.filter { Modifier.isStatic(it.modifiers) && '$' !in it.name }.map { it.name.substringBefore('-') }
    val constants = fields.filter { Modifier.isStatic(it.modifiers) }.map { it.name }
    // what is a property is told by the introspector, which does not find what is none
    val properties = methods.filter { it.length > 3 && it.startsWith("get") && it[3].isUpperCase() }
        .flatMap { listOf(it.drop(3), it.drop(3).replaceFirstChar(Char::lowercase)) }
    val real = (methods + constants).filterNot { it.startsWith("get") && it.drop(3).replaceFirstChar(Char::lowercase) in properties }
    return (real + properties.filter { it.first().isLowerCase() }).toSet()
}

/** The introspector reads an annotation of Kotlin, which has to be the same class as its own. */
private object OnlyKotlin : ClassLoader(getPlatformClassLoader()) {

    override fun loadClass(name: String, resolve: Boolean): Class<*> =
        if (name.startsWith("kotlin.")) Library::class.java.classLoader.loadClass(name) else super.loadClass(name, resolve)

}

private val LIBRARIES = listOf("phantasia-core", "openrndr-math", "openrndr-shape", "openrndr-color", "orx-", "kotlin-stdlib")

// of the Metadata of Kotlin
private const val CLASS = 1
private const val FILE = 2
private const val FILES = 4

/** What no script can call, though the introspector tells it. */
private val HIDDEN = listOf("internal ", "private ")

private const val SIGNATURES = 40
private const val NAMES = 60
