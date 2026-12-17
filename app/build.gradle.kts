plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "org.partituras.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.partituras.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 95
        versionName = "1.1.7"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Cloudflare signed releases use https://pentario.pages.dev/version.json from the manual workflow.
        // Blank until the publisher provides a real Cloudflare domain; no hidden endpoint.
        val feed = providers.gradleProperty("pentarioUpdatesUrl").orNull.orEmpty().trim()
        require(feed.isEmpty() || (feed.startsWith("https://") && !feed.contains('"') && !feed.contains('\\'))) {
            "pentarioUpdatesUrl must be a quoted-safe HTTPS URL"
        }
        buildConfigField("String", "PENTARIO_UPDATE_URL", "\"${feed}\"")
        val channel = providers.gradleProperty("pentarioDistribution").orNull ?: "cloudflare"
        require(channel == "cloudflare" || channel == "fdroid")
        buildConfigField("String", "PENTARIO_DISTRIBUTION", "\"${channel}\"")
    }

    // Stable development certificate: GitHub's ephemeral debug keystore changes
    // between runs and prevents installation of subsequent APKs over older builds.
    // This keystore is exclusively for DEBUG builds; never use it for production.
    val devKeyFile = file("dev-signing/pentario-debug.p12")
    signingConfigs {
        // Never ship a production signing key in source ZIP or GitHub repository.
        val keystore = System.getenv("PENTARIO_RELEASE_KEYSTORE")
        if (!keystore.isNullOrBlank()) {
            create("pentarioProduction") {
                storeFile = file(keystore)
                storePassword = System.getenv("PENTARIO_RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("PENTARIO_RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("PENTARIO_RELEASE_KEY_PASSWORD")
            }
        }
        // A private testing ZIP may carry a dedicated debug signing key.
        // Public sources fall back to Android's per-developer debug key.
        if (devKeyFile.isFile) {
            create("pentarioDevelopment") {
                storeFile = devKeyFile
                storePassword = "pentario-dev-debug"
                keyAlias = "pentario-debug"
                keyPassword = "pentario-dev-debug"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Installable alongside the published 1.0: redesign tests must not
            // replace the production-signed app or its local scores.
            applicationIdSuffix = ".redesign"
            signingConfig = signingConfigs.findByName("pentarioDevelopment") ?: signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("pentarioProduction")?.let { signingConfig = it }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }


    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core-score"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}

// Kotlin 2.2: use the supported compilerOptions API instead of deprecated kotlinOptions.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}


// A source-only ZIP intentionally does not ship its PCM asset. GitHub Actions
// renders it from MIT FluidR3Mono *before* Gradle. A missing asset must fail
// loudly rather than shipping an APK that silently falls back to synth mode.
val prepareSampleAsset = tasks.register<Exec>("prepareSampleAsset") {
    workingDir = rootProject.projectDir
    commandLine("bash", "scripts/prepare-mit-samples.sh")
}
val validateSampleAsset = tasks.register("validateSampleAsset") {
    dependsOn(prepareSampleAsset)
    doLast {
        val bank = file("src/main/assets/soundbank/pentario-samples-v1.psb")
        require(bank.isFile && bank.length() in 1..(14L * 1024 * 1024)) {
            "No MIT sample bank. Generate with scripts/generate-sampled-bank.py before building Android."
        }
        val header = bank.inputStream().use { it.readNBytes(8) }
        require(String(header, Charsets.US_ASCII) == "PENTSM01") {
            "Unexpected PCM sample bank format"
        }
        val trace = file("src/main/assets/soundbank/GENERATED_FROM.txt")
        require(trace.isFile && trace.readText().contains("FluidR3Mono_GM.sf3 (MIT)")) {
            "Missing proof of MIT SoundFont origin; refuse to build APK"
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(validateSampleAsset)
}
