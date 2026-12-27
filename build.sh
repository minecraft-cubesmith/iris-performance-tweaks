#!/bin/sh
# Builds the mod with a plain JDK 21 or newer and joml-1.10.8.jar from Maven Central.
# "stubs" holds the few signatures of the game and of other mods that the compiler needs.
set -eu
cd "$(dirname "$0")"
joml=${1:?usage: build.sh PATH_TO_joml-1.10.8.jar}
version=$(sed -n 's/^  "version": "\(.*\)",$/\1/p' src/main/resources/fabric.mod.json)
rm -rf build
mkdir -p build/classes build/test
javac --release 21 -implicit:none -nowarn -proc:none -d build/classes -cp "$joml" -sourcepath stubs \
    $(find src/main/java -name '*.java')
javac --release 21 -implicit:none -nowarn -proc:none -d build/test -cp "build/classes:$joml" -sourcepath stubs \
    $(find src/test/java -name '*.java')
java -cp "build/classes:build/test:$joml" io.github.shadowpause.ShadowScheduleTest
cp -r src/main/resources/. build/classes/
jar --create --file "build/shadow-pause-$version.jar" -C build/classes . -C . LICENSE
