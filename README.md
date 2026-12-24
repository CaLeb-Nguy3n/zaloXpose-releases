# zaloXpose

[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue.svg)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/CaLeb-Nguy3n/zaloXpose-releases)](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)
[![Target Zalo](https://img.shields.io/badge/Zalo-26.11.02%20(arm64--v8a)-0068FF.svg)](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest)

An open-source Xposed / LSPosed / NPatch module for **Zalo Android**, forked from and built upon [ElectroHeavenVN/ZaloXposed](https://github.com/ElectroHeavenVN/ZaloXposed) under the **GNU Affero General Public License v3.0 (AGPL-3.0)**.

---

## Highlights (v2.1.0)

### Liquid Glass UI & 120Hz Motion Engine
- **Real Liquid Glass & Glassmorphism:** AGSL optical glass shaders (API 33+) with curved-bezel refraction, subtle chromatic edge dispersion, Fresnel specular rims, frosted micro-grain, and live blurred floating dock / top bar / chat input capsule.
- **120Hz Spring Physics Motion:** Early Tier-0 hook installation, spring-launched chat bubbles, scroll-only 120Hz list wave (zero idle ZCloud/TabMe jitter), screen push transitions, native Dialog spring pop-in, and prism spark bursts on Send.
- **Deep Color & Wallpaper Studio:** Continuous glass opacity & optical lighting sliders, curated palettes, per-component color customization, and custom app wallpaper with opacity control.

### Liquid Glass Video Stickers & Font Injection
- **Sticker Studio (Photo & Video):** Create 512px PNG stickers or looping animated GIF89a video stickers with **5 frame styles** (*Liquid Glass*, *Glassmorphism*, *Crystal Lens*, *White Border*, *None*), animated sweeping specular sheen, frosted glassmorphism caption pills, and adaptive Median-Cut + Floyd-Steinberg dithering.
- **Custom Font Injection (`.ttf` / `.otf`):** Inject custom TrueType/OpenType font files from device storage or built-in presets across the entire Zalo UI or chat bubbles only, accessible from Control Center and the chat `Aa` menu.

### Voice DSP & Nuke Loud-Mic
- **Real-Time Voice DSP:** In-process PCM16 `AudioRecord` + `MediaRecorder` AAC pipeline with 3-band EQ, pitch shifter, noise gate, voice morphing (*Woman*, *Man*, *Boy*, *Encrypted Synth*), and hardware NS/AEC/AGC controls.
- **NUKE VOICE (Discord Loud Mic):** 60 Hz DC/rumble HPF, speech-presence boost (2.4 kHz), voice-envelope-gated overdrive grit, and zero-DC brickwall clipping so voice stays loud, punchy, and intelligible while silence remains quiet.

### Chat, Privacy & Limit Unlocks
- **Direct Local Message Editor (Triple-Tap):** Triple-tap any message to edit text, per-message text color, timestamp, and quoted reply in-place on Zalo `26.11.02`, or apply custom text/emoji reactions.
- **Unlimited Pinned Chats & Hidden Features:** Bypasses Zalo `26.11.02` client pin caps (`l6j.e()`, `MAX_ITEM_PIN_PREF`, `pin_setting.maxPin`), community quotas, original HD photo sending, in-chat translate, voice-to-text, AI OCR, and ad/tracking removal.
- **Anti-Recall, Silent Typing, Block Seen & Privacy Shield:** Keep recalled/deleted messages, hide typing/seen status, blur chats on demand with Privacy Shield, and protect sensitive controls with PBKDF2 PIN + Biometric lock (exponential lockout backoff).
- **Encrypted Config & Google Drive Backup Bridge:** PBKDF2 + AES-GCM encrypted configuration export/import and local backup utilities.

---

## Download

Prebuilt standalone 16KB-aligned APKs (`arm64-v8a`, Zalo `26.11.02`) and `SHA256SUMS.txt` are published on the [Releases](https://github.com/CaLeb-Nguy3n/zaloXpose-releases/releases/latest) page.

---

## Building from Source

### Prerequisites
- **JDK 17+**
- **Android SDK** (`compileSdk 36`, `build-tools 36.0.0`, `minSdk 26`)

### Build & Run Unit Tests
```bash
./gradlew assembleDebug testDebugUnitTest
```

The compiled Xposed module APK is written to:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Credits & Attribution
- Original upstream project: **[ElectroHeavenVN/ZaloXposed](https://github.com/ElectroHeavenVN/ZaloXposed)**
- Maintained & extended by **Cale Nguy3n** (`CaLeb-Nguy3n`)
- Powered by [libxposed](https://github.com/libxposed/api), [DexKit](https://github.com/LuckyPray/DexKit), and [ShadowHook](https://github.com/bytedance/android-shadowhook).

---

## License

This project is licensed under the **GNU Affero General Public License v3.0 (AGPL-3.0)** — the same license as the original [ElectroHeavenVN/ZaloXposed](https://github.com/ElectroHeavenVN/ZaloXposed) repository. See [LICENSE](LICENSE) for the full text.

> **Disclaimer:** This project is provided for educational and personal customization purposes only. It is not affiliated with or endorsed by Zalo / VNG Corporation.
