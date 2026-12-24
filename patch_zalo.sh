#!/usr/bin/env bash
# ==============================================================================
# patch_zalo.sh - zaloXpose APK/XAPK Patcher & 16KB-Aligned Packager
# Supports NPatch (libxposed API 100-102) & LSPatch, rebuilds fresh module APK,
# merges XAPK splits with uncompressed 16KB-aligned .so libs, signs & emits SHA256SUMS.
# ==============================================================================
set -euo pipefail

RED='\033[0;31m'
GREEN='\033[0;32m'
BLUE='\033[0;34m'
YELLOW='\033[1;33m'
NC='\033[0m'

echo -e "${BLUE}====================================================================${NC}"
echo -e "${BLUE}  zaloXpose by Cale Nguy3n — Standalone APK/XAPK Patcher (v2.0.0)   ${NC}"
echo -e "${BLUE}====================================================================${NC}"

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DOWNLOADS_DIR="${DOWNLOADS_DIR:-${HOME}/Downloads}"
OUTPUT_DIR="${OUTPUT_DIR:-${PROJECT_DIR}/build/patched}"
WORK_DIR="${PROJECT_DIR}/build/patch_workspace"
OUTPUT_APK="${OUTPUT_DIR}/zaloXpose-patched.apk"
KEYSTORE="${KEYSTORE:-${PROJECT_DIR}/debug.keystore}"
KEYSTORE_PASS="${KEYSTORE_PASS:-android}"
KEY_ALIAS="${KEY_ALIAS:-androiddebugkey}"
KEY_PASS="${KEY_PASS:-android}"
PATCHER_ENGINE="${PATCHER_ENGINE:-auto}" # auto | npatch | lspatch
MODULE_VARIANT="${MODULE_VARIANT:-debug}" # debug | release
SKIP_BUILD=0
INPUT_ARG=""

for arg in "$@"; do
    case "$arg" in
        --skip-build) SKIP_BUILD=1 ;;
        --release)    MODULE_VARIANT="release" ;;
        --debug)      MODULE_VARIANT="debug" ;;
        --npatch)     PATCHER_ENGINE="npatch" ;;
        --lspatch)    PATCHER_ENGINE="lspatch" ;;
        -h|--help)
            echo "Usage: ./patch_zalo.sh [options] [path/to/zalo.apk|zalo.xapk]"
            echo "Options: --release | --debug | --skip-build | --npatch | --lspatch"
            exit 0
            ;;
        *)            INPUT_ARG="$arg" ;;
    esac
done

# 1. Resolve input APK/XAPK without hardcoded user paths
if [ -n "$INPUT_ARG" ]; then
    INPUT_APK="$INPUT_ARG"
else
    FOUND_PKG=$(find "$DOWNLOADS_DIR" -maxdepth 1 \( -iname "*zalo*.apk" -o -iname "*zalo*.xapk" \) -type f 2>/dev/null | head -n 1 || true)
    if [ -n "$FOUND_PKG" ]; then
        INPUT_APK="$FOUND_PKG"
        echo -e "${YELLOW}[!] Auto-detected Zalo package:${NC} ${INPUT_APK}"
    else
        INPUT_APK="${DOWNLOADS_DIR}/zalo.apk"
    fi
fi

if [ ! -f "$INPUT_APK" ]; then
    echo -e "${RED}[ERROR] Input APK/XAPK not found at: ${INPUT_APK}${NC}"
    echo "Usage: ./patch_zalo.sh [path/to/zalo.apk or path/to/zalo.xapk]"
    exit 1
fi

# 2. Locate Android SDK build-tools dynamically (macOS & Linux)
if [ -z "${ANDROID_SDK_ROOT:-}" ] && [ -z "${ANDROID_HOME:-}" ]; then
    if [ -d "${HOME}/Library/Android/sdk" ]; then
        ANDROID_SDK_ROOT="${HOME}/Library/Android/sdk"
    elif [ -d "${HOME}/Android/Sdk" ]; then
        ANDROID_SDK_ROOT="${HOME}/Android/Sdk"
    else
        ANDROID_SDK_ROOT=""
    fi
else
    ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME}}"
fi

