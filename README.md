# zaloXpose by Cale Nguy3n

<p align="center">
  <img src="https://img.shields.io/badge/Zalo_Base-v26.11.02-0068FF?style=for-the-badge" alt="Zalo Base" />
  <img src="https://img.shields.io/badge/Mod_Version-v1.1.6-389BFF?style=for-the-badge" alt="Mod Version" />
  <img src="https://img.shields.io/badge/UI-Liquid_Glass_120Hz-0EA5E9?style=for-the-badge" alt="Liquid Glass UI" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(No_Root)-10B981?style=for-the-badge" alt="Android 8.0+" />
</p>

> **Tiếng Việt** | **[English Version Below](#english)**

---

## Tiếng Việt

**zaloXpose by Cale Nguy3n** là bản mod cho Zalo Android `arm64-v8a` (không cần root), gồm giao diện **Liquid Glass 120Hz**, **Control Center**, **khoá PIN / sinh trắc học**, **sao lưu Google Drive & cục bộ**, **quản lý thành viên Nhóm/Cộng đồng**, **tạo sticker ảnh/video**, **react tin nhắn bằng chữ hoặc emoji bất kỳ**, và **cập nhật tự động trong app**.

### Có gì mới trong v1.1.6

- **Nâng cấp nền Zalo lên bản mới nhất `26.11.02` (`arm64-v8a`, căn lề 16KB cho Android 15/16):**
  - Dời toàn bộ lớp phụ trong loader NPatch (`classes7.dex`) sang gói riêng để tránh xung đột tên lớp R8 mới trên Zalo `26.11.02`.
  - Cập nhật lại toàn bộ hook bị R8 đổi tên và cắt chuỗi Kotlin trên `26.11.02`: menu **zaloXpose** trên tab Cá nhân, hiệu ứng Liquid Glass + ViewPager, React tuỳ chỉnh, Troll Reply / RTF / Sticker Studio, Mở khoá tính năng ẩn, Cầu nối sao lưu Google Drive, Quản lý thành viên Nhóm/Cộng đồng, Chat Head và Chia sẻ sticker ẩn.

### Các bản trước

- **v1.1.5:** Tự đồng bộ màu Liquid Glass theo theme Sáng/Tối bên trong Zalo; thanh tab đáy nổi trong suốt với GPU `RenderNode` blur + ánh sáng xuyên từ sau kiểu iPhone; sửa lỗi tự hiện bảng thông báo cập nhật khi mở app.
- **v1.1.4:** Kính trong trung tính kiểu iOS và vật lý lò xo 120Hz cho viên kính thanh tab đáy + nhấn nút đàn hồi.
- **v1.1.3:** Bảng thông báo cập nhật gọn ở cạnh dưới kèm nút **Cài đặt ngay**.
- **v1.1.2:** Cài đè OTA trực tiếp qua `PackageInstaller.Session` + quyền `REQUEST_INSTALL_PACKAGES` tích hợp sẵn cho mọi dòng máy Android 8–16.
- **v1.1.1:** Sticker Studio tạo sticker tĩnh PNG `512×512` từ ảnh và sticker động GIF lặp từ video.
- **v1.1.0:** Gỡ hook giả mạo; react tin nhắn tuỳ chỉnh (chữ hoặc emoji bất kỳ); chỉnh độ trong suốt, ánh sáng và màu từng thành phần; khoá PIN PBKDF2 + sinh trắc học; cầu nối sao lưu Google Drive OAuth2 & sao lưu cục bộ ZIP; quản lý thành viên Nhóm/Cộng đồng cho Trưởng/Phó nhóm thật.

### Tải xuống & Cài đặt

1. Tải APK mới nhất tại **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Nếu đang dùng Zalo gốc từ CH Play, sao lưu tin nhắn rồi gỡ Zalo gốc trước khi cài. Nếu đang dùng **zaloXpose bản cũ**, cài đè trực tiếp (hoặc bấm **Cài đặt ngay** trong bảng cập nhật) để giữ nguyên dữ liệu.
3. Mở Zalo → tab **Cá nhân** → **zaloXpose**.

> **SHA-256 (`zaloXpose_v1.1.6_Zalo_26.11.02.apk`):** `5c465287b787287d34155e28f9f03786c7adcd144e4f7e7793786fe1407bbd19`

---

<a name="english"></a>

## English

**zaloXpose by Cale Nguy3n** is a non-root `arm64-v8a` Zalo Android mod featuring a **120Hz Liquid Glass UI**, **Control Center**, **PIN/Biometric lock**, **Google Drive & local backup**, **Group/Community member management**, **photo & video sticker maker**, **custom text/emoji message reactions**, and **in-app OTA updates**.

### What's New in v1.1.6

- **Updated Zalo base to `26.11.02` (`arm64-v8a`, 16KB page-aligned for Android 15/16):**
  - Relocated NPatch metaloader helper classes in `classes7.dex` out of the root package to prevent class-name collisions with Zalo `26.11.02`'s R8 obfuscation.
  - Updated all hooks affected by `26.11.02` R8 renames and stripped Kotlin Intrinsics strings: TabMe settings entry, Liquid Glass ViewPager interfaces, Custom Reactions, Troll Reply / RTF / Sticker Studio, Hidden Feature Unlocks, Google Drive Backup Bridge, Group/Community Member Management, Chat Head, and Hidden Sticker Sharing.

### Previous Releases

- **v1.1.5:** Automatic Zalo in-app Light/Dark theme sync; floating translucent iOS-style bottom dock with scoped GPU `RenderNode` blur & live backlight transmission; fixed startup update sheet trigger on `ZaloLauncherActivity`.
- **v1.1.4:** Neutral iOS-style glass with 120Hz spring droplet physics, finger-scrub tab switching, and jelly button press.
- **v1.1.3:** Docked startup update sheet with changelog, package details, and inline **Install here** button.
- **v1.1.2:** Direct in-place OTA installer via `PackageInstaller.Session` + manifest `REQUEST_INSTALL_PACKAGES` across Android 8–16 OEMs.
- **v1.1.1:** Photo (`512×512` PNG) & looping video GIF Sticker Studio.
- **v1.1.0:** Pruned fake admin/owner hooks; custom text/emoji reactions; continuous glass opacity/lighting + 6 palettes & per-component colors; PBKDF2 PIN + Biometric lock; OAuth2 Google Drive & local ZIP backup; verified Owner/Admin member management.

### Download & Install

1. Download the latest APK from **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Uninstall Play Store Zalo first (or install directly over an earlier **zaloXpose** build without losing data).
3. Open Zalo → **Me** tab → **zaloXpose**.

> **SHA-256 (`zaloXpose_v1.1.6_Zalo_26.11.02.apk`):** `5c465287b787287d34155e28f9f03786c7adcd144e4f7e7793786fe1407bbd19`
