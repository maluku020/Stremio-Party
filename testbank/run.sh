#!/usr/bin/env bash
# Testbank: draait de echte app-code (map windows/, gedeeld met android/) zonder scherm.
# party = echte Party.kt tegen de echte server.js · torrent/film-server en bibliotheek met nagemaakte torrents en antwoorden.
# k = kapotte antwoorden, tijdzones en geheimen in het foutenboekje.
# Gebruik: testbank/run.sh [p] [t] [d] [k]   (niets = alles). Andere code testen: SRC=<repo-map> testbank/run.sh
set -e
R=$(cd "$(dirname "$0")/.." && pwd); SRC=${SRC:-$R}; T=${TESTBANK_TMP:-/tmp/testbank}; mkdir -p "$T"; cd "$T"
export LC_ALL=C.UTF-8; unset JAVA_TOOL_OPTIONS
[ -d kotlinc ] || { curl -fsSL -o k.zip https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip; unzip -q k.zip; }
[ -d json-android ] || { curl -fsSL https://codeload.github.com/stleary/JSON-java/tar.gz/refs/tags/20240303 | tar xz
  # Doe Android na: daar wordt een leeg veld (null) de tekst "null" als je niet oplet
  sed -i 's/return NULL.equals(object) ? defaultValue : object.toString();/return object == null ? defaultValue : object.toString();/' JSON-java-*/src/main/java/org/json/JSONObject.java
  javac -nowarn -d json-android JSON-java-*/src/main/java/org/json/*.java; }
[ -d "$R/party-server/node_modules" ] || (cd "$R/party-server" && npm i --no-save --no-package-lock --silent)
W=$SRC/windows/src/main/kotlin/com/maluku/luku; CP=json-android:kotlinc/lib/kotlinx-coroutines-core-jvm.jar
rm -rf out home; mkdir home
kotlinc/bin/kotlinc -nowarn -cp $CP -d out "$R/testbank/stubs" "$R/testbank/Test.kt" "$W/party" "$W/torrent/TorrentEngine.kt" "$W/player/StreamServer.kt" "$W/data"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Djava.awt.headless=true -Drepo="$R" -Duser.home="$T/home" -cp out:$CP:kotlinc/lib/kotlin-stdlib.jar:kotlinc/lib/kotlin-reflect.jar TestKt ${*:-p t d k}
