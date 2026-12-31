#!/usr/bin/env bash
set -eu
mkdir -p deps test-classes
if [ ! -f deps/json.jar ]; then
 curl -fsSL https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar -o deps/json.jar
fi
echo '3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed  deps/json.jar' | sha256sum -c -
sha256sum -c dependencies.sha256
cp=deps/jsoup-1.18.3.jar:deps/libtorrent4j-2.1.0-39.jar:deps/json.jar
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$cp" -d test-classes tests/Smoke.java project/src/{Catalog,Peers,More,AudioPage,Suggest}.java
java -ea -cp "test-classes:$cp" app.voxlo.voicebridge.Smoke
