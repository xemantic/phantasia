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
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.kotlin.plugin.power.assert)
}

description = "The command line tool, by which an agent calls the server"

// a native binary has nowhere to read its version from
val generateVersion = tasks.register("generateVersion") {
    val directory = layout.buildDirectory.dir("generated/version/kotlin")
    val version = version.toString()
    inputs.property("version", version)
    outputs.dir(directory)
    doLast {
        directory.get().file("Version.kt").asFile.writeText(
            "package com.xemantic.phantasia.cli\n\ninternal const val VERSION: String = \"$version\"\n"
        )
    }
}

kotlin {

    compilerOptions {
        extraWarnings = true
        progressiveMode = true
    }

    // not Windows, where starting a server which outlives the command is another thing
    macosArm64()
    linuxX64()
    linuxArm64()

    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.executable(listOf(NativeBuildType.RELEASE)) {
            entryPoint = "com.xemantic.phantasia.cli.main"
            baseName = "phantasia"
        }
    }

    sourceSets {

        commonMain {
            kotlin.srcDir(generateVersion)
            dependencies {
                implementation(project(":phantasia-api"))
                implementation(libs.clikt)
                implementation(libs.kotlinx.io.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.cio)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.ktor.client.mock)
                implementation(libs.xemantic.kotlin.test)
            }
        }

    }

}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
powerAssert {
    functions = listOf("com.xemantic.kotlin.test.assert")
}
