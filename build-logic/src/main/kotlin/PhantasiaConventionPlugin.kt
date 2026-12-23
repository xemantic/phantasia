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

package com.xemantic.phantasia.buildlogic

import com.vanniktech.maven.publish.MavenPublishPlugin
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget
import org.jetbrains.kotlin.powerassert.gradle.PowerAssertGradleExtension
import org.jetbrains.kotlin.powerassert.gradle.PowerAssertGradlePlugin

/**
 * What all the published modules have in common, the targets being for each module to declare:
 * the scene model is made for all of them, a renderer for the ones its engine runs on.
 */
@Suppress("unused") // used by gradle
class PhantasiaConventionPlugin : Plugin<Project> {

    override fun apply(target: Project): Unit = with(target) {

        val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
        val javaTarget = libs.findVersion("javaTarget").get().toString()
        val kotlinTarget = KotlinVersion.fromVersion(libs.findVersion("kotlinTarget").get().toString())

        plugins.apply(PowerAssertGradlePlugin::class.java)
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        extensions.configure<PowerAssertGradleExtension> {
            functions.set(
                listOf(
                    "com.xemantic.kotlin.test.assert",
                    "com.xemantic.kotlin.test.have"
                )
            )
        }

        plugins.apply("org.jetbrains.dokka")
        plugins.apply(MavenPublishPlugin::class.java)

        plugins.withId("org.jetbrains.kotlin.multiplatform") {
            extensions.configure<KotlinMultiplatformExtension> {

                compilerOptions {
                    conventions(kotlinTarget)
                }

                // set up according to https://jakewharton.com/gradle-toolchains-are-rarely-a-good-idea/
                targets.withType(KotlinJvmTarget::class.java).configureEach {
                    compilerOptions {
                        jvmTarget.set(JvmTarget.fromTarget(javaTarget))
                        freeCompilerArgs.add("-Xjdk-release=$javaTarget")
                    }
                }

            }
        }

    }

}

private fun KotlinCommonCompilerOptions.conventions(kotlinTarget: KotlinVersion) {
    apiVersion.set(kotlinTarget)
    languageVersion.set(kotlinTarget)
    extraWarnings.set(true)
    progressiveMode.set(true)
}
