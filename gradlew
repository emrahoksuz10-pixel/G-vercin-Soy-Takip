#!/bin/sh
set -eu
GRADLE_VERSION="8.7"
GRADLE_HOME_BASE="${GRADLE_USER_HOME:-$HOME/.gradle}/manual-wrapper"
GRADLE_HOME="$GRADLE_HOME_BASE/gradle-$GRADLE_VERSION"
if [ ! -x "$GRADLE_HOME/bin/gradle" ]; then
  mkdir -p "$GRADLE_HOME_BASE"
  ZIP="$GRADLE_HOME_BASE/gradle-$GRADLE_VERSION-bin.zip"
  curl -fL --retry 3 "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip" -o "$ZIP"
  unzip -q -o "$ZIP" -d "$GRADLE_HOME_BASE"
fi
exec "$GRADLE_HOME/bin/gradle" "$@"
