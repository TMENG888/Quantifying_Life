#Requires -Version 7.0
param([Parameter(Mandatory)][string]$BuiltApk, [Parameter(Mandatory)][string]$OutputDirectory)
$ErrorActionPreference='Stop'
$projectRoot=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$outputRoot=(Resolve-Path $OutputDirectory).Path
$builtApk=$BuiltApk
$version=(Get-Content -LiteralPath (Join-Path $projectRoot 'package.json') -Raw | ConvertFrom-Json).version
$deliveryApk=Join-Path $outputRoot "zhishi-$version.apk"
if(!(Test-Path -LiteralPath $builtApk)){throw 'Build the signed APK before publishing.'}
if([IO.Path]::GetFullPath($builtApk) -ne [IO.Path]::GetFullPath($deliveryApk)){Copy-Item -LiteralPath $builtApk -Destination $deliveryApk}
if((Get-FileHash -LiteralPath $builtApk).Hash -ne (Get-FileHash -LiteralPath $deliveryApk).Hash){throw 'Published APK differs from the tested build.'}
# Package the tested local APK. Publish source and release assets with publish-github.ps1.
Get-FileHash -LiteralPath $deliveryApk -Algorithm SHA256|Select-Object Hash,Path
