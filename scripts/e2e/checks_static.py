"""Static, JVM unit-test, and APK verification checks for zaloXpose E2E suite."""
from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path
from typing import Any, Callable

ROOT = Path(__file__).resolve().parents[2]
MAIN_JAVA = ROOT / "app" / "src" / "main" / "java" / "io" / "github" / "electroheavenvn" / "zaloxposed"
MANIFEST_XML = ROOT / "app" / "src" / "main" / "AndroidManifest.xml"
STRINGS_XML = ROOT / "app" / "src" / "main" / "res" / "values" / "strings.xml"
README_MD = ROOT / "README.md"
BUILD_GRADLE = ROOT / "app" / "build.gradle"
PATCH_SCRIPT = ROOT / "patch_zalo.sh"
DEBUG_KEYSTORE_SHA256 = "1205579f5414e4566a1f652f571a3c6d4b6e609e6361f313954436146049b183"

CHECKS: dict[str, Callable[[dict[str, Any]], tuple[bool, str]]] = {}
_UNIT_CACHE: dict[str, Any] = {"ran": False, "error": None, "results": {}}
_CMD_CACHE: dict[tuple[str, ...], tuple[int, str]] = {}


def register(name: str):
    def _wrap(fn: Callable[[dict[str, Any]], tuple[bool, str]]):
        CHECKS[name] = fn
        return fn
    return _wrap


def _read(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="replace") if path.is_file() else ""


def _all_java_files() -> list[Path]:
    return sorted(MAIN_JAVA.rglob("*.java")) if MAIN_JAVA.is_dir() else []


def _find_build_tool(name: str) -> str | None:
    sdk = Path(os.environ.get("ANDROID_SDK_ROOT", os.environ.get("ANDROID_HOME", Path.home() / "Library/Android/sdk")))
    bt = sdk / "build-tools"
    if bt.is_dir():
        versions = sorted([p for p in bt.iterdir() if p.is_dir()], key=lambda p: p.name)
        for v in reversed(versions):
            cand = v / name
            if cand.is_file():
                return str(cand)
    return shutil.which(name)


def _run_cached(cmd: list[str], cwd: Path = ROOT, timeout: int = 120) -> tuple[int, str]:
    key = tuple(cmd)
    if key not in _CMD_CACHE:
        proc = subprocess.run(cmd, cwd=str(cwd), capture_output=True, text=True, timeout=timeout)
        _CMD_CACHE[key] = (proc.returncode, (proc.stdout + "\n" + proc.stderr).strip())
    return _CMD_CACHE[key]


def _run_unit_suite_once() -> None:
    if _UNIT_CACHE["ran"]:
        return
    _UNIT_CACHE["ran"] = True
    gradle_txt = _read(BUILD_GRADLE)
    if "junit" not in gradle_txt or "org.json:json" not in gradle_txt:
        _UNIT_CACHE["error"] = (
            "app/build.gradle lacks testImplementation('junit:junit' & 'org.json:json') "
            "(M5 Gradle prerequisite)"
        )
        return

    proc = subprocess.run(
        ["./gradlew", ":app:testDebugUnitTest", "-De2e.milestone=m5"],
        cwd=str(ROOT),
        capture_output=True,
        text=True,
        timeout=300,
    )
    results: dict[str, tuple[bool, str]] = {}
    xml_dir = ROOT / "app" / "build" / "test-results" / "testDebugUnitTest"
    if xml_dir.is_dir():
        for xml_file in sorted(xml_dir.glob("TEST-*.xml")):
            try:
                tree = ET.parse(xml_file)
                for tc in tree.getroot().findall("testcase"):
                    cls = (tc.attrib.get("classname") or "").split(".")[-1]
                    name = tc.attrib.get("name") or ""
                    key = f"{cls}#{name}"
                    fail = tc.find("failure") or tc.find("error")
                    skip = tc.find("skipped")
                    if fail is not None:
                        msg = (fail.attrib.get("message") or fail.text or "assertion failed").strip().splitlines()[0]
                        results[key] = (False, msg)
                    elif skip is not None:
                        msg = (skip.attrib.get("message") or "skipped under m5 gate").strip()
                        results[key] = (False, f"skipped: {msg}")
                    else:
                        results[key] = (True, "JUnit passed")
            except ET.ParseError as exc:
                _UNIT_CACHE["error"] = f"Failed parsing {xml_file.name}: {exc}"
    if proc.returncode != 0 and not results:
        tail = "\n".join((proc.stdout + "\n" + proc.stderr).strip().splitlines()[-12:])
        _UNIT_CACHE["error"] = f"./gradlew :app:testDebugUnitTest failed (rc={proc.returncode}): {tail}"
    _UNIT_CACHE["results"] = results


@register("unit_test_case")
def check_unit_test_case(ctx: dict[str, Any]) -> tuple[bool, str]:
    params = ctx.get("params") or {}
    cls = params.get("test_class", "")
    method = params.get("test_method", "")
    _run_unit_suite_once()
    if _UNIT_CACHE["error"]:
        return False, str(_UNIT_CACHE["error"])
    key = f"{cls}#{method}"
    if key in _UNIT_CACHE["results"]:
        return _UNIT_CACHE["results"][key]
    return False, f"JUnit test {key} did not execute or was not found in test results"


# -------------------- Feature #1: Prune Junk Features --------------------

PRUNED_HOOKS = ("FakeAdminHook", "FakeOwnerHook", "TestHook", "RestoreDevToolsMenuHook")


