#!/usr/bin/env bash
# Verify assets/ASSETS_MANIFEST.json: every tracked asset exists, is listed, and matches SHA-256.
# Dev-time helper; canonical check also lives in `omni-guard assets`.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
if [ -x tools/omni-guard/target/release/omni-guard ]; then tools/omni-guard/target/release/omni-guard assets "$ROOT"; exit $?; fi
if [ -x tools/omni-guard/target/release/omni-guard.exe ]; then tools/omni-guard/target/release/omni-guard.exe assets "$ROOT"; exit $?; fi
command -v node >/dev/null 2>&1 || { echo "node or built omni-guard required"; exit 1; }
node -e '
const fs=require("fs"),path=require("path"),crypto=require("crypto");
const m=JSON.parse(fs.readFileSync("assets/ASSETS_MANIFEST.json","utf8"));let bad=0,ok=0;
const listed=new Set(m.map(e=>e.path));
for(const e of m){ if(!fs.existsSync(e.path)){console.log("FAIL missing "+e.path);bad++;continue;}
  const h=crypto.createHash("sha256").update(fs.readFileSync(e.path)).digest("hex");
  if(h!==String(e.sha256).toLowerCase()){console.log("FAIL sha256 mismatch "+e.path);bad++;} else ok++; }
for(const dir of ["assets/catalogs","assets/fonts","assets/hyphenation","assets/ambient","assets/tts_rules"]){
  if(!fs.existsSync(dir)) continue;
  for(const f of fs.readdirSync(dir)){ const rel=dir+"/"+f; if(fs.statSync(rel).isFile() && !listed.has(rel)){ console.log("WARN unlisted asset "+rel); } }
}
console.log("verify-assets: "+ok+" ok, "+bad+" failed"); process.exit(bad?1:0);'
