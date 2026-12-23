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

@file:OptIn(ExperimentalAbiValidation::class)

import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    id("phantasia.convention")
}

description = "Renders the scenes of Phantasia with Google Filament"

kotlin {

    explicitApi()

    abiValidation()

    // on macOS it renders with Metal, on Windows and Linux with Vulkan.
    // There is no macosArm64 target yet: filament-kmp publishes none
    jvm()

    sourceSets {

        commonMain {
            dependencies {
                api(project(":phantasia-core"))
                // the engine and the surface are given to the renderer by the application
                api(libs.filament)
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
