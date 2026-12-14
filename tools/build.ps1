param([string]$Output = '', [string]$BuildDir = 'E:\Codex\work\2026-11-20-chat-input-stress\build')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
& node (Join-Path $PSScriptRoot 'build-meihua-knowledge.cjs')
if($LASTEXITCODE -ne 0){throw 'Meihua knowledge snapshot build failed'}
$build = $BuildDir
if(!(Test-Path 'E:\')){throw 'E drive is unavailable; build output was not redirected to C.'}
$javaDir = (Get-ChildItem (Join-Path $PSScriptRoot 'android/jdk') -Directory | Select-Object -First 1).FullName
$platform = (Get-ChildItem (Join-Path $PSScriptRoot 'android/platform') -Directory | Select-Object -First 1).FullName
$tools = (Get-ChildItem (Join-Path $PSScriptRoot 'android/build-tools') -Directory | Select-Object -First 1).FullName
$androidJar = Join-Path $platform 'android.jar'
$mapJars = @(& (Join-Path $PSScriptRoot 'fetch-map-deps.ps1'))
$env:JAVA_HOME = $javaDir
$env:PATH = (Join-Path $javaDir 'bin') + ';' + $env:PATH
New-Item -ItemType Directory -Force -Path $build,(Join-Path $build 'classes'),(Join-Path $build 'dex'),(Join-Path $build 'generated') | Out-Null
function Invoke-Checked([string]$Program,[string[]]$Arguments) {
  & $Program @Arguments
  if ($LASTEXITCODE -ne 0) { throw "Failed: $Program (exit $LASTEXITCODE)" }
}
Invoke-Checked (Join-Path $tools 'aapt2.exe') @('compile','--dir',(Join-Path $root 'app/src/main/res'),'-o',(Join-Path $build 'resources.zip'))
Invoke-Checked (Join-Path $tools 'aapt2.exe') @('link','-o',(Join-Path $build 'unsigned.apk'),'-I',$androidJar,'--manifest',(Join-Path $root 'app/src/main/AndroidManifest.xml'),'--rename-manifest-package','com.insight.quantlife.v2','--rename-resources-package','com.insight.quantlife.v2','--min-sdk-version','26','--target-sdk-version','35','--version-code','200','--version-name','2.0.0','-A',(Join-Path $root 'app/src/main/assets'),'--java',(Join-Path $build 'generated'),(Join-Path $build 'resources.zip'))
# Windows aapt2 may use backslashes for nested assets; Android AssetManager expects slash paths.
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$assetZip = [IO.Compression.ZipFile]::Open((Join-Path $build 'unsigned.apk'),[IO.Compression.ZipArchiveMode]::Update)
try {
  foreach ($entry in @($assetZip.Entries | Where-Object { $_.FullName.Contains('\') })) {
    $stream = $entry.Open(); $buffer = [IO.MemoryStream]::new()
    try { $stream.CopyTo($buffer) } finally { $stream.Dispose() }
    $safeName = $entry.FullName.Replace('\','/'); $entry.Delete()
    $fixed = $assetZip.CreateEntry($safeName); $out = $fixed.Open()
    try { $buffer.Position=0; $buffer.CopyTo($out) } finally { $out.Dispose(); $buffer.Dispose() }
  }
} finally { $assetZip.Dispose() }
# Preserve upstream theme resources in their original APK paths (ClassLoader resources).
$mapZip = [IO.Compression.ZipFile]::Open((Join-Path $build 'unsigned.apk'),[IO.Compression.ZipArchiveMode]::Update)
try {
 foreach($lib in $mapJars){$z=[IO.Compression.ZipFile]::OpenRead($lib);try{foreach($e in $z.Entries){
  if($e.FullName.StartsWith('assets/') -and !$e.FullName.EndsWith('/')){
   $existing=$mapZip.GetEntry($e.FullName);if($existing){$existing.Delete()}
   $entry=$mapZip.CreateEntry($e.FullName);$src=$e.Open();$dst=$entry.Open();try{$src.CopyTo($dst)}finally{$src.Dispose();$dst.Dispose()}
  }
 }}finally{$z.Dispose()}}
}finally{$mapZip.Dispose()}
$sources = @(Get-ChildItem (Join-Path $root 'app/src/main/java') -Filter '*.java' -Recurse | ForEach-Object { $_.FullName }) + @(Get-ChildItem (Join-Path $build 'generated') -Filter '*.java' -Recurse | ForEach-Object { $_.FullName })
Invoke-Checked (Join-Path $javaDir 'bin/javac.exe') (@('-encoding','UTF-8','--release','8','-classpath',($androidJar+';'+($mapJars -join ';')),'-d',(Join-Path $build 'classes')) + $sources)
Invoke-Checked (Join-Path $javaDir 'bin/jar.exe') @('cf',(Join-Path $build 'classes.jar'),'-C',(Join-Path $build 'classes'),'.')
Invoke-Checked (Join-Path $tools 'd8.bat') (@('--lib',$androidJar,'--min-api','26','--output',(Join-Path $build 'dex'),(Join-Path $build 'classes.jar')) + $mapJars)
Invoke-Checked (Join-Path $javaDir 'bin/jar.exe') @('uf',(Join-Path $build 'unsigned.apk'),'-C',(Join-Path $build 'dex'),'classes.dex')
Invoke-Checked (Join-Path $tools 'zipalign.exe') @('-f','-p','4',(Join-Path $build 'unsigned.apk'),(Join-Path $build 'aligned.apk'))
if (!$Output) { $Output = Join-Path $build 'quantlife-2.0.0.apk' }
& (Join-Path $PSScriptRoot 'sign-apk.ps1') -BuildTools $tools -InputApk (Join-Path $build 'aligned.apk') -OutputApk $Output
Invoke-Checked (Join-Path $tools 'apksigner.bat') @('verify','--verbose','--print-certs',$Output)
Invoke-Checked (Join-Path $tools 'aapt2.exe') @('dump','badging',$Output)
Get-FileHash -LiteralPath $Output -Algorithm SHA256 | Format-List
