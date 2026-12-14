if ($env:GITHUB_ACTIONS -eq 'true') {
    $javaDir = $env:JAVA_HOME_17_X64
    $platform = Join-Path $env:ANDROID_HOME 'platforms/android-35'
    $tools = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
} else {
    $javaDir = (Get-ChildItem (Join-Path $PSScriptRoot 'android/jdk') -Directory | Select-Object -First 1).FullName
    $platform = (Get-ChildItem (Join-Path $PSScriptRoot 'android/platform') -Directory | Select-Object -First 1).FullName
    $tools = (Get-ChildItem (Join-Path $PSScriptRoot 'android/build-tools') -Directory | Select-Object -First 1).FullName
}
