# Builds ToiUuXiaomi.apk with only the JDK and Android build-tools (no Gradle).
# -Own puts your own out\vi.mtz and out\fonts\*.ttf inside and writes out\ToiUuXiaomi-own.apk instead: for your own phone, do not pass it on.
param([switch]$Own)
$ErrorActionPreference='Stop'; $r=$PSScriptRoot; $a="$r\app"; $o="$r\out"; $bt="$r\toolchain\android-16"; $env:JAVA_HOME=(Get-ChildItem "$r\toolchain" -Directory -Filter 'jdk*')[0].FullName; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"; $jar="$r\toolchain\android-36\android.jar"
function Check($n){ if($LASTEXITCODE -ne 0){ throw "$n failed" } }
New-Item -ItemType Directory -Force "$o\gen","$o\classes","$o\dex" | Out-Null; Get-ChildItem "$o\classes","$o\dex" -Recurse -File | Remove-Item
& "$bt\aapt2.exe" compile --dir "$a\res" -o "$o\res.zip"; Check aapt2
$assets=@('-A',"$a\assets"); $to="$r\ToiUuXiaomi.apk"
if($Own){ $to="$o\ToiUuXiaomi-own.apk"; $w="$o\own-files"; New-Item -ItemType Directory -Force $w | Out-Null; Get-ChildItem $w -File -Filter own-* | Remove-Item; Copy-Item "$o\vi.mtz" "$w\own-pack.mtz" -Force; Get-ChildItem "$o\fonts\*.ttf" | ForEach-Object { Copy-Item $_.FullName "$w\own-$($_.Name)" -Force }; $assets+=@('-A',$w) }
& "$bt\aapt2.exe" link -I $jar $assets --manifest "$a\AndroidManifest.xml" --java "$o\gen" -o "$o\base.apk" "$o\res.zip"; Check link
$src=(Get-ChildItem "$a\src","$o\gen" -Recurse -Filter *.java).FullName; & javac.exe -nowarn -encoding UTF-8 --release 17 -cp $jar -d "$o\classes" $src; Check javac
& jar.exe --create --file "$o\classes.jar" -C "$o\classes" .; Check jar
& "$bt\d8.bat" --release --min-api 33 --lib $jar --output "$o\dex" "$o\classes.jar"; Check d8
Push-Location "$o\dex"; & jar.exe --update --file "$o\base.apk" --no-compress classes.dex; Pop-Location; Check jar
& "$bt\zipalign.exe" -f 4 "$o\base.apk" "$o\aligned.apk"; Check zipalign
$ks="$r\signing.p12"; if(-not (Test-Path $ks)){ $pw=[guid]::NewGuid().ToString('N'); [IO.File]::WriteAllText("$r\signing.pass",$pw); & keytool.exe -genkeypair -keystore $ks -storetype PKCS12 -storepass $pw -alias k -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=ToiUuXiaomi' ; Check keytool }
& "$bt\apksigner.bat" sign --ks $ks --ks-pass "file:$r\signing.pass" --out $to "$o\aligned.apk"; Check apksigner
& "$bt\apksigner.bat" verify $to; Check verify; "OK $((Get-Item $to).Length) bytes"