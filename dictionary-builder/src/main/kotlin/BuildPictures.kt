package com.shinjikai.dictionary.data

import java.io.File
import java.io.SequenceInputStream
import java.security.MessageDigest
import java.util.Collections
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream

/** Keep the original encoding. A prefix also protects filenames starting with '_' from AAPT. */
fun main(args: Array<String>) {
    require(args.size > 1) { "Missing dictionary picture archives" }
    val root = File(args.first()).resolve("bundled_dictionary")
    root.deleteRecursively()
    val pictures = root.resolve("pictures")
    check(pictures.mkdirs())
    val byContent = mutableMapOf<String, String>()
    val locations = sortedMapOf<String, String>()
    val chunks = args.drop(1).map { File(it).inputStream().buffered() }
    SequenceInputStream(Collections.enumeration(chunks)).use { input ->
        TarArchiveInputStream(XZInputStream(input).buffered()).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name.removePrefix("./").removePrefix("yomitan_images/")
                require(entry.isFile && name.matches(Regex("""[A-Za-z0-9_-]+\.[A-Za-z0-9]+""")))
                require(name !in locations && entry.size in 1..32L * 1024 * 1024)
                val data = tar.readBytes()
                check(data.size.toLong() == entry.size)
                val hash = java.util.Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(data)
                )
                locations[name] = byContent.getOrPut(hash) {
                    val file = pictures.resolve("p_$name")
                    file.writeBytes(data)
                    file.name
                }
            }
        }
    }
    check(locations.isNotEmpty())
    root.resolve("pictures.tsv").bufferedWriter().use { writer ->
        locations.forEach { (name, file) -> writer.write("$name\t$file\n") }
    }
    println("${locations.size} picture names, ${byContent.size} unique pictures")
}
