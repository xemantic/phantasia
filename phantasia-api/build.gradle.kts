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
    alias(libs.plugins.kotlin.plugin.serialization)
    id("phantasia.convention")
}

description = "The operations of Phantasia, as called by an agent, whether from a script or through the command line"

kotlin {

    explicitApi()

    abiValidation()

    // the server, and the agents executing Kotlin scripts
    jvm()

    // the web applications of such agents
    js {
        browser()
        nodejs()
        binaries.library()
    }

    // the command line tool
    macosArm64()
    linuxX64()
    linuxArm64()
    mingwX64()

    sourceSets {

        commonMain {
            dependencies {
                api(libs.kotlinx.serialization.core)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.xemantic.kotlin.test)
            }
        }

    }

}
