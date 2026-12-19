#!/bin/sh
# Build on local storage when a network volume does not support Gradle's file locks.
set -eu
project=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$project"
if [ -z "${JAVA_HOME:-}" ] && [ -d "/Applications/Android Studio.app/Contents/jbr/Contents/Home" ]; then
    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Library/Android/sdk" ]; then
    export ANDROID_HOME="$HOME/Library/Android/sdk"
fi
scratch=$(mktemp -d "${TMPDIR:-/tmp}/finbuddy-build.XXXXXXXX")
trap 'rm -rf -- "$scratch"' EXIT
rsync -a --exclude='build/' --exclude='.gradle/' --exclude='.kotlin/' \
    --exclude='*.jks' --exclude='*.keystore' --exclude='.DS_Store' \
    app gradle gradlew build.gradle gradle.properties settings.gradle "$scratch/"
(
    cd "$scratch"
    sh gradlew --console plain --no-watch-fs :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
)
mkdir -p artifacts
cp "$scratch/app/build/outputs/apk/debug/app-debug.apk" artifacts/FinBuddy-Android.apk
cp "$scratch/app/build/reports/lint-results-debug.txt" artifacts/lint.txt
printf 'Built %s\n' "$project/artifacts/FinBuddy-Android.apk"

