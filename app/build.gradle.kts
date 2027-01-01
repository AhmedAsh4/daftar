plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.ahmedashraaff.daftar"
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "dev.ahmedashraaff.daftar"
        minSdk = 29
        targetSdk = 36
        versionCode = 14
        versionName = "1.2.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Unoptimised inference would take minutes, also in a debug build.
        externalNativeBuild.cmake {
            arguments("-DCMAKE_BUILD_TYPE=Release")
            targets("daftar_models")
        }
    }

    externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }

    buildTypes {
        // Only 64-bit ARM phones are fast enough for a model. On others Daftar works without one.
        debug { externalNativeBuild.cmake { abiFilters("arm64-v8a", "x86_64") } }
        // It is also the only kind of phone a release installs on: the libraries for the others were a third of the download.
        release {
            ndk { abiFilters += "arm64-v8a" }
            externalNativeBuild.cmake { abiFilters("arm64-v8a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // A debug build that installs beside Daftar as an app of its own, with its own data.
        create("preview") {
            isDebuggable = true
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            signingConfig = signingConfigs.getByName("debug")
            ndk { abiFilters += "arm64-v8a" }
            externalNativeBuild.cmake { abiFilters("arm64-v8a") }
        }
        // The release build with a way in for tools/bench, as an app of its own. It also runs on the emulator, so its size says nothing.
        create("bench") {
            initWith(getByName("release"))
            isProfileable = true
            applicationIdSuffix = ".bench"
            versionNameSuffix = "-bench"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            // tools/bench/baseline_profile.py needs the names as they are in the code.
            if (providers.gradleProperty("profile").isPresent) {
                isMinifyEnabled = false
                isShrinkResources = false
            }
            ndk { abiFilters += "x86_64" }
            externalNativeBuild.cmake { abiFilters("arm64-v8a", "x86_64") }
        }
    }

    // Daftar speaks these two. The libraries bring some eighty more.
    androidResources { localeFilters += listOf("en", "ar") }

    // For Kotlin reflection and a debugger, neither of which is here. One copy of the Apache License stays for all of AndroidX.
    packaging.resources.excludes += listOf(
        "kotlin/**", "DebugProbesKt.bin", "META-INF/*.version", "META-INF/**/*.kotlin_module",
        "META-INF/androidx/{collection,lifecycle,room}/**/LICENSE.txt",
    )

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The tables of every older version, for the tests of an update.
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    testOptions.unitTests.all {
        it.useJUnitPlatform()
        // Real messages, present only on the maintainer's machine. See RealHistoryTest.
        val privateDir = rootProject.layout.projectDirectory.dir("private").asFile
        it.inputs.files(rootProject.fileTree(privateDir) { include("labelled.tsv") })
        it.systemProperty("daftar.privateDir", privateDir.path)
        it.testLogging.showStandardStreams = privateDir.exists()
    }

    // Google's encrypted dependency list is unreadable to users and rejected by F-Droid.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":parsers"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.icons)
    implementation(libs.navigation.compose)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlcipher)
    implementation(libs.work.runtime)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext)
}

/** Daftar's main promise: what it knows stays on the phone. Only online/ may reach the internet, and only for fixed files. */
val checkConnections = tasks.register("checkConnections") {
    val sources = fileTree("src") { include("**/*.kt", "**/*.java", "**/*.cpp"); exclude("main/kotlin/dev/ahmedashraaff/daftar/online/**", "*est/**") } + rootProject.fileTree("parsers/src/main")
    inputs.files(sources)
    doLast {
        val network = Regex("""java\.net\.(?!URLDecoder)|javax\.net|android\.net\.(?!Uri\b)|openConnection|openStream|DownloadManager|WebView|HttpClient|SocketChannel|okhttp|io\.ktor|retrofit|sys/socket""")
        val found = inputs.files.files.filter { network.containsMatchIn(it.readText()) }
        check(found.isEmpty()) { "Only online/ may use the network, not ${found.joinToString { it.name }}" }
    }
}
tasks.named("preBuild") { dependsOn(checkConnections) }
