#!/usr/bin/env kotlinc -script
// Corpus gate for OmniRead parsers and Book Doctor. Delegates to the JVM Gradle test suites that
// host the parser corpus (core/reader-engine, core/utility-engine) and checks fixtures exist.
// Run: kotlinc -script tools/test-formats.kts   (or simply `./gradlew :core:reader-engine:test :core:utility-engine:test`)
import java.io.File

val root = File(System.getProperty("user.dir"))
val fixtures = File(root, "core/reader-engine/src/test/resources/corpus")
val expected = listOf("cp1251.fb2", "epub3.epub", "sample.pdf", "broken.xml", "sample.fb2.zip", "sample.cbz", "sample.txt")
var missing = expected.filter { !File(fixtures, it).exists() }
println("Corpus dir: ${fixtures.path} (${fixtures.listFiles()?.size ?: 0} files)")
if (missing.isNotEmpty()) {
    println("MISSING fixtures: $missing")
    kotlin.system.exitProcess(1)
}

val isWindows = System.getProperty("os.name").lowercase().contains("win")
val gradlew = if (isWindows) "gradlew.bat" else "./gradlew"
val pb =
    ProcessBuilder(
        if (isWindows) {
            listOf(
                "cmd",
                "/c",
                gradlew,
                ":core:reader-engine:test",
                ":core:utility-engine:test",
                "--console=plain",
            )
        } else {
            listOf(gradlew, ":core:reader-engine:test", ":core:utility-engine:test", "--console=plain")
        },
    ).directory(root)
        .inheritIO()
val code = pb.start().waitFor()
if (code == 0) println("test-formats: PASS") else println("test-formats: FAIL (gradle exit $code)")
kotlin.system.exitProcess(code)
