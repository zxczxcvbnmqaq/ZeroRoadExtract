#!/usr/bin/env bash
set -e
CORE_JAR="${1:-libs/LegacyNukkit.jar}"
if [ ! -f "$CORE_JAR" ]; then
  echo "用法: ./build.sh <LegacyNukkit核心JAR路径>"
  echo "示例: ./build.sh ./LegacyNukkit-Java26.jar"
  exit 1
fi
rm -rf build/classes
mkdir -p build/classes release
javac --release 17 -encoding UTF-8 -cp "$CORE_JAR" -d build/classes src/main/java/com/zeroroad/extract/*.java
cp src/main/resources/plugin.yml build/classes/
cp src/main/resources/config.yml build/classes/
jar cf release/ZeroRoadExtract-2.1.0.jar -C build/classes .
echo "构建完成: release/ZeroRoadExtract-2.1.0.jar"