@register("static_pruned_files_absent")
def _t1_f01_01(_: dict[str, Any]) -> tuple[bool, str]:
    found = [p.name for p in _all_java_files() if p.stem in PRUNED_HOOKS]
    return (not found, f"Pruned hook files still exist: {found}" if found else "All 4 pruned hook files deleted")


@register("static_loader_pruned_absent")
def _t1_f01_02(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "ZaloXposedLoader.java")
    hits = [h for h in PRUNED_HOOKS if h in txt]
    return (not hits, f"ZaloXposedLoader still references: {hits}" if hits else "ZaloXposedLoader clean of pruned hooks")


@register("static_config_pruned_keys_absent")
def _t1_f01_03(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "utilities" / "Config.java")
    tokens = (
        "KEY_ENABLE_FAKE_GROUP_ROLE",
        "KEY_FAKE_GROUP_ROLE_LEVEL",
        "getEnableFakeGroupRole",
        "setEnableFakeGroupRole",
        "getFakeGroupRoleLevel",
        "setFakeGroupRoleLevel",
    )
    hits = [t for t in tokens if t in txt]
    return (not hits, f"Config.java still contains fake-role symbols: {hits}" if hits else "Config.java fake-role keys removed")


@register("static_ui_pruned_rows_absent")
def _t1_f01_04(_: dict[str, Any]) -> tuple[bool, str]:
    cc = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposeControlCenter.java")
    sm = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposedSettingsMenuHook.java")
    bad = ("Fake my role", "Fake group role", "Vai trò giả mạo", "Giả mạo vai trò", "DevTools", "Developer Tools", "getEnableFakeGroupRole")
    hits = [b for b in bad if b in cc or b in sm]
    return (not hits, f"UI still exposes pruned rows: {hits}" if hits else "Control Center & SettingsMenuHook clean")


@register("static_fallback_menu_pruned")
def _t2_f01_02(_: dict[str, Any]) -> tuple[bool, str]:
    sm = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposedSettingsMenuHook.java")
    bad = ("FakeAdmin", "FakeOwner", "FakeRole", "FakeGroupRole", "RestoreDevTools", "DevTools", "TestHook")
    hits = [b for b in bad if b in sm]
    return (not hits, f"ZaloXposedSettingsMenuHook still references: {hits}" if hits else "Fallback menu clean")


@register("static_group_menus_no_fake_role_dep")
def _t2_f01_03(_: dict[str, Any]) -> tuple[bool, str]:
    files = [
        MAIN_JAVA / "hooks" / "ui" / "ExtendedGroupSettingMenuHook.java",
        MAIN_JAVA / "hooks" / "ui" / "ExtendedGroupRightMenuHook.java",
    ]
    hits = [f"{p.name}:{h}" for p in files for h in ("FakeAdminHook", "FakeOwnerHook", "getEnableFakeGroupRole") if h in _read(p)]
    return (not hits, f"Group menu hooks still reference fake role: {hits}" if hits else "Group menu hooks clean")


@register("static_proguard_keep_clean")
def _t2_f01_04(_: dict[str, Any]) -> tuple[bool, str]:
    files = [ROOT / "app" / "proguard-rules.pro", ROOT / "app" / "src" / "main" / "keepRules" / "rules.keep"]
    hits = [f"{p.name}:{h}" for p in files for h in PRUNED_HOOKS if h in _read(p)]
    return (not hits, f"Keep rules still mention pruned hooks: {hits}" if hits else "ProGuard/keepRules clean")


# -------------------- Feature #2: Brand & Copy Hygiene --------------------

@register("static_zero_legacy_brands")
def _t1_f02_01(_: dict[str, Any]) -> tuple[bool, str]:
    hits = []
    for p in [*_all_java_files(), README_MD, STRINGS_XML]:
        txt = _read(p)
        if re.search(r"hoangquan|electroheavenvn", txt, re.IGNORECASE):
            if p.suffix == ".java":
                # io.github.electroheavenvn.zaloxposed is the module package ID; ignore package/import and FQN references
                cleaned_lines = []
                for ln in txt.splitlines():
                    s = ln.lstrip()
                    if s.startswith(("package ", "import ")):
                        continue
                    # Allow legacy DB compatibility match inside AntiRecallDeleteChatRowHook.isModMarker
                    if p.name == "AntiRecallDeleteChatRowHook.java" and "by ElectroHeavenVN" in s:
                        continue
                    cleaned_lines.append(re.sub(r"io\.github\.electroheavenvn\.zaloxposed", "", ln, flags=re.IGNORECASE))
                if re.search(r"hoangquan|electroheavenvn", "\n".join(cleaned_lines), re.IGNORECASE):
                    hits.append(p.name)
            else:
                hits.append(p.name)
    return (not hits, f"Legacy brand strings found in: {hits}" if hits else "Zero HoangQuan/ElectroHeavenVN copy")


@register("static_brand_strings_present")
def _t1_f02_02(_: dict[str, Any]) -> tuple[bool, str]:
    cc = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposeControlCenter.java")
    sm = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposedSettingsMenuHook.java")
    sx = _read(STRINGS_XML)
    ok = ("zaloXpose" in cc and "by Cale Nguy3n" in cc and "zaloXpose" in sm and "Cale Nguy3n" in sm and "zaloXpose" in sx)
    return (ok, "Branding matches zaloXpose by Cale Nguy3n" if ok else "Missing zaloXpose / Cale Nguy3n branding in Control Center, TabMe, or strings.xml")


