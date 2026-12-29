# Keybind Overview（快捷键总览）

[English](README.md) | **简体中文**

**[下载 Keybind Overview 1.6.5](https://github.com/nobody08243/keybind-overview/releases/download/v1.6.5/keybind-overview-1.6.5.jar)** · [最新版本](https://github.com/nobody08243/keybind-overview/releases/latest) · [全部版本](https://github.com/nobody08243/keybind-overview/releases)

Minecraft **1.21.11** · Fabric · Java **21+** · 客户端模组 · MIT

<p align="center">
  <img src="docs/cover.png" alt="Keybind Overview 封面" width="360">
</p>

Keybind Overview 是面向大型 Fabric 整合包的客户端快捷键管理器。它按模组分组列出已注册快捷键，支持改绑和撤销，用不同级别表示冲突，把绑定绘制到键盘与三键／五键鼠标图上，并能推荐空闲键、保存整套键位方案。它还可以读取 MaLiLib 热键和只读的 Command Keys 宏。

智能冲突过滤使用明确、可分享的**功能级可共存目录**。运行时不会调用 AI 或网络服务；1.6.5 默认不包含任何已启用的内置共存组。

> **验证边界：** 1.6.5 已通过 109 项自动化测试和使用 Java 21 测试 JVM 的完整干净构建，独立干净副本复建出的主 JAR 逐字节一致。本版尚未完成完整的游戏内画面与输入实测，旧版本的实机结果不作为最新版界面的验证证明。

## 依赖

| 组件 | 版本要求 | 说明 |
| --- | --- | --- |
| Minecraft | **1.21.11** | 仅客户端 |
| Fabric Loader | **0.18.0 或更新** | 当前构建使用 0.20.1 |
| Mod Menu | 与 Minecraft 1.21.11 兼容的版本 | 必需，是模组配置的唯一入口 |
| Java | **运行时 21 或更新** | 模组使用 Java 21 字节码 |
| Fabric API | 不需要 | 未声明 Fabric API 依赖 |
| MaLiLib / Command Keys / Amecs | 可选 | 运行时兼容，不是硬依赖 |

## 安装

1. 为 Minecraft 1.21.11 安装 Fabric Loader 和 Mod Menu，使用 Java 21 或更新版本。
2. 下载 [`keybind-overview-1.6.5.jar`](https://github.com/nobody08243/keybind-overview/releases/download/v1.6.5/keybind-overview-1.6.5.jar)，放入 `mods` 文件夹。`-sources.jar` 是源码包，不是要安装的模组。
3. 打开 **Mod Menu → Keybind Overview → 配置**。主菜单和世界内都可以打开界面。

模组故意不提供自己的全局打开快捷键。Mod Menu 是唯一入口，因此本模组不会再占用整合包里的另一个按键。

## 功能

### 列表、搜索与改绑

- 已注册绑定按所属模组分组，显示已绑定／总数，支持折叠分组和显示完整名称的模组索引。长名称在自身视口内连续滚动，不用缩写代替完整名称。
- **列表搜索框搜索模组名。** 匹配忽略大小写，并在连续子串匹配时规范化空格、连字符和下划线；这个输入框不宣称支持拼音、动作名或按键名搜索。
- **按键查找**是独立的绑定搜索入口。启用后按下一个按键或组合键，即可定位对应绑定。
- 筛选器包括全部、默认、已修改、冲突和潜在冲突，另有隐藏未绑定选项。
- 点击条目可改绑、清除或恢复默认；捕获输入时可查看冲突详情和空闲键推荐。
- 成功改绑、清除、恢复默认和保存目录后都可以撤销；方案载入／导入支持整批撤销。没有可撤销操作时，撤销按钮禁用。
- 自动所属模组判断不准确时，可使用手动分组覆盖。

### 冲突分级

| 级别 | 标记 | 含义 |
| --- | --- | --- |
| HARD | 红色 `!` | 不同分组使用相同按键或完整组合键 |
| POTENTIAL | 橙色 `?` | 输入有重叠但组合键语义不同，不一定总会冲突 |
| SOFT | 灰色 `~` | 同一模组内部重复，通常是有意设计，但不等于已确认安全 |

智能冲突过滤和视觉分级是两回事。只有明确启用的共存组才能隐藏一对冲突，SOFT 标记本身不代表两个功能一定兼容。

### 键盘与鼠标图

- 全尺寸／104 键、TKL、60% 键盘布局，按模组着色，支持冲突徽标、空闲键高亮和色盲友好配色。
- 每个可见键盘键或鼠标键都有悬停说明，未绑定键也包括在内；模组提供功能说明时会一并显示。
- 悬停图例可单独查看一个模组，点击颜色可打开颜色选择器并保存选择。
- 鼠标图只有**三键和五键**。M4 为后退，M5 为前进；收到真实 M4/M5 输入，或已经存在 M4/M5 绑定时，使用五键布局。
- 模组不会枚举或声称识别所有实体鼠标能力。M6–M9 和厂商私有 DPI 控件不显示。
- 键盘视图**没有模组搜索输入框**；查找绑定请使用独立的**按键查找**。
- 保留组合键筛选、键盘焦点导航和可配置入场动画；低帧率下可跳过动画帧。

### 界面语言与功能名称翻译

- 界面跟随 **Minecraft 当前语言**，提供 `en_us`、`zh_cn`、`zh_tw` 三份资源。
- 没有模组独立的语言按钮，也没有覆盖游戏语言的模组语言偏好。
- 功能名称优先读取所属模组在当前游戏语言下实际提供的翻译。模组自身只有英文时，功能名称保持英文；本模组没有另外硬编码一套中文翻译库。
- 缺失翻译时回退到可读的模组／功能名称或稳定标识符。

### MaLiLib 与 Amecs 组合键

- MiniHUD、Tweakeroo、Litematica、Item Scroller 等模组的 MaLiLib 热键可以列出、通过所属模组搜索、检查冲突并改绑；快照会保留 MaLiLib 多键组合。
- 未安装 Amecs 时，原版 Minecraft 绑定是单键绑定，不支持修饰键组合。
- 安装 **Amecs** 后，冲突比较包含完整的 Ctrl／Alt／Shift 状态，撤销也会恢复这些修饰键，因此 `Alt+I`、普通 `I`、`Ctrl+I` 不会被当成同一个绑定。
- Command Keys 宏可查看并参与冲突检查，但在本模组中只读；请在 Command Keys 内修改。

### 方案与键位快照

- 保存命名键位方案，确认后载入，或移除旧方案。载入前保留备份，并支持整批撤销。
- 键位快照以带 `schemaVersion: 1` 和稳定绑定 ID 的 JSON 导出／导入。**键位快照 schema 与可共存目录 schema v2 是两种不同格式。**
- 方案和快照使用 `config/keybindoverview/`，包括 `profiles/`、`exports/`；快照导入也支持文档所述的手动放置 `import.json` 流程。
- Command Keys 宏按只读数据导出，MaLiLib 组合键保留完整键集合。

## 智能冲突过滤与可共存目录

### 过滤的实际含义

智能冲突过滤只在两个具体功能被明确确认可共存时隐藏重复输入，不使用 AI、在线查询或整个模组级别的忽略名单。

- **默认数据：** 1.6.5 有零个已启用内置目录组，旧版自带的 Litematica `easyPlace`／原版 `use` 默认规则已移除。没有既有个人规则时，不创建或导入并启用组，就不会自动隐藏冲突。
- **功能身份：** 每个成员由 `modId + keybindingId` 稳定标识，不用显示名称或当前按键作为身份。
- **分组：** 每组至少包含两个不同的具体功能，同模组和跨模组均可。
- **两两过滤：** 已启用组内任意两个功能都允许共存；与组外功能的冲突仍然显示。
- **缺失模组：** 缺失功能的标识会保留，但在对应模组和功能可用前不参与过滤。

### 新建、导入与管理

打开 **Mod Menu → Keybind Overview → 配置 → 智能冲突过滤 → 已隐藏 → 可共存目录**。管理页支持新建、编辑、启停、导入、重载、打开文件夹、导出、归档，以及在存在内置目录时恢复内置数据。

常规编辑路径是 **新建 → 添加组 → 选择功能**。搜索已加载功能，选择至少两个具体条目，保存组，再保存目录；过滤结果立即更新。

目录使用 UTF-8 JSON，位置为：

```text
.minecraft/config/keybind-overview/coexistence/catalogs/
```

可以把分享的 JSON 复制到该目录后点击**重载**，也可以点击**导入目录**并输入现有本地 JSON 的完整路径。导入器不会下载任何内容；遇到相同目录 ID 时，未经确认不会覆盖。

- 导出位置：`config/keybind-overview/coexistence/exports/`
- 覆盖／归档的时间戳备份：`config/keybind-overview/coexistence/backups/`
- 覆盖和归档操作保留备份。撤销新建目录时会通过带备份的归档处理，不会静默丢弃用户数据。
- 保存目录会建立撤销检查点。损坏文件会显示文件名和原因，其他有效目录继续加载。

### 可复制的最小 schema v2 示例

请用功能选择器提供的真实标识替换示例值。示例默认禁用，复制后不会意外隐藏冲突。

```json
{
  "schemaVersion": 2,
  "id": "my-shared-catalog",
  "name": "我的功能目录",
  "enabled": false,
  "groups": [
    {
      "id": "example-group",
      "name": "仅作示例",
      "functions": [
        { "modId": "example.mod.one", "keybindingId": "example:first_function" },
        { "modId": "example.mod.two", "keybindingId": "example:second_function" }
      ]
    }
  ]
}
```

完整字段和校验规则见[可共存目录文档](docs/coexistence-catalogs.md)，另有[完整示例 JSON](docs/coexistence-catalog-example.json)。导出始终生成可读的 schema v2 JSON，可直接分享；接收者不需要修改模组 JAR。

### 两种不同的旧数据

1. **旧 catalog schema v1：**组内只有 `mods` 数组的文件无法确定具体功能。1.6.5 仍在管理页显示它们，但停止应用。点击**迁移到 v2**只会新建一个以 `-v2` 结尾的禁用元数据副本，之后需手动选择功能；原文件保留，不会静默转换或删除。
2. **手动成对规则：**`config/keybindoverview/coexistence-rules.json` 是另一种旧格式。其中已有的成对规则仍然受支持，并与启用的 schema v2 目录合并，文件不会删除。

## 操作表

| 操作 | 方法 |
| --- | --- |
| 打开管理器 | **Mod Menu → Keybind Overview → 配置** |
| 改绑条目 | 左键点击对应行 |
| 清键或恢复默认 | 使用所选绑定编辑过程中提供的操作 |
| 按输入查找绑定 | 点击**按键查找**，再按下按键或组合键 |
| 列表键盘导航 | 上／下方向键；Home/End 到首尾；条目聚焦时 Tab 切换分组 |
| 查看图上的按键 | 悬停查看绑定和功能说明 |
| 修改模组颜色 | 点击图例颜色 |
| 撤销最近一项支持的改动 | 点击**撤销**；没有检查点时按钮不可用 |
| 取消正在等待的捕获 | Esc |

## 数据位置与隐私

Keybind Overview 在本地运行，**运行时不发起 AI 或网络请求**。现有两套配置根目录名称不同，请勿混淆：

| 数据 | 位置 |
| --- | --- |
| 主设置、方案和键位快照 | `config/keybindoverview/` |
| 旧手动成对规则 | `config/keybindoverview/coexistence-rules.json` |
| schema v2 可共存目录 | `config/keybind-overview/coexistence/catalogs/` |
| 目录导出 | `config/keybind-overview/coexistence/exports/` |
| 目录覆盖／归档备份 | `config/keybind-overview/coexistence/backups/` |

只有在你主动提供路径时，目录导入才读取现有本地 JSON；导出、备份和打开文件夹均由管理页操作触发。本文不再声称所有文件访问都只限一个目录。

## 兼容性与已知限制

- MaLiLib 家族热键通过运行时检测支持，MaLiLib 本身是可选依赖。
- Command Keys 宏在本管理器中只读。
- Amecs 为可选；存在时，完整修饰键状态参与冲突比较和撤销。
- REI、Inventory Profiles Next、WTHIT、Jade 等完全使用独立内部按键系统的模组，不能自动按原版 `KeyMapping` 条目列出。
- 少数缺少有效所属模组标识的条目可能需要手动分组覆盖。
- 自动化测试和成功构建不能替代对每种模组、输入设备和 GUI 缩放的游戏内验证。

## 验证

已发布的 1.6.5 主 JAR：

- Java 21 测试 JVM：**109 项测试，0 失败、0 错误、0 跳过**。
- 完整 `clean test build` 成功。
- 不含原构建缓存的独立干净副本复建成功，主 JAR 逐字节一致。
- 主 JAR 大小：**467,872 字节**。
- SHA-256：`F7A1CB7D9C15A12682CF892B21053AD87BF6A0B5135AC23D931DB56C27F7D244`。

旧版本做过若干游戏内检查，但这些历史结果不代表 1.6.5 已完整覆盖。尤其是最新目录界面、模组功能名称翻译、真实 M4/M5 硬件和当前完整交互流程，仍值得进行游戏内验证。

## 从源码构建

运行环境和构建 JDK 不是同一个要求：

- **运行／字节码：** Java 21。
- **Gradle 启动环境：** 当前已验证使用 JDK 27 启动 Gradle 9.8.2 和项目声明的 Loom 插件。
- **测试：** Gradle 配置请求 Java 21 toolchain，Gradle 必须能发现 Java 21 安装；不需要个人绝对路径或临时 init 脚本。

在仓库根目录运行：

```shell
./gradlew clean test build
```

Windows 下如果不是 Unix-like shell，可使用 `gradlew.bat clean test build`。主 JAR 和源码 JAR 输出到 `build/libs/`。

## 项目结构

- `src/main/java/com/keybindoverview/` — 界面、搜索、冲突、目录、快照与兼容适配器
- `src/test/java/com/keybindoverview/` — 自动化测试
- `src/main/resources/` — `fabric.mod.json`、Mixin 元数据、语言资源、图标和输入数据
- `docs/` — 封面与可共存目录文档

## 贡献与问题反馈

欢迎 Issue 和聚焦的 Pull Request。请避免无关格式化或提交生成文件，代码改动前请先运行完整构建。

问题反馈地址：<https://github.com/nobody08243/keybind-overview/issues>

请附上：

- Minecraft、Keybind Overview、Fabric Loader、Mod Menu 和相关兼容模组版本
- 完整 JAR 文件名和 Java 版本
- 复现步骤、预期行为和实际行为
- `logs/latest.log` 或崩溃报告；有帮助时附截图

目录问题还请附上目录 JSON 和准确校验错误，发送前移除私人路径或无关个人数据。

## 许可证

MIT，详见 [LICENSE](LICENSE)。

与 Mojang、Microsoft、Fabric、MaLiLib、Command Keys、Amecs、Mod Menu 无隶属关系。
