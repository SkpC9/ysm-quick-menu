# 更新日志

## 1.1.0 — 2026-12-26

### 功能

- **游戏内设置界面**：入口走加载器自带的模组设置机制（Forge `ConfigScreenHandler` / NeoForge `IConfigScreenFactory`）：暂停菜单 → Mods → 本模组条目的设置按钮。打开后可修改每个按钮的启用状态、文字、锚点、尺寸、偏移、坐标与候选类名；「保存并应用」把当前值写回 `config/ysm-quick-menu.json`（保留 `_comment*` 等注释字段），暂停菜单下次打开时生效。
- 候选类名全部失效导致模组停用时，仍可从模组列表打开设置界面修复候选（重启后生效）。

### 变更

- 按钮默认锚点由 `bottom_center` 改为 `bottom_left`。

## 1.0.0 — 2026-11-14

首个版本。

### 功能

- 暂停菜单新增两个按钮，点击直接打开 YSM 界面（不占用、不模拟任何按键）：
  - **YSM 模型** → 模型选择界面；
  - **额外玩家渲染设置** → 额外玩家渲染（位置/显示）配置界面。
- 1.20.1 Forge 与 1.21.1 NeoForge 双平台支持。
- **候选类名外置**：默认值在 `ysm_quick_menu/screens.json`，源码不硬编码 YSM 混淆名。
- **用户配置** `config/ysm-quick-menu.json`：
  - 首次启动自动生成带中文教程的模板，已存在的文件不会被覆盖；
  - `screens` 数组可追加候选，排在内置默认值之前（追加语义）；
  - `configVersion` 供将来迁移，版本不匹配只提示、不改写用户文件；
  - JSON 语法/字段错误时回退默认值并打 `WARN`。
- **按钮可配置**：文字、锚点（`bottom_center` / `bottom_left` / `bottom_right` / `top_left` / `top_right` / `custom`）、坐标与偏移、尺寸、单独启用；同一锚点的按钮自动并排，空间不足时自动堆叠。
- **本地化**：`en_us` / `zh_cn`，按钮文字和打开失败提示都走翻译 key。
- **错误处理**：某个界面候选失效时只隐藏对应按钮并打 `ERROR`（含配置路径、候选列表）；全部失效才禁用模组；点击后构造失败只记录日志并在聊天栏提示，不会让客户端崩溃。

### 构建

- 每个平台独立 Gradle 工程（Gradle 8.14，ModDevGradle 2.0.80）：
  - 1.20.1：`net.neoforged.moddev.legacyforge`，`reobfJar` 自动转 SRG；
  - 1.21.1：`net.neoforged.moddev`；
- 两份源码统一使用 Mojang 官方映射名，不手写 SRG 名；
- 版本号在各自 `build.gradle` 维护，构建时注入 `mods.toml` / `neoforge.mods.toml`；
- 仓库不提交 jar，分发产物在 `projects/*/build/libs/`。
