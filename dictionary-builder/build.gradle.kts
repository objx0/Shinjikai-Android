plugins {
    id("org.jetbrains.kotlin.jvm")
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.room:room-common-jvm:2.8.5")
    implementation("org.xerial:sqlite-jdbc:3.41.2.2")
    implementation("org.tukaani:xz:1.10")
}

// Share the Android importer's mapping, normalization and sort rules.
kotlin.sourceSets.main {
    kotlin.srcDir("../app/src/main/java/com/shinjikai/dictionary/data")
    kotlin.include("BuildDictionary.kt", "ApiModels.kt", "ArabicSearch.kt", "OfflineImageSupport.kt",
        "YomitanEntity.kt", "BrowseSort.kt", "ShinjikaiRecord.kt")
}

val input = rootProject.layout.projectDirectory.dir("app/src/main/assets/bundled_dictionary/shinjikai_data")
val assets = layout.buildDirectory.dir("generated/assets")
tasks.register<JavaExec>("buildDictionary") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.shinjikai.dictionary.data.BuildDictionaryKt")
    inputs.dir(input)
    outputs.dir(assets)
    maxHeapSize = "1g"
    args(input.asFile, assets.get().asFile, temporaryDir)
}
