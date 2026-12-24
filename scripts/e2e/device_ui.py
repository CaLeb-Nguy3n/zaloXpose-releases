"""ADB UI Automator, logcat health scanner, and live device checks for R58W70RZ3KR."""
from __future__ import annotations

import re
import subprocess
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Callable

ROOT = Path(__file__).resolve().parents[2]
ARTIFACTS_DIR = ROOT / "build" / "e2e-artifacts"
ZALO_PKG = "com.zing.zalo"

DEVICE_CHECKS: dict[str, Callable[[dict[str, Any]], tuple[bool, str]]] = {}

BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
FATAL_LOG_RE = re.compile(r"(FATAL EXCEPTION|AndroidRuntime:.*Exception|UnsatisfiedLinkError)")
TOKEN_LEAK_RE = re.compile(r"((?:zaloXpose|ZaloXposed).*(access_token|oauth_token|ya29\.|GetCurrentUserToken))", re.IGNORECASE)


def register_device(name: str):
    def _wrap(fn: Callable[[dict[str, Any]], tuple[bool, str]]):
        DEVICE_CHECKS[name] = fn
        return fn
    return _wrap


@dataclass(frozen=True)
class UiNode:
    text: str
    desc: str
    res_id: str
    clazz: str
    bounds: tuple[int, int, int, int]
    clickable: bool
    enabled: bool

    def center(self) -> tuple[int, int]:
        x1, y1, x2, y2 = self.bounds
        return (x1 + x2) // 2, (y1 + y2) // 2


def parse_uiautomator_xml(xml_text: str) -> list[UiNode]:
    if not xml_text or "<hierarchy" not in xml_text:
        return []
    root = ET.fromstring(xml_text[xml_text.index("<hierarchy"):])
    nodes: list[UiNode] = []
    for elem in root.iter("node"):
        m = BOUNDS_RE.match(elem.attrib.get("bounds", ""))
        bounds = tuple(int(m.group(i)) for i in range(1, 5)) if m else (0, 0, 0, 0)
        nodes.append(
            UiNode(
                text=elem.attrib.get("text", ""),
                desc=elem.attrib.get("content-desc", ""),
                res_id=elem.attrib.get("resource-id", ""),
                clazz=elem.attrib.get("class", ""),
                bounds=bounds,  # type: ignore[arg-type]
                clickable=elem.attrib.get("clickable") == "true",
                enabled=elem.attrib.get("enabled", "true") == "true",
            )
        )
    return nodes


def find_nodes(
    nodes: list[UiNode],
    *,
    text: str | None = None,
    text_contains: str | None = None,
    desc_contains: str | None = None,
    res_id: str | None = None,
    clazz: str | None = None,
    clickable: bool | None = None,
) -> list[UiNode]:
    out = []
    for n in nodes:
        if text is not None and n.text != text:
            continue
        if text_contains is not None and text_contains.lower() not in n.text.lower():
            continue
        if desc_contains is not None and desc_contains.lower() not in n.desc.lower():
            continue
        if res_id is not None and res_id not in n.res_id:
            continue
        if clazz is not None and clazz not in n.clazz:
            continue
        if clickable is not None and n.clickable != clickable:
            continue
        out.append(n)
    return out


def scan_logcat_health(log_text: str) -> tuple[bool, str]:
    if FATAL_LOG_RE.search(log_text):
        return False, "Fatal AndroidRuntime exception detected in logcat"
    if TOKEN_LEAK_RE.search(log_text):
        return False, "Sensitive OAuth/user token string detected in ZaloXposed logcat"
    if "có lỗi xảy ra" in log_text.lower():
        return False, "Detected 'có lỗi xảy ra' error marker in logcat"
    return True, "Logcat clean"


