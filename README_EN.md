<div align="center">

<img src="docs/public/huaweipods-logo.png" width="120" height="120" style="border-radius: 24px;" alt="HuaweiPods Icon"/>

# HuaweiPods

**Huawei audio device integration for Xiaomi HyperOS**

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS-orange?style=flat-square)](https://hyperos.mi.com)

**English** | **[Simplified Chinese](README.md)**

[Documentation](https://huaweipods.npiter.de/) · [Support the project](docs/sponsor/index.md) · [Report an issue](https://github.com/Nshpiter/HuaweiPods/issues)

</div>

HuaweiPods is an Xposed module for Xiaomi HyperOS. It integrates supported Huawei audio devices with the system headset popup, Super Island, Fusion Device Center, and Bluetooth detail page.

The 22 models below, including FreeClip 2 Collector Edition, use the same APK. Available features vary by model.

Version 1.9.6 adds initial FreeBuds Neo support, connection locking for FreeClip 2, and wear-based pause and resume for FreeClip 2 and FreeBuds Pro 5. See the [release notes](https://github.com/Nshpiter/HuaweiPods/releases/tag/28-1.9.6) (Chinese).

**Experimental L2HC** is off by default starting with 1.9.6. It requires Xiaomi HyperOS 4, Android 17, ARM64 and 4 KB memory pages. Disable the standalone CodecInjector module, enable L2HC in HuaweiPods settings (top right of About), then reboot. Basic L2HC needs no other APK.

**Experimental HD spatial audio** provides a fixed HVS sound field during L2HC playback. It requires the [original CodecInjector 1.0.7-L2HC-1 APK](https://github.com/LostMyMind/CodecInjectorL2HC/releases/tag/1.0.7-L2HC-1) for its resources. Leave its LSPosed module disabled.

## Supported models

| Model | Integrated capabilities |
| --- | --- |
| HUAWEI FreeBuds Neo | Model detection, battery, official images and connection animations. Quality priority and dual-device controls appear only after successful readback. Device verification pending. |
| HUAWEI FreeBuds 3 | Battery, ANC on/off, nine-position spatial ANC dial, double-tap gestures, and system UI integration |
| HUAWEI FreeBuds 4 | Preliminary compatibility: separate identity and official color images, battery, ANC/off with Light/Balanced levels, double-tap/hold, wear detection and three sound presets; based on official configuration and shared 4E protocols, pending device testing ([scope](docs/FREEBUDS4_COMPATIBILITY.md), Chinese) |
| HUAWEI FreeBuds 4E | Battery, ANC/off with Light/Balanced levels and readback, left/right double-tap and press-and-hold, wear detection, fixed swipe-volume guidance, three official sound presets, and official color images |
| HUAWEI FreeBuds 5 | Battery, ANC/off readback, Smart/Light/Balanced ANC levels, wear detection, four official sound presets, high-quality audio and low-latency auto-apply; gesture settings remain pending |
| HUAWEI FreeBuds 5i | Battery, transparency/ANC/off readback, Smart/Light/Balanced/Deep ANC levels, left/right double-tap, wear detection, four official sound presets, high-quality audio, low-latency auto-apply, and official color images; long-press and swipe settings remain pending |
| HUAWEI FreeBuds SE 4 ANC | Battery, transparency/ANC/off readback, Smart/Light/Balanced/Deep ANC levels (Smart requires device comparison), wind-noise reduction, four official sound presets, a 10-band custom EQ, low-latency auto-apply, and official color images; gesture settings remain pending |
| HUAWEI FreeBuds 6i | Battery, transparency/ANC/off readback, four ANC levels, voice transparency, double/triple-tap gestures, four official sound presets, a 10-band custom EQ, audio quality priority, dual-device connection, current Bluetooth codec, saved low-latency preference with reconnect auto-apply, Fusion Device Center synchronization, and dedicated images |
| HUAWEI FreeBuds 6 | Battery and official color images, ANC/off with three ANC levels and readback, selected sound presets, adaptive volume, wear detection, drop reminder, case sounds, low-latency readback and reconnect auto-apply; [protocol and validation scope](docs/FREEBUDS6_ADAPTATION.md) (Chinese) |
| HUAWEI FreeBuds Pro 3 | Battery, three-mode control and readback, four ANC levels, voice transparency, long-press/pinch/swipe gestures, and low-latency auto-apply |
| HUAWEI FreeBuds Pro 2 | Battery and official color images, three-mode control/readback, four ANC levels, enhanced voices, six sound presets and 10-band EQ, hold/pinch/swipe gestures, wear detection, high-quality audio, dual connection, and low-latency auto-apply; [scope and verification](docs/FREEBUDS_PRO2_ADAPTATION.md) (Chinese) |
| HUAWEI FreeBuds Pro 4 | Battery and ANC/off; no verified ANC state readback or gesture settings |
| HUAWEI FreeBuds Pro 5 | Battery, three-mode readback, four ANC levels, standard/voice/adaptive transparency, triple-tap/pinch/swipe-volume gestures, wear detection, adaptive volume, head-motion and voice controls, spatial audio, nine Yuezhang/scene/AI sound presets, a 10-band custom EQ, high-quality audio, low-latency auto-apply, dual-device connection, case-open sound, and ear-tip material |
| HUAWEI FreeBuds 7 | Battery and official images, three ANC levels with readback, spatial audio, double/triple-tap, pinch and swipe settings, wear detection, eight sound effects, a 10-band EQ, high-quality audio, low latency, and selected smart settings; native Settings and fusion-center controls ([validation scope](docs/FREEBUDS7_ADAPTATION.md), Chinese) |
| HUAWEI FreeBuds 7i | Battery, transparency/ANC/off readback, four ANC levels, double/triple-tap, long-press and swipe-volume gestures, wear detection, head-motion control, spatial audio, four sound presets, a 10-band custom EQ, high-quality audio, low-latency auto-apply, dual-device list management, and official color images |
| HUAWEI FreeClip | Left/right/case battery; no traditional ANC |
| HUAWEI FreeClip 2 | Battery, double/triple-tap and swipe gestures, spatial audio, four official sound presets, saved custom presets, separate nod/shake call actions, noisy-environment volume boost, find earbuds by sound, low-latency auto-apply, and selected wearing/audio settings; no traditional ANC |
| HUAWEI FreeClip 2 Collector Edition | Separate product identity and official color images, sharing the integrated FreeClip 2 controls, with head-action and volume-boost readback; [protocol and validation scope](docs/FREECLIP2_COLLECTOR_ADAPTATION.md) (Chinese) |
| HUAWEI FreeArc | Left/right/case battery, double/triple-tap, press-and-hold and swipe gestures, five official sound presets, a 10-band custom EQ, and official color images; no traditional ANC |
| HUAWEI Eyewear (1st generation) | Left/right temple battery and system UI integration; no ANC |
| HUAWEI Eyewear 2 | Left/right temple battery, double-tap/swipe gestures, and low-latency auto-apply; no ANC |
| HUAWEI Eyewear 3 | Protocol-model identification, left/right temple battery, system eyewear classification, and official color images; no ANC |

The table lists currently integrated capabilities. Unlisted official features should not be assumed to work, and behavior can vary by earbud firmware, HyperOS version, and system component version.

## Features

- **Battery display** for earbuds, charging cases, or the left/right temples of supported eyewear.
- **Model-aware controls** for ANC, transparency, ANC levels, and gestures where verified protocol data is available.
- **ANC dial** for FreeBuds 3 spatial noise cancellation adjustment only.
- **System Bluetooth detail page** integration for battery and controls supported by the selected model.
- **Super Island / popup** status display and quick ANC controls.
- An optional bottom connection popup shows the device image and battery levels. It is off by default and dismisses automatically after about six seconds or manually.
- Official connection animations are cached by model and color. Both standard and transparent videos are supported. Static images are used when animations are unavailable; custom main images take priority.
- Select saved custom EQ presets directly in Fusion Device Center on FreeBuds 6i and FreeClip 2.
- Independent switches for lock-screen headset notifications and all Super Island notifications.
- Notification taps can open the module popup, system settings, or Huawei Smart Audio; verified models can toggle low latency in the popup.
- Notifications and Super Island prefer the name saved in system Bluetooth settings and update when renamed while connected. Model identification still uses the original device information and address binding.
- An optional persistent battery island is off by default, updates with battery reports, and is removed on disconnect. System style also requires the persistent headset notification and ROM support for Super Island.
- **Fusion Device Center** headset display and transfer between paired devices, with an optional low-latency quick card on verified legacy hosts.
- **Manual model binding** by Bluetooth address when a device has been renamed or cannot be identified automatically.
- **Restore automatic detection** from Earphones → device list → edit model to remove an incorrect mapping without losing the Bluetooth pairing or connection. Non-Huawei devices stop using module controls.
- **First-run setup guide** and in-app GitHub release checks.
- **Standalone About page** for version details, updates, feedback, and community access, with full settings available from its top-right action.
- **Post-update scope restart prompt** after installing a newer APK.
- **Official model images** downloaded from Huawei's CDN after modern devices report an exact model and color identity over Bluetooth; manual and built-in images remain available as fallbacks.

## Requirements

- Xiaomi / Redmi device running HyperOS.
- Android 14+ (Android 14 / HyperOS 2 compatibility is available starting with 1.9.1).
- LSPosed API version >= 102 (the protocol-capture Debug build uses API 101).
- A paired device listed in the support table above.

## Usage

1. Install the HuaweiPods APK and follow the first-run guide to check LSPosed and the core scopes.
2. Enable the module in LSPosed.
3. Select the recommended scopes:
   - `com.android.bluetooth`
   - `com.android.settings`
   - `com.milink.service`
   - `com.xiaomi.bluetooth`
4. Reboot the phone, or restart the scoped apps from HuaweiPods.
5. Connect a supported device and view its integrated capabilities in HuaweiPods, Super Island, Fusion Device Center, or the system Bluetooth detail page. Modern models are identified from their protocol identity; if a renamed or legacy device is not identified, select its actual model once in HuaweiPods.

For FreeClip 2 spatial audio or custom EQ sync, manually select HUAWEI Audio Connect (`com.huawei.smartaudio`) in LSPosed and reopen it. HuaweiPods leaves this app unchecked by default in the restart dialog.

The release build downloads images directly from Huawei's CDN. Modern models report their model and color over Bluetooth. For older models, select the official color in image settings. If a download fails, HuaweiPods uses a cached or bundled image.

The Fusion Device Center low-latency card is enabled only on verified legacy hosts and can be disabled in HuaweiPods settings; on HyperOS 4, use the module popup or detail page instead. Version 1.8.3 fixes a popup issue where a successful FreeBuds 6i low-latency write was not saved and the switch appeared off when reopened. Because the protocol has no reliable readback for this setting, the UI shows the last successful write that will be reapplied after reconnection rather than a live device-reported state. The effect on the earbuds still needs device testing.

For model-specific retesting and protocol capture, join QQ group `1022359908`.

Version 1.9.1 routes module low-latency writes through the Bluetooth host to avoid duplicate connections, prevents queued auto-enable operations from overriding manual changes, and filters unintended disable requests when leaving legacy Fusion details. If auto-apply was previously turned off by this issue, enable low latency once after updating. The Collector Edition reconnect fix still awaits device retesting; a successful write is not device-state confirmation.

## Development Notes

Internal package names, broadcast actions, configuration names, and the public app identity are unified as HuaweiPods.

## Credits

- [CodecInjectorL2HC](https://github.com/LostMyMind/CodecInjectorL2HC) and [l2hc-android-cleanroom](https://github.com/LostMyMind/l2hc-android-cleanroom) ([L2HC sources and build instructions](https://github.com/Nshpiter/HuaweiPods/tree/main/tools/l2hc)).
- [@gjwjy](https://github.com/gjwjy) contributed the bottom connection popup ([PR #18](https://github.com/Nshpiter/HuaweiPods/pull/18)).
- [OppoPods](https://github.com/1812z/OppoPods) by 1812z — the initial adaptation source for HuaweiPods.
- [OppoPods](https://github.com/Leaf-lsgtky/OppoPods) by Leaf-lsgtky — the original upstream OppoPods project.
- [HyperPods](https://github.com/Art-Chen/HyperPods) by Art_Chen — original HyperOS headset integration ideas.
- [OpenFreebuds](https://github.com/melianmiko/OpenFreebuds) by melianmiko — Huawei earphone protocol reference.
- [HyperIsland](https://github.com/1812z/HyperIsland) by 1812z — interaction reference for the About page, update checks, and onboarding.
- [HyperLight](https://github.com/KiminonawaResa/HyperLight) by KiminonawaResa — HyperOS material hierarchy and motion reference.
- [Miuix](https://github.com/compose-miuix-ui/miuix) by YuKongA — HyperOS-style Compose UI components.

## License

[GPL-3.0](LICENSE)

## Star History

[![Star History Chart](https://api.star-history.com/svg?repos=Nshpiter/HuaweiPods&type=Date)](https://star-history.com/#Nshpiter/HuaweiPods&Date)