@register("static_antirecall_brand_clean")
def _t1_f02_04(_: dict[str, Any]) -> tuple[bool, str]:
    f1 = _read(MAIN_JAVA / "hooks" / "functional" / "AntiRecallDeleteHook.java")
    f2 = _read(MAIN_JAVA / "hooks" / "permanent" / "AntiRecallDeleteChatRowHook.java")
    f2_no_legacy_compat = "\n".join(
        ln for ln in f2.splitlines()
        if "by ElectroHeavenVN" not in ln and not ln.lstrip().startswith(("package ", "import "))
    )
    f2_no_legacy_compat = re.sub(r"io\.github\.electroheavenvn\.zaloxposed", "", f2_no_legacy_compat, flags=re.IGNORECASE)
    f1_clean = re.sub(r"io\.github\.electroheavenvn\.zaloxposed", "", f1, flags=re.IGNORECASE)
    if re.search(r"ElectroHeavenVN|HoangQuan", f1_clean) or re.search(r"ElectroHeavenVN|HoangQuan", f2_no_legacy_compat):
        return False, "AntiRecallDelete*Hook still contains ElectroHeavenVN/HoangQuan"
    ok = ("Cale Nguy3n" in f1 and "Cale Nguy3n" in f2)
    return (ok, "AntiRecallDelete hooks branded Cale Nguy3n" if ok else "AntiRecallDelete*Hook missing Cale Nguy3n attribution")


@register("static_overlays_brand_clean")
def _t2_f02_03(_: dict[str, Any]) -> tuple[bool, str]:
    targets = [
        MAIN_JAVA / "utilities" / "ModUpdateChecker.java",
        MAIN_JAVA / "hooks" / "ui" / "AppIntroOverlay.java",
        MAIN_JAVA / "hooks" / "ui" / "SendSparkOverlay.java",
        MAIN_JAVA / "hooks" / "ui" / "SystemCardSheet.java",
    ]
    bad = []
    emoji_spam = re.compile(r"[🟥🟦🟩🟨🟪🟧🌸🌈🔥⭐💎🚨🚀✨🎉]")
    for p in targets:
        txt = re.sub(r"io\.github\.electroheavenvn\.zaloxposed", "", _read(p), flags=re.IGNORECASE)
        if re.search(r"hoangquan|electroheavenvn", txt, re.IGNORECASE) or emoji_spam.search(txt):
            bad.append(p.name)
    return (not bad, f"Legacy brand or cheesy emoji spam in: {bad}" if bad else "Overlay/updater/card copy clean")


# -------------------- Feature #3: Mod & Storage Hardening --------------------

@register("static_logger_gated")
def _t1_f03_01(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "utilities" / "Logger.java")
    has_gate = bool(re.search(r"(verboseEnabled|DEBUG|debug|isDebug|Config\.getEnableDebug|BuildConfig\.DEBUG)", txt))
    unconditional_log = len(re.findall(r"\bLog\.(v|d|i|w|e)\(", txt))
    if not has_gate:
        return False, f"Logger.java unconditionally calls Log.* ({unconditional_log} sites) with no debug/release gate"
    return True, "Logger.java gates public logcat output"


@register("static_user_token_removed")
def _t1_f03_02(_: dict[str, Any]) -> tuple[bool, str]:
    hits = [p.name for p in _all_java_files() if "GetCurrentUserToken" in _read(p)]
    return (not hits, f"GetCurrentUserToken still present in: {hits}" if hits else "GetCurrentUserToken removed")


@register("static_manifest_and_legacy_dir")
def _t1_f03_04(_: dict[str, Any]) -> tuple[bool, str]:
    manifest = _read(MANIFEST_XML)
    utils = _read(MAIN_JAVA / "utilities" / "Utils.java")
    if 'android:allowBackup="false"' not in manifest:
        return False, "AndroidManifest.xml does not set android:allowBackup=\"false\""
    if "/storage/emulated/0/Android/data/" in utils and "delete" not in utils.lower():
        return False, "Utils.java still reads legacy external /storage/emulated/0/Android/data/ path without deletion"
    return True, "allowBackup=false and legacy external config removed/deleted"


@register("static_config_redaction_and_provider_bounds")
def _t2_f03_05(_: dict[str, Any]) -> tuple[bool, str]:
    cfg = _read(MAIN_JAVA / "utilities" / "Config.java")
    fp = _read(MAIN_JAVA / "hooks" / "morphe" / "FixProviderHook.java")
    if "exportJsonRedacted" not in cfg:
        return False, "Config.java missing exportJsonRedacted()"
    if "Common.getPackageName()" not in fp:
        return False, "FixProviderHook.java missing Common.getPackageName() boundary check"
    return True, "Config redaction and FixProviderHook package boundary present"


# -------------------- Feature #4: App-Level Privacy & Access Lock --------------------

@register("static_security_lock_helper_wired")
def _t1_f04_01(_: dict[str, Any]) -> tuple[bool, str]:
    helper = MAIN_JAVA / "ui" / "SecurityLockHelper.java"
    alt_helper = MAIN_JAVA / "utilities" / "SecurityLockHelper.java"
    target = helper if helper.is_file() else alt_helper
    if not target.is_file():
        return False, "SecurityLockHelper.java not found in ui/ or utilities/"
    sm = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposedSettingsMenuHook.java")
    cc = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposeControlCenter.java")
    ps = _read(MAIN_JAVA / "hooks" / "ui" / "PrivacyShieldHook.java")
    wired = ("requireUnlock" in sm or "requireUnlock" in cc) and "requireUnlock" in ps
    return (wired, "SecurityLockHelper wired to Control Center and PrivacyShieldHook" if wired else "requireUnlock not wired into Control Center and PrivacyShieldHook")


