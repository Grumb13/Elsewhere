plugins {
    alias(libs.plugins.android.application)
}

val customDebugKeystore = System.getenv("HINTER_DEBUG_KEYSTORE")
    ?.takeIf { it.isNotBlank() }
    ?.let(::file)

val releaseKeystorePath = System.getenv("HINTER_RELEASE_KEYSTORE")?.takeIf { it.isNotBlank() }
val releaseStorePassword = System.getenv("HINTER_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = System.getenv("HINTER_RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("HINTER_RELEASE_KEY_PASSWORD")
val hasReleaseSigning = releaseKeystorePath != null &&
    file(releaseKeystorePath).isFile &&
    !releaseStorePassword.isNullOrEmpty() &&
    !releaseKeyAlias.isNullOrEmpty() &&
    !releaseKeyPassword.isNullOrEmpty()
val signReleaseWithDebug = providers.gradleProperty("signReleaseWithDebug").orNull == "true"
val omitLabReader = providers.gradleProperty("omitLabReader").orNull == "true"

android {
    namespace = "dev.grumb13.hinter"
    compileSdk = 37

    buildFeatures {
        buildConfig = true
        aidl = true
        resValues = true
    }

    lint {
        // Offline builds do not cache com.android.tools.lint:lint-gradle; keep release lint active online.
        checkReleaseBuilds = !gradle.startParameter.isOffline
    }

    defaultConfig {
        applicationId = "dev.grumb13.elsewhere"
        minSdk = 29
        targetSdk = 37
        versionCode = 117
        versionName = "2.2.1"

        resValue("string", "app_name", "Elsewhere")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            if (customDebugKeystore != null && customDebugKeystore.isFile) {
                storeFile = customDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "Elsewhere Debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // CI snapshots (manual release-workflow runs) mark their versionName so
            // they cannot be mistaken for the tagged release with the same versionCode.
            providers.gradleProperty("hinterVersionSuffix").orNull
                ?.takeIf { it.isNotBlank() }
                ?.let { versionNameSuffix = it }
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else if (signReleaseWithDebug) {
                signingConfig = signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("compat") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
        }
        // Side-by-side phone builds, never published.
        create("lab") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-stability-lab"
            resValue("string", "app_name", "Elsewhere Hybrid")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    sourceSets {
        if (providers.gradleProperty("engineProbe").orNull == "true") {
            getByName("debug").jniLibs.srcDir(layout.buildDirectory.dir("engineProbe").get().asFile)
        }
        for (type in if (omitLabReader) listOf("release") else listOf("debug", "lab", "release"))
            getByName(type).jniLibs.srcDir(layout.buildDirectory.dir("rustJni").get().asFile)
        getByName("main") {
            aidl.directories.add("aidl")
        }
    }

    // No Google-encrypted dependency block in the APK: it serves only Play, and
    // F-Droid/IzzyOnDroid and reproducibility checks flag it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// Every lab build given to a phone needs a higher number than the last: Shizuku only replaces the
// helper process (RootService) when the number changes.
androidComponents {
    val releaseCode = requireNotNull(android.defaultConfig.versionCode)
    val labCode = providers.gradleProperty("labVersionCode").map { it.toInt() }.orElse(releaseCode + 1)
    onVariants(selector().withBuildType("lab")) { v ->
        v.outputs.forEach { it.versionCode.set(labCode.map { code -> require(code > releaseCode); code }) }
    }
}

val buildLabReader by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine("bash", "native/build.sh")
    inputs.files(rootProject.file("native/build.sh"), rootProject.file("native/reader.rs"))
    inputs.files(rootProject.file("native/kernels.rs"), rootProject.file("native/frames.rs"), rootProject.file("native/panel.rs"), rootProject.file("native/arrays.c"))
    outputs.dir(layout.buildDirectory.dir("rustJni"))
}

tasks.matching {
    it.name in setOf("mergeReleaseJniLibFolders", "preReleaseBuild") ||
        (!omitLabReader && it.name in setOf("mergeDebugJniLibFolders", "preDebugBuild", "mergeLabJniLibFolders", "preLabBuild"))
}
    .configureEach { dependsOn(buildLabReader) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.shizuku)
    implementation(libs.shizukuProvider)
    implementation(libs.hiddenApi)
    implementation(libs.dynamicanimation)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
