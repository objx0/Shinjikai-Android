plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
    id("org.jetbrains.kotlin.plugin.compose")
    id("androidx.baselineprofile")
}

val firebaseEnabled = file("google-services.json").isFile
if (firebaseEnabled) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

// The optional Android host suite builds the real dictionary and renders Compose without a device.
val androidHostTests = providers.gradleProperty("androidHostTests").orNull.toBoolean()

android {
    if (androidHostTests) {
        sourceSets.getByName("test").java.srcDir("src/androidHostTest/java")
        testOptions.unitTests.isIncludeAndroidResources = true
    }

    namespace = "com.shinjikai.dictionary"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.shinjikai.dictionary"
        minSdk = 24
        targetSdk = 36
        versionCode = 17
        versionName = "1.22"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    androidResources {
        // AGP expands *.gz during asset merging. Keep the index as *.gzip for a byte-for-byte copy.
        noCompress += setOf("xz", "gz", "gzip", "jpg", "jpeg", "JPG", "png", "webp", "avif")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

kapt {
    correctErrorTypes = true
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.00")

    implementation(composeBom)
    if (firebaseEnabled) {
        implementation(platform("com.google.firebase:firebase-bom:34.16.0"))
        implementation("com.google.firebase:firebase-analytics")
        implementation("com.google.firebase:firebase-crashlytics")
        // Play Services Basement still requests Fragment 1.1.0 transitively.
        // Pin the current stable AndroidX release so it is not packaged in the AAB.
        implementation("androidx.fragment:fragment:1.9.1")
    }
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("io.coil-kt:coil-compose:2.6.0")

    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
    implementation("com.github.ankidroid:Anki-Android:api-v1.1.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    implementation("androidx.room:room-paging:2.8.5")
    implementation("androidx.paging:paging-runtime-ktx:3.5.3")
    implementation("androidx.paging:paging-compose:3.5.3")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    kapt("androidx.room:room-compiler:2.8.5")

    baselineProfile(project(":baselineprofile"))

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    if (androidHostTests) {
        testImplementation(composeBom)
        testImplementation("androidx.compose.ui:ui-test-junit4")
        testImplementation("org.robolectric:robolectric:4.18.1")
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

// Package individually addressable pictures alongside the index and detail groups.
// Use one task across build variants and keep the source JSONL for the update tooling.
val dictionaryAssets = tasks.register<Sync>("prepareDictionaryAssets") {
    dependsOn(":dictionary-builder:buildDictionary", ":dictionary-builder:buildPictures")
    from("src/main/assets") {
        exclude("bundled_dictionary/shinjikai_data/**", "bundled_dictionary/yomitan_images.part*.tar.xz")
    }
    from(project(":dictionary-builder").layout.buildDirectory.dir("generated/pictures"))
    from(project(":dictionary-builder").layout.buildDirectory.dir("generated/assets"))
    into(layout.buildDirectory.dir("generated/dictionaryAssets"))
}
android.sourceSets.getByName("main").assets.setSrcDirs(listOf(layout.buildDirectory.dir("generated/dictionaryAssets")))
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(dictionaryAssets)
}

if (androidHostTests) {
    tasks.withType<Test>().configureEach {
        maxHeapSize = "3g"
        systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    }
}
