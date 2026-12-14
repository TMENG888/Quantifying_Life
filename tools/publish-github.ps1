#Requires -Version 5.1
param(
    [Parameter(Mandatory)][string]$BuiltApk,
    [Parameter(Mandatory)][string]$NotesFile,
    [string]$OutputDirectory='',
    [switch]$CheckOnly
)
$ErrorActionPreference='Stop'
$root=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location -LiteralPath $root
$repo='TMENG888/Quantifying_Life'
$version=(Get-Content -LiteralPath 'package.json' -Raw | ConvertFrom-Json).version
if($version -notmatch '^\d+\.\d+\.\d+$'){throw 'Invalid release version'}
$tag="v$version"
$apk=(Resolve-Path -LiteralPath $BuiltApk).Path
# Windows PowerShell can serialize provider metadata attached by Get-Content.
$notes=[IO.File]::ReadAllText((Resolve-Path -LiteralPath $NotesFile).Path)
if(!$notes.Trim()){throw 'Release notes must not be empty'}
$origin=(& git remote get-url origin).Trim()
if($LASTEXITCODE -ne 0 -or $origin -notin @("https://github.com/$repo.git","https://github.com/$repo","git@github.com:$repo.git")){throw 'Unexpected origin; do not publish to a different repository'}
if((& git branch --show-current).Trim() -ne 'main'){throw 'Publish the reviewed main branch only'}
$head=(& git rev-parse HEAD).Trim()
if(!$CheckOnly -and @(& git status --porcelain).Count){throw 'Commit the reviewed source before publishing; the release must identify a clean source snapshot'}
. (Join-Path $PSScriptRoot 'android-paths.ps1')
$buildTools=$tools
$env:JAVA_HOME=$javaDir
$badging=& (Join-Path $buildTools 'aapt2.exe') dump badging $apk
if($LASTEXITCODE -ne 0 -or !($badging -match "package: name='com\.insight\.quantlife\.v2'.*versionName='$([regex]::Escape($version))'")){throw 'APK package/version does not match source'}
$gradle=Get-Content -LiteralPath 'app/build.gradle' -Raw
$code=[regex]::Match($gradle,'versionCode\s+(\d+)').Groups[1].Value
if(!($badging -match "versionCode='$code'")){throw 'APK version code does not match source'}
$signature=& (Join-Path $buildTools 'apksigner.bat') verify --verbose --print-certs $apk
if($LASTEXITCODE -ne 0 -or !($signature -match '2bb7e19b559673bf7fd180bde6323c0a59496ed18f2995e49b2571882bd814f1')){throw 'APK must use the Zhishi 2 release signing certificate'}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($apk)
try {
    $assetRoot=Join-Path $root 'app/src/main/assets'
    foreach($file in Get-ChildItem -LiteralPath $assetRoot -File -Recurse){
        $relative=$file.FullName.Substring($assetRoot.Length + 1).Replace('\','/')
        $entry=$zip.GetEntry('assets/'+$relative)
        if(!$entry){throw "APK is missing source asset: $relative"}
        $stream=$entry.Open();$sha=[Security.Cryptography.SHA256]::Create()
        try{$hash=[BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-','')}finally{$stream.Dispose();$sha.Dispose()}
        if($hash -ne (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash){throw "APK asset differs from source: $relative"}
    }
} finally {$zip.Dispose()}
$apkHash=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
if($CheckOnly){[pscustomobject]@{version=$version;sourceCommit=$head;apk=$apk;sha256=$apkHash;verified=$true};return}
if(!$OutputDirectory){$OutputDirectory="E:\Codex\outputs\$((Get-Date).ToString('yyyy-MM-dd'))-github-$tag"}
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$outputRoot=(Resolve-Path -LiteralPath $OutputDirectory).Path
$versioned=Join-Path $outputRoot "zhishi-$version.apk"
$stable=Join-Path $outputRoot 'zhishi-latest.apk'
foreach($path in @($versioned,$stable)){if([IO.Path]::GetFullPath($apk) -ne [IO.Path]::GetFullPath($path)){Copy-Item -LiteralPath $apk -Destination $path}}
$sums=Join-Path $outputRoot 'SHA256SUMS.txt'
[IO.File]::WriteAllLines($sums, [string[]]@("$apkHash  zhishi-$version.apk","$apkHash  zhishi-latest.apk"))
$manifest=Join-Path $outputRoot 'release-manifest.json'
$metadata=[ordered]@{version=$version;versionCode=[int]$code;sourceCommit=$head;apkSha256=$apkHash;repository=$repo;tag=$tag} | ConvertTo-Json
[IO.File]::WriteAllText($manifest, $metadata)

# Use the existing Git credential manager in memory. Never print or save credentials.
$env:GIT_TERMINAL_PROMPT='0';$env:GCM_INTERACTIVE='Never'
$ci = $env:GITHUB_ACTIONS -eq 'true'
if ($ci) {
    if (!$env:GH_TOKEN -or $env:GITHUB_REPOSITORY -ne $repo -or $env:GITHUB_EVENT_NAME -ne 'push' -or
        $env:GITHUB_REF -ne 'refs/heads/main' -or $head -ne $env:GITHUB_SHA) { throw 'Invalid release context' }
    $credential = @{password=$env:GH_TOKEN}
} else {
    $credentialLines="protocol=https`nhost=github.com`n`n" | & git credential fill
    if($LASTEXITCODE -ne 0){throw 'GitHub credentials unavailable'}
    $credential=@{};foreach($line in $credentialLines){$pair=$line -split '=',2;if($pair.Length -eq 2){$credential[$pair[0]]=$pair[1]}}
    if(!$credential.password){throw 'GitHub credential manager did not return a token'}
}
$headers=@{Authorization='Bearer '+$credential.password;Accept='application/vnd.github+json';'User-Agent'='Zhishi-Release';'X-GitHub-Api-Version'='2022-11-28'}
$credential.Clear();$credentialLines=$null
$api="https://api.github.com/repos/$repo"
function GitHub([string]$Path,[string]$Method='GET',$Body=$null){
    $requestParams=@{Uri=("$api/$Path".TrimEnd('/'));Method=$Method;Headers=$headers}
    if($null -ne $Body){
        $requestParams.ContentType='application/json; charset=utf-8'
        $requestParams.Body=[Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 3 -Compress))
    }
    Invoke-RestMethod @requestParams
}
try {
    $repository=GitHub ''
    if(!$ci -and !$repository.permissions.push){throw 'GitHub repository is not writable'}
    $release=$null
    try{$release=GitHub "releases/tags/$tag"}catch{if([int]$_.Exception.Response.StatusCode -ne 404){throw}}
    if($release -and (!$release.draft -or $release.target_commitish -ne $head)){throw 'This version already exists or targets different source; do not overwrite a published release'}
    if(!$ci){
        & git push origin HEAD:main
        if($LASTEXITCODE -ne 0){throw 'Source push failed; APK release was not published'}
    }
    $remote=(& git ls-remote origin refs/heads/main) -split '\s+'
    if($remote[0] -ne $head){throw 'Remote source differs from release commit'}
    if(!$release){$release=GitHub 'releases' 'POST' @{tag_name=$tag;target_commitish=$head;name="知时 $version";body=$notes;draft=$true;prerelease=$false}}
    foreach($file in @($versioned,$stable,$sums,$manifest)){
        $name=[IO.Path]::GetFileName($file);$expected='sha256:'+(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
        $asset=@(GitHub "releases/$($release.id)/assets") | Where-Object name -eq $name | Select-Object -First 1
        if(!$asset){$url=($release.upload_url -replace '\{.*$','')+'?name='+[Uri]::EscapeDataString($name);$asset=Invoke-RestMethod -Method Post -Uri $url -Headers $headers -InFile $file -ContentType 'application/octet-stream'}
        if($asset.digest){if($asset.digest -ne $expected){throw "Remote asset hash mismatch: $name"}}
        else {
            $download=Join-Path $outputRoot ('.verify-'+$name);$downloadHeaders=$headers.Clone();$downloadHeaders.Accept='application/octet-stream'
            Invoke-WebRequest -UseBasicParsing -Uri "$api/releases/assets/$($asset.id)" -Headers $downloadHeaders -OutFile $download
            if('sha256:'+(Get-FileHash -LiteralPath $download -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expected){throw "Remote asset verification failed: $name"}
        }
    }
    $published=GitHub "releases/$($release.id)" 'PATCH' @{draft=$false;make_latest='true';body=$notes}
    $latest=GitHub 'releases/latest'
    if($latest.tag_name -ne $tag -or $published.draft){throw 'Latest release verification failed'}
    $tagRefs=@(& git ls-remote origin "refs/tags/$tag" "refs/tags/$tag^{}")
    if($LASTEXITCODE -ne 0 -or !($tagRefs | Where-Object {($_ -split '\s+')[0] -eq $head})){throw 'Release tag does not match the published source commit'}
    [pscustomobject]@{release=$published.html_url;source="https://github.com/$repo/tree/$tag";download="https://github.com/$repo/releases/latest/download/zhishi-latest.apk";sha256=$apkHash}
} finally {$headers.Clear()}
