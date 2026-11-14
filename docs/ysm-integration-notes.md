# YSM 集成笔记（逆向记录）

这份笔记记录本项目为什么这样实现，以及将来 YSM 更新后如何重新定位入口。结论都来自对以下 jar 的反编译与运行验证：

- `ysm-2.6.5-forge+mc1.20.1-release.jar`
- `ysm-2.6.5-neoforge+mc1.21.1-release.jar`
- 参考实现：`ysm-desktop-pet-1.0.0.jar`（NeoForge 1.21.1）、`touhoulittlemaid-1.5.3`（Forge 1.20.1）
- 无效方案：`keyflow-forge-1.20.1-1.10.jar`、`nitsha_fastbind-4.0.2`（Fabric）

## 1. 为什么"模拟按键"打不开 YSM

YSM 的每个功能键都注册成普通 `KeyMapping`，但触发逻辑只监听 Forge 的 `InputEvent.Key`：

```java
// YSM: 按键匹配
public static boolean check(InputEvent.Key key, KeyMapping mapping) {
    return mapping.matches(key.getKey(), key.getScanCode())
        && mapping.getKeyModifier().equals(KeyModifier.getActiveModifier());
}

// YSM: 每个处理器
@SubscribeEvent
public static void onKey(InputEvent.Key key) {
    if (!canHandle()) return;                  // screen == null / 鼠标锁定 / 窗口激活
    if (key.getAction() == 1 && check(key, KEY)) { ... }
}
```

扫描整个 YSM jar，**没有任何** `consumeClick`、`isDown`、`clickCount` 的引用。

而 KeyFlow 和 FastBind 的"运行/模拟"都只改 `KeyMapping` 状态：

- KeyFlow：`++mapping.clickCount`（CLICK）或 `mapping.setDown(true)`（PULSE）；
- FastBind：`KeyMapping.setDown(true)` + `clickCount = 1`，或 `KeyMapping.set/click`。

这些都不会产生 `InputEvent.Key`，所以对 YSM 无效。真正的按键事件只能来自 `KeyboardHandler.keyPress`（GLFW 回调）或操作系统级注入。

想用"模拟按键"路线还要求：YSM 键必须已绑定、没有界面打开、鼠标已锁定、修饰键物理按下匹配。因此本项目的结论是**不碰按键层，直接开界面**。

## 2. 打开 YSM 界面的正确方式

YSM 的界面都是普通 `Screen`。参考实现（YSM Desktop Pet）完全不模拟按键，而是：

```java
// 模型选择界面
Class<?> c = Class.forName("com.elfmcys.yesstevemodel.<模型界面类>");
Screen screen = (Screen) c.getConstructor().newInstance();
Minecraft.getInstance().setScreen(screen);
```

TLM 的 YSM 女仆按钮也是同一个思路，只不过它通过 Forge 事件让 YSM 自己调用：

```java
// TLM 侧：按钮点击
MinecraftForge.EVENT_BUS.post(new OpenYsmMaidScreenEvent(maid));

// YSM 侧：监听
@SubscribeEvent
public void onOpen(OpenYsmMaidScreenEvent event) {
    if (event.getMaid().getCapability(YSM_MAID_CAP).isPresent()) {
        Minecraft.getInstance().setScreen(new <YSM女仆模型界面>(event.getMaid()));
    }
}
```

本模组采用第一种（直接反射构造），因为它不依赖其它 mod，也不需要事件契约。

## 3. 已验证的类名

### 1.20.1 Forge / YSM 2.6.5

| 用途 | 类名 | 说明 |
|---|---|---|
| **模型选择界面** | `com.elfmcys.yesstevemodel.O0o0oOO0OOO0O0OooOooOo0o` | public 无参构造；YSM 的 Android 暂停菜单按钮用的就是它 |
| 额外玩家渲染配置 | `oO0o0o0OOOo0OoOOo0OoO0o0` | public 无参构造；class 内含 `YSM Extra Player Render Config GUI`、`gui.yes_steve_model.extra_player_render.tips` |
| 动画轮盘界面 | `oooOO0o0ooo0O000Oo0ooOoo` | 构造 `(String, oOo0oO0OOo0ooOoo0oOo0oOo, o0000OoOooO0oo0o0oooo0Oo)`，需要 capability |
| YSM maid capability | `O0OooOo0oOOoOoOoOooO000o` | 静态字段 `Oo0Oo0o00O00Oo0OOoOOoooo` |
| 额外动画 0–7 | `OO00OOoo0ooO0o000O0oO0oO(int, String)` + `OO00OoOOOOooO0ooOoOoOooO.send(...)` | 对应 YSM 的 extra_animation 键 |

### 1.21.1 NeoForge / YSM 2.6.5

