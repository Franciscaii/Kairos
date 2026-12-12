param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$Java = $env:JAVA_HOME
)

$ErrorActionPreference = 'Stop'
if (!$Sdk) { $Sdk = Join-Path $env:USERPROFILE 'AppData/Local/Android/Sdk' }
if (!$Java) { $Java = 'C:/Program Files/Android/Android Studio/jbr' }
$tools = Join-Path $Sdk 'build-tools/36.0.0'
$platform = Join-Path $Sdk 'platforms/android-37.0/android.jar'
if (!(Test-Path $platform) -or !(Test-Path "$tools/aapt2.exe") -or !(Test-Path "$Java/bin/javac.exe")) {
    throw 'Se necesitan Android SDK 37, Build Tools 36.0.0 y el JDK de Android Studio.'
}
$env:JAVA_HOME = $Java
$source = Join-Path $PSScriptRoot 'app/src/main'
$build = Join-Path $PSScriptRoot 'build'
$out = Join-Path $build ([Guid]::NewGuid().ToString('N'))
$key = Join-Path $build 'seguimiento-debug.jks'
$apk = Join-Path $PSScriptRoot 'Seguimiento-de-precios.apk'
New-Item -ItemType Directory -Path "$out/classes","$out/dex","$out/generated" -Force | Out-Null

function Invoke-Checked($Executable, $Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Falló $Executable (código $LASTEXITCODE)." }
}

Invoke-Checked "$tools/aapt2.exe" @('compile','--dir',"$source/res",'-o',"$out/resources.zip")
$manifest = [IO.File]::ReadAllText("$source/AndroidManifest.xml").Replace('<manifest ',
    '<manifest package="cl.seguimientoprecio" android:versionCode="18" android:versionName="1.17" ')
[IO.File]::WriteAllText("$out/AndroidManifest.xml", $manifest)
Invoke-Checked "$tools/aapt2.exe" @('link','-I',$platform,'--manifest',"$out/AndroidManifest.xml",
    '--min-sdk-version','33','--target-sdk-version','35','--java',"$out/generated",'-o',"$out/resources.apk","$out/resources.zip")
$javaFiles = @(Get-ChildItem "$source/java","$out/generated" -Recurse -Filter '*.java' | ForEach-Object FullName)
Invoke-Checked "$Java/bin/javac.exe" (@('--release','17','-encoding','UTF-8','-classpath',$platform,
    '-d',"$out/classes") + $javaFiles)
$classFiles = @(Get-ChildItem "$out/classes" -Recurse -Filter '*.class' | ForEach-Object FullName)
Invoke-Checked "$tools/d8.bat" (@('--lib',$platform,'--min-api','33','--output',"$out/dex") + $classFiles)
Copy-Item "$out/resources.apk" "$out/unsigned.apk"
Invoke-Checked "$Java/bin/jar.exe" @('uf',"$out/unsigned.apk",'-C',"$out/dex",'classes.dex')
Invoke-Checked "$tools/zipalign.exe" @('-f','4',"$out/unsigned.apk","$out/aligned.apk")
if (!(Test-Path $key)) {
    Invoke-Checked "$Java/bin/keytool.exe" @('-genkeypair','-keystore',$key,'-alias','androiddebugkey',
        '-storepass','android','-keypass','android','-dname','CN=Seguimiento de precios','-keyalg','RSA',
        '-keysize','2048','-validity','10000')
}
Invoke-Checked "$tools/apksigner.bat" @('sign','--ks',$key,'--ks-pass','pass:android',
    '--v4-signing-enabled','false','--out',"$out/signed.apk","$out/aligned.apk")
Invoke-Checked "$tools/apksigner.bat" @('verify','--verbose',"$out/signed.apk")
Copy-Item "$out/signed.apk" $apk -Force
Write-Output $apk
