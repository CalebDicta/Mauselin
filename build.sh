#!/usr/bin/env bash
# Compila Mauselin sin Gradle: aapt2 + javac + d8 + zipalign + apksigner.
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:?Define JAVA_HOME con un JDK 17}"
export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK_ROOT:?Define ANDROID_SDK_ROOT con tu Android SDK}"
BUILD_TOOLS="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT="build"
rm -rf "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/lib" "$OUT/shizuku"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/lib/arm64-v8a" "$OUT/lib/x86_64" "$OUT/shizuku"

echo "== Pruebas PC =="
mkdir -p "$OUT/test-classes"
javac -encoding UTF-8 -d "$OUT/test-classes" \
  src/com/caleb/puentehid/HidReports.java src/com/caleb/puentehid/UsbDiag.java src/com/caleb/puentehid/LinkState.java src/com/caleb/puentehid/BtDiag.java src/com/caleb/puentehid/KeyMap.java src/com/caleb/puentehid/HidIdentity.java src/com/caleb/puentehid/EvdevLogic.java src/com/caleb/puentehid/ShizukuState.java src/com/caleb/puentehid/FastProtocol.java tests/HidReportsTest.java tests/UsbDiagTest.java tests/LinkStateTest.java tests/BtDiagTest.java tests/KeyMapTest.java tests/HidIdentityTest.java tests/EvdevLogicTest.java tests/ShizukuStateTest.java tests/FastProtocolTest.java
java -cp "$OUT/test-classes" HidReportsTest
java -cp "$OUT/test-classes" UsbDiagTest
java -cp "$OUT/test-classes" LinkStateTest
java -cp "$OUT/test-classes" BtDiagTest
java -cp "$OUT/test-classes" KeyMapTest
java -cp "$OUT/test-classes" HidIdentityTest
java -cp "$OUT/test-classes" EvdevLogicTest
java -cp "$OUT/test-classes" ShizukuStateTest
java -cp "$OUT/test-classes" FastProtocolTest

echo "== Recursos =="
"$BUILD_TOOLS/aapt2" compile --dir res -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml --java "$OUT/gen" \
  --min-sdk-version 28 --target-sdk-version 34 \
  --version-code 22 --version-name 2.2 "$OUT/res.zip"

echo "== Shizuku API oficial 13.1.5 (Maven Central, libs/*.aar) =="
SHIZUKU_JARS=""
for a in api provider aidl shared; do
  mkdir -p "$OUT/shizuku/$a"
  unzip -oq "libs/$a-13.1.5.aar" classes.jar -d "$OUT/shizuku/$a"
  SHIZUKU_JARS="$SHIZUKU_JARS:$OUT/shizuku/$a/classes.jar"
done
SHIZUKU_JARS="${SHIZUKU_JARS#:}"

echo "== AIDL lector =="
"$BUILD_TOOLS/aidl" --lang=java -I src -o "$OUT/gen" \
  src/com/caleb/puentehid/IReaderService.aidl

echo "== Nativo EVIOCGRAB (sin NDK, syscalls crudos) =="
JNI_INC="$JAVA_HOME/include"
clang -target aarch64-linux-android -nostdlib -shared -fPIC -O2 \
  -I jni/include -I "$JNI_INC" -I "$JNI_INC/linux" jni/grab.c \
  -Wl,-soname,libmauselingrab.so -o "$OUT/lib/arm64-v8a/libmauselingrab.so"
clang -target x86_64-linux-android -nostdlib -shared -fPIC -O2 \
  -I jni/include -I "$JNI_INC" -I "$JNI_INC/linux" jni/grab.c \
  -Wl,-soname,libmauselingrab.so -o "$OUT/lib/x86_64/libmauselingrab.so"
ls -l "$OUT/lib/arm64-v8a/libmauselingrab.so" "$OUT/lib/x86_64/libmauselingrab.so"

echo "== Java =="
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 8 -target 8 -encoding UTF-8 -cp "$ANDROID_JAR:$SHIZUKU_JARS" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== Dex =="
"$BUILD_TOOLS/d8" --lib "$ANDROID_JAR" --min-api 28 \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class') \
  "$OUT/shizuku/api/classes.jar" "$OUT/shizuku/provider/classes.jar" \
  "$OUT/shizuku/aidl/classes.jar" "$OUT/shizuku/shared/classes.jar"

echo "== Empaquetar y firmar =="
cp "$OUT/unsigned.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && zip -q ../unaligned.apk classes*.dex)
(cd "$OUT" && zip -q unaligned.apk lib/arm64-v8a/libmauselingrab.so lib/x86_64/libmauselingrab.so)
"$BUILD_TOOLS/zipalign" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"
KEYSTORE="$(pwd)/mauselin.keystore"
KS_PASS="${MAUSELIN_KS_PASS:?Define MAUSELIN_KS_PASS con la clave de tu keystore}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias mauselin -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Mauselin" >/dev/null 2>&1
fi
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "Mauselin-2.2.apk" "$OUT/aligned.apk"
cp "Mauselin-2.2.apk" "Mauselin.apk"
"$BUILD_TOOLS/apksigner" verify --verbose Mauselin-2.2.apk | head -6
ls -l Mauselin-2.2.apk Mauselin.apk
sha256sum Mauselin-2.2.apk
