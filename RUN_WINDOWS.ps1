param([ValidateSet("run", "package", "build", "test")][string]$Mode = "run")
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$drive = [IO.Path]::GetPathRoot($PSScriptRoot)
$roots = @((Join-Path $drive '.jdks'), (Join-Path $HOME '.jdks'), $drive) | Select-Object -Unique
function Find-Sdk($current, $pattern, $marker) {
    if ($current -and (Test-Path -LiteralPath (Join-Path $current $marker) -PathType Leaf)) { return $current }
    foreach ($root in $roots) {
        if (!(Test-Path -LiteralPath $root -PathType Container)) { continue }
        foreach ($candidate in (Get-ChildItem -LiteralPath $root -Directory -ErrorAction SilentlyContinue | Where-Object Name -Match $pattern | Sort-Object Name -Descending)) {
            if (Test-Path -LiteralPath (Join-Path $candidate.FullName $marker) -PathType Leaf) { return $candidate.FullName }
        }
    }
    return $null
}
$env:JAVA_HOME = Find-Sdk $env:JAVA_HOME '(?i)(jdk|java|temurin|corretto|zulu|openjdk)[^0-9]*27(?:\D|$)' 'bin\javac.exe'
if (!$env:JAVA_HOME) { throw 'Java 27 not found. Set JAVA_HOME to the JDK 27 directory.' }
$env:JAVAFX_HOME = Find-Sdk $env:JAVAFX_HOME '^javafx-sdk-27' 'lib\javafx.controls.jar'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
Write-Host "JAVA_HOME: $env:JAVA_HOME"
if ($env:JAVAFX_HOME) { Write-Host "JAVAFX_HOME: $env:JAVAFX_HOME" }
$packagedJar = Join-Path $PSScriptRoot 'lib\orbita-app.jar'
$hasPackagedJar = Test-Path -LiteralPath $packagedJar -PathType Leaf
$legacyPackage = !(Test-Path -LiteralPath (Join-Path $PSScriptRoot 'gradlew.bat')) -and
    (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'lib') -PathType Container)
if ($Mode -eq "run" -and ($hasPackagedJar -or $legacyPackage)) {
    if (!$env:JAVAFX_HOME) { throw 'JavaFX SDK 27 not found. Set JAVAFX_HOME to the SDK directory.' }
    $fxLib = Join-Path $env:JAVAFX_HOME 'lib'
    $libraries = Join-Path $PSScriptRoot 'lib\*'
    # Put the exact application JAR first, even if an old build is left in lib.
    if ($hasPackagedJar) { $libraries = "$packagedJar;$libraries" }
    Write-Host 'Starting packaged Orbita (not Gradle source build).'
    & (Join-Path $env:JAVA_HOME 'bin\java.exe') --module-path $fxLib --add-modules 'javafx.controls,javafx.media,jfx.incubator.richtext' '--enable-native-access=javafx.graphics,javafx.media,ALL-UNNAMED' -cp $libraries workspace.Main
    exit $LASTEXITCODE
}
$gradle = Join-Path $PSScriptRoot 'gradlew.bat'
if ($Mode -eq "package") { & $gradle packageApp } else { & $gradle $Mode }
exit $LASTEXITCODE
