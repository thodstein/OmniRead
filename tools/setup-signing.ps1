#requires -Version 5.1
<#
.SYNOPSIS
  OmniRead release keystore bootstrap for Windows PowerShell 5.1+ (mirror of setup-signing.sh).
.DESCRIPTION
  Creates .signing\omniread-release.jks (RSA 4096, 10000 days), writes the certificate SHA-256
  fingerprint (lowercase, no colons) to app\signing-fingerprint.txt and uploads
  KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD via `gh secret set`.
  The keystore is never committed. Pass -NoUpload to skip GitHub Secrets.
#>
param([string]$Repo = 'thodstein/OmniRead', [switch]$NoUpload, [switch]$Force)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$alias = if ($env:OMNIREAD_KEY_ALIAS) { $env:OMNIREAD_KEY_ALIAS } else { 'omniread' }
$store = if ($env:OMNIREAD_KEYSTORE_FILE) { $env:OMNIREAD_KEYSTORE_FILE } else { Join-Path $root '.signing\omniread-release.jks' }
$chars = ([char[]](48..57 + 65..90 + 97..122))
$rand = -join ($chars | Get-Random -Count 20)
$storePass = if ($env:OMNIREAD_KEYSTORE_PASSWORD) { $env:OMNIREAD_KEYSTORE_PASSWORD } else { "OmniRead-$rand!7" }
$keyPass = if ($env:OMNIREAD_KEY_PASSWORD) { $env:OMNIREAD_KEY_PASSWORD } else { $storePass }
$keytool = (Get-Command keytool -ErrorAction SilentlyContinue).Source
if (-not $keytool -and $env:JAVA_HOME) { $keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe' }
if (-not $keytool) { throw 'keytool not found (install JDK 17+)' }
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $store) | Out-Null

if ((Test-Path $store) -and -not $Force) {
  Write-Host "Keystore already exists: $store (use -Force only if you accept breaking updates for installed users)"
} else {
  & $keytool -genkeypair -v -keystore $store -alias $alias -keyalg RSA -keysize 4096 -validity 10000 `
    -storepass $storePass -keypass $keyPass -dname 'CN=OmniRead, OU=OmniRead, O=OmniRead, L=Local, ST=Local, C=RU' 2>&1 | Out-Null
  if ($LASTEXITCODE -ne 0) { throw "keytool failed with exit code $LASTEXITCODE" }
  Write-Host "Generated keystore: $store (alias $alias)"
}

$listOut = (& $keytool -list -v -keystore $store -alias $alias -storepass $storePass 2>&1 | Out-String)
$fpr = $null
foreach ($line in ($listOut -split "`r?`n")) {
  if ($line -match 'SHA256:\s*([0-9A-Fa-f:]+)') { $fpr = ($Matches[1] -replace ':', '').ToLowerInvariant(); break }
}
if (-not $fpr) { throw 'Could not read SHA-256 certificate fingerprint' }
New-Item -ItemType Directory -Force -Path (Join-Path $root 'app') | Out-Null
[IO.File]::WriteAllText((Join-Path $root 'app\signing-fingerprint.txt'), "$fpr`n", (New-Object Text.UTF8Encoding($false)))
Write-Host "Certificate SHA-256 fingerprint: $fpr"

if ($NoUpload) { Write-Host '-NoUpload: skipping GitHub Secrets upload'; exit 0 }
$gh = (Get-Command gh -ErrorAction SilentlyContinue).Source
if (-not $gh) { Write-Host 'gh not installed; upload secrets manually.'; exit 0 }
$old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
& gh auth status *> $null; $authed = ($LASTEXITCODE -eq 0); $ErrorActionPreference = $old
if (-not $authed) { Write-Host 'gh is not authenticated; upload secrets manually.'; exit 0 }
$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($store))
$b64 | & gh secret set KEYSTORE_BASE64 --repo $Repo
$storePass | & gh secret set KEYSTORE_PASSWORD --repo $Repo
$alias | & gh secret set KEY_ALIAS --repo $Repo
$keyPass | & gh secret set KEY_PASSWORD --repo $Repo
Write-Host "Uploaded secrets KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD to $Repo"
Write-Host "Back up $store securely; it is gitignored."