@register("static_config_security_keys")
def _t1_f04_03(_: dict[str, Any]) -> tuple[bool, str]:
    cfg = _read(MAIN_JAVA / "utilities" / "Config.java")
    keys = (
        "app_lock_enabled",
        "app_lock_pin_hash",
        "app_lock_biometric",
        "app_lock_protect_control_center",
        "app_lock_protect_privacy_shield",
        "privacy_shield_persist",
        "privacy_shield_active",
    )
    missing = [k for k in keys if k not in cfg]
    return (not missing, f"Config.java missing security keys: {missing}" if missing else "All security keys present in Config.java")


@register("static_flag_secure_and_doh_hardened")
def _t1_f04_04(_: dict[str, Any]) -> tuple[bool, str]:
    dfs = _read(MAIN_JAVA / "hooks" / "privacy" / "DisableFlagSecureHook.java")
    doh = _read(MAIN_JAVA / "hooks" / "permanent" / "DisableDohHook.java")
    if not dfs or not doh:
        return False, "DisableFlagSecureHook.java or DisableDohHook.java missing"
    # Hardened DisableFlagSecureHook should check lock state or sensitive screen gating
    has_guard = ("SecurityLockHelper" in dfs or "getAppLock" in dfs or "isLocked" in dfs or "PrivacyShield" in dfs)
    if not has_guard:
        return False, "DisableFlagSecureHook.java strips FLAG_SECURE unconditionally without lock/sensitive-screen guard"
    return True, "DisableFlagSecureHook and DisableDohHook hardened"


# -------------------- Feature #5: Retained Client Hooks --------------------

RETAINED_FUNCTIONAL = (
    "TrollReplyAndFontHook",
    "ClientMessageEditorHook",
    "TTLHook",
    "UnlockZCloudHook",
    "RestoreProfileMusicHook",
    "EnableShareHiddenStickerPackHook",
)


@register("static_retained_functional_hooks")
def _t1_f05_01(_: dict[str, Any]) -> tuple[bool, str]:
    loader = _read(MAIN_JAVA / "ZaloXposedLoader.java")
    missing = [h for h in RETAINED_FUNCTIONAL if h not in loader]
    return (not missing, f"ZaloXposedLoader missing retained hooks: {missing}" if missing else "All 6 retained functional hooks registered")


@register("static_retained_feature_gates")
def _t1_f05_03(_: dict[str, Any]) -> tuple[bool, str]:
    checks = {
        "hooks/functional/TTLHook.java": "getEnableTTLOverride",
        "hooks/functional/UnlockZCloudHook.java": "getUnlockZCloud",
        "hooks/functional/RestoreProfileMusicHook.java": "getRestoreProfileMusic",
        "hooks/functional/EnableShareHiddenStickerPackHook.java": "getEnableShareHiddenStickerPack",
    }
    missing = [rel for rel, gate in checks.items() if gate not in _read(MAIN_JAVA / rel)]
    return (not missing, f"Retained hooks missing Config gates: {missing}" if missing else "All retained hooks keep Config gates")


@register("static_retained_privacy_tracking_ads")
def _t1_f05_04(_: dict[str, Any]) -> tuple[bool, str]:
    loader = _read(MAIN_JAVA / "ZaloXposedLoader.java")
    req = (
        "AntiRecallDeleteHook",
        "SilentTypingHook",
        "BlockSendSeenHook",
        "HideAdsHook",
        "DisableFirebaseLoggingHook",
        "DisableZaloTrackingHook",
    )
    missing = [h for h in req if h not in loader]
    return (not missing, f"ZaloXposedLoader missing privacy/ads/tracking hooks: {missing}" if missing else "All privacy/ads/tracking hooks registered")


@register("static_hidden_sticker_restore_hook")
def _t2_f05_04(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "hooks" / "functional" / "EnableShareHiddenStickerPackHook.java")
    ok = ("KEY_ENABLE_SHARE_HIDDEN_STICKER_PACK" in txt and "isHiddenField.set" in txt)
    return (ok, "EnableShareHiddenStickerPackHook restores isHidden on toggle off" if ok else "Sticker restore listener missing")


# -------------------- Feature #6: Google Drive Backup Fix --------------------

@register("static_drive_backup_hook_present")
def _t1_f06_01(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "hooks" / "functional" / "RestoreGoogleDriveBackupHook.java")
    helper = _read(MAIN_JAVA / "utilities" / "DriveBackupHelper.java")
    if "getRestoreGoogleDriveBackup" not in txt:
        return False, "RestoreGoogleDriveBackupHook.java missing Config gate"
    # M2 root-cause fix must go beyond original stub (OAuth/GMS/Drive/signature/account fix)
    combined = txt + "\n" + helper
    has_m2_fix = any(tok in combined for tok in ("DriveBackupHelper", "gms", "auth", "GoogleSignIn", "OAuth", "PackageManager", "Signature", "AccountPicker"))
    return (has_m2_fix, "RestoreGoogleDriveBackupHook includes M2 OAuth/GMS fix" if has_m2_fix else "RestoreGoogleDriveBackupHook still lacks M2 Drive OAuth/account fix")


