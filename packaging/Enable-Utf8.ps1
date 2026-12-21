# The Windows JVM launcher locates java.dll using the process code page.
# Merge UTF-8 into existing manifests before archiving the unsigned image.
$ErrorActionPreference = 'Stop'
# Gradle may have inherited PSModulePath from PowerShell 7.
Import-Module "$PSHOME\Modules\Microsoft.PowerShell.Security\Microsoft.PowerShell.Security.psd1" -Force
$tool = Get-Command mt.exe -ErrorAction SilentlyContinue
if (!$tool) {
    $tool = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\*\x64\mt.exe" |
        Sort-Object FullName -Descending | Select-Object -First 1
}
if (!$tool) { throw 'Install Windows SDK (mt.exe) to package Orbita.' }
$mt = if ($tool.Path) { $tool.Path } else { $tool.FullName }
foreach ($name in 'Orbita.exe', 'runtime\bin\java.exe') {
    $exe = Join-Path "$PSScriptRoot\..\build\package-app\Orbita" $name
    if ((Get-AuthenticodeSignature $exe).Status -ne 'NotSigned') {
        if ($name -eq 'Orbita.exe') { throw 'Refusing to edit a signed Orbita launcher' }
        Write-Output "Preserving signed runtime launcher: $name"
        continue
    }
    Write-Output "Applying UTF-8 manifest to $name"
    $original = "$exe.manifest"
    & $mt -nologo "-inputresource:$exe;#1" "-out:$original"
    if ($LASTEXITCODE -eq 0) {
        & $mt -nologo -manifest $original "$PSScriptRoot\utf8.manifest" "-outputresource:$exe;#1"
        Remove-Item -LiteralPath $original -Force
    } else {
        & $mt -nologo -manifest "$PSScriptRoot\utf8.manifest" "-outputresource:$exe;#1"
    }
    if ($LASTEXITCODE -ne 0) { throw "Cannot merge manifest for $name" }
}
