#!/bin/bash
# Ubuntu: apt install default-jdk aapt apksigner zipalign dalvik-exchange libandroid-23-java
set -euo pipefail
cd "$(dirname "$0")"
JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
rm -rf build; mkdir -p build/classes build/test
javac -encoding UTF-8 -nowarn -d build/test src/io/github/tcsevens/molette/{Speaker,Local,Journal,LogServer,Qr}.java test/*.java
java -cp build/test io.github.tcsevens.molette.CoreTest
mkdir -p build/gen
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$JAR" -F build/base.apk
javac -encoding UTF-8 -nowarn -source 8 -target 8 -bootclasspath "$JAR" -d build/classes src/io/github/tcsevens/molette/*.java build/gen/io/github/tcsevens/molette/R.java
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
(cd build && aapt add base.apk classes.dex >/dev/null)
zipalign -f 4 build/base.apk build/aligned.apk
[ -f signing.jks ] || keytool -genkeypair -keystore signing.jks -storepass android -keypass android \
  -alias key -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Molette"
apksigner sign --ks signing.jks --ks-pass pass:android --out molette.apk build/aligned.apk
apksigner verify --verbose molette.apk | head -4
ls -l molette.apk
