#!/usr/bin/env bash
# Build the isolated Android check only. Never edit either gitlink or the Go module cache.
set -euo pipefail
repo=$(git rev-parse --show-toplevel)
case "$repo" in '') exit 1 ;; esac
target="$repo/V2rayNG/app/libs/libv2ray.aar"
test -s "$target"
src="$repo/AndroidLibXrayLite"
stage=$(mktemp -d "${RUNNER_TEMP:-/tmp}/myvpn-android.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
mkdir "$stage/mobile"
cp "$src"/*.go "$src"/go.{mod,sum} "$stage/mobile/"
cd "$stage/mobile"
# Keep the release's bundled datasets, including the small private-address database.
unzip -qo "$target" 'assets/*.dat'
version=$(awk '$1 == "golang.org/x/mobile" {print $2}' go.mod)
test -n "$version"
export PATH="$(go env GOPATH)/bin:$PATH"
go install "golang.org/x/mobile/cmd/gomobile@$version"
go install "golang.org/x/mobile/cmd/gobind@$version"
gomobile init
go mod download github.com/xtls/xray-core
origin=$(go list -m -f '{{.Dir}}' github.com/xtls/xray-core)
test -s "$origin/app/observatory/observer.go"
cp -R "$origin" "$stage/core"
chmod -R u+w "$stage/core"
python3 -B "$repo/tools/myvpn-native/prepare.py" "$stage/core" "$stage/mobile"
gofmt -w "$stage/core/app/observatory/observer.go" libv2ray_main.go
go mod edit -replace "github.com/xtls/xray-core=$stage/core"
go mod tidy
go test -count=1 -run '^TestMyVPN' github.com/xtls/xray-core/app/observatory
test "$(go list -m -f '{{.Dir}}' github.com/xtls/xray-core)" = "$stage/core"
gomobile bind -target=android -androidapi 24 -trimpath -ldflags='-s -w -buildid= -checklinkname=0' -o libv2ray.aar ./
# On arm64 the compiler emits the short URL suffix as machine instructions.
# Verify the unique diagnostic of the strict code path in the linked library.
python3 - <<'PY'
from zipfile import ZipFile
with ZipFile("libv2ray.aar") as z:
    for abi in ("arm64-v8a","armeabi-v7a","x86","x86_64"):
        if b"unexpected response to MyVPN availability check" not in z.read(f"jni/{abi}/libgojni.so"):
            raise SystemExit(f"Missing strict observation in {abi}")
PY
cp libv2ray.aar "$target"
