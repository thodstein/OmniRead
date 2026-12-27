#!/usr/bin/env bash
# Build assets/models_manifest.json for PRE-CONVERTED ONNX/GGML/Bergamot artifacts and
# mirror large files (>50 MB) to the `models-v1` GitHub Release with SHA-256. No Python.
#   usage: tools/build-models-manifest.sh            # verify local cache if present, (re)write manifest
#          tools/build-models-manifest.sh --upload   # download missing artifacts, hash, upload to models-v1
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
MANIFEST="assets/models_manifest.json"
CACHE="${OMNIREAD_MODELS_CACHE:-.models-cache}"
REPO="${GH_REPO:-thodstein/OmniRead}"
TAG="models-v1"
UPLOAD=0
[ "${1:-}" = "--upload" ] && UPLOAD=1

hash_file() { if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }
size_file() { wc -c < "$1" | tr -d ' '; }

command -v node >/dev/null 2>&1 || { echo "node is required for JSON manifest rewriting (dev tooling only)"; exit 1; }
node -e '
const fs=require("fs");
const manifest=JSON.parse(fs.readFileSync("assets/models_manifest.json","utf8"));
const cache=process.env.OMNIREAD_MODELS_CACHE||".models-cache";
const upload=process.argv[1]==="1", tag=process.argv[2], repo=process.argv[3];
const cp=require("child_process");
for(const m of manifest.models){
  const local=cache+"/"+m.file;
  if(upload && !fs.existsSync(local)){
    fs.mkdirSync(cache,{recursive:true});
    console.log("downloading",m.file,"from",m.url);
    const r=cp.spawnSync("curl",["-fL","--retry","3","-o",local,m.url],{stdio:"inherit"});
    if(r.status!==0){ console.error("download failed:",m.file); process.exit(1); }
  }
  if(fs.existsSync(local)){
    const buf=fs.readFileSync(local);
    const sha=require("crypto").createHash("sha256").update(buf).digest("hex");
    m.sha256=sha; m.bytes=buf.length;
    console.log("hashed",m.file,sha.slice(0,16)+"…",buf.length,"bytes");
    if(upload && buf.length>50*1024*1024){
      const r=cp.spawnSync("gh",["release","upload",tag,local,"--repo",repo,"--clobber"],{stdio:"inherit"});
      if(r.status!==0){ console.error("gh release upload failed for",m.file); process.exit(1); }
    }
  } else if(!m.sha256 || m.sha256.length!==64){
    console.error("no local artifact and no pinned sha256 for",m.file,"(run with --upload on a machine with network)");
    process.exit(1);
  }
}
fs.writeFileSync("assets/models_manifest.json",JSON.stringify(manifest,null,2)+"\n","utf8");
console.log("wrote assets/models_manifest.json ("+manifest.models.length+" models)");
' "$UPLOAD" "$TAG" "$REPO"

if [ "$UPLOAD" = "1" ]; then
  if gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then echo "release $TAG exists"; else gh release create "$TAG" --repo "$REPO" --title "OmniRead models-v1" --notes "Pre-converted ONNX/GGML/Bergamot model artifacts mirrored for OmniRead (SHA-256 in assets/models_manifest.json). No Python conversion."; fi
  echo "Uploaded large artifacts (>50 MB) from $CACHE to release $TAG"
fi