@register("static_morphe_signature_provider_hooks")
def _t1_f06_02(_: dict[str, Any]) -> tuple[bool, str]:
    files = [
        MAIN_JAVA / "hooks" / "morphe" / "SpoofAppSignatureHook.java",
        MAIN_JAVA / "hooks" / "morphe" / "SpoofPackageNameHook.java",
        MAIN_JAVA / "hooks" / "morphe" / "FixProviderHook.java",
    ]
    missing = [p.name for p in files if not p.is_file()]
    return (not missing, f"Missing Morphe hooks: {missing}" if missing else "All Morphe signature/package/provider hooks present")


@register("static_drive_backup_disabled_passthrough")
def _t2_f06_01(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "hooks" / "functional" / "RestoreGoogleDriveBackupHook.java")
    ok = "getRestoreGoogleDriveBackup()" in txt and "chain.proceed()" in txt
    return (ok, "RestoreGoogleDriveBackupHook delegates when disabled" if ok else "Missing Config passthrough check")


@register("static_drive_backup_dexkit_miss_safe")
def _t2_f06_02(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "hooks" / "functional" / "RestoreGoogleDriveBackupHook.java")
    ok = "isEmpty()" in txt and "Logger.e" in txt
    return (ok, "RestoreGoogleDriveBackupHook handles DexKit misses safely" if ok else "Missing empty-result guard in RestoreGoogleDriveBackupHook")


# -------------------- Feature #7: Liquid Glass Transparency & Lighting --------------------

@register("static_config_glass_keys")
def _t1_f07_01(_: dict[str, Any]) -> tuple[bool, str]:
    cfg = _read(MAIN_JAVA / "utilities" / "Config.java")
    missing = [k for k in ("KEY_GLASS_OPACITY", "glass_opacity", "KEY_GLASS_LIGHTING_INTENSITY", "glass_lighting_intensity") if k not in cfg]
    return (not missing, f"Config.java missing glass keys: {missing}" if missing else "Glass opacity & lighting keys present")


@register("static_liquid_glass_kit_lighting")
def _t1_f07_03(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "utilities" / "LiquidGlassKit.java")
    ok = ("getGlassOpacity" in txt and "getGlassLightingIntensity" in txt)
    return (ok, "LiquidGlassKit uses glass_opacity and glass_lighting_intensity" if ok else "LiquidGlassKit does not read getGlassOpacity/getGlassLightingIntensity yet")


@register("static_liquid_glass_ui_slider")
def _t1_f07_04(_: dict[str, Any]) -> tuple[bool, str]:
    cc = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposeControlCenter.java")
    ui = _read(MAIN_JAVA / "hooks" / "ui" / "LiquidGlassUIHook.java")
    ok = (
        "setGlassOpacity" in cc
        and ("SeekBar" in cc or "Slider" in cc)
        and ("getGlassOpacity" in ui or "notifyStyleChanged" in ui or "restyle" in ui.lower() or "onConfigChanged" in ui)
    )
    return (ok, "Control Center slider & LiquidGlassUIHook live restyle present" if ok else "Missing continuous glass opacity slider or live restyle wiring")


# -------------------- Feature #8: Deep UI & Per-Component Colors --------------------

COLOR_KEYS = (
    "ui_palette_id",
    "ui_color_accent",
    "ui_color_dock",
    "ui_color_top_bar",
    "ui_color_chat_bar",
    "ui_color_sheet",
    "ui_color_card",
)


@register("static_config_color_keys")
def _t1_f08_01(_: dict[str, Any]) -> tuple[bool, str]:
    cfg = _read(MAIN_JAVA / "utilities" / "Config.java")
    missing = [k for k in COLOR_KEYS if k not in cfg]
    return (not missing, f"Config.java missing color keys: {missing}" if missing else "All 7 UI palette/color keys present")


@register("static_control_center_color_picker")
def _t1_f08_03(_: dict[str, Any]) -> tuple[bool, str]:
    cc = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposeControlCenter.java")
    ok = ("setUiPaletteId" in cc and "setUiColorAccent" in cc and "setUiColorDock" in cc and "setUiColorSheet" in cc)
    return (ok, "Control Center exposes palette & per-component color pickers" if ok else "Control Center missing palette/per-component color setters")


@register("static_liquid_glass_component_colors")
def _t1_f08_04(_: dict[str, Any]) -> tuple[bool, str]:
    kit = _read(MAIN_JAVA / "utilities" / "LiquidGlassKit.java")
    ui = _read(MAIN_JAVA / "hooks" / "ui" / "LiquidGlassUIHook.java")
    combined = kit + "\n" + ui
    missing = [fn for fn in ("getUiColorAccent", "getUiColorDock", "getUiColorTopBar", "getUiColorChatBar", "getUiColorSheet", "getUiColorCard") if fn not in combined]
    return (not missing, f"LiquidGlassKit/UIHook missing component color getters: {missing}" if missing else "All 6 component color overrides wired")


# -------------------- Feature #9: Button-First UX Polish --------------------

