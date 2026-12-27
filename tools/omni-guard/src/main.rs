//! omni-guard — native policy/asset guard for OmniRead (no Python, no Node on the hot path).
//! Subcommands: policy | assets | license | all

use regex::Regex;
use sha2::{Digest, Sha256};
use std::collections::BTreeSet;
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::process::ExitCode;

const SKIP_DIRS: &[&str] = &[
    ".git",
    ".gradle",
    ".idea",
    "build",
    "target",
    "node_modules",
    ".kotlin",
    "dist",
    ".tmp",
];
const SKIP_FILES: &[&str] = &[
    "policy-guard.sh",
    "policy-guard.ps1",
    "main.rs",
    "AGENTS_MEMORY.md",
    "BODYBUILDHEALTH_TOOLS_AUDIT.md",
    "ITERATION_LOG.md",
];
const TEXT_EXT: &[&str] = &[
    "kt",
    "kts",
    "java",
    "gradle",
    "xml",
    "toml",
    "json",
    "yml",
    "yaml",
    "sh",
    "ps1",
    "rs",
    "c",
    "h",
    "cpp",
    "hpp",
    "cmake",
    "txt",
    "md",
    "properties",
    "pro",
    "js",
    "mjs",
    "ts",
    "html",
    "css",
    "html",
    "conf",
    "cfg",
    "dockerfile",
];
const MAX_SCAN_BYTES: u64 = 1_500_000;

struct Ctx {
    root: PathBuf,
    fails: Vec<String>,
    checks: usize,
}

impl Ctx {
    fn fail(&mut self, rule: &str, detail: &str) {
        self.fails.push(format!("FAIL [{rule}] {detail}"));
    }
    fn rel(&self, p: &Path) -> String {
        p.strip_prefix(&self.root)
            .unwrap_or(p)
            .to_string_lossy()
            .replace('\\', "/")
    }
}

fn walk(dir: &Path, cb: &mut dyn FnMut(&Path, &str)) {
    let Ok(rd) = fs::read_dir(dir) else { return };
    let mut entries: Vec<_> = rd.flatten().collect();
    entries.sort_by_key(|e| e.file_name());
    for e in entries {
        let p = e.path();
        let name = e.file_name().to_string_lossy().to_string();
        let Ok(ft) = e.file_type() else { continue };
        if ft.is_dir() {
            if SKIP_DIRS.contains(&name.as_str()) {
                continue;
            }
            walk(&p, cb);
        } else if ft.is_file() {
            let ext = p
                .extension()
                .and_then(|x| x.to_str())
                .unwrap_or("")
                .to_ascii_lowercase();
            cb(&p, &ext);
        } else if ft.is_symlink() {
            // Do not follow symlinks (avoids loops / escaping the repo).
        }
    }
}

fn read_text(p: &Path) -> Option<String> {
    let meta = fs::metadata(p).ok()?;
    if meta.len() > MAX_SCAN_BYTES {
        return None;
    }
    let mut buf = Vec::new();
    fs::File::open(p)
        .ok()?
        .take(MAX_SCAN_BYTES + 1)
        .read_to_end(&mut buf)
        .ok()?;
    Some(String::from_utf8_lossy(&buf).into_owned())
}

