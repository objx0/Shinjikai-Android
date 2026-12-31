plugins {
    id("org.jetbrains.kotlin.jvm")
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.room:room-common-jvm:2.8.5")
    implementation("org.xerial:sqlite-jdbc:3.41.2.2")
    implementation("org.tukaani:xz:1.10")
    implementation("org.apache.commons:commons-compress:1.27.1")
}

// Share the Android importer's mapping, normalization and sort rules.
kotlin.sourceSets.main {
    kotlin.srcDir("../app/src/main/java/com/shinjikai/dictionary/data")
    kotlin.include("BuildPictures.kt", "BuildDictionary.kt", "ApiModels.kt", "ArabicSearch.kt", "OfflineImageSupport.kt",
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

val pictureArchives = rootProject.fileTree("app/src/main/assets/bundled_dictionary") {
    include("yomitan_images.part*.tar.xz")
}
val pictures = layout.buildDirectory.dir("generated/pictures")
tasks.register<JavaExec>("buildPictures") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.shinjikai.dictionary.data.BuildPicturesKt")
    inputs.files(pictureArchives)
    outputs.dir(pictures)
    maxHeapSize = "512m"
    args(pictures.get().asFile)
    args(pictureArchives.files.sortedBy { it.name })
}
