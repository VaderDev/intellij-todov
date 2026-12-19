#!/bin/sh
# Runs the Gradle wrapper with all build state outside the checkout.
# A build on the host uses the default directories of the same checkout, so a second OS must not share them.
# TODOV_OUT overrides the state directory.
set -e
out="${TODOV_OUT:-${TMPDIR:-/tmp}/todov-build}"
root="$(cd "$(dirname "$0")/.." && pwd)"
exec "$root/gradlew" -p "$root" \
    --project-cache-dir "$out/gradle" \
    -Ptodov.buildDir="$out/build" \
    -Pkotlin.project.persistent.dir="$out/kotlin" \
    -Porg.jetbrains.intellij.platform.intellijPlatformCache="$out/intellijPlatform" \
    "$@"
