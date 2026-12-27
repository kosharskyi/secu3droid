import groovy.json.JsonSlurper
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.ksp.plugin)
    id("com.google.gms.google-services")
    alias(libs.plugins.dagger.hilt.plugin)
    id("com.google.firebase.crashlytics")
    alias(libs.plugins.room.plugin)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
val hasReleaseKeystore = keystorePropertiesFile.exists()
val isReleaseTask = gradle.startParameter.taskNames.any { it.lowercase().contains("release") }
val appVersionCode = 68
val appVersionName = "1.4.0"

if (hasReleaseKeystore) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

val releaseKeyAlias =
    providers.environmentVariable("RELEASE_KEY_ALIAS").orNull ?: keystoreProperties.getProperty("KEY_ALIAS")
val releaseKeyPassword =
    providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull ?: keystoreProperties.getProperty("KEY_PASSWORD")
val releaseStorePassword =
    providers.environmentVariable("RELEASE_STORE_PASSWORD").orNull ?: keystoreProperties.getProperty("KEYSTORE_PASSWORD")
val releaseKeystorePath =
    providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull ?: keystoreProperties.getProperty("KEYSTORE_PATH")
val hasReleaseSigningConfig = listOf(
    releaseKeyAlias,
    releaseKeyPassword,
    releaseStorePassword,
    releaseKeystorePath,
).none { it.isNullOrBlank() }

if (isReleaseTask && !hasReleaseSigningConfig) {
    throw GradleException(
        "Release signing requires RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD, RELEASE_STORE_PASSWORD, and " +
            "RELEASE_KEYSTORE_PATH environment variables or equivalent values in keystore.properties",
    )
}

android {
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "org.secu3.android"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigningConfig) {
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
                storeFile = file(requireNotNull(releaseKeystorePath))
                storePassword = requireNotNull(releaseStorePassword)
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
                "retrofit2.pro",
            )
            if (hasReleaseSigningConfig) {
                signingConfig = signingConfigs.getByName("release")
            }
        }

        debug {
            isDebuggable = true
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
//            versionNameSuffix = "-debug" + "-build" + getDate()
            versionNameSuffix = "-debug"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        targetCompatibility = JavaVersion.VERSION_17
        sourceCompatibility = JavaVersion.VERSION_17
    }

    namespace = "org.secu3.android"
}

room {
    schemaDirectory("$projectDir/schemas")
}

tasks.register("validateVersionTag") {
    group = "verification"
    description = "Checks that the GitHub release tag matches the Android version name"

    val releaseTag = providers.environmentVariable("GITHUB_REF_NAME")
    inputs.property("releaseTag", releaseTag.orElse(""))
    inputs.property("versionName", appVersionName)

    doLast {
        val actualTag = releaseTag.orNull
            ?: throw GradleException("GITHUB_REF_NAME is required to validate a release tag")
        val expectedTag = "v$appVersionName"

        if (actualTag != expectedTag) {
            throw GradleException(
                "Release tag '$actualTag' does not match versionName '$appVersionName'. Expected tag: '$expectedTag'",
            )
        }
    }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.annotation)

    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.service)

    implementation(libs.navigation.compose)

    implementation(libs.androidx.browser)

    implementation(libs.room.runtime)
    implementation(libs.datastore.preferences)
    implementation(libs.androidx.material3.android)
    ksp(libs.room.compiler)

    implementation(libs.gson)
    implementation(libs.commonmark)

    implementation(platform(libs.compose.bom))
    androidTestImplementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    implementation(libs.compose.runtime)
    implementation(libs.compose.viewmodel)
    implementation(libs.compose.lifecycle.runtime)
    implementation(libs.compose.foundation)

    implementation(libs.androidx.activity.compose)


    implementation(libs.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.logging.interceptor)
    implementation(libs.retrofit)

    // Dagger 2
    implementation(libs.dagger.hilt.android)
    ksp(libs.dagger.hilt.compiler)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)


    testImplementation(libs.junit)

    implementation(libs.usb.serial.android)

    androidTestImplementation(libs.ext.junit)
    // Compose UI tests still resolve an older Espresso transitively; keep 3.7.0 explicit for API 37.
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.compose.ui.test.junit4)
}

tasks.register("verifyThirdPartyLicenses") {
    group = "verification"
    description = "Check bundled license documents against the resolved release libraries and fonts"
    val licenses = file("src/main/assets/licenses")
    val fonts = file("src/main/res/font")
    val artifacts = configurations.named("releaseRuntimeClasspath").flatMap { it.incoming.artifacts.resolvedArtifacts }
    doLast {
        val catalog = JsonSlurper().parse(licenses.resolve("catalog.json")) as List<*>
        val ids = mutableSetOf<String>()
        val bundledFonts = mutableSetOf<String>()
        val libraries = mutableSetOf<String>()
        for (item in catalog) {
            val row = item as Map<*, *>
            val id = row["id"] as String
            check(id.matches(Regex("[a-z0-9-]+")) && ids.add(id)) { "Invalid or duplicate ID: $id" }
            val documents = row["documents"] as Map<*, *>
            check(documents.isNotEmpty()) { "No license for $id" }
            for (path in documents.keys) {
                val document = licenses.resolve(path as String)
                check(document.isFile && document.readText().isNotBlank()) { "Missing license for $id: $path" }
            }
            val modules = row["modules"] as? List<*>
            if (modules == null) bundledFonts.add(id)
            else for (module in modules) check(libraries.add(module as String)) { "Duplicate module: $module" }
        }
        val fontIds = fonts.listFiles().orEmpty().map { it.nameWithoutExtension }.toSet()
        check(bundledFonts == fontIds) { "Font catalog mismatch: ${bundledFonts - fontIds}, ${fontIds - bundledFonts}" }
        // Lint-only AAR and empty Guava compatibility artifact. A version change requires another review.
        val excluded = setOf("com.google.dagger:dagger-lint-aar:2.61",
            "com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava")
        val resolved = artifacts.get().map { artifact ->
            val key = artifact.id.componentIdentifier as ModuleComponentIdentifier
            "${key.group}:${key.module}:${key.version}"
        }.toSet() - excluded
        check(resolved == libraries) {
            "Review licenses for ${resolved - libraries}. Remove stale entries: ${libraries - resolved}"
        }
        logger.lifecycle("Verified ${libraries.size} release modules and ${fontIds.size} fonts")
    }
}