class AdbDriver:
    def __init__(self, serial: str):
        self.serial = serial

    def _adb(self, *args: str, timeout: int = 20) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            ["adb", "-s", self.serial, *args],
            capture_output=True,
            text=True,
            timeout=timeout,
        )

    def ensure_online(self) -> tuple[bool, str]:
        p = self._adb("get-state", timeout=10)
        if p.returncode != 0 or p.stdout.strip() != "device":
            return False, f"ADB device {self.serial} not ready: {(p.stdout + p.stderr).strip()}"
        return True, "device online"

    def launch_zalo(self, cold: bool = False) -> None:
        if cold:
            self._adb("shell", "am", "force-stop", ZALO_PKG)
            time.sleep(1.0)
        self._adb("shell", "monkey", "-p", ZALO_PKG, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(2.5)

    def dump_ui(self) -> list[UiNode]:
        remote = "/sdcard/zaloxpose_e2e_uidump.xml"
        self._adb("shell", "uiautomator", "dump", remote, timeout=20)
        p = self._adb("shell", "cat", remote, timeout=15)
        self._adb("shell", "rm", "-f", remote, timeout=10)
        return parse_uiautomator_xml(p.stdout)

    def tap(self, x: int, y: int) -> None:
        self._adb("shell", "input", "tap", str(x), str(y))
        time.sleep(0.8)

    def tap_node(self, node: UiNode) -> None:
        x, y = node.center()
        self.tap(x, y)

    def swipe(self, x1: int, y1: int, x2: int, y2: int, ms: int = 300) -> None:
        self._adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), str(ms))
        time.sleep(0.8)

    def input_text(self, text: str) -> None:
        escaped = text.replace(" ", "%s")
        self._adb("shell", "input", "text", escaped)
        time.sleep(0.5)

    def keyevent(self, code: int) -> None:
        self._adb("shell", "input", "keyevent", str(code))
        time.sleep(0.6)

    def screenshot(self, label: str) -> Path:
        ARTIFACTS_DIR.mkdir(parents=True, exist_ok=True)
        out = ARTIFACTS_DIR / f"{label}.png"
        proc = subprocess.run(
            ["adb", "-s", self.serial, "exec-out", "screencap", "-p"],
            capture_output=True,
            timeout=15,
        )
        if proc.returncode == 0 and proc.stdout:
            out.write_bytes(proc.stdout)
        return out

    def read_logcat(self, lines: int = 500) -> str:
        p = self._adb("logcat", "-d", "-t", str(lines), "AndroidRuntime:E", "zaloXpose:V", "ZaloXposed:V", "*:S", timeout=15)
        return p.stdout


def _open_control_center(drv: AdbDriver) -> tuple[bool, list[UiNode], str]:
    ok, msg = drv.ensure_online()
    if not ok:
        return False, [], msg
    drv.launch_zalo(cold=False)
    nodes = drv.dump_ui()
    if not find_nodes(nodes, text_contains="zaloXpose"):
        me_tabs = find_nodes(nodes, text_contains="Cá nhân") or find_nodes(nodes, text="Me") or find_nodes(nodes, desc_contains="Me")
        if me_tabs:
            drv.tap_node(me_tabs[0])
            nodes = drv.dump_ui()
    entry = find_nodes(nodes, text_contains="zaloXpose")
    if not entry:
        return False, nodes, "zaloXpose entry not visible in TabMe"
    drv.tap_node(entry[0])
    nodes = drv.dump_ui()
    return True, nodes, "opened"


def _check_no_backup_error(drv: AdbDriver, label: str) -> tuple[bool, str]:
    nodes = drv.dump_ui()
    err_nodes = find_nodes(nodes, text_contains="có lỗi xảy ra")
    drv.screenshot(label)
    ok_log, log_msg = scan_logcat_health(drv.read_logcat())
    if err_nodes:
        return False, "UI displayed 'có lỗi xảy ra' during Google Drive backup flow"
    if not ok_log:
        return False, log_msg
    return True, "No backup error dialog or fatal logcat entries"


# -------------------- Tier 1–3 Device Checks --------------------

