param(
    [Parameter(Mandatory)][string]$BuildTools,
    [Parameter(Mandatory)][string]$InputApk,
    [Parameter(Mandatory)][string]$OutputApk
)
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:LOCALAPPDATA 'Zhishi/signing-v2'
$key = Join-Path $dir 'zhishi-v2.p12'
$secret = Join-Path $dir 'signing-secret.xml'
if (!(Test-Path -LiteralPath $key -PathType Leaf) -or !(Test-Path -LiteralPath $secret -PathType Leaf)) {
    throw 'Restore the Zhishi 2 signing files before building. No new key was generated.'
}
$secure = Import-Clixml -LiteralPath $secret
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    $env:LIFE_SIGN_PASS = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
    & (Join-Path $BuildTools 'apksigner.bat') sign --ks $key --ks-key-alias quantlife --ks-pass env:LIFE_SIGN_PASS --key-pass env:LIFE_SIGN_PASS --out $OutputApk $InputApk
    if ($LASTEXITCODE -ne 0) { throw 'APK signing failed' }
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
    Remove-Item Env:LIFE_SIGN_PASS -ErrorAction SilentlyContinue
}
