#!/bin/sh
# Builds the mod with a plain JDK 21 or newer. JOML 1.10.8 is only needed as source code,
# "stubs" holds the few signatures of Iris, Minecraft and Mixin that the mod uses.
set -eu
cd "$(dirname "$0")"
joml=${1:?usage: build.sh JOML_CHECKOUT}
rm -rf build
mkdir -p build/classes build/test
javac --release 21 -implicit:none -nowarn -proc:none -d build/classes \
    -sourcepath "stubs:$joml/src/main/java" \
    $(find src/main/java -name '*.java')
# JOML itself uses internal parts of the JDK.
exports=""
for package in amd64 aarch64 code code.site hotspot meta runtime; do
    exports="$exports --add-exports jdk.internal.vm.ci/jdk.vm.ci.$package=ALL-UNNAMED"
done
javac --add-modules jdk.internal.vm.ci $exports -nowarn -proc:none -d build/test -cp build/classes \
    -sourcepath "stubs:$joml/src/main/java" $(find src/test/java -name '*.java')
java -cp build/classes:build/test io.github.shadowpause.ShadowScheduleTest
cp -r src/main/resources/. build/classes/
jar --create --file build/shadow-pause-0.5.0.jar -C build/classes . -C . LICENSE
