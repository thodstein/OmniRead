plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

tasks.register("policyGuard") {
    group = "verification"
    description = "Runs tools/omni-guard (no Python, no GMS, AGPLv3, release workflow markers, asset manifests)."
    doLast {
        val root = rootProject.projectDir
        val isWindows = System.getProperty("os.name").lowercase().contains("win")
        val cargo = if (isWindows) "cargo.exe" else "cargo"
        try {
            val build =
                ProcessBuilder(
                    cargo,
                    "build",
                    "--release",
                    "--quiet",
                    "--manifest-path",
                    "tools/omni-guard/Cargo.toml",
                ).directory(root).inheritIO().start()
            require(build.waitFor() == 0) { "omni-guard cargo build failed" }
            val bin =
                root.resolve(
                    if (isWindows) "tools/omni-guard/target/release/omni-guard.exe" else "tools/omni-guard/target/release/omni-guard",
                )
            val run = ProcessBuilder(bin.absolutePath, "all", root.absolutePath).directory(root).inheritIO().start()
            require(run.waitFor() == 0) { "omni-guard reported policy violations" }
        } catch (e: java.io.IOException) {
            val bash = if (isWindows) "C:/Program Files/Git/bin/bash.exe" else "bash"
            val run = ProcessBuilder(bash, "tools/policy-guard.sh").directory(root).inheritIO().start()
            require(run.waitFor() == 0) { "policy-guard.sh reported policy violations" }
        }
    }
}
