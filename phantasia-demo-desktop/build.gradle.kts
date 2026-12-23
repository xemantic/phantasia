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

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// the entry point of the desktop application, a module of its own:
// https://kotlinlang.org/docs/multiplatform/multiplatform-project-recommended-structure.html
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

description = "A desktop application displaying a scene of Phantasia in a window"

val javaTarget = libs.versions.javaTarget.get()

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(javaTarget)
        freeCompilerArgs.add("-Xjdk-release=$javaTarget")
        extraWarnings = true
        progressiveMode = true
    }
}

tasks.compileJava {
    options.release = javaTarget.toInt()
}

dependencies {
    implementation(project(":phantasia-filament"))
}

application {
    mainClass = "com.xemantic.phantasia.demo.MainKt"
    // Filament is a native library
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
