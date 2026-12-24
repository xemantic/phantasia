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

@file:OptIn(ExperimentalWasmDsl::class, ExperimentalAbiValidation::class)

import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    id("phantasia.convention")
}

description = "The scene model of Phantasia, and the DSL describing a scene, independent of what renders it"

kotlin {

    explicitApi()

    abiValidation()

    jvm()

    js {
        browser()
        nodejs {
            testTask {
                // the 2 seconds given by default are not enough on a machine busy with the other tests
                useMocha { timeout = "30s" }
            }
        }
        binaries.library()
    }

    wasmJs {
        browser()
        nodejs()
        d8()
        binaries.library()
    }

    // no other targets: openrndr-math, and openrndr-shape, have none

    sourceSets {

        commonMain {
            dependencies {
                // the points and the directions a scene is described with
                api(libs.openrndr.math)
                // the colors of all what has one
                api(libs.openrndr.color)
                // the outlines of plates, with the operations on them
                api(libs.openrndr.shape)
                implementation(libs.kotlinx.serialization.json)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.xemantic.kotlin.test)
            }
        }

    }

}
