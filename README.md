# FlymeForAll

**把魅族 Co Pad 原厂 FlymeLink 完整车机互联生态，移植到任意 Root 安卓平板（已实测小米平板 5 + 领克 Z10）。**

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-11%20~%2014%20(arm64)-brightgreen.svg)]()
[![Root](https://img.shields.io/badge/Root-Magisk%20%7C%20KernelSU%20%7C%20APatch-orange.svg)]()

> **100% Systemless（无系统分区修改）**：不改动 `/system`、`/vendor` 或任何系统原厂 App，通过按应用作用域伪装保留平板原厂相机、指纹、HAL 与日常体验。

---

## ✨ 已实测完整功能

| 模块 | 状态 | 说明 |
|---|---|---|
| **无感自动互联** | ✅ 已实测 | BLE 广播发现 + Wi-Fi P2P + RunAsOne 自动重连，上车无感秒连 |
| **车机 APP 投影 & 触摸反控** | ✅ 已实测 | 受信任虚拟副屏投射平板 App 到车机屏幕，车机大屏直接触摸反控 + 声音流转 |
| **后排关怀 & 实时画面** | ✅ 已实测 | 车机查看后排摄像头画面，不破坏平板原厂 MIUI/原生相机 |
| **原厂 3D 车控（OctoNanny）** | ✅ 已实测 | 空调温度/风速/自动/同步、前排/后排座椅通风/加热/按摩、氛围灯、阅读灯、车机音量 |
| **Co Pad 官方卡片桌面** | ✅ 已实测 | 独立全屏 `CoPadDeckActivity`，实时同步车机导航、音乐封面/进度/切歌、座椅、空调 |
| **桌面小组件（适配 MIUI / HyperOS）** | ✅ 已实测 | 提供 **4 张原生 `2×2` 独立卡片** + **1 张 `4×2` 四合一宫格**，支持日夜双模式与点按直控 |

### 实机效果（小米平板 5 · MIUI 14 / HyperOS 桌面）

| 原厂比例 `2×2` 独立四卡 | 紧凑 `4×2` 四合一宫格（无裁切宽幅底图） |
|---|---|
| ![2x2 Widgets](docs/images/widgets_2x2.png) | ![4x2 Quad Widget](docs/images/widgets_4x2.png) |

---

## 🏗 架构总览

```mermaid
flowchart LR
    Car["领克 / FlymeAuto 车机<br/>(如 领克 Z10)"] <-->|"BLE + Wi-Fi P2P + RunAsOne"| Core["Magisk Systemless 协议栈<br/>StarryNet · LinkUnion · AutoCast<br/>LauncherFlow · VirtualDevice · OctoNanny"]
    LSP["FlymeLinkCompat<br/>(LSPosed 模块)"] -.->|"按应用伪装 Co Pad 机型<br/>放行统一签名权限 & 协议修补"| Core
    Core <-->|"AIDL / 广播桥接<br/>DeckBridge"| Deck["CoPadDeck<br/>独立卡片桌面"]
    Core <-->|"NannyClient + EcoStateStore"| Keeper["FlymeLinkKeeper<br/>车控总控 + 5 张桌面小组件"]
    Deck <-->|"实时地图/音乐同步 & 切歌指令"| Keeper
```

### 仓库目录结构

- `compat_module/` — **`FlymeLinkCompat`**（LSPosed 兼容模块，含 `PermHook.java` 与自动作用域配置）
- `keeper_app/` — **`FlymeLinkKeeper`**（领克车控总控 App、`NannyClient`、`EcoStateStore`、5 个 Co Pad 桌面小组件源码及日夜/宽幅资源）
- `copad_deck/` — **`CoPadDeck`**（独立 Co Pad 卡片桌面 `CoPadDeckActivity` 与 `DeckBridge` 实时桥接层）
- `flyme_shim/` — Flyme 框架兼容层存根（`BuildExt`、`WindowManagerExt`、`AccessControlManager` 等）
- `magisk_module/` — 通用 Magisk / KernelSU / APatch 模块配置（`customize.sh`、`service.sh`、`post-fs-data.sh`、权限白名单）
- `scripts/` — **一键部署脚本**（macOS / Linux / Windows PowerShell）与从源码一键构建脚本

---

## 📋 环境要求

1. **平板设备**：arm64-v8a 安卓平板，**Android 11 ~ 14**（已实测小米平板 5 `nabu` Android 13 / MIUI `V816.0.3.0`）。
2. **Root 与框架**：
   - **Magisk v25+** / **KernelSU** / **APatch**（任选其一）
   - 开启 **Zygisk**（或 Zygisk Next / ReZygisk）
   - 安装 **LSPosed**（推荐 JingMatrix LSPosed v1.9.2+ / v1.10+）
3. **车机端**：支持魅族 Co Pad / FlymeLink 的领克或 FlymeAuto 车机（**车机端无需任何修改**）。

---

## 🚀 一键部署指南（任选一种）

完整开箱即用安装包发布在本仓库的 **[Releases](../../releases)** 页面：
- `FlymeForAll-Magisk-v1.0.0.zip`（完整 Systemless 模块，含全部协议栈、补丁版 `FlymeLauncher`、`FlymeLinkKeeper` 与权限配置）
- `FlymeLinkCompat-v7.apk`（LSPosed 兼容模块）

### 方式一：电脑一键脚本部署（最推荐，自动防坑）

#### macOS / Linux
```bash
git clone https://github.com/Elliotwu-7/FlymeForAll.git
cd FlymeForAll
./scripts/install.sh
```
> 若连接了多台 ADB 设备，可指定序列号：`./scripts/install.sh -s <设备序列号>`  
> 若已手动下载 Release 文件到本地目录 `./dist`，可运行：`./scripts/install.sh --local ./dist`

#### Windows (PowerShell)
```powershell
git clone https://github.com/Elliotwu-7/FlymeForAll.git
cd FlymeForAll
.\scripts\install.ps1
```

脚本会自动完成：
1. 检查平板架构、Android 版本与 Root 权限；
2. 自动拉取 Release 完整包并调用 `magisk` / `ksud` / `apd` 静默刷入模块；
3. 自动使用 **`pm install -r -g`（非增量模式）** 安装 `FlymeLinkCompat`，避免 Android IncrementalFS 导致开机早期 `system_server` Hook 加载失败；
4. 自动清理 `package_cache` 与 `dalvik-cache` 残留。

### 方式二：无需电脑，平板本机 3 步安装

1. 在平板上从 **[Releases](../../releases)** 下载 `FlymeForAll-Magisk-v1.0.0.zip` 和 `FlymeLinkCompat-v7.apk`。
2. 打开 **Magisk / KernelSU / APatch** → 模块 → 从本地安装 → 刷入 `FlymeForAll-Magisk-v1.0.0.zip`（**先不要重启**）。
3. 普通安装 `FlymeLinkCompat-v7.apk` → 打开 **LSPosed 管理器** → 模块 → 启用 **`FlymeLinkCompat`**（13 个推荐作用域会自动勾选）→ **重启平板**。

---

## 🔧 首次使用与桌面小组件设置

1. **启用 LSPosed 模块（必做）**：
   打开 LSPosed → 模块 → `FlymeLinkCompat` → 打开开关，确认已勾选 **系统框架（android）** 及以下应用（默认已配置在 `@array/xposed_scope` 会自动勾选）：
   - `android`（系统框架）
   - `com.upuphone.starrynet`、`com.flyme.linkUnion`、`com.flyme.octonanny`
   - `com.flyme.auto.cast`、`com.flyme.auto.launcherflow`、`com.flyme.virtualdevice`
   - `com.meizu.alphame`、`com.meizu.dataservice`、`com.meizu.mzsyncservice`、`com.flyme.netadmin`、`com.meizu.flyme.launcher`、`com.flyme.linkcompat.keeper`
2. **连接车机**：
   重启后打开桌面上的 **「领克车控」** → 点击 **「FlymeLink 互联」**，按指引与车机完成首次扫码/蓝牙配对；配对成功后每次上车将自动无感重连。
3. **添加 Co Pad 桌面小组件**：
   - 在 **「领克车控」** 首页直接点击 **「桌面小组件」** 或底部卡片一键添加到桌面；
   - 或在桌面双指捏合 → 添加小部件 → 搜索 **「Co Pad」**，可选：
     - `Co Pad 地图导航` / `Co Pad 车机音乐` / `Co Pad 空调` / `Co Pad 座椅`（原生 `2×2` 标准比例）
     - `Co Pad 四合一控车栏`（紧凑 `4×2` 宫格，自带宽幅无裁切底图）

---

## 🛠 常见问题（FAQ）

<details>
<summary><b>1. 小米平板 / MIUI 桌面小组件升级后尺寸没刷新？</b></summary>

MIUI 桌面会缓存 `appwidgets.xml` 里的旧尺寸。连接 ADB 后执行一条命令即可立即刷新：
```bash
./scripts/refresh_widgets.sh
```
</details>

<details>
<summary><b>2. 为什么不能直接用 <code>adb install -r</code> 安装 FlymeLinkCompat？</b></summary>

Android 12+ 的 `adb install` 默认启用 IncrementalFS（`incfs`），开机早期 `lspd` 注入 `system_server` 时 `incfs` 尚未就绪，会导致权限 Hook 静默失效（表现为投屏报 `SecurityException: MANAGE_ACTIVITY_TASKS`）。务必使用 `pm install -r`（或本仓库一键脚本）安装。
</details>

<details>
<summary><b>3. 为什么不把 ro.product.model 全局改成魅族 Co Pad？</b></summary>

全局修改 `ro.product.*` 会导致小米平板原厂相机（MIUI Camera）和部分系统 HAL 读取错机型而黑屏闪退。本方案仅在 `system.prop` 中写入魅族专属属性，标准机型标识通过 LSPosed 仅对 FlymeLink 进程按需伪装，原厂相机 100% 正常。
</details>

<details>
<summary><b>4. 能否做到完全免 Root（不用 Magisk / SU）？</b></summary>

- **纯普通 APK 版（规划中）**：桌面小组件、车控（空调/座椅/3D 车控）和音乐/导航卡片协议本身跑在用户态，后续可探索静态化修补为免 Root 精简版（但会失去 APP 投影与车机反控）。
- **免 Root + Shizuku 路线（规划中）**：利用 `adb shell`（UID 2000）的 `CAPTURE_VIDEO_OUTPUT` 与 `INJECT_EVENTS` 权限，理论上可在免 Root 下实现虚拟屏投屏与反控。欢迎 PR 一起完善！
</details>

---

## 🔨 开发者从源码编译

```bash
# 需要 JDK 17+ 与 Android SDK (android-33 + build-tools 36.0.0)
./scripts/build.sh
```
构建产物将输出到 `dist/` 目录。如使用自定义签名密钥，脚本会自动在 `keys/` 生成本地密钥并打印新的 SHA-256 指纹（同步更新 `PermHook.COMPAT_CERT_SHA256` 即可）。

---

## ⚠️ 免责声明

本项目仅供个人学习研究与跨设备车机互联兼容性探索，采用 **GNU GPL v3.0** 协议开源。请勿用于商业售卖或违反相关法律法规的用途；请勿在行车过程中由驾驶员操作平板，注意行车安全。
