#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
./gradlew -p drex-fabric remapJar
mkdir -p app_drex/src/main/assets/drex
cp drex-fabric/build/libs/drex-cosmetics-0.2.0.jar app_drex/src/main/assets/drex/
"${DREX_MODERN_GRADLE:-gradle}" -p drex-fabric-modern remapJar
cp drex-fabric-modern/build/libs/*-0.2.0-modern.jar app_drex/src/main/assets/drex/drex-cosmetics-modern.jar
./gradlew :app_drex:assembleFullSideload
