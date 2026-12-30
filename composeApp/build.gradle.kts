import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun readConfig(key: String, defaultValue: String = ""): String {
    return System.getenv(key)?.takeIf { it.isNotBlank() }
        ?: localProps.getProperty(key)?.takeIf { it.isNotBlank() }
        ?: defaultValue
}

fun escapeKotlinString(value: String): String = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("$", "\\$")

val generatedConfigDir = layout.buildDirectory.dir("generated/appConfig/commonMain/kotlin")

val generateAppConfig by tasks.registering {
    val rawSupabaseUrl = readConfig("SUPABASE_URL", "")
    val rawTurnstileSiteKey = readConfig("TURNSTILE_SITE_KEY", "")
    val rawTurnstileBaseUrl = readConfig("TURNSTILE_BASE_URL", "https://jawharatalarab.app")
    val allowNoTurnstileDev = readConfig("ALLOW_NO_TURNSTILE_DEV", "false").equals("true", ignoreCase = true)

    val supabaseUrl = escapeKotlinString(rawSupabaseUrl)
    val supabaseAnonKey = escapeKotlinString(readConfig("SUPABASE_ANON_KEY", ""))
    val branchSlug = escapeKotlinString(readConfig("BRANCH_SLUG", "hay-al-wafaa"))
    val turnstileSiteKey = escapeKotlinString(rawTurnstileSiteKey)
    val turnstileBaseUrl = escapeKotlinString(rawTurnstileBaseUrl)
    val outDir = generatedConfigDir

    inputs.property("supabaseUrl", supabaseUrl)
    inputs.property("supabaseAnonKey", supabaseAnonKey)
    inputs.property("branchSlug", branchSlug)
    inputs.property("turnstileSiteKey", turnstileSiteKey)
    inputs.property("turnstileBaseUrl", turnstileBaseUrl)
    inputs.property("allowNoTurnstileDev", allowNoTurnstileDev)
    outputs.dir(outDir)

    doLast {
        if (!rawTurnstileBaseUrl.startsWith("https://")) {
            throw org.gradle.api.GradleException("TURNSTILE_BASE_URL must start with https:// (got: '$rawTurnstileBaseUrl').")
        }
        if (rawSupabaseUrl.startsWith("https://") && rawTurnstileSiteKey.isBlank() && !allowNoTurnstileDev) {
            throw org.gradle.api.GradleException(
                "TURNSTILE_SITE_KEY is required when SUPABASE_URL is configured. " +
                    "Set ALLOW_NO_TURNSTILE_DEV=true only for local development with CAPTCHA_MODE=disabled_dev_only."
            )
        }
        val pkgDir = outDir.get().asFile.resolve("iq/jawharatalarab/core/config")
        pkgDir.mkdirs()
        pkgDir.resolve("AppConfig.kt").writeText(
            """
            package iq.jawharatalarab.core.config

            object AppConfig {
                const val SUPABASE_URL: String = "$supabaseUrl"
                const val SUPABASE_ANON_KEY: String = "$supabaseAnonKey"
                const val BRANCH_SLUG: String = "$branchSlug"
                const val TURNSTILE_SITE_KEY: String = "$turnstileSiteKey"
                const val TURNSTILE_BASE_URL: String = "$turnstileBaseUrl"

                val isSupabaseConfigured: Boolean
                    get() = SUPABASE_URL.startsWith("https://") && SUPABASE_ANON_KEY.isNotBlank()

                val isTurnstileConfigured: Boolean
                    get() = TURNSTILE_SITE_KEY.isNotBlank()
            }
            """.trimIndent() + "\n"
        )
    }
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generatedConfigDir)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)

                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)

                implementation(libs.supabase.postgrest)
                implementation(libs.supabase.functions)
                implementation(libs.supabase.storage)

                implementation(libs.coil.compose)
                implementation(libs.coil.network.ktor3)
                implementation(libs.multiplatform.settings)
            }
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.multiplatform.settings.test)
        }

        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)
        }

        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

tasks.matching { it.name.startsWith("compile") && it.name.contains("Kotlin") }.configureEach {
    dependsOn(generateAppConfig)
}

android {
    namespace = "iq.jawharatalarab.shop"
    compileSdk = 35

    defaultConfig {
        applicationId = "iq.jawharatalarab.shop"
        minSdk = 24
        targetSdk = 35
        versionCode = 6
        versionName = "1.6.0"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
