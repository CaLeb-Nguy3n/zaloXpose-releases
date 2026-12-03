# zaloXpose by Cale Nguy3n

<p align="center">
  <img src="https://img.shields.io/badge/Zalo_Base-v26.11.02-0068FF?style=for-the-badge" alt="Zalo Base" />
  <img src="https://img.shields.io/badge/Mod_Version-v2.0.0-389BFF?style=for-the-badge" alt="Mod Version" />
  <img src="https://img.shields.io/badge/UI-Liquid_Glass_120Hz-0EA5E9?style=for-the-badge" alt="Liquid Glass UI" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(No_Root)-10B981?style=for-the-badge" alt="Android 8.0+" />
</p>

> **Tiếng Việt** | **[English Version Below](#english)**

---

## Tiếng Việt

**zaloXpose by Cale Nguy3n** là bản mod cho Zalo Android `arm64-v8a` (không cần root, tương thích Android 8–16 & Zalo `26.10.x` / `26.11.x` / `26.12+`), trang bị giao diện **Liquid Glass 120Hz**, **Voice DSP & Clone Studio (có NUKE VOICE)**, **chạm 3 lần sửa tin nhắn & react tuỳ chỉnh**, **sao lưu mã hoá AES-256-GCM**, **khoá PIN / sinh trắc học**, **quản lý thành viên Nhóm/Cộng đồng**, **tạo sticker ảnh/video** và **cache DexKit bền vững**.

### Có gì mới trong v2.0.0 (tổng hợp từ v1.1.8 → v2.0.0)

- **Cache DexKit bền vững (`HookDescriptorCache`):** Tự lưu & kiểm tra dấu vân tay APK/module (quyền `0600`, ghi nguyên tử) giúp mở lại Zalo nhanh hơn rõ rệt và tự làm mới khi nâng cấp bản mới.
- **Sao lưu mã hoá AES-256-GCM (`.zxenc`) & Xuất/Nhập chọn lọc:** Mã hoá mật khẩu bằng PBKDF2-HMAC-SHA256 + AES-256-GCM với hộp thoại bảo vệ `FLAG_SECURE`; hỗ trợ chọn phạm vi sao lưu (`Tất cả`, `Giao diện`, `Voice DSP`, `Riêng tư & Chat`).
- **Voice DSP, Clone Studio & NUKE VOICE:** Bộ xử lý PCM16 `AudioRecord` thời gian thực với 4 chế độ giả giọng (**Nữ**, **Nam**, **Bé trai**, **Encrypted Synth**), **NUKE VOICE** (tăng âm trầm + bỏ qua bộ lọc NS/AEC/AGC phần cứng), EQ 3 dải, Noise Gate, Pitch Shifter (`0.65×–1.55×`) và phổ âm trực tiếp.
- **Control Center & Liquid Glass 120Hz nâng cấp:** Thanh lọc nhóm tính năng cố định (`All | Visual | Voice & Chat | Privacy | System`), thanh trạng thái trực tiếp, nút bật nhanh NUKE, chẩn đoán sức khoẻ hook (`HookHealthRegistry`) và `ZaloResolver` tập trung.
- **Chạm 3 lần 2 tab (Sửa tin nhắn & React tuỳ chỉnh):** Sửa chữ/giờ/màu/trích dẫn cục bộ hoặc thả react bằng chữ/emoji bất kỳ với bộ chọn emoji theo nhóm và chỉnh số lượng (`1–99`).
- **Bảo mật, ổn định & đóng gói chuẩn hoá:** `ModUpdateChecker` đồng bộ trực tiếp từ `BuildConfig.VERSION_NAME`, khoá PBKDF2 giới hạn số vòng + khoá tạm 30 giây, chặn ghi đè khoá bảo mật khi import JSON, giải phóng bộ nhớ DexKit sau khởi tạo, hỗ trợ ID 64-bit và căn lề 16KB cho Android 15/16 kèm `SHA256SUMS.txt`.

### Các bản trước

- **v1.1.7:** Thêm `SpoofZaloSignatureHook` giả lập chữ ký gốc `zingtalk` (417 byte) vượt kiểm tra `libnative_utils.so` trên Zalo `26.11.02` và vá 11 hook bị hụt matcher R8.
- **v1.1.6:** Nâng cấp nền Zalo `26.11.02` (`arm64-v8a`, căn lề 16KB), relocate `classes7.dex` NPatch tránh xung đột R8.
- **v1.1.5:** Tự đồng bộ màu Liquid Glass theo theme Sáng/Tối bên trong Zalo; thanh tab đáy nổi trong suốt GPU `RenderNode` blur + ánh sáng xuyên kiểu iOS; sửa tự hiện bảng cập nhật khi mở app.
- **v1.1.4:** Kính trong trung tính kiểu iOS và vật lý lò xo 120Hz cho thanh tab đáy + nhấn nút đàn hồi.
- **v1.1.2 – v1.1.3:** Bảng cập nhật gọn ở cạnh dưới kèm nút **Cài đặt ngay** và cài đè OTA trực tiếp qua `PackageInstaller.Session`.
- **v1.1.0 – v1.1.1:** Sticker Studio (PNG/GIF từ ảnh & video), React tuỳ chỉnh, Khoá PIN/sinh trắc học, Cầu nối Google Drive & quản lý thành viên Nhóm/Cộng đồng.

### Tải xuống & Cài đặt

1. Tải APK mới nhất và `SHA256SUMS.txt` tại **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. Nếu đang dùng Zalo gốc từ CH Play, sao lưu tin nhắn rồi gỡ Zalo gốc trước khi cài. Nếu đang dùng **zaloXpose bản cũ (`v1.1.5` / `v1.1.6` / `v1.1.7`)**, cài đè trực tiếp (hoặc bấm **Cài đặt ngay** trong bảng cập nhật) để giữ nguyên toàn bộ dữ liệu.
3. Mở Zalo → tab **Cá nhân** → **zaloXpose**.

> **SHA-256 (`zaloXpose_v2.0.0_Zalo_26.11.02.apk`):** `bc4b0a2a836c458b6ffee0fee9263573d4d7a3f304f948291dfd0b55212cbc97`

---

<a name="english"></a>

## English

**zaloXpose by Cale Nguy3n** is a non-root `arm64-v8a` Zalo Android mod (Android 8–16, Zalo `26.10.x` / `26.11.x` / `26.12+`) delivering a **120Hz Liquid Glass UI**, **real-time Voice DSP & Clone Studio**, **triple-tap 2-tab message editor & custom reactions**, **AES-256-GCM encrypted backups**, **PIN/Biometric App Lock**, **Group/Community member manager**, **photo/video Sticker Studio**, and **persistent DexKit caching**.

### What's New in v2.0.0 (cumulative v1.1.8 → v2.0.0)

- **Persistent DexKit Cache (`HookDescriptorCache`):** Atomic `0600` cache fingerprinted by APK size/mtime and module version to accelerate warm launches across loader, `Utils`, `ZaloResolver`, and core privacy hooks.
- **AES-256-GCM Encrypted Backups (`.zxenc`) & Selective Export/Import:** PBKDF2-HMAC-SHA256 + AES-256-GCM passphrase encryption with `FLAG_SECURE` dialogs and scoped export/import (`all`, `appearance`, `voice_dsp`, `privacy_chat`).
- **Voice DSP, Clone Studio & NUKE VOICE:** Real-time PCM16 `AudioRecord` DSP with 4 Voice Clone presets (**Woman**, **Man**, **Boy**, **Encrypted Synth**), **NUKE VOICE** (sub-bass overdrive + automatic hardware NS/AEC/AGC bypass), 3-band EQ, Noise Gate, Pitch Shifter (`0.65×–1.55×`), and animated spectrum preview.
- **Upgraded Control Center & Liquid Glass 120Hz:** Pinned category navigation tabs (`All | Visual | Voice & Chat | Privacy | System`), live status strip, 1-tap NUKE toggle, `ZaloResolver`, and `HookHealthRegistry` diagnostics.
- **Triple-Tap 2-Tab Message Tools & Rich Custom Reactions:** Local text/time/color/quote editing + custom text/emoji reactions with categorized pickers and customizable counts (`1–99`).
- **Hardened Security, Performance & Packaging:** `ModUpdateChecker.CURRENT_VERSION` synced from `BuildConfig.VERSION_NAME`, lock-free `Config` & `ResourceHook`, DexKit memory release post-init, 64-bit group/user IDs, 16KB page-aligned packaging, and published `SHA256SUMS.txt`.

### Download & Install

1. Download the latest APK and `SHA256SUMS.txt` from **[Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)**.
2. If you use Play Store Zalo, back up messages and uninstall it first. If upgrading from an older **zaloXpose** build (`v1.1.5` / `v1.1.6` / `v1.1.7`), install directly over it (or tap **Install here** in the update sheet) to keep all data.
3. Open Zalo → **Me** tab → **zaloXpose**.

> **SHA-256 (`zaloXpose_v2.0.0_Zalo_26.11.02.apk`):** `bc4b0a2a836c458b6ffee0fee9263573d4d7a3f304f948291dfd0b55212cbc97`
