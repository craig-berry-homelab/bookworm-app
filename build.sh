#!/usr/bin/env bash
# Builds a signed release APK inside a Docker Android SDK image.
# Needs keystore.properties (gitignored) pointing at the release keystore (shared with todo-list and pods).
set -euo pipefail
cd "$(dirname "$0")"
IMAGE=ghcr.io/cirruslabs/android-sdk:35
KS_DIR=${KS_DIR:-$HOME/.config/todo-list}
docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp/home -e GRADLE_USER_HOME=/cache/gradle \
  -v "$PWD":/src -v "$KS_DIR":/keys:ro -v "$HOME/.cache/todo-list-gradle":/cache/gradle \
  -w /src "$IMAGE" ./gradlew --no-daemon assembleRelease
VERSION=$(grep versionName app/build.gradle.kts | sed 's/.*"\(.*\)".*/\1/')
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk "dist/bookworm-app-$VERSION.apk"
echo "dist/bookworm-app-$VERSION.apk"
