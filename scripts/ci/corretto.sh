#!/bin/sh
# Installs Amazon Corretto 21 in CI from its archive, checked by the SHA-256 that Corretto's release notes publish, and
# sets JAVA_HOME for the steps after it. No action runs: nothing but this repository's code sits beside the build.
# The version is approved in depbook (generic:amazon-corretto-21); CorrettoPinTest checks it stays inside that range.
set -eu

VERSION=21.0.13.1.2
SHA256_LINUX=2aaa2a9a43143b20ff0b28c8d0da27407b97dc40b160d9a2f60a26965815e948
SHA256_WINDOWS=e91d8d38fe7af1e13ddde5c65d6c0cdd62d68fe091e9003464f5b45c422fb683

case "$(uname -s)" in
    Linux*) file="amazon-corretto-$VERSION-linux-x64.tar.gz"; sum=$SHA256_LINUX ;;
    MINGW* | MSYS* | CYGWIN*) file="amazon-corretto-$VERSION-windows-x64-jdk.zip"; sum=$SHA256_WINDOWS ;;
    *) echo "No Corretto archive is pinned for $(uname -s)" >&2; exit 2 ;;
esac

temp=${RUNNER_TEMP:-/tmp}
if command -v cygpath > /dev/null; then temp=$(cygpath -u "$temp"); fi
dir="$temp/corretto"
mkdir -p "$dir"
curl -fsSL --retry 5 --retry-all-errors -o "$dir/$file" "https://corretto.aws/downloads/resources/$VERSION/$file"
echo "$sum  $dir/$file" | sha256sum -c -
case "$file" in
    *.tar.gz) tar -xzf "$dir/$file" -C "$dir" ;;
    # Git Bash on a Windows runner has no unzip; Windows' own tar (bsdtar) reads a zip.
    *.zip) "$(cygpath -u "$SYSTEMROOT")/System32/tar.exe" -xf "$(cygpath -w "$dir/$file")" -C "$(cygpath -w "$dir")" ;;
esac
home=$(find "$dir" -mindepth 1 -maxdepth 1 -type d | head -n 1)
"$home/bin/java" -version

if command -v cygpath > /dev/null; then home=$(cygpath -w "$home"); fi
echo "JAVA_HOME=$home" >> "${GITHUB_ENV:-/dev/null}"
