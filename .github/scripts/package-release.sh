#!/usr/bin/env bash
# The release workflow runs this only after the Gradle build has finished.
set -euo pipefail
umask 077
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
input=app/build/outputs/apk/release
out="${RUNNER_TEMP:?}/kazuma"
mkdir -p "$out"
work=$(mktemp -d "$RUNNER_TEMP/sign.XXXXXXXX")
key="$work/release.keystore"
trap 'rm -f "$key"; rmdir "$work"' EXIT
version=$(sed -n 's/^ *versionName = "\([0-9.]*\)"$/\1/p' app/build.gradle.kts)
code=$(sed -n 's/^ *versionCode = \([0-9]*\)$/\1/p' app/build.gradle.kts)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$code" =~ ^[0-9]+$ ]]
tag="v$version"
if [[ "$GITHUB_EVENT_NAME" == push ]]; then
    [[ "$GITHUB_REF" == "refs/tags/$tag" ]] || { echo "Tag must match $tag"; exit 1; }
    : "${KAZUMA_KEYSTORE_BASE64:?Missing signing key}" "${KAZUMA_STORE_PASSWORD:?}" "${KAZUMA_KEY_ALIAS:?}" "${KAZUMA_KEY_PASSWORD:?}"
    printf '%s' "$KAZUMA_KEYSTORE_BASE64" | base64 --decode > "$key"
    unset KAZUMA_KEYSTORE_BASE64
    expected=6c094af7883c4edba8f1b62dc8e37e2613d089ab437ea446c843273c71db8afa
    awk -v tag="$tag" '/^## / { if (found) exit; found=($2 == "[" tag "]"); next } found' CHANGELOG.md > "$out/notes.md"
    grep -q '^- ' "$out/notes.md" || { echo "Missing changelog section for $tag"; exit 1; }
    printf '\n[Download guide](https://github.com/greenpersonal/kazuma#install) · [All releases](https://github.com/greenpersonal/kazuma/releases)\n' >> "$out/notes.md"
elif [[ "$GITHUB_EVENT_NAME" == workflow_dispatch ]]; then
    # Manual validation never accesses the production signing key or publishes.
    export KAZUMA_STORE_PASSWORD KAZUMA_KEY_PASSWORD KAZUMA_KEY_ALIAS=validation
    KAZUMA_STORE_PASSWORD=$(openssl rand -hex 16)
    KAZUMA_KEY_PASSWORD=$KAZUMA_STORE_PASSWORD
    key="$key.p12"
    keytool -genkeypair -alias validation -keyalg RSA -keysize 2048 -validity 2 \
        -dname CN=Validation -keystore "$key" -storepass:env KAZUMA_STORE_PASSWORD
    expected=''
else
    exit 1
fi

for abi in arm64-v8a armeabi-v7a x86 x86_64 universal; do
    name="kazuma-$abi-$tag.apk"
    if [[ "$abi" == universal ]]; then name="kazuma-$tag.apk"; fi
    apk="$out/$name"
    "$tools/apksigner" sign --ks "$key" --ks-key-alias "$KAZUMA_KEY_ALIAS" \
        --ks-pass env:KAZUMA_STORE_PASSWORD --key-pass env:KAZUMA_KEY_PASSWORD \
        --out "$apk" "$input/app-$abi-release-unsigned.apk"
    cert=$("$tools/apksigner" verify --print-certs "$apk" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
    [[ -n "$cert" && "$cert" == "${expected:-$cert}" ]] || { echo "Unexpected signer"; exit 1; }
    package=$("$tools/aapt" dump badging "$apk" | sed -n '1p')
    [[ "$package" == "package: name='io.github.greenpersonal.kazuma' versionCode='$code' versionName='$version' "* ]]
    sha256sum "$apk"
done
