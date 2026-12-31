#!/usr/bin/env bash
# Tests and builds Molette without Gradle: javac -> aapt -> dx -> zipalign -> apksigner, as Pochette does.
# Needs (Ubuntu/Debian): default-jdk aapt apksigner zipalign dalvik-exchange libandroid-23-java
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
SRC=src/app/molette/tv
B=build; rm -rf $B; mkdir -p $B/gen $B/classes $B/test $B/dex $B/stubs

# What talks to the speaker doesn't need Android, so it's tested here first, and so are the log and the QR codes.
javac -nowarn -encoding UTF-8 -d $B/test $(find $SRC/speaker test -name '*.java' ! -name Mdns.java) \
      $SRC/Journal.java $SRC/settings/{LogServer,QrCode}.java
java -cp $B/test app.molette.tv.speaker.SpeakerTest
java -cp $B/test app.molette.tv.settings.LogTest

aapt package -f -m -J $B/gen -M AndroidManifest.xml -S res -I "$ANDROID_JAR" -F $B/unsigned.apk
JAVA8="-nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8"
# The stubs are what the app uses from a newer Android. They're only there to compile it.
javac $JAVA8 -bootclasspath "$ANDROID_JAR" -d $B/stubs $(find stubs -name '*.java')
javac $JAVA8 -bootclasspath "$B/stubs:$ANDROID_JAR" \
      -d $B/classes $(find src $B/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=$B/dex/classes.dex $B/classes
(cd $B/dex && aapt add ../unsigned.apk classes.dex >/dev/null)
zipalign -f -p 4 $B/unsigned.apk $B/aligned.apk

# Your own key, made the first time. Keep it: an update has to be signed with the same one.
KS=${KEYSTORE:-signing.jks}
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias key \
          -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Molette" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias key \
          --out molette.apk $B/aligned.apk
apksigner verify molette.apk && echo "OK -> $(pwd)/molette.apk"
