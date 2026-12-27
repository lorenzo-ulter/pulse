#!/bin/bash
# Publishes the Pulse version that is committed here, for the app to update itself with.
#
#   pulse/release.sh "What is new"            build, check, and show what would be published
#   pulse/release.sh "What is new" --publish  the same, and publish it
#
# First raise pulseRevision in app/build.gradle.kts, commit, and push.
set -euo pipefail

repo="lorenzo-ulter/pulse"
certificate="7bf12aab081e8e88392e1af3c5cab37e41d4649e6648f9f63e2c2e04d1c5ead9"

cd "$(dirname "$0")/.."
notes="${1:?Say what is new, as the first argument}"
publish="${2:-}"

fail() { echo "Stopped: $*" >&2; exit 1; }

[ -z "$(git status --porcelain)" ] || fail "there are changes that are not committed"

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
if command -v mise > /dev/null; then
  JAVA_HOME="$(mise where java@temurin-21.0.13+9.0.LTS)"
  export JAVA_HOME
fi
tools="$ANDROID_HOME/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)"

echo "Building..."
./gradlew :Signal-Android:assemblePlayProdPulse -Pandroid.builder.sdkDownload=false --max-workers=16 --console=plain --quiet

apk="$(ls app/build/outputs/apk/playProd/pulse/*arm64-v8a*.apk)"
badging="$("$tools/aapt2" dump badging "$apk")"
badging="${badging%%$'\n'*}"
code="$(sed -E "s/.*versionCode='([0-9]+)'.*/\1/" <<< "$badging")"
name="$(sed -E "s/.*versionName='([^']+)'.*/\1/" <<< "$badging")"
revision="$((code % 100))"
tag="pulse-$name-$revision"

[[ "$badging" == *"name='org.thoughtcrime.securesms.pulse'"* ]] || fail "this is not Pulse"
# Phones refuse an update with another signature, so it should not get out at all.
signature="$("$tools/apksigner" verify --print-certs "$apk")"
[[ "$signature" == *"certificate SHA-256 digest: $certificate"* ]] || fail "it is not signed with the Pulse key"

out="$(mktemp -d)"
trap 'rm -r "$out"' EXIT
file="pulse-$name-$revision.apk"
cp "$apk" "$out/$file"
sum="$(sha256sum "$out/$file" | cut -d' ' -f1)"

cat > "$out/latest.json" << JSON
{
  "versionCode": $code,
  "versionName": "$name (Pulse $revision)",
  "url": "https://github.com/$repo/releases/download/$tag/$file",
  "sha256sum": "$sum",
  "uploadTimestamp": $(date +%s%3N)
}
JSON

echo "$tag, $(du -h "$out/$file" | cut -f1)"
cat "$out/latest.json"

if [ "$publish" != "--publish" ]; then
  echo "Nothing was published. Add --publish to do that."
  exit 0
fi

commit="$(git rev-parse HEAD)"
gh api "repos/$repo/commits/$commit" --silent 2> /dev/null || fail "push this commit first, the source has to be there with the app"
published="$(curl -fsSL "https://github.com/$repo/releases/latest/download/latest.json" 2> /dev/null | sed -nE 's/.*"versionCode": ([0-9]+).*/\1/p' || true)"
[ -z "$published" ] || [ "$code" -gt "$published" ] || fail "version code $code is not newer than the published $published, raise pulseRevision"

gh release create "$tag" "$out/$file" "$out/latest.json" --repo "$repo" --target "$commit" --title "Pulse $name ($revision)" --notes "$notes" --latest
