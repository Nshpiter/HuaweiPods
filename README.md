<div align="center">

<img src="docs/public/huaweipods-logo.png" width="120" height="120" alt="HuaweiPods Icon"/>

# HuaweiPods

**让华为耳机接入小米 HyperOS 的系统体验**

[![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://www.android.com/)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS-FF6900?style=flat-square)](https://hyperos.mi.com/)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-6F42C1?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![License](https://img.shields.io/github/license/Nshpiter/HuaweiPods?style=flat-square)](LICENSE)

[下载安装](https://github.com/Nshpiter/HuaweiPods/releases) ·
[使用文档](https://huaweipods.npiter.de/) ·
[赞助支持](docs/sponsor/index.md) ·
[问题反馈](https://github.com/Nshpiter/HuaweiPods/issues) ·
QQ群 `1022359908`

**简体中文** · **[English](README_EN.md)**

</div>

HuaweiPods 是一个面向小米 / Redmi HyperOS 设备的 Xposed 模块，将华为耳机接入系统蓝牙详情页、连接弹窗、超级岛与融合设备中心。

> 下列 22 个型号（含 FreeClip 2 典藏版）共用一个 APK，各型号可用功能见表格。

1.9.6 新增 FreeBuds Neo 基础适配、FreeClip 2 本次连接锁定，以及 FreeClip 2 / FreeBuds Pro 5 摘戴暂停与恢复。见[更新说明](https://github.com/Nshpiter/HuaweiPods/releases/tag/28-1.9.6)。

**L2HC（实验性）**：从 1.9.6 起默认关闭。仅支持小米 HyperOS 4、Android 17、ARM64、4 KB 内存页。请先停用独立 CodecInjector 模块，在 HuaweiPods「关于」右上角的设置中开启「L2HC 编码」并重启手机。普通 L2HC 无需其他 APK。

**高清空间音频（实验性）**：仅提供 HVS 固定声场。需安装[原版 CodecInjector 1.0.7-L2HC-1](https://github.com/LostMyMind/CodecInjectorL2HC/releases/tag/1.0.7-L2HC-1) 提供资源，保持其 LSPosed 模块停用。详见[使用说明](https://github.com/Nshpiter/HuaweiPods/blob/main/docs/guide/getting-started.md)。

## 支持型号

| 型号 | 当前能力 |
| --- | --- |
| HUAWEI FreeBuds Neo | 型号识别、电量、官方配色图片与连接动画；音质优先、双设备连接仅在耳机回读成功后显示，待实机验证 |
| HUAWEI FreeBuds 3 | 电量、降噪开关、9 档降噪空间方向、双击手势与系统界面集成 |
| HUAWEI FreeBuds 4 | 兼容适配：独立识别与官方配色图片、电量、降噪 / 关闭与轻度 / 均衡两档、双击 / 按住、佩戴检测、3 种音效；基于官方配置及 4E 共用协议，待本机型实测，[范围说明](docs/FREEBUDS4_COMPATIBILITY.md) |
| HUAWEI FreeBuds 4E | 电量、降噪 / 关闭与轻度 / 均衡两档降噪、状态回读、左右耳双击与按住、佩戴检测、轻滑音量说明、3 种官方音效和官方配色图片 |
| HUAWEI FreeBuds 5 | 电量、降噪 / 关闭与状态回读、智慧动态 / 轻度 / 均衡三档降噪、佩戴检测、4 种官方音效、高清音质与低时延自动保持；手势设置待补充 |
| HUAWEI FreeBuds 5i | 电量、通透 / 降噪 / 关闭与状态回读、智慧动态 / 轻度 / 均衡 / 深度四档降噪、左右耳双击、佩戴检测、4 种官方音效、高清音质、低时延自动保持与官方配色图片；长按和滑动设置待补充 |
| HUAWEI FreeBuds SE 4 ANC | 电量、通透 / 降噪 / 关闭与状态回读、智慧动态 / 轻度 / 均衡 / 深度四档降噪（智慧动态待实机对照）、防风噪、4 种官方音效、10 段自定义均衡器、低时延自动保持与官方配色图片；手势设置待补充 |
| HUAWEI FreeBuds 6i | 电量、通透 / 降噪 / 关闭与状态回读、4 档降噪、通透人声模式、双击 / 三击手势、4 种官方音效、10 段自定义均衡器、音质优先、双设备连接、当前蓝牙编码、低时延设置保存与重连自动应用、融合设备中心同步与专属图片 |
| HUAWEI FreeBuds 6 | 电量与官方配色图片、降噪 / 关闭及 3 档降噪回读、部分音效、自适应音量、佩戴检测、掉落提醒、盒提示音、低时延回读与重连自动应用；[协议与测试范围](docs/FREEBUDS6_ADAPTATION.md) |
| HUAWEI FreeBuds Pro 3 | 电量、三态控制与状态回读、4 档降噪、通透人声模式、长按 / 捏合 / 滑动手势与低时延自动保持 |
| HUAWEI FreeBuds Pro 2 | 电量与官方配色图片、三态控制与回读、4 档降噪、人声通透、6 种音效与 10 段均衡器、长按 / 捏合 / 滑动、佩戴检测、高清音质、双设备连接、低时延自动保持；[适配范围与验证情况](docs/FREEBUDS_PRO2_ADAPTATION.md) |
| HUAWEI FreeBuds Pro 4 | 电量、降噪 / 关闭两态控制；暂不支持降噪状态回读与手势设置 |
| HUAWEI FreeBuds Pro 5 | 电量、三态回读、4 档降噪、通透 / 透传人声 / 智慧动态透传、三击 / 按捏 / 轻滑音量、佩戴检测、自适应音量、头动与语音控制、空间音频、9 种悦彰 / 场景 / AI 音效、10 段自定义均衡器、高清音质、低时延自动保持、双设备连接、开盒提示音与耳塞材质 |
| HUAWEI FreeBuds 7 | 电量与官方图片、三态回读与 3 档降噪、空间音频、双击/三击/捏合/滑动设置、佩戴检测、8 种音效与 10 段均衡器、高清音质、低时延及部分智慧设置、原生设置页与融合设备中心控制；[实机验证范围](docs/FREEBUDS7_ADAPTATION.md) |
| HUAWEI FreeBuds 7i | 电量、通透 / 降噪 / 关闭与状态回读、4 档降噪、双击 / 三击 / 长按 / 滑动音量、佩戴检测、头动控制、空间音频、4 种官方音效、10 段自定义均衡器、高清音质、低时延自动保持、双设备列表管理与官方配色图片 |
| HUAWEI FreeClip | 左右耳与充电盒电量；不提供传统主动降噪 |
| HUAWEI FreeClip 2 | 电量、双击 / 三击 / 滑动手势、空间音频、4 种官方音效、已保存的自定义音效、点头 / 摇头来电动作设置、嘈杂环境大音量、左右耳响铃查找、低时延自动保持及部分佩戴和音频设置；不支持传统主动降噪 |
| HUAWEI FreeClip 2 典藏版 | 独立产品身份与官方配色图片，复用 FreeClip 2 电量、手势、空间音频、音效及已接入设置，新增头动动作与大音量状态回读；[协议与测试范围](docs/FREECLIP2_COLLECTOR_ADAPTATION.md) |
| HUAWEI FreeArc | 左右耳与充电盒电量、双击 / 三击 / 按住 / 滑动手势、5 种官方音效、10 段自定义均衡器与官方配色图片；不支持传统主动降噪 |
| 华为智能眼镜（第一代） | 左右镜腿电量与系统界面集成；不提供主动降噪 |
| HUAWEI Eyewear 2 | 左右镜腿电量、双击 / 滑动手势与低时延自动保持；不提供主动降噪 |
| HUAWEI Eyewear 3 | 协议型号识别、左右镜腿电量、系统眼镜分类与官方配色图片；不提供主动降噪 |

表格仅列出当前已接入的能力；未列出的官方功能不代表已经支持，具体表现还会受到耳机固件和 HyperOS 系统组件版本影响。

需要适配其他华为耳机，可加入 QQ 群 `1022359908` 参与测试与协议采集。

## 主要功能

- 在系统蓝牙详情页显示电量及机型支持的控制项
- 接入 HyperOS 连接弹窗和超级岛
- 设置可开启“开盖底部弹窗”，默认关闭；设备连接时显示图片与电量，约 6 秒后自动收起，也可手动关闭
- 按机型与配色缓存官方连接动画；兼容普通和透明视频，资源未就绪时显示静态图，自定义主图优先
- FreeBuds 6i 和 FreeClip 2 可在融合设备中心直接选择已保存的自定义音效
- 可分别控制锁屏耳机通知与超级岛通知
- 通知可打开模块弹窗、系统设置或华为智慧音频；模块弹窗可直接切换低时延
- 耳机通知与超级岛优先显示系统蓝牙设置中的设备名称，连接期间改名会同步更新；机型识别仍使用原始信息与地址绑定
- 设置可开启“电量超级岛常驻”，默认关闭；连接期间随电量更新，断开后清除。系统样式需同时开启耳机常驻通知，并由 ROM 支持超级岛
- 接入融合设备中心，并支持已配对设备间流转；已验证的旧版宿主可复用“查找耳机”卡片快速切换低时延
- 显示左右耳、充电盒或眼镜左右镜腿电量
- 按机型提供主动降噪、通透模式、降噪等级和手势设置
- 直接从蓝牙协议读取现代型号的精确资源身份，并从华为官方 CDN 校验、缓存对应机型与配色图片
- 耳机名称被修改或无法自动识别时，可按蓝牙地址手动选择型号
- 误选型号后，可在“耳机 → 设备列表 → 机型编辑 → 恢复自动识别”中移除映射，保留蓝牙配对与连接；非华为设备将退出模块控制
- 首次启动提供设置引导，并可在应用内检查 GitHub 更新
- 独立的关于页面集中展示版本、更新、反馈与社区入口，完整设置收进右上角入口
- 覆盖安装新版本后提示重启作用域，无需直接重启手机

## 使用要求

- 小米或 Redmi 设备
- HyperOS，Android 14 及以上（Android 14 / HyperOS 2 兼容从 1.9.1 起提供）
- LSPosed API 102 及以上（协议采集 Debug 版使用 API 101）
- 表中任一已集成型号

## 快速开始

1. 从 [GitHub Releases](https://github.com/Nshpiter/HuaweiPods/releases) 下载并安装 APK；首次打开可按引导检查 LSPosed 与核心作用域。
2. 在 LSPosed 中启用 HuaweiPods。
3. 勾选以下作用域：

   - `com.android.bluetooth`
   - `com.android.settings`
   - `com.milink.service`
   - `com.xiaomi.bluetooth`

4. 在 HuaweiPods 内重启相关作用域，或重启手机。
5. 连接设备后，即可在 HuaweiPods、蓝牙详情页、超级岛或融合设备中心查看已接入能力。现代型号会直接读取设备标识；改名设备或旧协议型号识别失败时，再在 HuaweiPods 中选择一次真实型号。

需要同步 FreeClip 2 空间音频或自定义音效时，可在 LSPosed 中手动勾选华为智慧音频（`com.huawei.smartaudio`），再重新打开智慧音频。HuaweiPods 的“重启作用域”默认不勾选它。

正式版直接从华为官方 CDN 获取图片。现代型号由蓝牙协议确认机型与配色，旧协议型号可在图片设置中检索并确认官方配色。下载失败时使用已有缓存或内置图。

融合设备中心低时延卡片只在已验证的旧版宿主中启用，并可在 HuaweiPods 设置中关闭；HyperOS 4 请从模块弹窗或详情页操作。1.8.3 修复了 FreeBuds 6i 等机型在弹窗内写入成功后设置未保存、再次打开又显示关闭的问题。现有协议没有可靠的低时延状态回读，界面显示最近一次成功写入且会在重连时恢复的设置，不代表耳机主动上报的实时状态；耳机端效果仍需实机验证。

更完整的安装说明见 [快速开始](docs/guide/getting-started.md)。

1.9.1 将模块低时延操作交给蓝牙进程统一处理，避免重复建立连接，并防止旧的自动开启覆盖手动关闭；同时过滤旧版融合中心退出详情时误发的关闭请求。此前自动保持被关闭的用户，请更新后手动开启一次低时延。典藏版连续重连修复仍待群友实机复测，不能把命令写出成功视为耳机状态确认。

## 适配新型号

未支持型号需要先采集华为智慧音频（`com.huawei.smartaudio`）与耳机之间的真实通信数据。通用协议采集版按设备、噪声与音量、手势、音质、连接和充电盒等类别引导单变量操作；只负责记录，不代表该型号已经适配。

请勿直接公开包含设备地址、账号或其他个人信息的原始采集文件。提交前请检查并脱敏，完整流程见 [华为耳机协议采集指南](docs/DEBUG_CAPTURE_GUIDE.md)。

建议优先加入 QQ 群 `1022359908` 参与对应型号测试交流；可复现问题也可提交至 [GitHub Issues](https://github.com/Nshpiter/HuaweiPods/issues)。

## 构建

```bash
# 仅构建 Java / Kotlin 部分（不含 L2HC）
./gradlew :app:assembleRelease

# 协议采集与调试版（LSPosed API 101，包含采集界面）
./gradlew :app:assembleDebug
```

包含 L2HC 的正式版构建见 [构建说明](https://github.com/Nshpiter/HuaweiPods/tree/main/tools/l2hc)。正式版使用 LSPosed API 102。已加载 L2HC 的蓝牙和设置进程需要重启才能更新，其他作用域保留热重载入口。`debug` 使用 API 101，包含智慧音频协议采集功能，与正式版使用相同应用 ID。

## 致谢

- [CodecInjectorL2HC](https://github.com/LostMyMind/CodecInjectorL2HC) 与 [l2hc-android-cleanroom](https://github.com/LostMyMind/l2hc-android-cleanroom)（[L2HC 版源码与构建说明](https://github.com/Nshpiter/HuaweiPods/tree/main/tools/l2hc)）
- [@gjwjy](https://github.com/gjwjy) 贡献开盖底部弹窗（[PR #18](https://github.com/Nshpiter/HuaweiPods/pull/18)）
- [OppoPods](https://github.com/1812z/OppoPods) by 1812z（HuaweiPods 初始适配来源）
- [OppoPods](https://github.com/Leaf-lsgtky/OppoPods) by Leaf-lsgtky（上游原始项目）
- [HyperPods](https://github.com/Art-Chen/HyperPods) by Art_Chen（HyperOS 耳机接入参考）
- [OpenFreebuds](https://github.com/melianmiko/OpenFreebuds) by melianmiko（华为耳机协议参考）
- [HyperIsland](https://github.com/1812z/HyperIsland) by 1812z（关于页、更新与首次引导交互参考）
- [HyperLight](https://github.com/KiminonawaResa/HyperLight) by KiminonawaResa（HyperOS 材质层次与动效参考）
- [Miuix](https://github.com/compose-miuix-ui/miuix) by YuKongA（HyperOS 风格 Compose 界面组件）

## 许可证

本项目基于 [GPL-3.0](LICENSE) 开源。

## Star History

[![Star History Chart](https://api.star-history.com/svg?repos=Nshpiter/HuaweiPods&type=Date)](https://star-history.com/#Nshpiter/HuaweiPods&Date)