| 用途 | 类名 | 说明 |
|---|---|---|
| **模型选择界面** | `com.elfmcys.yesstevemodel.O0o0Oo0Oo0Ooo0oO000o0OOO` | public 无参构造；YSM Desktop Pet 用的就是它 |
| **额外玩家渲染配置** | `oOOo0o000OOOoo0oO0OoOO00` | public 无参构造；class 内含 `YSM Extra Player Render Config GUI`、`gui.yes_steve_model.extra_player_render.tips`；`find_ysm_screens.py --check` 验证 `USABLE: True` |
| YSM 配置界面 | `Oo00oOO0OOOo0O0oooO0oOoo` | 构造参数可为 `null`（父界面） |
| 动画轮盘界面 | `Oo0Oo0Oooo00OoOOOO0O00o0` | Desktop Pet 用 `(String modelId, Object modelData, Object wrapper)`，未在本项目验证 |

> 这些名字是**混淆名**，只对上面列出的具体构建有效。

## 4. YSM 更新后如何重新定位

1. 用扫描工具列出所有 `Screen` 直接子类：

   ```powershell
   python tools/find_ysm_screens.py path\to\ysm-xxx.jar
   ```

   输出里的 class 文件大小：模型选择界面通常是最大的那个（约 33 KB class / 44 KB 反编译源码），配置子界面小得多（约 6 KB）。

2. 用 CFR 反编译候选类，确认它是模型列表界面（包含 `gui.yes_steve_model.skin`、`gui.yes_steve_model.config`、`gui.yes_steve_model.download` 等按钮）。

3. 用 `javap` 确认存在 public 无参构造：

   ```powershell
   javap -classpath client-...-srg.jar com.elfmcys.yesstevemodel.<候选类>
   ```

4. 把全限定名填进对应数组：
   - 临时修复：`config/ysm-quick-menu.json` 的 `screens.model` / `screens.extra_player_render`（优先于内置默认值，改完重启客户端）；
   - 随模组分发：对应平台的 `src/main/resources/ysm_quick_menu/screens.json`，重新构建。

5. 注意：探测用 `Class.forName(name, false, loader)`，**不要**用带初始化的 `Class.forName(name)`——YSM 界面类的静态初始化可能依赖 `Minecraft`，在 mod 构造阶段会失败。

## 5. 其它有用的发现

- **PC 版 YSM 没有无键入口**：YSM 的 `PauseScreenMixin` 确实会加"模型/🔧/😄"三个按钮，但入口条件是 `MOD_ANDROID_RUNTIME` 环境变量置位的标志，只在 Android 运行时生效；桌面端没有。
- YSM 没有注册配置界面工厂（`IConfigScreenFactory`），`/ysm`、`/ysmclient` 命令也都不打开 GUI。
- TLM 的女仆按钮：`AbstractMaidContainerGui.addStateButton()` 在检测到 YSM ≥ 2.3.3 时插入 9×9 `ImageButton`（UV `144,65`），点击 post `OpenYsmMaidScreenEvent`；YSM 在检测到 TLM ≥ 1.1.15 时注册监听器并打开 `O00O00O0oOooOoooOOoO0oo0(maid)`。两边都不引用对方的主类，靠事件解耦。
- KeyFlow 的 `BIND_ONLY` 判定只是关键词表（`debug`、`use`、`jump` 等），不是运行时探测，所以会把 YSM 的键误判成可直接运行。

更早的完整分析（KeyFlow 执行层、FastBind 实现、TLM 事件链）见 [reference/keyflow-ysm-analysis.md](reference/keyflow-ysm-analysis.md)。

## 类名稳定性（实测）

结论：**同一 Minecraft 版本内，YSM 每次发版也会重新混淆几乎所有类名。** 不能假设 2.6.4 -> 2.6.5 这种小版本类名不变。

用 Modrinth 上的 1.20.1 Forge 构建对比（只读 ZIP central directory）：

| 对比 | YSM 类数 | 共同类名 | 比例 |
|---|---|---|---|
| 2.5.1 vs 2.5.2 | 891 / 914 | 22 | 2.4% |
| 2.6.4 vs 2.6.5 | 955 / 955 | 23 | 2.4% |
| 2.6.0 vs 2.6.5 | 927 / 955 | 23 | 2.4% |

共同的 23 个都是**没有参与混淆的类**：YesSteveModel 主类和 mixin/**（含 PauseScreenMixin、MixinTweaker 等）。所有业务类（包括模型界面 O0o0oOO0OOO0O0OooOooOo0o）的名字每个版本都变。

2.6.5 的模型界面类名在 2.6.4 / 2.6.0 / 2.5.x 中都不存在。

这意味着：

- 硬编码类名的发布版只能对应**一个具体 YSM 构建**；
- 用户更新 YSM（哪怕是补丁版本）后，按钮就会消失；
- YSM Desktop Pet 用同样方式硬编码，也会遇到同样问题；
- 因此"候选类名外置（配置）"和"构建期/运行期自动发现"不是可选项，而是长期维护的必要能力。
