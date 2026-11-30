# zaloXpose by Cale Nguy3n

<p align="center">
  <img src="https://img.shields.io/badge/Zalo_Base-v26.10.02-0068FF?style=for-the-badge" alt="Zalo Base" />
  <img src="https://img.shields.io/badge/Mod_Version-v1.1.3-389BFF?style=for-the-badge" alt="Mod Version" />
  <img src="https://img.shields.io/badge/UI-Liquid_Glass_120Hz-0EA5E9?style=for-the-badge" alt="Liquid Glass UI" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(No_Root)-10B981?style=for-the-badge" alt="Android 8.0+" />
</p>

> **Tiếng Việt** | **[English Version Below](#english)**

---

## Tiếng Việt

**zaloXpose by Cale Nguy3n** là bản mod toàn diện cho Zalo Android (không cần root), mang giao diện **Liquid Glass 120Hz** tuỳ biến sâu, hệ thống **Control Center nút bấm trực quan**, **bảo mật khoá PIN/Sinh trắc học**, **cầu nối sao lưu Google Drive & sao lưu cục bộ**, **quản lý thành viên Nhóm/Cộng đồng**, **react tin nhắn bằng chữ hoặc emoji bất kỳ**, và **cập nhật OTA ngay trong ứng dụng**.

### Có gì mới trong v1.1.3

- **Liquid Glass khúc xạ viền cầu vồng (AGSL GPU):** Nâng cấp thanh điều hướng, viên kính và thẻ bằng shader AGSL chạy trực tiếp trong vùng kính (không sao chép toàn màn hình nên không lag khi cuộn). Khúc xạ hình nền thật qua viền cong kèm tán sắc RGB nhẹ trên Android 13–16.
- **Bảng thông báo cập nhật mới khi mở app:** Tự kiểm tra mỗi lần mở Zalo và hiện bảng cập nhật gọn gàng ở cạnh dưới (xem danh sách thay đổi, tên file APK, dung lượng và nút **Cài đặt ngay** tải + cài đè trực tiếp).

### Có gì mới trong v1.1.2

- **Cài đè OTA trực tiếp trong app (tương thích mọi dòng máy Android 8–16):** Nâng cấp hệ thống cập nhật dùng `PackageInstaller.Session` + quyền `REQUEST_INSTALL_PACKAGES` tích hợp sẵn — tải bản mới có thanh tiến trình Liquid Glass ngay trong Zalo và tự bật hộp thoại **Cập nhật (cài đè)** của hệ thống, không cần tự mở file APK thủ công (hỗ trợ Samsung, Xiaomi/HyperOS, OPPO/Realme, Vivo, Pixel).

### Có gì mới trong v1.1.1

- **Tạo Sticker từ Ảnh & Video (Sticker Studio):** Chọn ảnh tạo sticker PNG `512×512` hoặc chọn video tạo sticker động GIF lặp tự động (tuỳ chọn bo góc / hình tròn / vuông, viền trắng die-cut, chèn chữ meme), lưu bộ Sticker cá nhân và gửi ngay trong chat (mở `Aa` → **Sticker** hoặc trong Control Center).

### Các nâng cấp nổi bật từ v1.1.0

- **Lọc sạch tính năng rác:** Loại bỏ hoàn toàn các hook giả mạo không thực tế (fake Trưởng nhóm, fake Phó nhóm, TestHook, menu dev thử nghiệm) để app nhẹ, sạch và ổn định.
- **React tin nhắn tuỳ chỉnh (chữ hoặc emoji bất kỳ):**
  - Mở nút `+` trên thanh thả cảm xúc tin nhắn (hoặc chạm 3 lần tin nhắn → **React tuỳ chỉnh**) để nhập **bất kỳ chữ hoặc emoji nào** (ví dụ: `OK`, `Đỉnh`, `10đ`, `Chốt`, `🫡`, `❤️‍🔥`), lưu sẵn danh sách react gần đây để bấm 1 chạm.
- **Liquid Glass — Độ trong suốt liên tục & Hiệu ứng ánh sáng quang học:**
  - Thanh trượt liên tục **0% (Kính trong suốt) → 100% (Đục đặc)** kèm preset 1 chạm và thanh chỉnh **Ánh sáng quang học & viền khúc xạ Fresnel (0% – 150%)**, cập nhật tức thì không cần khởi động lại.
- **Tuỳ biến màu giao diện chuyên sâu:**
  - **6 bảng màu gợi ý hệ thống** (*Băng iOS*, *Sapphire*, *Tím Cực Quang*, *Hồng Anh Đào*, *Ngọc Lục Bảo*, *Hổ Phách*) và **chỉnh màu riêng từng thành phần** (*Điểm nhấn*, *Thanh đáy*, *Thanh trên*, *Khung nhập*, *Cửa sổ*, *Thẻ kính*) bằng bảng màu hoặc mã Hex `#RRGGBB`.
- **Nâng cấp bảo mật toàn diện:**
  - Khoá **PIN (mã hoá PBKDF2-HMAC-SHA256, khoá tạm 30s khi sai 5 lần)** + **Vân tay / Khuôn mặt** bảo vệ Trung tâm điều khiển và Privacy Shield (cửa sổ PIN luôn giữ `FLAG_SECURE`).
  - Lưu cấu hình atomic quyền `0600`, tự động ẩn mã PIN/token khi xuất JSON, tắt log mặc định (`outputLog: false`), tuỳ chọn bật DNS-over-HTTPS (DoH).
- **Sửa lỗi sao lưu Google Drive ("Có lỗi xảy ra") & Sao lưu cục bộ 1 chạm:**
  - Tự động mở **Cầu nối sao lưu Google Drive OAuth2** khi Play Services chặn đăng nhập mặc định do khác chữ ký bản mod — kết nối bằng OAuth2 qua trình duyệt để dùng sao lưu Google Drive thật, hoặc **Sao lưu cục bộ ZIP 1 chạm** lưu vào `Downloads/zaloXpose_Backups/`.
- **Hệ thống quản lý thành viên Nhóm & Cộng đồng:**
  - Chỉ hiển thị nhóm/cộng đồng bạn nắm quyền **Trưởng nhóm / Phó nhóm thật** do Zalo xác thực.
  - Hỗ trợ tìm kiếm, lọc theo vai trò/ghi chú/ẩn cục bộ, ghi chú & gắn nhãn riêng tư (`0600`), ẩn tin cục bộ từng thành viên, cùng các thao tác quản trị thật: bổ nhiệm/gỡ Phó nhóm (Trưởng nhóm), xoá khỏi nhóm và chặn thành viên.
- **Giao diện nút bấm 1 chạm trực quan:**
  - Thanh nút nhanh ngay đầu Control Center (*Nhóm & TV*, *Sao lưu*, *Riêng tư*, *Khoá PIN*), preset TTL 1 chạm (`Tắt`, `10s`, `1p`, `1h`, `24h`), nút `Aa` định dạng chữ RTF/Thẻ TB.

### Tải xuống & Cài đặt

1. Tải tệp APK mới nhất tại mục **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Nếu đang cài Zalo gốc từ CH Play, gỡ Zalo gốc trước (sao lưu tin nhắn trước khi gỡ). Nếu đang dùng **zaloXpose v1.0.0**, có thể **cài đè trực tiếp** (hoặc bấm **Cập nhật ngay** trong OTA) mà không mất dữ liệu!
3. Mở Zalo → tab **Cá nhân** → chọn **zaloXpose** để mở Control Center.

> **SHA-256 (`zaloXpose_v1.1.3_Zalo_26.10.02.apk`):** `ec74c8ab7c8913db624240a5d7ccedf4a368f045bd2f79cb014d0d617c26eabd`

---

<a name="english"></a>

## English

**zaloXpose by Cale Nguy3n** is a comprehensive non-root Zalo Android mod featuring a customizable **120Hz Liquid Glass UI**, a button-first **Control Center**, **PIN/Biometric app lock**, **Google Drive OAuth2 & 1-tap local backup bridge**, **Community & Group Member Management**, **custom text & emoji message reactions**, and **in-app OTA updates**.

### What's New in v1.1.3

- **Optical Liquid Glass with Edge Refraction (AGSL GPU):** Renders curved-bezel refraction, subtle RGB dispersion, and crisp rim speculars directly inside each glass region on Android 13–16 without full-screen FBO copies or scroll lag.
- **Startup Update Sheet:** Checks for updates when opening Zalo and displays a clean bottom sheet showing changes, package filename, file size, and an inline **Install here** button.

### What's New in v1.1.2

- **Direct In-Place OTA Installer (All OEMs, Android 8–16):** Upgraded the updater to stream updates via `PackageInstaller.Session` with `REQUEST_INSTALL_PACKAGES` built into the manifest — live Liquid Glass download progress bar and automatic system Update prompt (no manual APK hunting on Samsung, Xiaomi/HyperOS, OPPO, Vivo, or Pixel).

### What's New in v1.1.1

- **Photo & Video Sticker Studio:** Create `512×512` die-cut PNG stickers from photos or looping animated GIF stickers from videos (rounded/circle/square, white border, optional caption), saved in your personal sticker gallery and sendable directly in chat (`Aa` → **Sticker** or Control Center).

### Highlights from v1.1.0

- **Junk Features Pruned:** Removed fake admin/owner spoofing, TestHook, and experimental dev menus for a leaner, cleaner build.
- **Custom Message Reactions (Any Text or Emoji):** Tap `+` on Zalo's reaction bar (or triple-tap any message → **Custom Reaction**) to react with arbitrary text or any Unicode emoji, with 1-tap recent chips.
- **Continuous Liquid Glass Opacity & Optical Lighting:** Smooth **0% (Crystal Clear) → 100% (Opaque)** opacity slider + **0%–150% Fresnel optical lighting** slider with live preview.
- **Deep Color Customization:** 6 system-suggested palettes + per-component custom ARGB/Hex (`#RRGGBB`) color overrides for Accent, Bottom Dock, Top Bar, Chat Bar, Sheet, and Cards.
- **Security Hardening:** PBKDF2-SHA256 PIN (5-attempt lockout) + Biometric lock for Control Center & Privacy Shield, `0600` atomic config with redacted exports, gated logging, optional DoH.
- **Google Drive Backup Fix & 1-Tap Local Backup:** Replaces the dead-end *"An error occurred"* Play Services signature failure with a Liquid Glass OAuth2 Drive Bridge + 1-tap local ZIP backup to `Downloads/zaloXpose_Backups/`.
- **Community & Group Member Management:** Verified real Owner/Admin panel with search, filters, `0600` moderator notes/tags, clearly labeled local per-member mute, and real server-backed admin actions (promote/demote, kick, block).

### Download & Install

1. Download the latest APK from **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Uninstall stock Play Store Zalo first (or install directly over **zaloXpose v1.0.0** without data loss).
3. Open Zalo → **Me** tab → **zaloXpose** to open the Control Center.

> **SHA-256 (`zaloXpose_v1.1.3_Zalo_26.10.02.apk`):** `ec74c8ab7c8913db624240a5d7ccedf4a368f045bd2f79cb014d0d617c26eabd`
