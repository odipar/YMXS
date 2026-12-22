#!/bin/sh
# Writes MANIFEST.txt for a release directory: the name, size and sha256 of
# each file, and of each file in a zip. With it a caller can compare the files
# of two releases without opening them.
#
#   release/manifest.sh VERSION DIR
#   COMMIT=e39c110 release/manifest.sh VERSION DIR
#
# COMMIT is the commit that DIR was built from. Without it that is HEAD.
set -e
VERSION=$1
DIR=$2
if [ -z "$VERSION" ] || [ ! -d "$DIR" ]; then
    echo "manifest: release/manifest.sh VERSION DIR" >&2
    exit 1
fi
COMMIT=${COMMIT:-$(git rev-parse --short HEAD 2>/dev/null || echo unknown)}

sha() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" | cut -d' ' -f1
    else
        shasum -a 256 "$1" | cut -d' ' -f1
    fi
}
size() {
    wc -c < "$1" | tr -d ' '
}

MANIFEST="$DIR/MANIFEST.txt"
{
    echo "YMXS tools - release $VERSION"
    echo "source commit $COMMIT"
    echo "doc/SPEC.md is the format; doc/tools.md the tools"
    echo
    echo "the zips"
    echo "name  bytes  sha256  contents"
    for zip in "$DIR"/ymxs-tools-*.zip; do
        name=$(basename "$zip")
        platform=$(echo "$name" | sed "s/^ymxs-tools-//; s/-v$VERSION\.zip$//")
        contents="the tools for $platform"
        if [ "$platform" = wasm ]; then
            contents="the tools as one WebAssembly module, and its scripts"
        fi
        echo "$name  $(size "$zip")  $(sha "$zip")  $contents"
    done
} > "$MANIFEST"
echo "$MANIFEST: $(grep -c . "$MANIFEST") lines"
