# Keybind Overview（快捷键总览）

[English](README.md) | **简体中文**

Minecraft **1.21.11** · Fabric · **客户端模组**

作者：**nobody08243 & AI** · 许可证：MIT

面向大整合包的客户端快捷键管理器。Keybind Overview 按模组分组列出所有已注册
快捷键，可搜索、原地改绑，冲突三级分级显示，在键盘/鼠标图上可视化所有绑定，
推荐空闲键，并能把整套键位保存为方案导出、导入、分享。它还能读取 MaLiLib
热键（MiniHUD、Tweakeroo、Litematica、Item Scroller 等）和 Command Keys 宏，
masa 家族的组合键也能看、也能改，不只是原版 `KeyMapping`。

从 **Mod Menu → Keybind Overview → 配置** 打开。模组故意不设自己的快捷键：
Mod Menu 是唯一入口，永远不抢你其他模组的键。

> **关闭 = 零影响。** 模组不注册 tick/渲染/按键回调，唯一 Mixin 只是
> `KeyMapping.ALL` 的字段访问器。界面关闭时不执行代码、不写文件、不改游戏
> 数据。已用装/不装 A/B 对照验证（同种子：日志、options、存档一致；不改
> 设置连配置文件都不会生成）。

## 下载

| Minecraft | Fabric Loader | Java | 下载 | 实机测试 |
| --- | --- | --- | --- | --- |
| **1.21.11** | ≥ 0.18.0 | 21 | [`keybind-overview-1.4.2.jar`](https://github.com/nobody08243/keybind-overview/releases/download/v1.4.2-mc1.21.11/keybind-overview-1.4.2.jar) | ✅ |

## 依赖

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| Minecraft | 1.21.11 | 仅客户端 |
| Fabric Loader | ≥ 0.18.0 | |
| Mod Menu | 1.21.11 对应任意版 | 必需，唯一入口 |
| Fabric API | 不需要 | 本模组不依赖它 |
| Java | 21 或更新 | |
| MaLiLib / Command Keys | 可选 | 运行时检测，无硬依赖 |

## 安装

1. 安装 1.21.11 的 Fabric Loader 和 Mod Menu。
2. 把 `keybind-overview-1.4.2.jar` 放进 `mods` 文件夹。
3. 启动游戏，打开 **Mod Menu**，选 **Keybind Overview** 点**配置**。
   主界面和世界内都能打开。

## 功能

### 列表视图

- 所有快捷键按所属模组分组，显示已绑定/总数，索引栏跳组，分组可折叠。
- 按名称、模组、按键、组合键搜索：多词 AND（`ctrl k`、`drop item`）、
  部分词（`mini`、`inv`）、键名别名（`ctrl`、`mouse5`、`pgup` 等）、
  未翻译标识、中文拼音/首字母（`diuqi`、`dq`）。
- 筛选：全部 / 默认 / 已修改 / 冲突 / 潜在冲突，外加隐藏未绑定。
- 按键查找：按一个键或组合键，看所有绑在它上面的功能。
- 点行改绑、解绑、恢复默认；捕获时显示冲突详情和空闲键推荐。所有改动
  可撤销（方案载入/导入整批撤销）。
- 中键点行可把条目移到其他分组（手动分组修正）。

### 冲突分级

冲突分级显示，不再全涂红：

| 级别 | 标记 | 含义 |
| --- | --- | --- |
| HARD | 红色 `!` | 不同分组同键/同组合，真冲突 |
| POTENTIAL | 橙色 `?` | 同键不同组合语义，可能冲突 |
| SOFT | 灰色 `~` | 同模组内重复，通常是故意设计 |

### 键盘与鼠标视图

- 104 / TKL / 60% 布局加鼠标图（含 M6–M8），每个模组一种颜色，悬停
  按键看上面绑了什么。
- 空键一览高亮未绑定键；图例悬停单看一个模组，点击改颜色（持久化）。
  色盲配色（Okabe–Ito）加非颜色冲突徽标。
- 组合键筛选（单键 / 带 Ctrl / Shift / Alt 等）。

### 组合键捕获

- MaLiLib 热键：按住修饰键再按主键，整组组合一次写入。连按两次修饰键
  可单独绑定它。
- 原版绑定不支持组合键，尝试组合会被明确拒绝并说明，不会毁掉原绑定。

### 方案与快照

- 把当前键位存为命名方案，之后载入或删除。载入前确认并自动备份，
  可整批撤销。
- 导出/导入 JSON 快照（`schemaVersion: 1`，每条绑定有稳定 id），在
  不同实例间迁移或分享。MaLiLib 组合精确还原；Command Keys 宏只读导出。
- 文件在 `config/keybindoverview/`（`profiles/`、`exports/`，手动导入
  放 `import.json`）。

### 界面

- 英文、简体中文、繁体中文界面。
- 入场动画可关/快/正常，低帧率自动跳过。键盘导航（方向键、Home/End、
  Tab 切组、按字母跳转）。
- 配置损坏会备份为 `keybindoverview.json.bad` 并提示，不再静默吞掉。

## 兼容性

- **MaLiLib 家族**（MiniHUD、Tweakeroo、Litematica、Item Scroller）：
  热键可列、可搜、可查冲突、可改绑，含组合键。
- **Command Keys**：宏可列、可查冲突（只读，在 Command Keys 里编辑）。
- 用自有内部键位系统的模组（如 REI、Inventory Profiles Next、WTHIT、
  Jade）无法列出；装了这类模组时界面页脚会提示。
- 已在 400 jar 大整合（123 组 / 1859 条）及与 Controlling、Amecs、
  NMUK、New Visual Keybing、KWCE 同装下测试。

## 实测情况

已在 Minecraft 1.21.11 实机测试（Fabric Loader 0.20.1，Java 21）：
列表/键盘视图、搜索、筛选、按键查找、改绑/解绑/撤销、组合键捕获、
方案、快照导入导出、英文/简中/繁中、guiScale 1–4、世界内打开、
大整合兼容。关闭零影响与字节码级安全审查（无网络、不读写
`config/keybindoverview/` 之外文件、不改游戏数据）均通过。

## 已知限制

- 其他模组的内部键位系统（REI 等）只提示，不列出。
- Command Keys 宏只读。
- 原版绑定不支持修饰键组合（Minecraft 本身限制）。
- 捕获框里不能绑 Esc/Backspace/Delete。
- 少数键名不带模组 id 的模组分组可能需要中键手动修正。

## 从源码构建

需要 JDK 21。本项目使用 Fabric Loom（remap）+ 官方 Mojang 映射：

```
./gradlew build
```

jar 输出在 `build/libs/`。

## 项目结构

- `src/main/java/com/keybindoverview/` — 界面、搜索、快照、适配器
- `src/main/resources/` — `fabric.mod.json`、Mixin、语言文件、图标、拼音表

## 反馈 bug

发现 bug 请提 **GitHub Issue**：
<https://github.com/nobody08243/keybind-overview/issues>

请附上：Minecraft 版本、jar 完整文件名、Fabric Loader / Mod Menu 版本、
复现步骤、预期与实际结果、`logs/latest.log` 或崩溃报告（截图欢迎）。

与 Mojang、Microsoft、Fabric、MaLiLib、Command Keys、Mod Menu 无隶属关系。
