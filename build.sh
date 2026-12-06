#!/bin/sh
set -e
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/gen out/classes
aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -I $JAR
javac -nowarn --release 8 -encoding utf-8 -classpath $JAR -d out/classes $(find src out/gen -name '*.java')
dalvik-exchange --dex --output=out/classes.dex out/classes
aapt package -f -M AndroidManifest.xml -S res -I $JAR -F out/unsigned.apk
(cd out && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 out/unsigned.apk out/aligned.apk
[ -f rosound.keystore ] || keytool -genkeypair -keystore rosound.keystore -storepass rosound123 -keypass rosound123 -alias rosound -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=RoSound"
apksigner sign --ks rosound.keystore --ks-pass pass:rosound123 --out RoSound.apk out/aligned.apk
apksigner verify RoSound.apk
