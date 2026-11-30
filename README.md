# zaloXpose by Cale Nguy3n

<p align="center">
  <img src="https://img.shields.io/badge/Zalo_Base-v26.11.02-0068FF?style=for-the-badge" alt="Zalo Base" />
  <img src="https://img.shields.io/badge/Mod_Version-v1.1.7-389BFF?style=for-the-badge" alt="Mod Version" />
  <img src="https://img.shields.io/badge/UI-Liquid_Glass_120Hz-0EA5E9?style=for-the-badge" alt="Liquid Glass UI" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(No_Root)-10B981?style=for-the-badge" alt="Android 8.0+" />
</p>

> **Tiếng Việt** | **[English Version Below](#english)**

---

## Tiếng Việt

**zaloXpose by Cale Nguy3n** là bản mod cho Zalo Android `arm64-v8a` (không cần root), gồm giao diện **Liquid Glass 120Hz**, **Control Center**, **khoá PIN / sinh trắc học**, **sao lưu Google Drive & cục bộ**, **quản lý thành viên Nhóm/Cộng đồng**, **tạo sticker ảnh/video**, **react tin nhắn bằng chữ hoặc emoji bất kỳ**, và **cập nhật tự động trong app**.

### Có gì mới trong v1.1.7

- **Vá triệt để lỗi văng ngay lúc mở app trên Zalo `26.11.02` (`v1.1.6`):**
  - Thêm `SpoofZaloSignatureHook` giả lập chữ ký gốc `zingtalk` (417 byte) trong tiến trình Zalo, giúp `libnative_utils.so` (`InitializeConfig` / `AESUtils`) vượt qua bước kiểm tra chữ ký thay vì gọi `System.exit(0)`.
  - Nâng `versionCode` lên `261102902` cùng chữ ký cũ — máy đang dính `v1.1.6` hoặc đang ở `v1.1.5` cài đè trực tiếp không mất dữ liệu.
- **Vá thêm 11 hook bị hụt matcher trên Zalo `26.11.02` (đã kiểm chứng trên Android 15 `arm64-v8a`, 0 lỗi hook):**
  - Chống thu hồi / chống xoá tin nhắn (`AntiRecallDeleteHook`, `AntiRecallDeleteChatRowHook`), Ẩn đang nhập (`SilentTypingHook`), Ẩn quảng cáo (`HideAdsHook`), Chặn tracking & Firebase (`DisableZaloTrackingHook`, `DisableFirebaseLoggingHook`), Mở khoá zCloud (`UnlockZCloudHook`), Gắn nhãn hội thoại (`EnableLabelHook`), Cầu nối sao lưu Google Drive (`RestoreGoogleDriveBackupHook`), Cài đặt riêng tư (`ZaloXposedSettingsMenuHook`) và nhận diện ngôn ngữ (`Utils`).

### Các bản trước

- **v1.1.6:** Nâng cấp nền Zalo `26.11.02` (`arm64-v8a`, căn lề 16KB), relocate `classes7.dex` NPatch tránh xung đột R8.
- **v1.1.5:** Tự đồng bộ màu Liquid Glass theo theme Sáng/Tối bên trong Zalo; thanh tab đáy nổi trong suốt với GPU `RenderNode` blur + ánh sáng xuyên từ sau kiểu iPhone; sửa lỗi tự hiện bảng thông báo cập nhật khi mở app.
- **v1.1.4:** Kính trong trung tính kiểu iOS và vật lý lò xo 120Hz cho viên kính thanh tab đáy + nhấn nút đàn hồi.
- **v1.1.3:** Bảng thông báo cập nhật gọn ở cạnh dưới kèm nút **Cài đặt ngay**.
- **v1.1.2:** Cài đè OTA trực tiếp qua `PackageInstaller.Session` + quyền `REQUEST_INSTALL_PACKAGES` tích hợp sẵn cho mọi dòng máy Android 8–16.
- **v1.1.1:** Sticker Studio tạo sticker tĩnh PNG `512×512` từ ảnh và sticker động GIF lặp từ video.
- **v1.1.0:** Gỡ hook giả mạo; react tin nhắn tuỳ chỉnh (chữ hoặc emoji bất kỳ); chỉnh độ trong suốt, ánh sáng và màu từng thành phần; khoá PIN PBKDF2 + sinh trắc học; cầu nối sao lưu Google Drive OAuth2 & sao lưu cục bộ ZIP; quản lý thành viên Nhóm/Cộng đồng cho Trưởng/Phó nhóm thật.

### Tải xuống & Cài đặt

1. Tải APK mới nhất tại **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Nếu đang dùng Zalo gốc từ CH Play, sao lưu tin nhắn rồi gỡ Zalo gốc trước khi cài. Nếu đang dùng **zaloXpose bản cũ (`v1.1.5` / `v1.1.6`)**, cài đè trực tiếp để giữ nguyên dữ liệu.
3. Mở Zalo → tab **Cá nhân** → **zaloXpose**.

> **SHA-256 (`zaloXpose_v1.1.7_Zalo_26.11.02.apk`):** `b4a1d044116bd91bbe7e432a3a1fe5a5351d994a77395bc6c8ccb2aa263ece0a`

---

<a name="english"></a>

## English

**zaloXpose by Cale Nguy3n** is a non-root `arm64-v8a` Zalo Android mod featuring a **120Hz Liquid Glass UI**, **Control Center**, **PIN/Biometric lock**, **Google Drive & local backup**, **Group/Community member management**, **photo & video sticker maker**, **custom text/emoji message reactions**, and **in-app OTA updates**.

### What's New in v1.1.7

- **Fixed instant crash on launch on Zalo `26.11.02` (`v1.1.6`):**
  - Added `SpoofZaloSignatureHook` to spoof Zalo's in-process `PackageInfo` signatures (`CN=zingtalk`, 417-byte X.509 cert) so `libnative_utils.so` passes integrity verification instead of invoking `System.exit(0)`.
  - Bumped `versionCode` to `261102902` with the same signing key so devices on `v1.1.6` or `v1.1.5` can install directly in place without losing data.
- **Fixed 11 additional hooks broken by `26.11.02` R8 optimizations (verified on Android 15 `arm64-v8a`, zero hook errors):**
  - Anti-Recall / Anti-Delete, Silent Typing, Hide Ads, Tracking & Firebase blockers, zCloud Unlock, Chat Labels, Google Drive Backup Bridge, Privacy Settings hook, and Language detection.

### Previous Releases

- **v1.1.6:** Updated Zalo base to `26.11.02` (`arm64-v8a`, 16KB page-aligned) with relocated NPatch `classes7.dex`.
- **v1.1.5:** Automatic Zalo in-app Light/Dark theme sync; floating translucent iOS-style bottom dock with scoped GPU `RenderNode` blur & live backlight transmission; fixed startup update sheet trigger on `ZaloLauncherActivity`.
- **v1.1.4:** Neutral iOS-style glass with 120Hz spring droplet physics, finger-scrub tab switching, and jelly button press.
- **v1.1.3:** Docked startup update sheet with changelog, package details, and inline **Install here** button.
- **v1.1.2:** Direct in-place OTA installer via `PackageInstaller.Session` + manifest `REQUEST_INSTALL_PACKAGES` across Android 8–16 OEMs.

### Download & Install

1. Download the latest APK from **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. If you use Play Store Zalo, back up messages and uninstall it first. If upgrading from an older **zaloXpose** build (`v1.1.5` / `v1.1.6`), install directly over it to keep all data.
3. Open Zalo → **Me** tab → **zaloXpose**.

> **SHA-256 (`zaloXpose_v1.1.7_Zalo_26.11.02.apk`):** `b4a1d044116bd91bbe7e432a3a1fe5a5351d994a77395bc6c8ccb2aa263ece0a`
