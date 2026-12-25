# 架构

## 目标

在**不占用任何按键**的前提下，让玩家从暂停菜单直接打开 YSM 的两个界面：

- **模型选择**（`model`）；
- **额外玩家渲染配置**（`extra_player_render`，即位置/显示设置）。

约束：

- YSM 没有公开 API；
- YSM 的功能键只响应真实 `InputEvent.Key`（见 [ysm-integration-notes.md](ysm-integration-notes.md)）；
- 因此只能直接构造 YSM 的 `Screen`。

## 运行时流程

```
玩家按 Esc
  └─ Minecraft 打开 PauseScreen
       └─ Screen.init() 末尾 post ScreenEvent.Init.Post        (Forge: MinecraftForge.EVENT_BUS / NeoForge: NeoForge.EVENT_BUS)
            └─ 本模组 Handler.onScreenInit(event)
                 ├─ 判断 event.getScreen() instanceof PauseScreen
                 ├─ 读取 QuickMenuConfig（客户端启动时已加载）
                 ├─ 对每个启用的按钮：YsmScreens.available(key)
                 └─ 按 anchor 计算位置，Button.builder(...).bounds(...).build()
                    event.addListener(button)                  (加入 children + renderables)

玩家点击按钮
  └─ YsmScreens.open(key)
       ├─ screenClass.getConstructor().newInstance()           (YSM 的对应界面)
       └─ Minecraft.getInstance().setScreen(screen)
```

## 源码结构

两个平台各一份源码，逻辑相同，差异只在加载器 API 和 `screens.json` 的类名：

| | 1.20.1 Forge | 1.21.1 NeoForge |
|---|---|---|
| 主类 | `@Mod("skpc9_ysm_quick_menu")` | 同名 |
| 事件总线 | `MinecraftForge.EVENT_BUS` | `NeoForge.EVENT_BUS` |
| 事件类 | `net.minecraftforge.client.event.ScreenEvent` | `net.neoforged.neoforge.client.event.ScreenEvent` |
| 配置目录 | `net.minecraftforge.fml.loading.FMLPaths` | `net.neoforged.fml.loading.FMLPaths` |
| 构建插件 | `net.neoforged.moddev.legacyforge` | `net.neoforged.moddev` |

Java 包名统一为 `skpc9.ysmqm`，modId 为 `skpc9_ysm_quick_menu`。两边源码都使用 **Mojang 官方映射名**（`Button.builder`、`Component.translatable`、`screen.width`、`Minecraft.setScreen`）。

文件职责：

- `YsmQuickMenu`：`@Mod` 入口，不引用任何客户端类型；检测到客户端环境才调用 `ClientInit.register()`，因此专用服务端加载也不会崩。
- `ClientInit`：注册事件监听器，在 `PauseScreen` 的 `Init.Post` 里按配置创建按钮；负责锚点布局、按钮文字、点击回调与失败提示。
- `QuickMenuConfig`：读取/生成 `config/ysm-quick-menu.json`（Gson，双平台同一份解析逻辑），校验字段并提供 `ButtonSpec`。
- `YsmScreens`：反射桥 + 候选类表。合并「配置里的额外候选（优先）」与「jar 内 `screens.json` 的默认候选」，按 key 惰性探测（`Class.forName(name, false, loader)`，不触发静态初始化），`open(key)` 构造并 `setScreen`。

## 配置

- 默认模板打包在 `ysm_quick_menu/config_template.json`；首次启动复制到 `config/ysm-quick-menu.json`，**已存在的文件绝不覆盖**。
- 用户配置里的 `screens` 数组是「额外候选」，排在内置候选之前；内置候选来自 `ysm_quick_menu/screens.json`（每平台各一份，因为 YSM 的混淆名不同）。
- 合并语义是**追加**而不是替换：YSM 更新后，已有配置不会压住 jar 里的默认名；用户只需把新类名加进数组。
- `configVersion` 用于将来迁移；版本不匹配只打日志，不自动改写用户文件。
- 解析失败（JSON 语法、类型、非法 anchor）回退到默认值并打 `WARN`，不会因为用户手滑而禁用模组。
- 配置在客户端启动时读一次；手动改文件需要重启客户端。
- 游戏内设置：入口走加载器自带机制，在 `YsmQuickMenu` 构造期注册——Forge 用 `MinecraftForge.registerConfigScreen`，NeoForge 用 `ModContainer.registerExtensionPoint(IConfigScreenFactory.class, ...)`；两者都在模组列表（Mods 界面）的本模组条目上显示设置按钮，打开 `ConfigScreen`（parent = 模组列表界面）。保存时把当前值就地写回 `config/ysm-quick-menu.json`（`_comment*` 等未知字段保留）并重新解析候选类名，返回模组列表；暂停菜单下次打开时生效。配置实例是 `QuickMenuConfig.get()` 单例，暂停菜单与设置界面共用。
- `ConfigScreen` 的排版：每个配置项左侧有常驻文字标签（在 `render` 里绘制并随内容滚动，不依赖 EditBox 占位提示），每个按钮一个带橙色竖条标题的面板；三行表单依次为「启用/按钮文字」「锚点/宽/高」「偏移 X、Y/自定义 X、Y」；候选类名区每个输入框带名称标签。布局示意：

  ```
  ▎YSM 模型
   启用 [已启用]      按钮文字 [__________]
   锚点 [bottom_left] 宽 [120] 高 [20]
   偏移 X [0] Y [0]    自定义 X [__] Y [__]
  ```

