#Requires -Version 5.1
param([Parameter(Mandatory)][string]$Version)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath (Join-Path $PSScriptRoot '..')
$sourceVersion = (Get-Content -LiteralPath package.json -Raw | ConvertFrom-Json).version
if ($Version -notmatch '^\d+\.\d+\.\d+$' -or $Version -ne $sourceVersion) {
    throw "Expected $Version, but checked-out source is $sourceVersion"
}
if ((git branch --show-current) -ne 'main' -or @(git status --porcelain).Count -or
    (git rev-parse HEAD) -ne (git rev-parse origin/main)) {
    throw 'Run from a clean main branch synced with origin/main on the original signing computer.'
}
$notes = (Resolve-Path -LiteralPath "docs/releases/v$Version.md").Path
$build = "E:\Codex\work\zhishi-v$Version-$([guid]::NewGuid().ToString('N'))"
$apk = Join-Path $build "zhishi-$Version.apk"
& node --test test/*.test.cjs
if ($LASTEXITCODE -ne 0) { throw 'Tests failed. Release stopped.' }
& ./tools/build.ps1 -BuildDir $build -Output $apk
& ./tools/publish-github.ps1 -BuiltApk $apk -NotesFile $notes -OutputDirectory "E:\Codex\outputs\zhishi-v$Version"
