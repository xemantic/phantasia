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

import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetAttribute

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.plugin.power.assert)
}

description = "Turns a script describing a scene into a web page"

val javaTarget = libs.versions.javaTarget.get()

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(javaTarget)
        freeCompilerArgs.add("-Xjdk-release=$javaTarget")
        extraWarnings = true
        progressiveMode = true
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = javaTarget.toInt()
}

val webLibraries = configurations.dependencyScope("webLibraries")
val webLibraryFiles = configurations.resolvable("webLibraryFiles") {
    extendsFrom(webLibraries.get())
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named("kotlin-runtime"))
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.wasm)
        attribute(KotlinWasmTargetAttribute.wasmTargetAttribute, KotlinWasmTargetAttribute.js)
        // the ones of the modules would be directories otherwise
        attribute(Attribute.of("org.jetbrains.kotlin.klib.packaging", String::class.java), "packed")
    }
}

val filamentRuntime = configurations.dependencyScope("filamentRuntime")
val filamentRuntimeJar = configurations.resolvable("filamentRuntimeJar") { extendsFrom(filamentRuntime.get()) }

// the optimizer of WebAssembly, a native program, so a distribution has only the one for the platform it is made on
val binaryenPlatform = run {
    val arm = System.getProperty("os.arch") == "aarch64"
    val system = System.getProperty("os.name").lowercase()
    when {
        "mac" in system -> if (arm) "arm64-macos" else "x86_64-macos"
        "linux" in system -> if (arm) "aarch64-linux" else "x86_64-linux"
        "windows" in system -> if (arm) "arm64-windows" else "x86_64-windows"
        else -> throw GradleException("No Binaryen for $system")
    }
}

repositories {
    ivy("https://github.com/WebAssembly/binaryen/releases/download") {
        patternLayout { artifact("version_[revision]/binaryen-version_[revision]-[classifier].[ext]") }
        metadataSources { artifact() }
        content { includeModule("com.github.webassembly", "binaryen") }
    }
}

val binaryen = configurations.dependencyScope("binaryen")
val binaryenArchive = configurations.resolvable("binaryenArchive") { extendsFrom(binaryen.get()) }

dependencies {
    binaryen("com.github.webassembly:binaryen:${libs.versions.binaryen.get()}:$binaryenPlatform@tar.gz")
    webLibraries(project(":phantasia-player"))
    webLibraries(libs.bundles.orx)
    filamentRuntime(libs.filament.web.runtime)

    // the parser of the scripts, and the compiler for the web
    implementation(libs.kotlin.compiler)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.xemantic.kotlin.test)
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
powerAssert {
    functions = listOf("com.xemantic.kotlin.test.assert")
}

// so that an export needs neither Gradle nor the network
val web = tasks.register<Zip>("web") {
    archiveFileName = "web.zip"
    destinationDirectory = layout.buildDirectory.dir("web")
    from(webLibraryFiles)
    from(filamentRuntimeJar.map { jars -> jars.map { zipTree(it) } }) {
        // without the compiler of shaders, which are compiled already
        include("filament-kmp.js", "filament-kmp.wasm")
    }
    from(binaryenArchive.map { archives -> archives.map { tarTree(it) } }) {
        include("*/bin/wasm-opt*", "*/lib/libbinaryen.dylib")
        eachFile { path = path.substringAfter('/') }
        includeEmptyDirs = false
    }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

tasks.processResources {
    from(web) { into("com/xemantic/phantasia/export") }
}

tasks.test {
    useJUnitPlatform()
}
