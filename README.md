# zaloXpose by Cale Nguy3n

<p align="center">
  <img src="https://img.shields.io/badge/Zalo_Base-v26.10.02-0068FF?style=for-the-badge" alt="Zalo Base" />
  <img src="https://img.shields.io/badge/Mod_Version-v1.1.5-389BFF?style=for-the-badge" alt="Mod Version" />
  <img src="https://img.shields.io/badge/UI-Liquid_Glass_120Hz-0EA5E9?style=for-the-badge" alt="Liquid Glass UI" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(No_Root)-10B981?style=for-the-badge" alt="Android 8.0+" />
</p>

> **Tiếng Việt** | **[English Version Below](#english)**

---

## Tiếng Việt

**zaloXpose by Cale Nguy3n** là bản mod cho Zalo Android (không cần root), gồm giao diện **Liquid Glass 120Hz**, **Control Center**, **khoá PIN / sinh trắc học**, **sao lưu Google Drive & cục bộ**, **quản lý thành viên Nhóm/Cộng đồng**, **tạo sticker ảnh/video**, **react tin nhắn bằng chữ hoặc emoji bất kỳ**, và **cập nhật tự động trong app**.

### Có gì mới trong v1.1.5

- **Tự đồng bộ theme Sáng / Tối của Zalo:** Đọc trực tiếp theme trong app Zalo thay vì chỉ đọc chế độ nền của hệ thống Android — khi đổi Sáng/Tối trong Zalo, thanh tab đáy, thanh trên, ô nhập chat và các bảng tuỳ chỉnh tự đổi màu ngay lập tức.
- **Thanh tab đáy nổi trong suốt + ánh sáng xuyên từ sau kiểu iPhone (không lag):**
  - Danh sách tin nhắn, ảnh nhật ký, danh bạ và hình nền chạy xuyên phía sau thanh tab nổi (item cuối vẫn cuộn vượt lên trên, không bị che).
  - Dùng `RenderNode` riêng chỉ làm mờ đúng vùng thanh tab trên GPU kết hợp shader ánh sáng xuyên kính trên Android 12–16, chỉ cập nhật khi đang cuộn nên không gây giật hay hao pin.
- **Sửa lỗi bảng thông báo cập nhật không tự hiện khi mở app:** Cho phép kiểm tra tự động đúng trên `ZaloLauncherActivity` (Activity chính duy nhất của Zalo), tự thử lại nếu lúc mở máy chưa có mạng và tự kiểm tra lại khi mở lại app sau 5 phút.

### Các bản trước

- **v1.1.4:** Bỏ viền màu cầu vồng, thay bằng kính trong trung tính và vật lý lò xo 120Hz kiểu iPhone cho viên kính thanh tab đáy + nhấn nút đàn hồi.
- **v1.1.3:** Bảng thông báo cập nhật ở cạnh dưới (xem danh sách thay đổi, tên file APK, dung lượng và nút **Cài đặt ngay**).
- **v1.1.2:** Cài đè OTA trực tiếp qua `PackageInstaller.Session` + quyền `REQUEST_INSTALL_PACKAGES` tích hợp sẵn cho mọi dòng máy Android 8–16.
- **v1.1.1:** Sticker Studio tạo sticker tĩnh PNG `512×512` từ ảnh và sticker động GIF lặp từ video.
- **v1.1.0:** Gỡ hook giả mạo; thêm react tin nhắn tuỳ chỉnh (chữ hoặc emoji bất kỳ); chỉnh độ trong suốt, ánh sáng và màu từng thành phần; khoá PIN PBKDF2 + sinh trắc học; cầu nối sao lưu Google Drive OAuth2 & sao lưu cục bộ ZIP; quản lý thành viên Nhóm/Cộng đồng cho Trưởng/Phó nhóm thật.

### Tải xuống & Cài đặt

1. Tải APK mới nhất tại **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Nếu đang dùng Zalo gốc từ CH Play, sao lưu tin nhắn rồi gỡ Zalo gốc trước khi cài. Nếu đang dùng **zaloXpose bản cũ**, cài đè trực tiếp (hoặc bấm **Cài đặt ngay** trong bảng cập nhật) để giữ nguyên dữ liệu.
3. Mở Zalo → tab **Cá nhân** → **zaloXpose**.

> **SHA-256 (`zaloXpose_v1.1.5_Zalo_26.10.02.apk`):** `86d687df7859e9e6f24e0ade583e73c72bef4f13f656a3bd342a5e871c47f7c0`

---

<a name="english"></a>

## English

**zaloXpose by Cale Nguy3n** is a non-root Zalo Android mod featuring a **120Hz Liquid Glass UI**, **Control Center**, **PIN/Biometric lock**, **Google Drive & local backup**, **Group/Community member management**, **photo & video sticker maker**, **custom text/emoji message reactions**, and **in-app OTA updates**.

### What's New in v1.1.5

- **Automatic Zalo Light/Dark theme sync:** Reads Zalo's own in-app theme directly so the bottom tab dock, top bar, chat input capsule, and sheets immediately follow Light/Dark switches even when Android system theme differs.
- **Floating translucent iOS-style bottom dock with live backlight transmission (zero scroll lag):**
  - Chats, photos, contacts, and custom wallpapers flow behind the floating capsule while keeping the bottom-most item scrollable clear of the dock.
  - Uses a scoped GPU `RenderNode` blur + curved-bezel backlight lens shader on Android 12–16, updating only during scroll/layout changes (0% idle overhead).
- **Fixed automatic startup update sheet:** Now triggers properly on `ZaloLauncherActivity` (Zalo's single main activity), retries automatically if offline at launch, and re-checks on warm resume after 5 minutes.

### Previous Releases

- **v1.1.4:** Neutral iOS-style glass with 120Hz spring droplet physics, finger-scrub tab switching, and jelly button press.
- **v1.1.3:** Docked startup update sheet with changelog, package details, and inline **Install here** button.
- **v1.1.2:** Direct in-place OTA installer via `PackageInstaller.Session` + manifest `REQUEST_INSTALL_PACKAGES` across Android 8–16 OEMs.
- **v1.1.1:** Photo (`512×512` PNG) & looping video GIF Sticker Studio.
- **v1.1.0:** Pruned fake admin/owner hooks; custom text/emoji reactions; continuous glass opacity/lighting + 6 palettes & per-component colors; PBKDF2 PIN + Biometric lock; OAuth2 Google Drive & local ZIP backup; verified Owner/Admin member management.

### Download & Install

1. Download the latest APK from **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Uninstall Play Store Zalo first (or install directly over an earlier **zaloXpose** build without losing data).
3. Open Zalo → **Me** tab → **zaloXpose**.

> **SHA-256 (`zaloXpose_v1.1.5_Zalo_26.10.02.apk`):** `86d687df7859e9e6f24e0ade583e73c72bef4f13f656a3bd342a5e871c47f7c0`
