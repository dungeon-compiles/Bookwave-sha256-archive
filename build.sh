#!/usr/bin/env bash
set -eu
umask 077
: "${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK path with android-35 and build-tools 35.0.0 installed}"
mkdir -p deps
root=https://repo.maven.apache.org/maven2
download() {
  curl -fsSL "$root/$1" -o "deps/$2"
}
download org/jsoup/jsoup/1.18.3/jsoup-1.18.3.jar jsoup-1.18.3.jar
for name in libtorrent4j libtorrent4j-android-arm libtorrent4j-android-arm64; do
 download "org/libtorrent4j/$name/2.1.0-39/$name-2.1.0-39.jar" "$name-2.1.0-39.jar"
done
sha256sum -c dependencies.sha256
for file in deps/libtorrent4j-android-*.jar; do unzip -oq "$file" 'lib/*'; done
export PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH"
A="$ANDROID_HOME/platforms/android-35/android.jar"
rm -rf out
mkdir -p out/classes out/gen
aapt2 compile --dir project/res -o out/res.zip
aapt2 link -I "$A" -A project/assets --manifest project/AndroidManifest.xml --java out/gen -o out/base.apk out/res.zip
java -m jdk.compiler/com.sun.tools.javac.Main -source 8 -target 8 -bootclasspath "$ANDROID_HOME/build-tools/35.0.0/core-lambda-stubs.jar:$A" -cp 'deps/jsoup-1.18.3.jar:deps/libtorrent4j-2.1.0-39.jar' -d out/classes project/src/*.java out/gen/app/voxlo/voicebridge/R.java
(cd out/classes && zip -qr ../app.jar .)
d8 --min-api 26 --lib "$A" --output out out/app.jar deps/jsoup*jar deps/libtorrent4j-2*jar
(cd out && zip -q base.apk classes.dex)
zip -q -r out/base.apk lib
zipalign -f -P 16 4 out/base.apk out/aligned.apk
if [ ! -e private.p12 ]; then openssl rand -hex 24 > private.pass; chmod 600 private.pass; keytool -genkeypair -keystore private.p12 -storepass:file private.pass -alias voxlo -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Bookwave Personal Build"; fi
apksigner sign --ks private.p12 --ks-pass file:private.pass --out out/Bookwave-1.3.apk out/aligned.apk
apksigner verify --verbose out/Bookwave-1.3.apk
