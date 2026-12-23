#!/usr/bin/env bash
set -euo pipefail

APP_NAME="ToyotaLexusWidget"
VERSION="1.0.0"
BUILD_DIR="build"

if ! command -v xcodegen >/dev/null 2>&1; then
  echo "xcodegen is required. Install with: brew install xcodegen" >&2
  exit 1
fi

echo "==> Generating Xcode project via XcodeGen..."
xcodegen generate

echo "==> Building Release app + WidgetExtension (unsigned for SideStore)..."
rm -rf "$BUILD_DIR"
xcodebuild \
  -project "${APP_NAME}.xcodeproj" \
  -scheme "${APP_NAME}" \
  -configuration Release \
  -destination "generic/platform=iOS" \
  -derivedDataPath "${BUILD_DIR}/DerivedData" \
  CODE_SIGN_IDENTITY="" \
  CODE_SIGNING_REQUIRED=NO \
  CODE_SIGNING_ALLOWED=NO \
  AD_HOC_CODE_SIGNING_ALLOWED=NO \
  build

APP_PATH="${BUILD_DIR}/DerivedData/Build/Products/Release-iphoneos/${APP_NAME}.app"
if [ ! -d "$APP_PATH" ]; then
  echo "Expected built app at $APP_PATH not found." >&2
  exit 1
fi

echo "==> Packaging SideStore-ready IPA..."
mkdir -p "${BUILD_DIR}/Payload"
cp -R "$APP_PATH" "${BUILD_DIR}/Payload/"
(cd "$BUILD_DIR" && zip -qry "${APP_NAME}-${VERSION}.ipa" Payload)

echo "Done! IPA ready at: ${BUILD_DIR}/${APP_NAME}-${VERSION}.ipa"
