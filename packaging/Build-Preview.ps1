param([Parameter(Mandatory)][ValidateSet('pdf','excel')][string]$Kind)
$ErrorActionPreference = 'Stop'
$root = "build/ni-$Kind"
$metadata = "$root/metadata"
$dest = "$root/orbita-$Kind"
New-Item -ItemType Directory -Force $metadata,$dest | Out-Null
$worker = if ($Kind -eq 'pdf') { 'workspace.PdfBoxWorker' } else { 'workspace.PoiSpreadsheetWorker' }
$jars = Get-ChildItem libs/*.jar | Where-Object {
    if ($Kind -eq 'pdf') { $_.Name -like 'pdfbox-app*' }
    else { $_.Name -match '^(poi-|xmlbeans-|commons-|jackson-|SparseBitSet|curvesapi|log4j-api)' }
}
$cp = 'build/worker-classes;' + ($jars.FullName -join ';')
$test = 'build/worker-classes;libs/*'
java -cp $test workspace.NativePreviewProbe $Kind train $metadata $cp
if ($LASTEXITCODE) { throw 'Worker training failed' }
$extra = @()
if ($Kind -eq 'excel') {
    # XMLBeans resolves schema handles dynamically, including unobserved document types.
    $extra = @('-H:+UnlockExperimentalVMOptions', '-H:IncludeResources=.*[.]xsb$', '-H:IncludeResources=META-INF/services/.*', '-H:-UnlockExperimentalVMOptions')
}
if ($Kind -eq 'pdf') {
    $extra = @('-H:+UnlockExperimentalVMOptions', '-H:JNIConfigurationFiles=packaging/pdf-jni.json', '-H:-UnlockExperimentalVMOptions')
}
native-image '-H:+UnlockExperimentalVMOptions' '-H:+AddAllCharsets' '-H:-UnlockExperimentalVMOptions' @extra --no-fallback -Ob "-march=compatibility" -J-Xmx6g "-Djava.awt.headless=true" "-H:ConfigurationFileDirectories=$metadata" -cp $cp -o "$dest/orbita-$Kind" $worker
if ($LASTEXITCODE) { throw 'Native Image compilation failed' }
java -cp $test workspace.NativePreviewProbe $Kind compare "$dest/orbita-$Kind.exe" $cp
if ($LASTEXITCODE) { throw 'Native worker differs from the JVM' }