fn policy(root: &Path) -> Vec<String> {
    let mut c = Ctx {
        root: root.to_path_buf(),
        fails: Vec::new(),
        checks: 0,
    };
    let re_gms = Regex::new(r"com\.google\.android\.gms|com\.google\.firebase|com\.google\.android\.play|androidx\.car\.app|com\.google\.android\.gms\.ads").unwrap();
    let re_pycmd =
        Regex::new(r"(^|[^A-Za-z0-9_.-])(python3?|pip3?|pytest|pyinstaller)([^A-Za-z0-9_-]|$)")
            .unwrap();
    let re_style = Regex::new(r"BodyBuildHealth|healthengine").unwrap();
    let mut onnx_libs: Vec<String> = Vec::new();
    let mut r = root.to_path_buf();
    r.push("tools/omni-guard/target");
    let rel_root = root.to_path_buf();

    walk(&rel_root, &mut |p, ext| {
        let name = p
            .file_name()
            .and_then(|x| x.to_str())
            .unwrap_or("")
            .to_string();
        let rel = c.rel(p);
        c.checks += 1;

        // 1. Python files / manifests anywhere.
        if ext == "py" || ext == "pyc" || ext == "pyo" || ext == "ipynb" {
            c.fail("no-python", &format!("Python file present: {rel}"));
            return;
        }
        if matches!(
            name.as_str(),
            "requirements.txt"
                | "pyproject.toml"
                | "setup.py"
                | "Pipfile"
                | "Pipfile.lock"
                | "environment.yml"
                | "poetry.lock"
        ) {
            c.fail(
                "no-python",
                &format!("Python project manifest present: {rel}"),
            );
            return;
        }
        // 2. Duplicate native libs.
        if name == "libonnxruntime.so" {
            onnx_libs.push(rel.clone());
        }
        if SKIP_FILES.contains(&name.as_str())
            || rel.starts_with("docs/")
            || rel.starts_with("third_party/")
        {
            return;
        }
        if ext == "md" {
            return;
        }
        if !TEXT_EXT.contains(&ext) && !name.eq_ignore_ascii_case("dockerfile") {
            return;
        }
        if rel.contains("tools/omni-guard/src/") || rel.starts_with(".agent/skills/") {
            return;
        }
        let text = match read_text(p) {
            Some(t) => t,
            None => return,
        };

        // 3. Forbidden Android dependencies.
        for (i, line) in text.lines().enumerate() {
            let l = line.trim_start();
            if l.starts_with("//") || l.starts_with("*") || l.starts_with("/*") {
                continue;
            }
            if re_gms.is_match(line) {
                c.fail(
                    "no-gms",
                    &format!("{rel}:{}: forbidden dependency/API: {}", i + 1, line.trim()),
                );
            }
        }
        // 4. Python invocations in executable tooling and CI.
        let executable = ext == "sh"
            || ext == "ps1"
            || ext == "yml"
            || ext == "yaml"
            || ext == "kts"
            || ext == "gradle"
            || name.eq_ignore_ascii_case("dockerfile")
            || rel.starts_with("tools/");
        if executable && !rel.starts_with("app/src/test/") {
            for (i, line) in text.lines().enumerate() {
                let l = line.trim_start();
                if l.starts_with('#') || l.starts_with("//") || l.starts_with("*") {
                    continue;
                }
                if re_pycmd.is_match(line) {
                    c.fail(
                        "no-python",
                        &format!("{rel}:{}: python/pip invocation: {}", i + 1, line.trim()),
                    );
                }
            }
        }
        // 5. Design isolation markers in UI / assets shipped to users.
        if rel.starts_with("app/src/main/") || rel.starts_with("web/") {
            if re_style.is_match(&text) {
                c.fail(
                    "no-foreign-style",
                    &format!("{rel}: BodyBuildHealth/healthengine marker in shipped UI code"),
                );
            }
        }
    });

    if onnx_libs.len() > 1 {
        c.fail(
            "single-onnxruntime",
            &format!(
                "duplicate libonnxruntime.so copies: {}",
                onnx_libs.join(", ")
            ),
        );
    }
    if !root.join("LICENSE").exists() {
        c.fail("license", "LICENSE (GNU AGPLv3) is missing");
    } else if let Some(t) = read_text(&root.join("LICENSE")) {
        if !t.contains("GNU AFFERO GENERAL PUBLIC LICENSE") {
            c.fail("license", "LICENSE does not contain the GNU AGPLv3 text");
        }
    }
    if !root.join("THIRD_PARTY_NOTICES.md").exists() {
        c.fail("license", "THIRD_PARTY_NOTICES.md is missing");
    }
    let rel_workflow = root.join(".github/workflows/release.yml");
    if let Some(t) = read_text(&rel_workflow) {
        for marker in [
            "OmniRead-arm64-v8a.apk",
            "OmniRead-eink-lite.apk",
            "OmniRead-universal.apk",
            "SHA256SUMS.txt",
        ] {
            if !t.contains(marker) {
                c.fail(
                    "release-workflow",
                    &format!(".github/workflows/release.yml does not produce {marker}"),
                );
            }
        }
    } else {
        c.fail(
            "release-workflow",
            ".github/workflows/release.yml is missing",
        );
    }
    if c.fails.is_empty() {
        println!(
            "policy-guard: PASS ({} files checked, 0 violations)",
            c.checks
        );
    }
    c.fails
}

