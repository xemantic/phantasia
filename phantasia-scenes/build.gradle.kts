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

// The scripts are executed by the server, this module gives them a classpath in the IDE,
// and compiles the examples, to tell when a change of the DSL breaks them.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

description = "The scripts of scenes: the examples, and the drafts, which git ignores"

val javaTarget = libs.versions.javaTarget.get()

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(javaTarget)
    }
    sourceSets.main {
        kotlin.setSrcDirs(listOf("examples"))
    }
    // apart from the examples, as an unfinished draft should not fail the build
    target.compilations.create("drafts") {
        defaultSourceSet.kotlin.setSrcDirs(listOf("drafts"))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = javaTarget.toInt()
}

dependencies {
    implementation(project(":phantasia-core"))
    implementation(libs.bundles.orx)
    "draftsImplementation"(project(":phantasia-core"))
    "draftsImplementation"(libs.bundles.orx)
}
