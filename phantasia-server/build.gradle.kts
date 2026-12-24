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

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.plugin.power.assert)
    application
}

description = "Executes the scripts describing scenes, and displays the scenes, on behalf of agents"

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

dependencies {
    // the compiler of the scripts, and the one of the exports, have to be of the same version
    implementation(platform(libs.kotlin.bom))
    implementation(project(":phantasia-api"))
    implementation(project(":phantasia-export"))
    implementation(project(":phantasia-filament"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.server.cio)
    implementation(libs.xemantic.kotlin.introspection)
    implementation(libs.xemantic.kotlin.script)
    // for the scripts
    runtimeOnly(libs.bundles.orx)
    runtimeOnly(libs.slf4j.simple)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.ktor.client.cio)
    testImplementation(libs.xemantic.kotlin.test)
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
powerAssert {
    functions = listOf("com.xemantic.kotlin.test.assert")
}

tasks.test {
    useJUnitPlatform()
    // the test classes share nothing, and most of the time goes to the compiler of the scripts
    maxParallelForks = 3
}

application {
    mainClass = "com.xemantic.phantasia.server.MainKt"
    // Filament is a native library
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
