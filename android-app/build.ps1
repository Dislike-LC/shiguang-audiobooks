$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$jdkPath = (Get-ChildItem 'tools/jdk' -Directory | Select-Object -First 1).FullName
$toolsPath = (Get-ChildItem 'tools/build-tools' -Directory | Select-Object -First 1).FullName
$androidJar = (Get-ChildItem 'tools/platform' -Recurse -Filter android.jar | Select-Object -First 1).FullName
$env:JAVA_HOME = $jdkPath
$env:PATH = "$jdkPath/bin;$env:PATH"
function Invoke-Checked([string]$binary, [string[]]$arguments) {
  & $binary @arguments
  if ($LASTEXITCODE -ne 0) { throw "$binary failed with exit code $LASTEXITCODE" }
}
$workspacePrefix = [IO.Path]::GetFullPath($PSScriptRoot) + [IO.Path]::DirectorySeparatorChar
foreach ($buildDirectory in @('build/classes','build/generated','build/dex')) {
  $resolvedBuildDirectory = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot $buildDirectory))
  if (!$resolvedBuildDirectory.StartsWith($workspacePrefix,[StringComparison]::OrdinalIgnoreCase)) { throw 'Build cleanup escaped workspace' }
  if (Test-Path -LiteralPath $resolvedBuildDirectory) { Remove-Item -LiteralPath $resolvedBuildDirectory -Recurse -Force }
}
New-Item -ItemType Directory -Force -Path build,build/classes,build/generated,build/dex,build/timeline-tests,output,signing | Out-Null
Invoke-Checked 'node' @('--check','app/assets/app.js')
Invoke-Checked 'node' @('--check','app/assets/reading.js')
Invoke-Checked 'node' @('--check','app/assets/book-model.js')
Invoke-Checked 'node' @('test-chapters.cjs')
Invoke-Checked 'node' @('--check','app/assets/native-import.js')
Invoke-Checked 'node' @('test-import.cjs')
Invoke-Checked 'node' @('test-library.cjs')
Invoke-Checked "$jdkPath/bin/javac.exe" @('-encoding','UTF-8','-d','build/timeline-tests','app/src/com/shiguang/book/PlaybackTimeline.java','TestPlaybackTimeline.java')
Invoke-Checked "$jdkPath/bin/java.exe" @('-cp','build/timeline-tests','TestPlaybackTimeline')
Invoke-Checked "$toolsPath/aapt2.exe" @('compile','--dir','app/res','-o','build/resources.zip')
Invoke-Checked "$toolsPath/aapt2.exe" @('link','-o','build/unsigned.apk','--manifest','app/AndroidManifest.xml','-I',$androidJar,'--java','build/generated','-A','app/assets','build/resources.zip')
$runtimeClassPath = $androidJar
$sources = @(Get-ChildItem app/src,build/generated -Recurse -Filter '*.java' | ForEach-Object FullName)
Invoke-Checked "$jdkPath/bin/javac.exe" (@('-encoding','UTF-8','-source','8','-target','8','-classpath',$runtimeClassPath,'-d','build/classes') + $sources)
Invoke-Checked "$jdkPath/bin/jar.exe" @('cf','build/classes.jar','-C','build/classes','.')
Invoke-Checked "$toolsPath/d8.bat" @('--lib',$androidJar,'--min-api','26','--output','build/dex','build/classes.jar')
Invoke-Checked "$jdkPath/bin/jar.exe" @('uf','build/unsigned.apk','-C','build/dex','classes.dex')
Invoke-Checked "$toolsPath/zipalign.exe" @('-f','-p','4','build/unsigned.apk','build/aligned.apk')
if (!(Test-Path 'signing/shiguang.keystore')) {
  $password = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')
  [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'signing/password.txt'), $password)
  Invoke-Checked "$jdkPath/bin/keytool.exe" @('-genkeypair','-keystore','signing/shiguang.keystore','-storepass:file','signing/password.txt','-keypass:file','signing/password.txt','-alias','shiguang','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Shiguang, O=Shiguang, C=CN')
}
Invoke-Checked "$toolsPath/apksigner.bat" @('sign','--ks','signing/shiguang.keystore','--ks-key-alias','shiguang','--ks-pass','file:signing/password.txt','--out','output/Shiguang-1.4.7.apk','build/aligned.apk')
Invoke-Checked "$toolsPath/apksigner.bat" @('verify','--verbose','output/Shiguang-1.4.7.apk')
Invoke-Checked "$toolsPath/aapt2.exe" @('dump','badging','output/Shiguang-1.4.7.apk')
Get-FileHash 'output/Shiguang-1.4.7.apk' -Algorithm SHA256

Invoke-Checked 'python' @('verify-base-voice.py')