按钮字段：`enabled`、`text`（空 = 本地化 key）、`anchor`、`x`/`y`（仅 `custom`）、`offsetX`/`offsetY`、`width`/`height`。

## 按钮布局

- 锚点：`bottom_center`、`bottom_left`（默认）、`bottom_right`、`top_left`、`top_right`、`custom`；
- 同一锚点上的多个按钮自动横向并排、整体居中/对齐；横向放不下时自动上下堆叠；
- `custom` 直接使用 `x`/`y`；`offsetX`/`offsetY` 在所有锚点上生效，最后统一 clamp 到屏幕内；
- 默认两个 YSM 按钮都在左下角（`bottom_left`），各 120×20、间隔 4px，y = 屏幕高度 - 30。

## 本地化

`assets/skpc9_ysm_quick_menu/lang/en_us.json`、`zh_cn.json`。按钮用 `Component.translatable("skpc9_ysm_quick_menu.button.<key>")`；配置里的 `text` 非空时改用 `Component.literal`。打开失败时会在聊天栏提示（同样走本地化）。

## 构建流程

每个平台是独立的 Gradle 工程，使用 [ModDevGradle](https://github.com/neoforged/ModDevGradle) 2.0.80：

- **1.20.1 Forge**：`net.neoforged.moddev.legacyforge`，`legacyForge { version = '1.20.1-47.4.22' }`。
  开发环境用官方映射编译，`reobfJar` 任务再把产物重映射到 **SRG**（Forge 1.20.1 生产环境的成员名），所以最终 jar 里是 `m_91152_`、`f_96543_` 这类名字。
- **1.21.1 NeoForge**：`net.neoforged.moddev`，`neoForge { version = '21.1.233' }`。
  NeoForge 1.21.1 生产环境本身就是官方名，不需要 reobf。

两者都由 Gradle wrapper 固定为 Gradle 8.14；Forge 用 JDK 17 运行 Gradle，NeoForge 用 JDK 21。

版本号在各自 `build.gradle` 的 `version` 里维护（当前 1.0.0），`processResources` 会把它注入 `mods.toml` / `neoforge.mods.toml` 的 `${version}` 占位符。

## 错误处理

- **YSM 未安装**：`YsmScreens.ysmInstalled()`（探测稳定的 `YesSteveModel` 主类）为 false，模组直接 no-op，不注册监听、不报错。
- **某个界面在已安装的 YSM 里找不到**：只隐藏对应按钮，打一条 `ERROR` 日志（含 key、候选列表、配置路径、jar 内资源路径），另一个按钮照常工作。
- **所有启用的界面都找不到**：`ClientInit.register()` 打 `ERROR` 并停用本模组（不阻断启动）；配置实例不受影响，仍可从模组列表打开设置界面修复候选，重启后生效。
- **点击后构造失败**（构造器签名变化）：`YsmScreens.open()` 抛 `IllegalStateException`（带 key、类名、配置路径、候选列表）；按钮回调捕获后打 `ERROR` 并在聊天栏提示，不会让客户端崩溃。
- **配置损坏**：`QuickMenuConfig` 打 `ERROR` 并使用内置候选；`configVersion` 不匹配只打日志，不改用户文件。

## 已知限制

- YSM 类名随版本变化，需要维护 `screens.json` 或用户配置（`tools/find_ysm_screens.py` 可辅助）；
- 按钮只在 `PauseScreen` 上出现；
- 关闭 YSM 界面后返回的是游戏画面，不一定回到暂停菜单（取决于 YSM 屏幕的 `onClose`）；
- 额外玩家渲染界面在没有选择模型时的行为依赖 YSM 自身实现，发布前需要实测。
