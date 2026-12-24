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

package com.xemantic.phantasia.export

import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.com.intellij.psi.PsiErrorElement
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtDestructuringDeclaration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtScriptInitializer

/**
 * Turns a script describing a scene into a file of Kotlin with the function `exported.exportedScene()`, for any platform.
 *
 * A file has only declarations, so what is executed between them becomes properties, which are initialized in the same order.
 * Everything stays in the line it was in, for what the compiler tells to be about the script.
 *
 * @throws IllegalArgumentException if it is not valid Kotlin, does not end with a scene, or has dependencies.
 */
fun scriptToKotlin(script: String): String = parsed(script.replace("\r\n", "\n")) { file ->
    val text = file.text
    fun line(offset: Int) = text.substring(0, offset).count { it == '\n' } + 1

    val errors = PsiTreeUtil.collectElementsOfType(file, PsiErrorElement::class.java)
    require(errors.isEmpty()) {
        errors.joinToString("\n", prefix = "The script is not valid Kotlin:\n") {
            val start = it.textRange.startOffset
            val column = start - (text.lastIndexOf('\n', start - 1) + 1) + 1
            "${line(start)}:$column: ${it.errorDescription}\n  | ${text.lines()[line(start) - 1].trim()}"
        }
    }

    val annotations = file.fileAnnotationList
    annotations?.annotationEntries?.forEach {
        require(it.shortName?.asString() !in ONLY_IN_SCRIPTS) {
            "The script cannot be exported, as its dependencies might not be there for the web:\n${line(it.textRange.startOffset)}: ${it.text}"
        }
    }

    val declarations = file.script?.declarations.orEmpty()
    val last = declarations.lastOrNull()
    require(last is KtScriptInitializer) { "The script does not end with a scene" }

    val edits = mutableListOf<Pair<PsiElement, String>>()
    annotations?.let { edits += it to "" }
    file.packageDirective?.takeIf { it.textLength > 0 }?.let { edits += it to "" }
    var statements = 0
    var destructured = 0
    declarations.forEach {
        when {
            it === last -> edits += it to "internal fun exportedScene(): com.xemantic.phantasia.Scene = ${it.text}"
            // not only expressions are executed, but also loops and assignments
            it is KtScriptInitializer -> edits += it to "private val statement${++statements} = kotlin.run<Unit> { ${it.text} }"
            it is KtDestructuringDeclaration -> edits += it to it.asProperties("destructured${++destructured}")
        }
    }

    val header = listOfNotNull(
        annotations?.annotationEntries?.joinToString(" ") { it.text },
        "package exported; import com.xemantic.phantasia.*; import org.openrndr.math.*; "
    ).joinToString(" ")
    val converted = StringBuilder(text)
    // from the end, for the places of the ones before to stay
    edits.sortedByDescending { it.first.textRange.startOffset }.forEach { [element, replacement] ->
        val missing = element.text.count { it == '\n' } - replacement.count { it == '\n' }
        val range = element.textRange
        converted.replace(range.startOffset, range.endOffset, replacement + "\n".repeat(maxOf(missing, 0)))
    }
    header + converted
}

/** Each name takes itself out of the [whole], so that it means whatever the kind of destructuring means. */
private fun KtDestructuringDeclaration.asProperties(whole: String): String {
    val keyword = if (isVar) "var" else "val"
    val names = entries.joinToString(", ") { it.text }
    val brackets = if (hasSquareBrackets()) "[$names]" else "($names)"
    val pattern = if (isFullForm) brackets else "$keyword $brackets"
    return (listOf("private val $whole = ${initializer!!.text}") + entries.filter { it.name != "_" }.map {
        val own = it.ownValOrVarKeyword?.text ?: keyword
        "$own ${it.name} = kotlin.run { $pattern = $whole; ${it.name} }"
    }).joinToString("; ")
}

private fun <T> parsed(script: String, use: (KtFile) -> T): T {
    val disposable = Disposer.newDisposable("script")
    try {
        // internals of the compiler, but there is no other way to its parser
        @OptIn(CoreEnvironmentDeprecation::class)
        val environment = KotlinCoreEnvironment.createForProduction(
            disposable, CompilerConfiguration.create(), EnvironmentConfigFiles.JVM_CONFIG_FILES
        )
        return use(KtPsiFactory(environment.project, markGenerated = false).createFile("scene.kts", script))
    } finally {
        Disposer.dispose(disposable)
    }
}

private val ONLY_IN_SCRIPTS = setOf("DependsOn", "Repository", "Import", "CompilerOptions")