@register("static_button_first_triggers")
def _t1_f09_01(_: dict[str, Any]) -> tuple[bool, str]:
    cme = _read(MAIN_JAVA / "hooks" / "ui" / "ClientMessageEditorHook.java")
    ps = _read(MAIN_JAVA / "hooks" / "ui" / "PrivacyShieldHook.java")
    cim = _read(MAIN_JAVA / "hooks" / "ui" / "ChatInputFontMenuHook.java")
    ok = ("setOnClickListener" in cme and "setOnClickListener" in ps and "setOnClickListener" in cim)
    return (ok, "Dedicated button click triggers present across Editor, PrivacyShield, and ChatInput" if ok else "ClientMessageEditorHook/PrivacyShieldHook still lack dedicated click-button triggers")


@register("static_chat_dialogs_clickable")
def _t1_f09_02(_: dict[str, Any]) -> tuple[bool, str]:
    files = [
        MAIN_JAVA / "hooks" / "ui" / "ChatInputFontMenuHook.java",
        MAIN_JAVA / "hooks" / "ui" / "FontMenuDialog.java",
        MAIN_JAVA / "hooks" / "ui" / "QuickReplySheet.java",
        MAIN_JAVA / "hooks" / "ui" / "SystemCardSheet.java",
    ]
    missing = [p.name for p in files if "setOnClickListener" not in _read(p)]
    return (not missing, f"Dialogs missing clickable buttons: {missing}" if missing else "All chat utility sheets have clickable controls")


