#requires -Version 5.1
<#
.SYNOPSIS
  OmniRead environment doctor (Windows PowerShell 5.1+). No Python required.
.DESCRIPTION
  Checks required and optional tools for building OmniRead locally and in CI:
  git, gh, JDK 17+, Gradle wrapper, Android SDK/platform/build-tools/NDK/CMake,
  adb, Rust + cargo-ndk, keytool, Node (tooling only), plus gh auth state.
  Exit code 0 when all REQUIRED checks pass, 1 otherwise.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\env-doctor.ps1
#>
param([switch]$Json)
$ErrorActionPreference = 'Continue'
$script:Fail = 0
$rows = New-Object System.Collections.ArrayList

function Add-Row([string]$Tool, [string]$Status, [string]$Detail) {
  [void]$rows.Add([pscustomobject]@{ tool = $Tool; status = $Status; detail = $Detail })
  if ($Status -eq 'FAIL') { $script:Fail++ }
}

function Test-Tool([string]$Name, [string]$Cmd, [string[]]$VersionArgs, [string]$Level = 'required') {
  $c = Get-Command $Cmd -ErrorAction SilentlyContinue
  if (-not $c) {
    Add-Row $Name ($(if ($Level -eq 'required') { 'FAIL' } else { 'WARN' })) "not found ($Cmd)"
    return
  }
  $ver = ''
  try { $ver = (& $Cmd @VersionArgs 2>&1 | Out-String).Trim().Split("`n")[0].Trim() } catch { $ver = 'version unknown' }
  Add-Row $Name 'OK' "$($c.Source) :: $ver"
}

Test-Tool 'git' 'git' @('--version')
Test-Tool 'gh' 'gh' @('--version')
Test-Tool 'java' 'java' @('-version')
Test-Tool 'keytool' 'keytool' @('-help') 'optional'
Test-Tool 'cargo' 'cargo' @('--version')
Test-Tool 'rustc' 'rustc' @('--version')
Test-Tool 'cargo-ndk' 'cargo' @('ndk', '--version')
Test-Tool 'node' 'node' @('--version') 'optional'

$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk) {
  $guess = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
  if (Test-Path $guess) { $sdk = $guess }
}
if (-not $sdk -or -not (Test-Path $sdk)) {
  Add-Row 'android-sdk' 'FAIL' 'ANDROID_HOME / ANDROID_SDK_ROOT not set and %LOCALAPPDATA%\Android\Sdk missing'
} else {
  Add-Row 'android-sdk' 'OK' $sdk
  foreach ($part in @('platforms', 'build-tools', 'platform-tools', 'ndk', 'cmake')) {
    $dir = Join-Path $sdk $part
    $items = @()
    if ($part -eq 'platform-tools') { if (Test-Path $dir) { $items = @(Get-ChildItem $dir -Force -ErrorAction SilentlyContinue | Select-Object -First 6 -ExpandProperty Name) } }
    elseif (Test-Path $dir) { $items = @(Get-ChildItem $dir -Directory -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Name) }
    $need = $part -in @('platforms', 'build-tools', 'platform-tools')
    if ($items.Count -gt 0) { Add-Row "sdk/$part" 'OK' ($items -join ', ') }
    else { Add-Row "sdk/$part" ($(if ($need) { 'FAIL' } else { 'WARN' })) 'missing' }
  }
  $adb = Join-Path $sdk 'platform-tools\adb.exe'
  if (Test-Path $adb) { Add-Row 'adb' 'OK' $adb } else { Add-Row 'adb' 'WARN' 'platform-tools\adb.exe missing' }
}

if (Get-Command gh -ErrorAction SilentlyContinue) {
  $auth = (& gh auth status 2>&1 | Out-String)
  if ($LASTEXITCODE -eq 0) {
    $acct = (($auth -split "`n") | Where-Object { $_ -match 'account ' } | Select-Object -First 1)
    Add-Row 'gh-auth' 'OK' ($acct.Trim())
  } else { Add-Row 'gh-auth' 'WARN' 'not logged in (gh auth login)' }
}

$wrapper = Join-Path (Split-Path -Parent $PSScriptRoot) 'gradle\wrapper\gradle-wrapper.properties'
if (Test-Path $wrapper) { Add-Row 'gradle-wrapper' 'OK' (((Get-Content $wrapper) | Where-Object { $_ -match 'distributionUrl' }) -replace 'distributionUrl=', '') }
else { Add-Row 'gradle-wrapper' 'FAIL' 'gradle/wrapper/gradle-wrapper.properties missing' }

if ($Json) { $rows | ConvertTo-Json -Depth 4 } else {
  $rows | Format-Table -AutoSize | Out-String -Width 220 | Write-Output
  Write-Output ("RESULT: " + $(if ($script:Fail -eq 0) { 'PASS' } else { "FAIL ($script:Fail required check(s))" }))
}
exit $(if ($script:Fail -eq 0) { 0 } else { 1 })
