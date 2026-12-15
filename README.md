# 西克穆文件夹音乐播放器（SicMu Player — 浩科社区优化版）

> **当前正式版本**：`v2.4-haoke.1`（`versionCode = 20401`，Android 通用架构 `universal`）
> **官方详情与安装包下载入口**：[https://www.haoke.org/software/6434af9c49df5e34](https://www.haoke.org/software/6434af9c49df5e34)
> **上游原项目**：Mathieu Souchaud / [souch/SMP](https://gitlab.com/souch/SMP)（基线 `v2.4` / `1a3bd1a`）
> **开源许可证**：`GNU GPL-3.0-or-later`（详见 [LICENSE](LICENSE)）

---

## 简介（中文）

**西克穆文件夹音乐播放器（SicMu Player 浩科社区优化版）** 基于开源项目 [SicMu Player (souch/SMP)](https://gitlab.com/souch/SMP) 深度打磨，专为习惯以真实文件夹目录和文件名管理本地无损音乐、有声书与播客的用户打造。

### `v2.4-haoke.1` 核心改动与新增能力

1. **风格 D「精密工业硬件风」全界面重构与同风格自适应图标**
   - 借鉴 Braun / Teenage Engineering 工业美学：哑光冷铝灰底面、精密刻度标尺进度条（`IndustrialSeekBar`）、信号橙滑块与 LED 状态点、连续无截断工程目录树引导线（`TreeBranchLayout`）、浮雕陶瓷播放高亮卡片、2×5 机械键帽快捷工具抽屉、底部 5 键实体键帽播放控制栏及完整 Android 15+/17 全面屏避让；
   - 默认启用「精密工业硬件（默认）」主题，同时保留暗红黑胶、深邃暗夜、纯净浅白、跟随系统共 5 套主题切换；
   - 全新重绘全密度自适应图标，匹配圆角矩形、圆形与系统灵动岛裁切，零切边、无白框。
2. **10 项实用本地播放能力补全**
   - **文件夹置顶 / 收藏 + 5 种曲目排序**（默认、最新修改、文件名自然序、专辑曲号、时长优先）；
   - **离线 `.lrc` 与内嵌歌词**：支持 UTF-8 / GB18030 / GBK 自动识别、同步高亮与点击歌词跳转；
   - **待播队列 & M3U8 歌单导入/导出**：支持“下一首播放”“加入队列”“整文件夹入队”与 SAF 歌单读写；
   - **分文件夹独立记忆播放进度**：有声书与播客目录各自独立保存断点；
   - **定时停止（12 秒平滑淡出）**：15/30/45/60 分钟、播完本曲/本夹，顶部仪表实时显示倒计时；
   - **内置 5 段均衡器 + 低音增强**：提供原声直出、人声清晰、深夜低音、流行摇滚、原声民谣、自定义及系统音效入口；
   - **4×1 极简条 / 4×2 封面目录双桌面小组件**（同步风格 D 陶瓷硬件风格）；
   - **最近添加 / 最近播放**快速切换视图；
   - **自动续播与硬件控制**：支持打开自动续播、耳机/蓝牙连接自动续播、前台长按音量键切歌；
   - **分享与本地重命名**：一键分享音频文件或安全重命名并刷新媒体库。
3. **现代 Android 兼容、双语与安全更新通知**
   - 完整原生简体中文 / 英文双语界面（严格按系统首选第一语言决定，不混语）；
   - 适配 Android 13–17 `READ_MEDIA_AUDIO` / `POST_NOTIFICATIONS` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK`，按需申请所有文件访问权限；
   - 修复后台恢复备份 Toast 线程崩溃、长文件名裁切与异步封面串图问题；
   - 接入浩科工具站 Android v1 **Ed25519 签名版本更新通知**（仅只读访问 `https://haoke.org/api/client-updates/v1/souch.smp.haoke/stable`，禁用重定向、无追踪上报、严格验签与防回滚，点击由外部浏览器打开对应版本页）。

### 正式产物校验信息（`v2.4-haoke.1`）

- **包名（applicationId）**：`souch.smp.haoke`（社区独立包名，可与上游版共存）
- **安装包大小**：`3,970,141` 字节（约 `3.79 MB`，`minSdk 14` / `targetSdk 35`，全架构 `universal`）
- **APK SHA-256**：`23b97febdffe6585a60ee1ec61017e54551d93f516357f157244a8581e7d4b3c`
- **正式签名证书 SHA-256**：`56ea9a2a0064de4b7c897eb33000ae6f57722b08dce206bd3e89a47c2932d48a`（RSA-4096，`v1 + v2` 签名校验通过）
- **验证摘要**：28 / 28 JVM 单元测试通过（含 `HaokeUpdateClientTest` 真实线上签名向量与防回滚测试、`LyricsParserTest`、`AppLocaleHelperTest` 等）；一加 `PKG110`（Android 17 / API 37）真机实测冷启动 `357ms`、零崩溃。

---

## Overview (English)

**SicMu Player — Haoke Community Edition** is a community-enhanced Android local folder music player forked from [Mathieu Souchaud's SicMu Player (souch/SMP)](https://gitlab.com/souch/SMP) (`v2.4`), licensed under **GNU GPL-3.0-or-later**.

- **Official Download & Release Page**: [https://www.haoke.org/software/6434af9c49df5e34](https://www.haoke.org/software/6434af9c49df5e34)
- **What's New in `v2.4-haoke.1`**:
  - **Style D Industrial Hardware UI & Matching Adaptive Icon**: Braun / Teenage-inspired tactile light hardware aesthetic (`IndustrialSeekBar`, `TreeBranchLayout`, `MiniStarsView`, 4-segment hardware tabs, 2×5 ceramic keycap quick-tools drawer, 5-key mechanical playback deck, matching 4×1 & 4×2 home widgets, plus 4 classic themes retained).
  - **10 Local-First Audio Features**: Pinned folders & 5 track sort orders, offline `.lrc` & embedded synced lyrics with tap-to-seek, play queue & M3U8 import/export, per-folder playback resume checkpoints, 12s fade-out sleep timer, built-in 5-band equalizer + bass boost, 4×1 / 4×2 widgets, Recently Added / Recently Played tabs, auto-play on open / headset connect & volume-key long-press skip, share & rename audio files.
  - **Modern Android & Strict Bilingual Support**: Android 4.0–17 compatibility (`minSdk 14`, `targetSdk 35`), scoped media permissions (`READ_MEDIA_AUDIO`), full Simplified Chinese / English parity resolved strictly from the primary system locale.
  - **Signed Update Notifications**: Pure-Java RFC 8032 Ed25519 verified update notifications (`souch.smp.update`) reading only `https://haoke.org/api/client-updates/v1/souch.smp.haoke/stable` (strict TLS, no redirects, no telemetry, fail-closed anti-rollback).

---

## 从源码构建 / Build from Source

Requires JDK 21 and Android SDK (Compile SDK 35, Build Tools 35.0.0):

```bash
# Run JVM unit tests (28 tests)
./gradlew testFreeReleaseUnitTest --no-daemon

# Build release APK (unsigned unless HAOKE_KEYSTORE_PATH / HAOKE_KEY_ALIAS / HAOKE_STORE_PASS / HAOKE_KEY_PASS env vars are provided)
./gradlew assembleFreeRelease --no-daemon
```

## 隐私与权限说明 / Privacy

核心音乐播放、目录浏览、歌词解析、均衡器与队列管理全部在本地离线运行。唯一新增的 `android.permission.INTERNET` 权限仅用于只读访问 `https://haoke.org/api/client-updates/v1/souch.smp.haoke/stable` 以验证 Ed25519 签名版本通知，不收集个人数据、不含广告与统计追踪。

## 致谢与许可 / Credits & License

- Original Author: **Mathieu Souchaud** ([https://gitlab.com/souch/SMP](https://gitlab.com/souch/SMP))
- Community Optimization: **Haoke Community Optimization** ([https://www.haoke.org](https://www.haoke.org))
- License: **GNU General Public License v3.0 or later** — see [LICENSE](LICENSE).
