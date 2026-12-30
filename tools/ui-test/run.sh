#!/bin/bash
# تجارب اللوحة وتصويرها بلا هاتف: Robolectric يشغّل KeyboardView وKiboardService الحقيقيين.
#   run.sh KT | NT | MT          التجارب
#   run.sh CAP -Donly=lang,move  لقطات متحركة إلى مجلد -Dcap=…/
# LIBS مجلد المكتبات (تُنزَّل من Maven Central)، وAPK ملف لايت المبني (منه الخطوط والقواميس).
set -e
export LC_ALL=C.UTF-8
D=$(cd "$(dirname "$0")" && pwd); A=$D/../../android/app; LIBS=${LIBS:-/tmp/kiboardi-libs}; O=${OUT:-/tmp/kiboardi-out}; APK=${APK:?set APK}
mkdir -p "$LIBS" "$O/com/android/tools"
B=https://repo.maven.apache.org/maven2; R=4.14.1
L="org/robolectric/android-all/15-robolectric-12650502/android-all-15-robolectric-12650502.jar"
for a in annotations junit nativeruntime pluginapi plugins-maven-dependency-resolver resources robolectric sandbox shadowapi shadows-framework utils utils-reflector; do L="$L org/robolectric/$a/$R/$a-$R.jar"; done
for a in asm asm-analysis asm-commons asm-tree asm-util; do L="$L org/ow2/asm/$a/9.7/$a-9.7.jar"; done
L="$L org/robolectric/nativeruntime-dist-compat/1.0.16/nativeruntime-dist-compat-1.0.16.jar com/google/auto/value/auto-value-annotations/1.11.0/auto-value-annotations-1.11.0.jar org/bouncycastle/bcprov-jdk18on/1.78.1/bcprov-jdk18on-1.78.1.jar org/conscrypt/conscrypt-openjdk-uber/2.5.2/conscrypt-openjdk-uber-2.5.2.jar com/google/guava/failureaccess/1.0.2/failureaccess-1.0.2.jar com/google/guava/guava/33.3.1-jre/guava-33.3.1-jre.jar org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar javax/annotation/javax.annotation-api/1.3.2/javax.annotation-api-1.3.2.jar javax/inject/javax.inject/1/javax.inject-1.jar junit/junit/4.13.2/junit-4.13.2.jar"
CP=
for x in $L; do f=$LIBS/$(basename $x); [ -s $f ] || for i in 1 2 3 4 5; do curl -sSf -o $f.part $B/$x && mv $f.part $f && break; sleep $((i*6)); done; CP=$CP$f:; done
F=${FLAVOR:-free}
javac -nowarn -encoding UTF-8 -proc:none -cp "$CP" -d "$O" $(ls $A/src/main/java/com/almaateeq/kiboardi/*.java $A/src/$F/java/com/almaateeq/kiboardi/*.java | grep -vE '/(Hand|InAppUpdates|Review)\.java') $(find $D/stubs $D/src -name '*.java') 2>&1 | grep -v 'Picked\|^Note' || true
printf 'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=com.almaateeq.kiboardi\n' "$D/AndroidManifest.xml" "$APK" > "$O/com/android/tools/test_config.properties"
T=$1; shift
OP=; for m in lang io net nio util text; do OP="$OP --add-opens java.base/java.$m=ALL-UNNAMED"; done
java -Xmx3g -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -Drobolectric.offline=true -Drobolectric.dependency.dir="$LIBS" -Drobolectric.usePreinstrumentedJars=false -Dapp="$A" $OP --add-opens java.base/jdk.internal.access=ALL-UNNAMED --add-opens java.desktop/java.awt.font=ALL-UNNAMED "$@" -cp "$O:$CP" org.junit.runner.JUnitCore com.almaateeq.kiboardi.$T 2>&1 | grep -vE 'Picked up|^\s+at (org.junit|java.base|jdk|org.robolectric)'