fn assets(root: &Path) -> Vec<String> {
    let mut fails = Vec::new();
    let manifest_path = root.join("assets/ASSETS_MANIFEST.json");
    let Some(text) = read_text(&manifest_path) else {
        return vec!["FAIL [assets] assets/ASSETS_MANIFEST.json is missing".into()];
    };
    let Ok(json) = serde_json::from_str::<serde_json::Value>(&text) else {
        return vec!["FAIL [assets] assets/ASSETS_MANIFEST.json is not valid JSON".into()];
    };
    let Some(items) = json.as_array() else {
        return vec!["FAIL [assets] assets/ASSETS_MANIFEST.json must be a JSON array".into()];
    };
    let mut seen = BTreeSet::new();
    let mut checked = 0;
    for item in items {
        let path = item.get("path").and_then(|v| v.as_str()).unwrap_or("");
        let license = item.get("license").and_then(|v| v.as_str()).unwrap_or("");
        let expected = item.get("sha256").and_then(|v| v.as_str()).unwrap_or("");
        let source = item.get("source").and_then(|v| v.as_str()).unwrap_or("");
        if path.is_empty() || license.is_empty() || expected.len() != 64 || source.is_empty() {
            fails.push(format!("FAIL [assets] incomplete manifest entry: {path:?}"));
            continue;
        }
        if !seen.insert(path.to_string()) {
            fails.push(format!("FAIL [assets] duplicate manifest entry: {path}"));
        }
        let full = root.join(path);
        match fs::read(&full) {
            Ok(bytes) => {
                let actual = hex(&Sha256::digest(&bytes));
                if actual != expected.to_lowercase() {
                    fails.push(format!("FAIL [assets] sha256 mismatch for {path}: manifest {expected}, actual {actual}"));
                }
                checked += 1;
            }
            Err(_) => fails.push(format!(
                "FAIL [assets] manifest references missing file: {path}"
            )),
        }
    }
    if fails.is_empty() {
        println!("assets-guard: PASS ({checked} manifest entries verified)");
    }
    fails
}

fn hex(bytes: &[u8]) -> String {
    let mut s = String::with_capacity(bytes.len() * 2);
    for b in bytes {
        s.push_str(&format!("{b:02x}"));
    }
    s
}

fn main() -> ExitCode {
    let args: Vec<String> = std::env::args().collect();
    let cmd = args.get(1).map(String::as_str).unwrap_or("all");
    let root = args
        .get(2)
        .map(PathBuf::from)
        .unwrap_or_else(|| std::env::current_dir().unwrap_or_else(|_| PathBuf::from(".")));
    let mut fails = Vec::new();
    match cmd {
        "policy" => fails.extend(policy(&root)),
        "assets" => fails.extend(assets(&root)),
        "license" => {
            /* covered by policy */
            fails.extend(policy(&root));
        }
        "all" => {
            fails.extend(policy(&root));
            fails.extend(assets(&root));
        }
        other => {
            eprintln!("unknown subcommand {other}; use policy|assets|all");
            return ExitCode::from(2);
        }
    }
    if fails.is_empty() {
        ExitCode::SUCCESS
    } else {
        for f in &fails {
            eprintln!("{f}");
        }
        eprintln!("omni-guard: {} violation(s)", fails.len());
        ExitCode::FAILURE
    }
}

#[allow(dead_code)]
fn _unused(_: &Regex) {}