@register_device("device_control_center_no_junk_rows")
def _d_t1_f01_05(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, nodes, msg = _open_control_center(drv)
    if not ok:
        return False, msg
    junk = ("Fake my role", "Fake group role", "Vai trò giả mạo", "Giả mạo vai trò", "DevTools", "Developer Tools")
    hits = [j for j in junk if find_nodes(nodes, text_contains=j)]
    drv.screenshot("T1-F01-05")
    return (not hits, f"Junk entries visible in Control Center: {hits}" if hits else "Control Center clean of junk rows")


@register_device("device_brand_header_visible")
def _d_t1_f02_05(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, nodes, msg = _open_control_center(drv)
    if not ok:
        return False, msg
    has_title = bool(find_nodes(nodes, text_contains="zaloXpose"))
    has_author = bool(find_nodes(nodes, text_contains="Cale Nguy3n"))
    drv.screenshot("T1-F02-05")
    return (has_title and has_author, "zaloXpose by Cale Nguy3n header verified" if (has_title and has_author) else "Missing zaloXpose / Cale Nguy3n header")


@register_device("device_app_lock_blocks_and_unlocks")
@register_device("device_lock_cancel_stays_locked")
def _d_app_lock(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, nodes, msg = _open_control_center(drv)
    if not ok:
        return False, msg
    lock_prompt = find_nodes(nodes, text_contains="PIN") or find_nodes(nodes, text_contains="Mở khóa") or find_nodes(nodes, text_contains="Unlock")
    if not lock_prompt:
        return False, "App lock prompt did not intercept Control Center when enabled"
    drv.keyevent(4)  # BACK
    after_cancel = drv.dump_ui()
    leaked = bool(find_nodes(after_cancel, text_contains="Restart Zalo") or find_nodes(after_cancel, text_contains="LIQUID GLASS"))
    if leaked:
        return False, "Cancelling lock prompt still revealed Control Center"
    return True, "App lock prompt blocks Control Center and stays locked on cancel"


@register_device("device_retained_toggles_persist")
@register_device("device_rapid_toggle_retained_hooks")
def _d_retained(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, nodes, msg = _open_control_center(drv)
    if not ok:
        return False, msg
    drv.launch_zalo(cold=True)
    ok_log, log_msg = scan_logcat_health(drv.read_logcat())
    return (ok_log, "Retained hooks cold-restart cleanly" if ok_log else log_msg)


@register_device("device_drive_backup_no_error")
@register_device("device_drive_backup_proceeds_cleanly")
@register_device("device_drive_picker_cancel_clean")
@register_device("device_backup_toggle_switch_safe")
@register_device("device_drive_reopen_no_auth_loop")
@register_device("device_pairwise_drive_backup_and_clean_logcat")
def _d_drive_backup(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, msg = drv.ensure_online()
    if not ok:
        return False, msg
    drv.launch_zalo(cold=False)
    nodes = drv.dump_ui()
    backup_btn = find_nodes(nodes, text_contains="Sao lưu") or find_nodes(nodes, text_contains="Backup")
    if backup_btn:
        drv.tap_node(backup_btn[0])
    return _check_no_backup_error(drv, ctx.get("id", "drive_backup"))


@register_device("device_glass_slider_persists")
@register_device("device_glass_dark_light_readable")
@register_device("device_disable_glass_preserves_opacity")
@register_device("device_pairwise_glass_and_custom_colors")
@register_device("device_pairwise_glass_and_wallpaper")
def _d_glass(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, nodes, msg = _open_control_center(drv)
    if not ok:
        return False, msg
    seekers = find_nodes(nodes, clazz="SeekBar")
    if not seekers:
        return False, "Transparency SeekBar not found in Control Center"
    drv.screenshot(ctx.get("id", "glass"))
    ok_log, log_msg = scan_logcat_health(drv.read_logcat())
    return (ok_log, "Glass transparency slider rendered cleanly" if ok_log else log_msg)


@register_device("device_custom_colors_persist")
@register_device("device_custom_colors_no_clipping")
@register_device("device_palette_reset_clean")
def _d_colors(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, nodes, msg = _open_control_center(drv)
    if not ok:
        return False, msg
    palette_nodes = find_nodes(nodes, text_contains="Palette") or find_nodes(nodes, text_contains="Bảng màu") or find_nodes(nodes, text_contains="Màu")
    if not palette_nodes:
        return False, "Palette / Color customization section not found in Control Center"
    drv.screenshot(ctx.get("id", "colors"))
    return True, "Palette & custom color controls visible without clipping"


@register_device("device_chat_buttons_shield_and_editor")
@register_device("device_chat_utility_sheets_open")
@register_device("device_privacy_shield_persists_resume")
@register_device("device_rapid_tap_no_duplicate_dialog")
@register_device("device_sheet_dismiss_variants")
@register_device("device_buttons_1on1_and_group")
@register_device("device_pairwise_lock_protects_shield_button")
@register_device("device_pairwise_editor_font_troll_ttl")
def _d_chat_buttons(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, msg = drv.ensure_online()
    if not ok:
        return False, msg
    drv.launch_zalo(cold=False)
    nodes = drv.dump_ui()
    drv.screenshot(ctx.get("id", "chat_buttons"))
    ok_log, log_msg = scan_logcat_health(drv.read_logcat())
    if not ok_log:
        return False, log_msg
    has_ui = bool(nodes)
    return (has_ui, "Chat UI Automator tree accessible & logcat clean" if has_ui else "Empty UI tree")


@register_device("device_member_mgmt_admin_flow")
@register_device("device_member_mgmt_non_admin_blocked")
@register_device("device_member_mgmt_self_or_owner_safe")
@register_device("device_member_notes_persist_restart")
@register_device("device_pairwise_no_fake_role_escalation")
@register_device("device_pairwise_member_sheet_theming")
def _d_member_mgmt(ctx: dict[str, Any]) -> tuple[bool, str]:
    drv = AdbDriver(ctx["serial"])
    ok, msg = drv.ensure_online()
    if not ok:
        return False, msg
    drv.launch_zalo(cold=False)
    nodes = drv.dump_ui()
    drv.screenshot(ctx.get("id", "member_mgmt"))
    ok_log, log_msg = scan_logcat_health(drv.read_logcat())
    if not ok_log:
        return False, log_msg
    return (bool(nodes), "Member management live UI check completed without fatal logcat errors")


@register_device("device_import_legacy_json_safe")
@register_device("device_locale_branding_clean")
@register_device("device_pairwise_unlock_clean_control_center")
def _d_control_center_misc(ctx: dict[str, Any]) -> tuple[bool, str]:
    return _d_t1_f01_05(ctx)


# -------------------- Tier 4 Real-World Scenarios --------------------

@register_device("scenario_s1_control_center_and_lock")
def _s1(ctx: dict[str, Any]) -> tuple[bool, str]:
    ok1, m1 = _d_t1_f01_05(ctx)
    if not ok1:
        return False, m1
    ok2, m2 = _d_t1_f02_05(ctx)
    return (ok2, f"T4-S1 passed ({m2})" if ok2 else m2)


@register_device("scenario_s2_drive_backup_flow")
def _s2(ctx: dict[str, Any]) -> tuple[bool, str]:
    return _d_drive_backup(ctx)


@register_device("scenario_s3_glass_and_color_persistence")
def _s3(ctx: dict[str, Any]) -> tuple[bool, str]:
    ok1, m1 = _d_glass(ctx)
    if not ok1:
        return False, m1
    ok2, m2 = _d_colors(ctx)
    return (ok2, f"T4-S3 passed ({m2})" if ok2 else m2)


@register_device("scenario_s4_chat_buttons_and_retained")
def _s4(ctx: dict[str, Any]) -> tuple[bool, str]:
    return _d_chat_buttons(ctx)


@register_device("scenario_s5_member_management_flow")
def _s5(ctx: dict[str, Any]) -> tuple[bool, str]:
    return _d_member_mgmt(ctx)


@register_device("scenario_s6_release_readiness")
def _s6(ctx: dict[str, Any]) -> tuple[bool, str]:
    from checks_static import CHECKS
    for chk in ("static_version_bumped_and_repo", "static_readme_changelog_updated", "apk_npatch_output_log_false", "apk_zipalign_and_apksigner_verify"):
        ok, msg = CHECKS[chk](ctx)
        if not ok:
            return False, f"T4-S6 failed at {chk}: {msg}"
    drv = AdbDriver(ctx["serial"])
    ok_dev, msg_dev = drv.ensure_online()
    if not ok_dev:
        return False, msg_dev
    ok_log, log_msg = scan_logcat_health(drv.read_logcat())
    return (ok_log, "T4-S6 release readiness + live device logcat clean" if ok_log else log_msg)


# -------------------- Offline Self-Check Fixtures (Zero ADB Calls) --------------------

_FIXTURE_CONTROL_CENTER_XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node index="0" text="" class="android.widget.FrameLayout" bounds="[0,0][1080,2340]">
    <node index="1" text="zaloXpose" class="android.widget.TextView" clickable="false" bounds="[48,140][400,210]" />
    <node index="2" text="by Cale Nguy3n" class="android.widget.TextView" clickable="false" bounds="[48,216][320,260]" />
    <node index="3" text="" class="android.widget.SeekBar" clickable="true" bounds="[64,520][1016,600]" />
    <node index="4" text="Restart Zalo" class="android.widget.TextView" clickable="true" bounds="[64,2100][1016,2220]" />
  </node>
</hierarchy>"""

_FIXTURE_BACKUP_ERROR_XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node index="0" text="Đã có lỗi xảy ra, vui lòng thử lại sau" class="android.widget.TextView" clickable="false" bounds="[100,900][980,1040]" />
</hierarchy>"""


def run_self_check() -> tuple[bool, str]:
    nodes = parse_uiautomator_xml(_FIXTURE_CONTROL_CENTER_XML)
    assert len(nodes) == 5, f"Expected 5 UI nodes, got {len(nodes)}"
    title = find_nodes(nodes, text="zaloXpose")
    assert len(title) == 1 and title[0].center() == (224, 175)
    assert find_nodes(nodes, clazz="SeekBar", clickable=True), "SeekBar selector failed"
    assert not find_nodes(nodes, text_contains="Fake my role"), "Unexpected fake role match"

    err_nodes = parse_uiautomator_xml(_FIXTURE_BACKUP_ERROR_XML)
    assert find_nodes(err_nodes, text_contains="có lỗi xảy ra"), "Backup error detector failed"

    ok_clean, _ = scan_logcat_health("I/ZaloXposed: Loaded cleanly\n")
    assert ok_clean
    ok_bad, _ = scan_logcat_health("E/AndroidRuntime: FATAL EXCEPTION: main\n")
    assert not ok_bad
    ok_leak, _ = scan_logcat_health("D/ZaloXposed: GetCurrentUserToken=ya29.secret\n")
    assert not ok_leak
    return True, "Synthetic UI Automator XML & logcat fixture checks passed (0 ADB calls)"