BUILD_TOOLS_DIR=""
if [ -n "$ANDROID_SDK_ROOT" ] && [ -d "${ANDROID_SDK_ROOT}/build-tools" ]; then
    BUILD_TOOLS_DIR=$(find "${ANDROID_SDK_ROOT}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1 || true)
fi

ZIPALIGN="${BUILD_TOOLS_DIR:+${BUILD_TOOLS_DIR}/zipalign}"
APKSIGNER="${BUILD_TOOLS_DIR:+${BUILD_TOOLS_DIR}/apksigner}"
[ -x "${ZIPALIGN:-}" ] || ZIPALIGN="$(command -v zipalign || true)"
[ -x "${APKSIGNER:-}" ] || APKSIGNER="$(command -v apksigner || true)"

if [ -z "$ZIPALIGN" ] || [ -z "$APKSIGNER" ]; then
    echo -e "${RED}[ERROR] Android zipalign/apksigner not found. Set ANDROID_SDK_ROOT.${NC}"
    exit 1
fi

echo -e "${GREEN}[+] Using zipalign:${NC}  ${ZIPALIGN}"
echo -e "${GREEN}[+] Using apksigner:${NC} ${APKSIGNER}"

# 3. Locate patcher engine (NPatch preferred for libxposed API 100-102, LSPatch fallback)
NPATCH_JAR="${NPATCH_JAR:-${PROJECT_DIR}/tools/npatch.jar}"
LSPATCH_JAR="${LSPATCH_JAR:-${PROJECT_DIR}/tools/lspatch.jar}"
ACTIVE_ENGINE=""
ACTIVE_JAR=""

if [ "$PATCHER_ENGINE" = "npatch" ] || { [ "$PATCHER_ENGINE" = "auto" ] && [ -f "$NPATCH_JAR" ]; }; then
    if [ ! -f "$NPATCH_JAR" ]; then
        echo -e "${RED}[ERROR] NPatch jar not found at ${NPATCH_JAR}. Place npatch.jar in tools/ or set NPATCH_JAR.${NC}"
        exit 1
    fi
    ACTIVE_ENGINE="npatch"
    ACTIVE_JAR="$NPATCH_JAR"
else
    if [ ! -f "$LSPATCH_JAR" ]; then
        mkdir -p "${PROJECT_DIR}/tools"
        echo -e "${YELLOW}[!] Downloading LSPatch fallback engine...${NC}"
        curl -fsSL -o "$LSPATCH_JAR" "https://github.com/LSPosed/LSPatch/releases/download/v0.6/jar-v0.6-398-release.jar"
    fi
    ACTIVE_ENGINE="lspatch"
    ACTIVE_JAR="$LSPATCH_JAR"
fi
echo -e "${GREEN}[+] Patcher engine:${NC}  ${ACTIVE_ENGINE} (${ACTIVE_JAR})"

# 4. Prepare clean workspace
rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR" "$OUTPUT_DIR"

# 5. Extract XAPK if necessary
TARGET_BASE_APK="$INPUT_APK"
XAPK_EXTRACT_DIR="${WORK_DIR}/xapk_extracted"
SPLITS_CONTENT_DIR="${WORK_DIR}/splits_content"

if [[ "$INPUT_APK" == *.xapk ]]; then
    echo -e "\n${BLUE}[*] Unpacking XAPK container...${NC}"
    mkdir -p "$XAPK_EXTRACT_DIR"
    unzip -q "$INPUT_APK" -d "$XAPK_EXTRACT_DIR"

    if [ -f "${XAPK_EXTRACT_DIR}/com.zing.zalo.apk" ]; then
        TARGET_BASE_APK="${XAPK_EXTRACT_DIR}/com.zing.zalo.apk"
    elif [ -f "${XAPK_EXTRACT_DIR}/base.apk" ]; then
        TARGET_BASE_APK="${XAPK_EXTRACT_DIR}/base.apk"
    else
        TARGET_BASE_APK=$(find "$XAPK_EXTRACT_DIR" -maxdepth 2 -name "*.apk" -type f -exec ls -S {} + | head -n 1)
    fi
    echo -e "${GREEN}[+] Base APK identified:${NC} ${TARGET_BASE_APK}"
fi

# 6. Build fresh zaloXpose module APK (always rebuild unless --skip-build)
if [ "$MODULE_VARIANT" = "release" ]; then
    GRADLE_TASK=":app:assembleRelease"
    MODULE_APK=$(find "${PROJECT_DIR}/app/build/outputs/apk/release" -maxdepth 1 -name "*.apk" -type f 2>/dev/null | head -n 1 || true)
else
    GRADLE_TASK=":app:assembleDebug"
    MODULE_APK="${PROJECT_DIR}/app/build/outputs/apk/debug/app-debug.apk"
fi

if [ "$SKIP_BUILD" -eq 0 ] || [ -z "$MODULE_APK" ] || [ ! -f "$MODULE_APK" ]; then
    echo -e "${BLUE}[*] Building fresh zaloXpose module (${GRADLE_TASK})...${NC}"
    "${PROJECT_DIR}/gradlew" --no-daemon "$GRADLE_TASK"
    if [ "$MODULE_VARIANT" = "release" ]; then
        MODULE_APK=$(find "${PROJECT_DIR}/app/build/outputs/apk/release" -maxdepth 1 -name "*.apk" -type f | head -n 1)
    fi
fi
echo -e "${GREEN}[+] Using zaloXpose module:${NC} ${MODULE_APK}"

# 7. Embed module via NPatch or LSPatch
PATCH_OUT_DIR="${WORK_DIR}/patch_out"
mkdir -p "$PATCH_OUT_DIR"

echo -e "\n${BLUE}[*] Embedding zaloXpose module via ${ACTIVE_ENGINE}...${NC}"
if [ "$ACTIVE_ENGINE" = "npatch" ]; then
    java -jar "$ACTIVE_JAR" "$TARGET_BASE_APK" -m "$MODULE_APK" -l 2 -f --output-log=false -o "$PATCH_OUT_DIR"
else
    java -jar "$ACTIVE_JAR" "$TARGET_BASE_APK" -m "$MODULE_APK" -l 2 -f -o "$PATCH_OUT_DIR"
fi

PATCHED_BASE_APK=$(find "$PATCH_OUT_DIR" -maxdepth 1 -name "*.apk" -type f | head -n 1 || true)
if [ -z "$PATCHED_BASE_APK" ] || [ ! -f "$PATCHED_BASE_APK" ]; then
    echo -e "${RED}[ERROR] ${ACTIVE_ENGINE} failed to generate patched APK.${NC}"
    exit 1
fi

# 8. Merge split native libraries (uncompressed for Android 15+ 16KB page alignment) & resources
if [ -d "$XAPK_EXTRACT_DIR" ]; then
    echo -e "\n${BLUE}[*] Merging split native libs (stored uncompressed) and resources...${NC}"
    mkdir -p "$SPLITS_CONTENT_DIR"
    for split_apk in "$XAPK_EXTRACT_DIR"/config.*.apk; do
        [ -f "$split_apk" ] && unzip -q -o "$split_apk" -d "$SPLITS_CONTENT_DIR" || true
    done
    rm -f "$SPLITS_CONTENT_DIR/AndroidManifest.xml"
    if [ -d "$SPLITS_CONTENT_DIR/lib" ]; then
        (cd "$SPLITS_CONTENT_DIR" && zip -0 -r -u -q "$PATCHED_BASE_APK" lib/ 2>/dev/null || true)
    fi
    if [ -d "$SPLITS_CONTENT_DIR/res" ]; then
        (cd "$SPLITS_CONTENT_DIR" && zip -r -u -q "$PATCHED_BASE_APK" res/ 2>/dev/null || true)
    fi
fi

# 9. Align APK (16KB page boundary for Android 15+ when supported, fallback to 4KB)
ALIGNED_APK="${WORK_DIR}/zalo_aligned.apk"
echo -e "\n${BLUE}[*] Aligning APK (16KB page alignment for Android 15+)...${NC}"
if ! "$ZIPALIGN" -P 16 -f 4 "$PATCHED_BASE_APK" "$ALIGNED_APK" 2>/dev/null; then
    "$ZIPALIGN" -p -f 4 "$PATCHED_BASE_APK" "$ALIGNED_APK"
fi

# 10. Sign APK
if [ ! -f "$KEYSTORE" ]; then
    echo -e "${YELLOW}[!] Generating local debug keystore at ${KEYSTORE}...${NC}"
    keytool -genkey -v -keystore "$KEYSTORE" -alias "$KEY_ALIAS" \
        -storepass "$KEYSTORE_PASS" -keypass "$KEY_PASS" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US"
fi

echo -e "${BLUE}[*] Signing APK with apksigner...${NC}"
"$APKSIGNER" sign \
    --ks "$KEYSTORE" \
    --ks-pass "pass:${KEYSTORE_PASS}" \
    --key-pass "pass:${KEY_PASS}" \
    --ks-key-alias "$KEY_ALIAS" \
    --out "$OUTPUT_APK" \
    "$ALIGNED_APK"

# 11. Verify signature & generate SHA256SUMS.txt
echo -e "${BLUE}[*] Verifying APK signature & computing SHA-256...${NC}"
"$APKSIGNER" verify --verbose "$OUTPUT_APK"
if command -v shasum >/dev/null 2>&1; then
    (cd "$OUTPUT_DIR" && shasum -a 256 "$(basename "$OUTPUT_APK")" > SHA256SUMS.txt)
elif command -v sha256sum >/dev/null 2>&1; then
    (cd "$OUTPUT_DIR" && sha256sum "$(basename "$OUTPUT_APK")" > SHA256SUMS.txt)
fi

if [ -d "$DOWNLOADS_DIR" ]; then
    cp -f "$OUTPUT_APK" "${DOWNLOADS_DIR}/zaloXpose-patched.apk" 2>/dev/null || true
fi

echo -e "\n${GREEN}====================================================================${NC}"
echo -e "${GREEN}  SUCCESS: Patched APK generated & verified!                        ${NC}"
echo -e "${GREEN}  Output: ${OUTPUT_APK}${NC}"
echo -e "${GREEN}  SHA256: $(cat "${OUTPUT_DIR}/SHA256SUMS.txt" 2>/dev/null || echo 'N/A')${NC}"
echo -e "${GREEN}====================================================================${NC}"
