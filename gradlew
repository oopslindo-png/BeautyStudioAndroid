#!/usr/bin/env sh
# Gradle start up script for UN*X (GitHub Actions / Linux / macOS)
set -e
APP_NAME="Gradle"
APP_BASE_NAME=`basename "$0"`
DIRNAME=`dirname "$0"`
case "$DIRNAME" in
  .*) APP_HOME=`pwd`/`dirname "$0"` ;;
  *) APP_HOME="$DIRNAME" ;;
esac
APP_HOME=`cd "$APP_HOME" && pwd`

# Prefer system/setup-gradle if gradle-wrapper.jar is absent, otherwise use wrapper jar
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ -f "$WRAPPER_JAR" ]; then
  exec java -Xmx2048m -jar "$WRAPPER_JAR" "$@"
elif command -v gradle >/dev/null 2>&1; then
  exec gradle --no-daemon "$@"
else
  echo "ERROR: Neither gradle-wrapper.jar nor system gradle was found." >&2
  exit 1
fi
