# Builds ToiUuXiaomi.apk with only the JDK and Android build-tools (no Gradle).
$ErrorActionPreference='Stop'; $r=$PSScriptRoot; $a="$r\app"; $o="$r\out"; $bt="$r\toolchain\android-16"; $env:JAVA_HOME=(Get-ChildItem "$r\toolchain" -Directory -Filter 'jdk*')[0].FullName; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"; $jar="$r\toolchain\android-36\android.jar"
function Check($n){ if($LASTEXITCODE -ne 0){ throw "$n failed" } }
New-Item -ItemType Directory -Force "$o\gen","$o\classes","$o\dex" | Out-Null; Get-ChildItem "$o\classes","$o\dex" -Recurse -File | Remove-Item
& "$bt\aapt2.exe" compile --dir "$a\res" -o "$o\res.zip"; Check aapt2
$to="$r\ToiUuXiaomi.apk"; $w="$o\own-files"
New-Item -ItemType Directory -Force $w | Out-Null; Get-ChildItem $w -File | Remove-Item
Copy-Item "$r\tich-hop\vi.mtz" "$w\own-pack.mtz"
Copy-Item "$r\tich-hop\sf.ttf" "$w\own-sf.ttf"
& "$bt\aapt2.exe" link -I $jar -A "$a\assets" -A $w --manifest "$a\AndroidManifest.xml" --java "$o\gen" -o "$o\base.apk" "$o\res.zip"; Check link
$src=(Get-ChildItem "$a\src","$o\gen" -Recurse -Filter *.java).FullName; & javac.exe -nowarn -encoding UTF-8 --release 17 -cp $jar -d "$o\classes" $src; Check javac
& jar.exe --create --file "$o\classes.jar" -C "$o\classes" .; Check jar
& "$bt\d8.bat" --release --min-api 33 --lib $jar --output "$o\dex" "$o\classes.jar"; Check d8
Push-Location "$o\dex"; & jar.exe --update --file "$o\base.apk" --no-compress classes.dex; Pop-Location; Check jar
& "$bt\zipalign.exe" -f 4 "$o\base.apk" "$o\aligned.apk"; Check zipalign
$ks="$r\signing.p12"; if(-not (Test-Path $ks)){ $pw=[guid]::NewGuid().ToString('N'); [IO.File]::WriteAllText("$r\signing.pass",$pw); & keytool.exe -genkeypair -keystore $ks -storetype PKCS12 -storepass $pw -alias k -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=ToiUuXiaomi' ; Check keytool }
& "$bt\apksigner.bat" sign --ks $ks --ks-pass "file:$r\signing.pass" --out $to "$o\aligned.apk"; Check apksigner
& "$bt\apksigner.bat" verify $to; Check verify; "OK $((Get-Item $to).Length) bytes"