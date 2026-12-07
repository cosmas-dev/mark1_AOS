#!/bin/zsh
# Arguments: extracted litert-swift artifacts, head10 assets, tensor directory from evaluate.py.
set -eu
if (( $# != 3 )); then
    print -u2 'Usage: zsh replay.zsh <artifacts/litert-swift> <head10 assets> <replay tensors>'
    exit 2
fi
artifacts=$1
src=${0:A:h}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/modules" "$work/cache"
for spec in 'iphoneos ios-arm64 arm64-apple-ios16.0' 'iphonesimulator ios-arm64-simulator arm64-apple-ios16.0-simulator'; do
    parts=(${=spec})
    sdk=$(xcrun --sdk "$parts[1]" --show-sdk-path)
    framework="$artifacts/TensorFlowLiteC/TensorFlowLiteC.xcframework/$parts[2]"
    SDKROOT="$sdk" xcrun --sdk "$parts[1]" swiftc -module-cache-path "$work/cache" -sdk "$sdk" \
        -target "$parts[3]" -F "$framework" -framework TensorFlowLiteC -lc++ \
        "$src/OpticalHead.swift" "$src/main.swift" -o "$work/$parts[1]"
    xcrun vtool -show-build "$work/$parts[1]"
done
headers="$artifacts/TensorFlowLiteC/TensorFlowLiteC.xcframework/ios-arm64/TensorFlowLiteC.framework/Headers"
printf 'module TensorFlowLiteC { header "%s/c_api.h" export * }\n' "$headers" > "$work/modules/module.modulemap"
lib="$artifacts/CLiteRT_mac/CLiteRT_mac.xcframework/macos-arm64_x86_64"
xcrun swiftc -module-cache-path "$work/cache" -I "$work/modules" "$src/OpticalHead.swift" "$src/main.swift" \
    -L "$lib" -lCLiteRT_mac -Xlinker -rpath -Xlinker "$lib" -o "$work/replay"
"$work/replay" "$2" "$3"
