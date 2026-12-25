#!/bin/sh
# اختبار محرك الكلمات على أي حاسوب فيه Java، بلا أندرويد
cd "$(dirname "$0")" && O=$(mktemp -d) && M=../../android/app/src/main && mkdir -p "$O/src" /tmp/wt/data && rm -f /tmp/wt/data/* && cp Context.java.txt "$O/src/Context.java"
javac -nowarn -encoding UTF-8 -d "$O" "$O/src/Context.java" EngineTest.java $M/java/com/almaateeq/kiboardi/Words.java && java -Dstdout.encoding=UTF-8 -Dassets=$M/assets -cp "$O" com.almaateeq.kiboardi.EngineTest