@register("static_control_center_ttl_and_clean_copy")
def _t1_f09_03(_: dict[str, Any]) -> tuple[bool, str]:
    cc = _read(MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposeControlCenter.java")
    has_ttl = "setTTL" in cc and ("setEnableTTLOverride" in cc or "TTL" in cc)
    has_emoji_slop = bool(re.search(r"[🔥🚀✨🎉💎🚨]", cc))
    if not has_ttl:
        return False, "ZaloXposeControlCenter missing TTL controls"
    if has_emoji_slop:
        return False, "ZaloXposeControlCenter contains cheesy emoji slop"
    return True, "Control Center TTL controls & clean copy verified"


@register("static_chat_input_button_layout")
def _t2_f09_01(_: dict[str, Any]) -> tuple[bool, str]:
    cim = _read(MAIN_JAVA / "hooks" / "ui" / "ChatInputFontMenuHook.java")
    ok = "ID_FONT_MENU_BUTTON" in cim and "setVisibility" in cim
    return (ok, "ChatInputFontMenuHook manages button id and visibility cleanly" if ok else "ChatInputFontMenuHook missing button id/visibility control")


@register("static_ui_buttons_debounce_guard")
def _t2_f09_02(_: dict[str, Any]) -> tuple[bool, str]:
    files = [
        MAIN_JAVA / "hooks" / "ui" / "FontMenuDialog.java",
        MAIN_JAVA / "hooks" / "ui" / "QuickReplySheet.java",
        MAIN_JAVA / "hooks" / "ui" / "SystemCardSheet.java",
        MAIN_JAVA / "hooks" / "custommenu" / "ZaloXposeControlCenter.java",
    ]
    # Check for active-dialog guard or debounce to prevent duplicate stacked dialogs
    unguarded = [p.name for p in files if not re.search(r"(isShowing|activeDialog|showing|lastClick|dismiss\(\))", _read(p), re.IGNORECASE)]
    return (not unguarded, f"UI sheets missing duplicate-dialog guard: {unguarded}" if unguarded else "UI sheets guard against stacked duplicate dialogs")


@register("static_brand_and_button_ux_hygiene")
def _t3_08(_: dict[str, Any]) -> tuple[bool, str]:
    ok1, m1 = _t1_f02_01({})
    if not ok1:
        return False, m1
    ok2, m2 = _t1_f02_02({})
    if not ok2:
        return False, m2
    ok3, m3 = _t1_f09_01({})
    if not ok3:
        return False, m3
    return True, "Combined brand hygiene & button-first UX verified"


# -------------------- Feature #10: Community & Group Member Management --------------------

def _find_member_mgmt_sheet() -> Path:
    preferred = MAIN_JAVA / "hooks" / "ui" / "MemberManagementSheet.java"
    return preferred if preferred.is_file() else (MAIN_JAVA / "ui" / "MemberManagementSheet.java")


@register("static_member_mgmt_files_registered")
def _t1_f10_01(_: dict[str, Any]) -> tuple[bool, str]:
    sheet = _find_member_mgmt_sheet()
    notes = MAIN_JAVA / "utilities" / "MemberNotesStore.java"
    hook = MAIN_JAVA / "hooks" / "ui" / "MemberManagementHook.java"
    missing = [p.name for p in (sheet, notes, hook) if not p.is_file()]
    if missing:
        return False, f"Missing M4 files: {missing}"
    loader = _read(MAIN_JAVA / "ZaloXposedLoader.java")
    if "MemberManagementHook" not in loader:
        return False, "MemberManagementHook not registered in ZaloXposedLoader.java"
    return True, "MemberManagementSheet, MemberNotesStore, and MemberManagementHook present & registered"


@register("static_member_mgmt_real_role_gating")
def _t1_f10_02(_: dict[str, Any]) -> tuple[bool, str]:
    sheet = _read(_find_member_mgmt_sheet())
    hook = _read(MAIN_JAVA / "hooks" / "ui" / "MemberManagementHook.java")
    combined = sheet + "\n" + hook
    if not combined.strip():
        return False, "MemberManagementSheet.java and MemberManagementHook.java do not exist yet"
    if "FakeAdmin" in combined or "FakeOwner" in combined or "getEnableFakeGroupRole" in combined:
        return False, "Member management references fake role spoofing"
    has_real_role = ("z00" in combined or "p60" in combined or "isOwner" in combined or "isAdmin" in combined or "role" in combined.lower())
    return (has_real_role, "Real role gating present" if has_real_role else "Missing real Zalo role gating")


@register("static_member_mgmt_ui_controls")
def _t1_f10_04(_: dict[str, Any]) -> tuple[bool, str]:
    sheet = _read(_find_member_mgmt_sheet())
    if not sheet:
        return False, "MemberManagementSheet.java does not exist yet"
    req = ("EditText", "MemberNotesStore", "mute", "kick", "admin")
    missing = [r for r in req if r.lower() not in sheet.lower()]
    return (not missing, f"MemberManagementSheet missing controls: {missing}" if missing else "MemberManagementSheet exposes search, notes, mute, and admin controls")


# -------------------- Feature #11: Build, Packaging & GitHub Release --------------------

def _resolve_current_version() -> str:
    txt = _read(MAIN_JAVA / "utilities" / "ModUpdateChecker.java")
    m_ver = re.search(r'CURRENT_VERSION\s*=\s*"([^"]+)"', txt)
    if m_ver:
        return m_ver.group(1)
    if "BuildConfig.VERSION_NAME" in txt:
        gradle_txt = _read(BUILD_GRADLE)
        m_g = re.search(r'versionName[^\n]*"(\d+\.\d+\.\d+[^"]*)"', gradle_txt)
        if m_g:
            return m_g.group(1)
    return ""


@register("static_version_bumped_and_repo")
def _t1_f11_01(_: dict[str, Any]) -> tuple[bool, str]:
    txt = _read(MAIN_JAVA / "utilities" / "ModUpdateChecker.java")
    ver = _resolve_current_version()
    m_repo = re.search(r'GITHUB_REPO\s*=\s*"([^"]+)"', txt)
    if not ver or not m_repo:
        return False, "CURRENT_VERSION or GITHUB_REPO not found in ModUpdateChecker.java"
    repo = m_repo.group(1)
    if repo != "CaLeb-Nguy3n/zaloXpose-releases":
        return False, f"GITHUB_REPO={repo!r} != 'CaLeb-Nguy3n/zaloXpose-releases'"
    parts = [int(x) for x in re.findall(r"\d+", ver)[:3]]
    while len(parts) < 3:
        parts.append(0)
    if tuple(parts) <= (1, 0, 0):
        return False, f"ModUpdateChecker.CURRENT_VERSION is still {ver!r} (must be > 1.0.0)"
    return True, f"CURRENT_VERSION={ver}, GITHUB_REPO={repo}"


@register("static_readme_changelog_updated")
def _t1_f11_05(_: dict[str, Any]) -> tuple[bool, str]:
    readme = _read(README_MD)
    ver = _resolve_current_version() or "1.0.0"
    if "ElectroHeavenVN" in readme or "HoangQuan" in readme:
        return False, "README.md still references ElectroHeavenVN/HoangQuan"
    if ver == "1.0.0" or ver not in readme:
        return False, f"README.md missing changelog entry for bumped version ({ver})"
    return True, f"README.md changelog matches v{ver}"


@register("static_patch_script_missing_input_guard")
def _t2_f11_02(_: dict[str, Any]) -> tuple[bool, str]:
    if not PATCH_SCRIPT.is_file():
        return False, "patch_zalo.sh missing"
    proc = subprocess.run(
        ["bash", str(PATCH_SCRIPT), "/nonexistent/missing_zalo_input.apk"],
        cwd=str(ROOT),
        capture_output=True,
        text=True,
        timeout=15,
    )
    if proc.returncode == 0:
        return False, "patch_zalo.sh exited 0 on missing input APK"
    return True, f"patch_zalo.sh exited {proc.returncode} on missing input APK"


# -------------------- APK Checks --------------------

def _get_apk_path(ctx: dict[str, Any]) -> Path:
    return Path(ctx.get("apk_path") or "/Users/thuthuy/Downloads/Zalo_v26.10.02_Mod_Full.apk")


@register("apk_gms_provider_metadata")
def _t1_f06_03(ctx: dict[str, Any]) -> tuple[bool, str]:
    apk = _get_apk_path(ctx)
    if not apk.is_file():
        return False, f"APK not found: {apk}"
    aapt2 = _find_build_tool("aapt2")
    if not aapt2:
        return False, "aapt2 not found in Android build-tools"
    rc, out = _run_cached([aapt2, "dump", "badging", str(apk)])
    if rc != 0:
        return False, f"aapt2 dump badging failed: {out[:200]}"
    if "name='com.zing.zalo'" not in out:
        return False, "Target APK package name is not com.zing.zalo"
    rc2, xml = _run_cached([aapt2, "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"])
    if rc2 != 0:
        return False, f"aapt2 xmltree failed: {xml[:200]}"
    if "com.zing.zalo" not in xml:
        return False, "AndroidManifest.xml missing com.zing.zalo references"
    return True, f"APK package & provider manifest verified ({apk.name})"


@register("apk_npatch_output_log_false")
def _t2_f11_05(ctx: dict[str, Any]) -> tuple[bool, str]:
    apk = _get_apk_path(ctx)
    if not apk.is_file():
        return False, f"APK not found: {apk}"
    with zipfile.ZipFile(apk, "r") as zf:
        if "assets/npatch/config.json" not in zf.namelist():
            return False, "assets/npatch/config.json missing from APK"
        cfg = json.loads(zf.read("assets/npatch/config.json").decode("utf-8"))
    if cfg.get("newPackage") != "com.zing.zalo":
        return False, f"npatch newPackage={cfg.get('newPackage')!r} != 'com.zing.zalo'"
    if cfg.get("outputLog") is not False:
        return False, f"npatch outputLog={cfg.get('outputLog')!r} (expected false)"
    return True, "assets/npatch/config.json verified (outputLog=false, newPackage=com.zing.zalo)"


@register("apk_npatch_module_embedded_and_log_off")
def _t1_f11_03(ctx: dict[str, Any]) -> tuple[bool, str]:
    apk = _get_apk_path(ctx)
    if not apk.is_file():
        return False, f"APK not found: {apk}"
    ok_log, msg_log = _t2_f11_05(ctx)
    mod_entry = "assets/npatch/modules/io.github.electroheavenvn.zaloxposed.apk"
    with zipfile.ZipFile(apk, "r") as zf:
        if mod_entry not in zf.namelist():
            return False, f"Embedded module missing: {mod_entry}"
        mod_bytes = zf.read(mod_entry)
    with tempfile.NamedTemporaryFile(suffix=".apk", delete=True) as tf:
        tf.write(mod_bytes)
        tf.flush()
        with zipfile.ZipFile(tf.name, "r") as mzf:
            names = set(mzf.namelist())
            for req in ("META-INF/xposed/java_init.list", "META-INF/xposed/scope.list", "META-INF/xposed/module.prop"):
                if req not in names:
                    return False, f"Embedded module missing {req}"
            dexdump = _find_build_tool("dexdump")
            if dexdump:
                rc, dex_out = _run_cached([dexdump, "-f", tf.name])
                if rc == 0:
                    for pruned in PRUNED_HOOKS:
                        if pruned in dex_out:
                            return False, f"Embedded module DEX still contains pruned class {pruned}"
    if not ok_log:
        return False, msg_log
    return True, "Embedded NPatch module DEX & outputLog=false verified"


@register("apk_zipalign_and_apksigner_verify")
def _t1_f11_04(ctx: dict[str, Any]) -> tuple[bool, str]:
    apk = _get_apk_path(ctx)
    if not apk.is_file():
        return False, f"APK not found: {apk}"
    zipalign = _find_build_tool("zipalign")
    apksigner = _find_build_tool("apksigner")
    if not zipalign or not apksigner:
        return False, "zipalign or apksigner not found in build-tools"
    rc_z, out_z = _run_cached([zipalign, "-c", "-v", "4", str(apk)])
    if rc_z != 0:
        return False, f"zipalign verification failed: {out_z[:200]}"
    rc_s, out_s = _run_cached([apksigner, "verify", "--verbose", "--print-certs", str(apk)])
    if rc_s != 0:
        return False, f"apksigner verify failed: {out_s[:200]}"
    if DEBUG_KEYSTORE_SHA256 not in out_s.lower():
        return False, f"APK not signed by debug.keystore SHA-256 ({DEBUG_KEYSTORE_SHA256})"
    return True, f"zipalign + apksigner verify passed ({apk.name})"


@register("apk_no_stale_meta_inf_signatures")
def _t2_f11_03(ctx: dict[str, Any]) -> tuple[bool, str]:
    apk = _get_apk_path(ctx)
    if not apk.is_file():
        return False, f"APK not found: {apk}"
    with zipfile.ZipFile(apk, "r") as zf:
        sig_files = [n for n in zf.namelist() if re.match(r"^META-INF/[^/]+\.(SF|RSA|EC|DSA)$", n, re.IGNORECASE)]
    # Clean single-signer APK has either 0 v1 signature files (v2/v3 only) or 1 matching pair
    sf_bases = {Path(n).stem for n in sig_files if n.upper().endswith(".SF")}
    if len(sf_bases) > 1:
        return False, f"Multiple stale META-INF signature sets found: {sorted(sig_files)}"
    return _t1_f11_04(ctx)


@register("apk_embedded_module_matches_built_apk")
def _t2_f11_04(ctx: dict[str, Any]) -> tuple[bool, str]:
    apk = _get_apk_path(ctx)
    built_mod = ROOT / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    if not apk.is_file():
        return False, f"Target APK not found: {apk}"
    if not built_mod.is_file():
        return False, "Built module app/build/outputs/apk/debug/app-debug.apk not found (run ./gradlew assembleDebug)"
    mod_entry = "assets/npatch/modules/io.github.electroheavenvn.zaloxposed.apk"
    with zipfile.ZipFile(apk, "r") as zf:
        if mod_entry not in zf.namelist():
            return False, f"Missing {mod_entry} in {apk.name}"
        embedded = zf.read(mod_entry)
    built = built_mod.read_bytes()
    if embedded != built:
        return False, f"Embedded module size ({len(embedded)}) != rebuilt app-debug.apk ({len(built)})"
    return True, f"Embedded module byte-matches app-debug.apk ({len(built)} bytes)"


@register("apk_release_candidate_security_combo")
def _t3_10(ctx: dict[str, Any]) -> tuple[bool, str]:
    for fn in (_t1_f03_04, _t2_f11_05, _t1_f11_04):
        ok, msg = fn(ctx)
        if not ok:
            return False, msg
    return True, "Release APK security combo verified (allowBackup=false, outputLog=false, apksigner valid)"
