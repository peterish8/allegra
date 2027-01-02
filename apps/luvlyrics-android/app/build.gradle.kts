plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Its own id: it installs beside LuvLyrics and cannot reach its data. The upgrade rehearsal passes the real one.
val appId = providers.gradleProperty("appId").orElse("com.peterish8.luvlyrics.next").get()
val apiUrl = providers.gradleProperty("apiUrl").orElse("https://allegravibe.vercel.app").get()
val convexUrl = providers.gradleProperty("convexUrl").orElse("https://neighborly-ocelot-786.convex.cloud").get()
val appVersionCode = providers.gradleProperty("appVersionCode").orElse("1").get().toInt()
val appVersionName = providers.gradleProperty("appVersionName").orElse("2.0.0-dev").get()

android {
    namespace = "com.peterish8.luvlyrics"
    compileSdk = 36
    defaultConfig {
        applicationId = appId
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
        buildConfigField("String", "CONVEX_URL", "\"$convexUrl\"")
        // Plain http is only ever the test server on this computer.
        manifestPlaceholders["cleartext"] = apiUrl.startsWith("http://").toString()
        // Installed over the LuvLyrics people have, it answers to that one's name, links, icon and widgets.
        val replaces = appId == "com.lyricflow.app"; val scheme = if (replaces) "lyricflow" else "luvnext"
        manifestPlaceholders["appLabel"] = if (replaces) "LuvLyrics" else "LuvLyrics Next"; manifestPlaceholders["replaces"] = replaces.toString()
        manifestPlaceholders["linkScheme"] = scheme
        buildConfigField("String", "LINK_SCHEME", "\"$scheme\"")
    }
    buildTypes {
        release {
            isMinifyEnabled = !project.hasProperty("quick") // -Pquick: runs like a release and builds in a third of the time
            isShrinkResources = !project.hasProperty("quick")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Phones are one of these two. The reader of covers would weigh 23 MB more for computers that pretend to be one.
            // -PanyChip keeps those in: measured through a translator, a full build would look slow.
            if (!project.hasProperty("quick") && !project.hasProperty("anyChip")) ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            // The release workflow supplies the production key through the environment; local builds stay debug-signed.
            val keyStore = System.getenv("ANDROID_RELEASE_KEYSTORE_PATH")
            if (!keyStore.isNullOrBlank()) {
                signingConfig = signingConfigs.create("release") {
                    storeFile = file(keyStore)
                    storePassword = System.getenv("ANDROID_RELEASE_STORE_PASSWORD")
                    keyAlias = System.getenv("ANDROID_RELEASE_KEY_ALIAS")
                    keyPassword = System.getenv("ANDROID_RELEASE_KEY_PASSWORD")
                }
            } else {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    // Native code is packed, so the download is less than half as large.
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"; jniLibs.useLegacyPackaging = true }
    // The check on GitHub runs the whole of lint, so a release build does not run part of it again.
    lint { checkReleaseBuilds = false }
    testOptions { unitTests.isIncludeAndroidResources = true; unitTests.all {
        it.maxParallelForks = providers.gradleProperty("forks").orNull?.toInt() ?: 3
        // What went wrong stands in the log itself: on GitHub the report is one more download away.
        it.testLogging { events(org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
        // The booth draws real pages on this computer: tools/booth.sh. Shaders, blur and shadows need the hardware renderer.
        it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
        // A test never reaches the live server: its answers change from day to day, and what it sends counts towards the month's allowance.
        // Everything but this computer goes to a door that is shut. Robolectric may still fetch its Android.
        for (kind in listOf("http", "https")) { it.systemProperty("$kind.proxyHost", "127.0.0.1"); it.systemProperty("$kind.proxyPort", "9") }
        it.systemProperty("http.nonProxyHosts", "localhost|127.*|repo1.maven.org|repo.maven.apache.org")
        if (System.getenv("BOOTH") == null) it.exclude("**/booth/**")
        System.getenv("BOOTH")?.let { steps -> it.inputs.property("booth", steps); it.outputs.upToDateWhen { false }; it.maxHeapSize = if (System.getenv("BOOTH_REEL") == null) "2g" else "1200m"; it.testLogging.showStandardStreams = true }
    } }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17); optIn.add("androidx.media3.common.util.UnstableApi") } }
room { schemaDirectory("$projectDir/schemas") }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.coil.svg)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.guava)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.session)
    implementation(libs.androidx.palette)
    implementation(libs.okhttp)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    // Reads the words on a cover. The model comes with the app, so it works without Google's services and without a network.
    implementation(libs.mlkit.text)
    // Draws a friend's QR code.
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.room.testing)
}
