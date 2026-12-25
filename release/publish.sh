#!/bin/sh
# Builds the packages of a release (doc/tools.md 12): the five tools for each
# of six platforms, and the WebAssembly module with the scripts of wasm/. Each
# package has the LICENSE, with the notices of the code in the tools.
#
#   release/publish.sh [version]      # all seven
#   TARGETS="linux-x64" release/publish.sh
#   OUT=dir release/publish.sh
#
# The tools are built from go/, because Go builds for every platform from any
# computer, and the result is one file that runs without Java or a script.
# ParityTest checks that the Java and Go tools have the same output, byte for
# byte.
set -e
cd "$(dirname "$0")/.."
REPO=$(pwd)
OUT=${OUT:-dist}
# The builds run in go/, so a relative OUT is made absolute here.
case $OUT in /*) ;; *) OUT=$REPO/$OUT ;; esac
TARGETS=${TARGETS:-"win-x64 win-arm64 osx-x64 osx-arm64 linux-x64 linux-arm64 wasm"}
TOOLS="ym-to-ymxs ymxs-check ymxs-csv-to-json ymxs-json-to-csv ymxs-merge"

# The version is in the name of each zip. By default it is that of pom.xml.
VERSION=${1:-$(sed -n 's/.*<version>\(.*\)<\/version>.*/\1/p' pom.xml | head -1)}
if [ -z "$VERSION" ]; then
    echo "publish: pom.xml does not name a version" >&2
    exit 1
fi

rm -rf "$OUT/release"
mkdir -p "$OUT/release"

for target in $TARGETS; do
    if [ "$target" = wasm ]; then
        rm -rf "$OUT/wasm"
        mkdir -p "$OUT/wasm"
        cp wasm/* "$OUT/wasm/"
        cp LICENSE "$OUT/wasm/LICENSE.txt"
        (cd go && GOOS=wasip1 GOARCH=wasm \
            go build -trimpath -ldflags="-s -w" -o "$OUT/wasm/ymxs.wasm" ./wasm)
        zip="ymxs-tools-wasm-v$VERSION.zip"
        (cd "$OUT/wasm" && zip -q -X "../release/$zip" *)
        echo "$OUT/release/$zip: $(wc -c < "$OUT/release/$zip" | tr -d ' ') bytes"
        continue
    fi
    case "$target" in
        win-*)   os=windows; ext=.exe ;;
        osx-*)   os=darwin;  ext= ;;
        linux-*) os=linux;   ext= ;;
        *) echo "publish: $target is not a platform this builds" >&2; exit 1 ;;
    esac
    case "$target" in
        *-x64)   arch=amd64 ;;
        *-arm64) arch=arm64 ;;
        *) echo "publish: $target does not name an architecture" >&2; exit 1 ;;
    esac

    # Start from an empty directory: an old one can have files from trying a
    # tool.
    rm -rf "$OUT/$target"
    mkdir -p "$OUT/$target"
    cp LICENSE "$OUT/$target/LICENSE.txt"
    for tool in $TOOLS; do
        # CGO_ENABLED=0 makes a static program, which can be built for another
        # platform. -s -w leave out the symbols and debug tables, and
        # -trimpath the folder of the build.
        (cd go && CGO_ENABLED=0 GOOS=$os GOARCH=$arch \
            go build -trimpath -ldflags="-s -w" -o "$OUT/$target/$tool$ext" \
            ./cmd/"$tool")
    done
    zip="ymxs-tools-$target-v$VERSION.zip"
    (cd "$OUT/$target" && zip -q -X "../release/$zip" *)
    echo "$OUT/release/$zip: $(wc -c < "$OUT/release/$zip" | tr -d ' ') bytes"
done

# What the release contains, by name, size and hash: release/manifest.sh.
release/manifest.sh "$VERSION" "$OUT/release"

# Whether this run built the package. Its directory can be from an earlier run.
built() {
    case " $TARGETS " in *" $1 "*) return 0 ;; esac
    return 1
}

# Try the tools for this computer as a user would: from another directory,
# with only the package. The pipe uses all of them except the merge.
case "$(uname -s)-$(uname -m)" in
    Darwin-arm64) host=osx-arm64 ;;
    Darwin-x86_64) host=osx-x64 ;;
    Linux-x86_64) host=linux-x64 ;;
    Linux-aarch64) host=linux-arm64 ;;
    *) host= ;;
esac
if [ -n "$host" ] && built "$host"; then
    try=$(mktemp -d)
    cp src/test/resources/packed.ym "$try/tune.ym"
    (cd "$try" && "$OUT/$host/ym-to-ymxs" -silent < tune.ym \
        | "$OUT/$host/ymxs-check" -silent \
        | "$OUT/$host/ymxs-json-to-csv" -silent > tune.csv)
    "$OUT/$host/ymxs-csv-to-json" -silent < "$try/tune.csv" > "$try/tune.json"
    echo "tried: a dump through four tools from $OUT/$host, outside the repository," \
         "$(wc -c < "$try/tune.json" | tr -d ' ') bytes of JSON"
    rm -rf "$try"
fi

# Try the module in the same way, from the directory of its zip, where Node is
# installed.
if built wasm && command -v node >/dev/null 2>&1; then
    dump=$REPO/src/test/resources/packed.ym
    try=$(mktemp -d)
    (cd "$OUT/wasm" \
        && node ymxs-node.mjs ym-to-ymxs -silent < "$dump" > "$try/tune.json" \
        && node ymxs-node.mjs ymxs-check -silent < "$try/tune.json" > "$try/checked.json")
    echo "tried: a dump through two tools of the module under Node," \
         "$(wc -c < "$try/checked.json" | tr -d ' ') bytes of JSON"
    rm -rf "$try"
fi

echo "$OUT/release is this release: $TARGETS"
