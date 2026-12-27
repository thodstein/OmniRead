#!/usr/bin/env kotlinc -script
// Corpus gate for OmniRead book parsers and Book Doctor.
// The corpus is generated deterministically inside the JUnit suites (cp1251 FB2, FB2.ZIP, EPUB3, PDF text layer,
// PDF scan refusal, DOCX, CBZ, TXT/MD, broken XML), so this script verifies the suites exist and runs them.
import java.io.File

val root = File(System.getProperty("user.dir"))
val suites =
    listOf(
        "core/reader-engine/src/test/kotlin/com/omniread/reader/ReaderContractTest.kt",
        "core/utility-engine/src/test/kotlin/com/omniread/utility/UtilityContractTest.kt",
        "core/eink-engine/src/test/kotlin/com/omniread/eink/EInkContractTest.kt",
    )
val missing = suites.filter { !File(root, it).exists() }
if (missing.isNotEmpty()) {
    println("MISSING parser/utility test suites: $missing")
    kotlin.system.exitProcess(1)
}
println("Parser/utility/e-ink suites present: ${suites.size}")

val isWindows = System.getProperty("os.name").lowercase().contains("win")
val gradlew = if (isWindows) "gradlew.bat" else "./gradlew"
val cmd =
    if (isWindows) {
        listOf("cmd", "/c", gradlew, ":core:reader-engine:test", ":core:utility-engine:test", ":core:eink-engine:test", "--console=plain")
    } else {
        listOf(gradlew, ":core:reader-engine:test", ":core:utility-engine:test", ":core:eink-engine:test", "--console=plain")
    }
val code =
    ProcessBuilder(cmd)
        .directory(root)
        .inheritIO()
        .start()
        .waitFor()
if (code == 0) println("test-formats: PASS") else println("test-formats: FAIL (gradle exit $code)")
kotlin.system.exitProcess(code)
