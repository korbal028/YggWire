#!/usr/bin/env bash
set -euo pipefail
android_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
source "$android_dir/scripts/go-network.sh"
configure_go_network
# gomobile invokes go build inside a generated temporary module.
# VCS stamping is not needed for these JNI libraries and may fail outside a usable Git checkout.
export GOFLAGS="${GOFLAGS:+$GOFLAGS }-buildvcs=false"
: "${ANDROID_HOME:=${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
export ANDROID_HOME
ndk_root=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}
valid_ndk() {
    [[ -f "$1/source.properties" && -x "$1/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]]
}
if [[ -n $ndk_root ]] && ! valid_ndk "$ndk_root"; then
    echo "Указан неполный NDK: $ndk_root. Проверьте ANDROID_NDK_HOME/ANDROID_NDK_ROOT." >&2
    exit 1
fi
if [[ -z $ndk_root ]]; then
    while IFS= read -r candidate; do
        if valid_ndk "$candidate"; then ndk_root=$candidate; break; fi
    done < <(find "$ANDROID_HOME/ndk" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -Vr || true)
fi
if [[ -z $ndk_root ]] && valid_ndk "$ANDROID_HOME/ndk-bundle"; then
    ndk_root="$ANDROID_HOME/ndk-bundle"
fi
if [[ -z $ndk_root ]]; then
    ndk_root=$(python3 "$android_dir/scripts/setup-ndk.py")
fi
# gomobile builds a CC environment string; spaces in the NDK path split it.
# Give the toolchain a temporary space-free alias without moving the installed NDK.
if [[ $ndk_root =~ [[:space:]] ]]; then
    ndk_alias_dir=$(mktemp -d /tmp/yggwire-ndk-XXXXXX)
    ln -s -- "$ndk_root" "$ndk_alias_dir/ndk"
    trap 'rm -f -- "$ndk_alias_dir/ndk"; rmdir -- "$ndk_alias_dir"' EXIT
    ndk_root="$ndk_alias_dir/ndk"
fi
export ANDROID_NDK_HOME="$ndk_root"
export ANDROID_NDK_ROOT="$ndk_root"
cd "$android_dir/.."
# Keep gomobile state project-local; bind does not require `gomobile init`,
# which would otherwise reinstall gobind@latest over our pinned tool.
: "${GOMODCACHE:=$(go env GOMODCACHE)}"
export GOMODCACHE
original_go_path=$(go env GOPATH)
export GOPATH="$android_dir/.tools/gopath:$original_go_path"
mkdir -p "$android_dir/.tools/gopath/pkg/gomobile"
export GOBIN="$android_dir/.tools"
mkdir -p "$GOBIN" "$android_dir/app/libs"
# Keep gomobile and the module tool dependency on the same recorded revision.
mobile_version=v0.0.0-20261011034528-197770444867
tool_marker="$android_dir/.tools/mobile-version.requested"
if [[ ! -x "$GOBIN/gomobile" || ! -x "$GOBIN/gobind" || ! -f $tool_marker ]] || [[ $(cat "$tool_marker" 2>/dev/null) != "$mobile_version-yggwire-2" ]]; then
    go_network_retry go build -o "$GOBIN/gobind" golang.org/x/mobile/cmd/gobind
    go_network_retry python3 "$android_dir/scripts/prepare-mobile.py"
    printf '%s\n' "$mobile_version-yggwire-2" > "$tool_marker"
fi
export PATH="$GOBIN:$PATH"
mkdir -p "$android_dir/build"
go version -m "$GOBIN/gomobile" > "$android_dir/build/gomobile-version.txt"
cd "$android_dir/.."
# A tool directive prevents tidy from removing the runtime needed by gomobile bind.
go_network_retry go mod tidy
go_network_retry gomobile bind -target=android/arm64,android/amd64 -androidapi 26 -javapkg=org.yggwire \
    -ldflags='-s -w -extldflags=-Wl,-z,max-page-size=16384' -o "$android_dir/app/libs/yggwire.aar" ./core/mobile
# Verify native library alignment in the final APK with zipalign -P 16 / apksigner.
echo "Готово: $android_dir/app/libs/yggwire.aar"
