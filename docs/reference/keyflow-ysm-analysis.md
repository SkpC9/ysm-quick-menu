# KeyFlow 无法触发 Yes Steve Model（YSM）按键 —— 代码分析

分析对象（均已解包/反编译到工作区）：

- `keyflow-forge-1.20.1-1.10.jar` → `work/keyflow/`
- `ysm-2.6.5-forge+mc1.20.1-release.jar` → `work/ysm/`，反编译结果在 `work/ysm_dec/`

## 一句话结论

这不是配置写错了，而是**两套输入模型不兼容**，并且还有第二层**按键抢占**：

1. **YSM 只认真实键盘事件**。它的所有按键都在 Forge 的 `InputEvent.Key` 里处理（GLFW 真实按下才会触发），从不读 `KeyMapping` 的 `clickCount` / `isDown`。
2. **KeyFlow 执行动作时只改 `KeyMapping` 状态**（`clickCount++` 或 `setDown(true)`），不会产生 `InputEvent.Key`，所以 YSM 完全收不到。
3. **KeyFlow 默认开关键就是左 Alt**，而 YSM 的默认键是 `Alt+Y`（玩家模型）、`Alt+P`（额外玩家渲染）等，按住 Alt 会先把 KeyFlow 轮盘顶出来；YSM 处理器有 `minecraft.screen == null` 前置判断，随即直接 return。

## 证据一：YSM 的按键处理方式

YSM 为每个功能注册了 `KeyMapping`（`work/ysm_dec/.../OOoo00oOOoooooooooOooOOo.java`，注册 `player_model`、`animation_roulette`、`lock_roulette`、`debug_animation`、`open_extra_player_render`、`extra_animation.0~7`），但触发逻辑是：

```java
// work/ysm_dec/.../o00oO0Ooo00oo0ooO0oOOOoO.java
public static boolean check(InputEvent.Key key, KeyMapping mapping) {
    return mapping.matches(key.getKey(), key.getScanCode())
        && mapping.getKeyModifier().equals(KeyModifier.getActiveModifier());
}

public static boolean canHandle() {          // 前置条件
    Minecraft mc = Minecraft.getInstance();
    if (mc.screen != null) return false;     // 有界面就不处理
    ...
    return mc.isWindowActive();
}
```

```java
// 玩家模型 Alt+Y（work/ysm_dec/.../O0O0oo0OOOOoo00o0oOoO00o.java）
@SubscribeEvent
public static void onKey(InputEvent.Key key) {
    if (!canHandle()) return;
    if (key.getAction() == 1 && check(key, KEY)) {
        Minecraft.getInstance().setScreen(new ...);
    }
}
```

同样的模式还出现在：

- `O0O0oo0OOOOoo00o0oOoO00o`（玩家模型界面，默认 `Alt+Y`）
- `o0OOOOOO0O0oO0o0Oo00Oooo`（动画轮盘 `Z`、锁定轮盘 `Alt+L`）
- `o0000oo0oOoOo000oOooO0Oo`（动画调试 `Alt+B`）
- `Oo0o00ooO0O000OO0o00000o`（额外玩家渲染 `Alt+P`）
- `o0o000O000oOOO0O0o0OOo0o`（额外动画 0~7，遍历 `List<KeyMapping>` 做同样的 `matches` 判断）

对整个 YSM jar 做了常量池扫描：**没有任何一处引用 `consumeClick`(`m_90857_`)、`setDown`(`m_7249_`)、`isDown`(`m_90859_`)、`clickCount`(`f_90818_`)**。也就是说 YSM 根本不轮询按键状态，只监听原始按键事件。

## 证据二：KeyFlow 的执行方式

```java
// work/keyflow/io/github/hxtomi/keyflow/execution/ActionExecutor.java:69-87
private ExecutionResult click(KeyMapping mapping) {
    if (mapping == null) return failure(...);
    ++mapping.f_90818_;      // 只增加 clickCount，供 consumeClick() 使用
    return ExecutionResult.ok();
}

private ExecutionResult pulse(ActionEntry entry) {
    KeyMapping mapping = entry.mapping();
    ...
    mapping.m_7249_(true);   // 只把 isDown 置 true，持续 N tick
    ...
}
```

`ActionExecutor` 只有 `CLICK` / `PULSE` / `BIND_ONLY` / `CUSTOM` 四种模式，没有任何"合成键盘事件"的代码（未调用 `KeyboardHandler.keyPress`，也未 `glfw` 注入）。整个 KeyFlow 里与 `keyPress` 相关的只有屏幕事件处理和搜索框。

索引侧本身没问题：`ActionIndex.rebuild()` 遍历 `mc.options.keyMappings`，YSM 的 11 个键都在里面，所以你能在 KeyFlow 里搜到、能放进轮盘（`work/keyflow/io/github/hxtomi/keyflow/index/ActionIndex.java:60-86`）。

## 证据三：默认键冲突（真正让"Alt+Y 完全按不出来"的原因）

```java
// work/keyflow/io/github/hxtomi/keyflow/client/ClientModEvents.java:30
public static final KeyMapping OPEN = new KeyMapping("key.keyflow.open",
        KeyConflictContext.UNIVERSAL, KeyModifier.NONE,
        InputConstants.Type.KEYSYM, 342, "key.categories.keyflow"); // 342 = 左 Alt
```

```java
// work/keyflow/io/github/hxtomi/keyflow/client/OpenViewController.java:185-202
private static boolean isOpenKeyPhysicallyDown(Minecraft mc) {
    ...
    if (key.getType() == InputConstants.Type.KEYSYM)
        return InputConstants.isKeyDown(window, key.getValue());  // GLFW 直接查物理按键
}
```

`KeyModifier.NONE` 意味着"单独按 Alt 就是开关键"；而 `InputConstants.isKeyDown(342)` 在 Alt 只作为组合键修饰符按着时同样为真。于是：

```
按住 Alt（为了按 Alt+Y）
  → KeyFlow tick 检测到 342 物理按下 → 打开轮盘 → mc.screen != null
  → YSM 的 canHandle() 返回 false → Alt+Y 永远不生效
```

你的 `options.txt` 实际绑定也印证了这一点：

```
key_key.keyflow.open:key.keyboard.left.alt
key_key.yes_steve_model.player_model.desc:key.keyboard.y:ALT
key_key.yes_steve_model.open_extra_player_render.desc:key.keyboard.p:ALT
key_key.yes_steve_model.animation_roulette.desc:key.keyboard.z
```

## 证据四：你的实际使用记录

`config/keyflow/user-state.json`：

```json
"executionOverrides": {
  "keyflow:key/key.yes_steve_model.animation_roulette.desc": "PULSE",
  "keyflow:key/key.yes_steve_model.player_model.desc": "CLICK"
},
"usage": {
  "keyflow:key/key.yes_steve_model.animation_roulette.desc": 7,
  "keyflow:key/key.yes_steve_model.player_model.desc": 15,
  "keyflow:key/key.yes_steve_model.open_extra_player_render.desc": 3
},
"wheelSlots": [
  "keyflow:key/key.yes_steve_model.player_model.desc",
  "keyflow:key/key.yes_steve_model.animation_roulette.desc",
  "keyflow:key/key.yes_steve_model.open_extra_player_render.desc",
  "", "", "", "", ""
],
"openView": "WHEEL"
```

说明你确实是"轮盘里选中 YSM 动作"，而且 KeyFlow 每次都返回 `ExecutionResult.ok()`（`click` 无条件返回成功），所以 `usage` 还在涨——但游戏里没有任何反应，因为这次"成功"只是把 `clickCount` 加一。

另外，`animation_roulette` 被设成 `PULSE` 也没用：YSM 不看 `isDown`。

## 证据五：兼容性数据库帮不上忙

```java
// CompatibilityDatabase.java:26
CompatibilityDatabase.class.getResourceAsStream("/assets/keyflow/compatibility.json")
```

jar 里该文件内容是 `[]`，而且 `CompatibilityRule` 只影响别名、分类、`pulseTicks`，**没有任何"注入真实按键事件"的能力**。所以无论怎么改规则，都无法让 KeyFlow 触发 YSM。

顺带说明：`ActionClassifier` 把含 `debug` 的动作判成 `BIND_ONLY`，所以"动画调试"在 KeyFlow 里会直接提示"仅绑定"；其余 YSM 动作是 `CLICK`，静默失败（`work/keyflow/io/github/hxtomi/keyflow/index/ActionClassifier.java:13-40`）。

## 补充：官方说的"直接运行"与"仅能用自己的按键"是怎么实现的

### 官方原文其实是有条件的

Modrinth/CurseForge 的项目介绍写的是：

- "Run **supported** actions directly"（直接运行**受支持**的动作）
- "KeyFlow also shows whether an action is unbound, conflicting, unavailable, or **requires its normal keybind**"

也就是说，"直接运行"只对 `CLICK` / `PULSE` 两种模式成立，"需要原按键"是另一个状态，不是所有动作都能直接跑。

### "需要原按键" = `ExecutionMode.BIND_ONLY`，来源只有一个静态关键词表

```java
// work/keyflow/.../index/ActionClassifier.java:13-40
private static final Set<String> BIND_ONLY_TOKENS = Set.of(
    "forward", "back", "left", "right", "jump", "sneak", "sprint",
    "attack", "use", "pick item", "hotbar", "fullscreen", "screenshot",
    "debug", "push to talk", "voice");

public static ExecutionMode classify(String id, String title, String translationKey,
                                     String override, CompatibilityRule compatibility) {
    // 1. 用户/整合包/兼容库的显式覆盖优先
    // 2. 否则在 normalize(id + title + translationKey) 里找关键词
    // 3. 命中 BIND_ONLY_TOKENS -> BIND_ONLY
    // 4. 命中 PULSE_TOKENS   -> PULSE
    // 5. 其余               -> CLICK
}
```

**它不是运行时探测"这个 mod 有没有读 clickCount"，只是拿动作名字（id + 显示名 + 翻译键）做关键词匹配。** 判定结果还会进入 `SearchDocument.bindOnly`，支撑 `!bindonly` 搜索过滤和列表里的 "Bind only" 徽标（`PaletteScreen.java:254-268`）。

判定优先级（`ActionIndex.java:81` → `ProfileManager.executionOverride()`）：

1. `config/keyflow/user-state.json` 的 `executionOverrides`（详情界面 Default/Run/Pulse/Bind only 按钮写入，`DetailsScreen.java:121-132`）
2. `config/keyflow/pack-profile.json` 的 `executionOverrides`（整合包作者）
3. jar 内 `assets/keyflow/compatibility.json` 的 `executionMode`（当前是 `[]`）

### 用同一套算法跑一遍 YSM 的 11 个键

| 动作 | KeyFlow 判定 |
|---|---|
| `player_model` | **CLICK** |
| `animation_roulette` | **CLICK**（你手动覆盖成了 PULSE） |
| `lock_roulette` | **CLICK** |
| `open_extra_player_render` | **CLICK** |
| `extra_animation.0` ~ `7` | **CLICK** |
| `debug_animation` | **BIND_ONLY**（因为翻译键里有 "debug"） |

结论：**YSM 的按键几乎全被误判成"可以直接运行"。** 唯一的 `debug_animation` 属于"歪打正着"——它确实只能靠原按键，但原因是碰上了 `debug` 这个关键词，而不是识别出了 `InputEvent.Key` 这种用法。

所以你在详情界面看到 `player_model` 的模式是 `CLICK`、`animation_roulette` 是 `PULSE`（`user-state.json` 里的两条覆盖就是证据），KeyFlow 于是允许把它们放进轮盘、Run 也返回成功——这正是"看起来支持、实际上没反应"的原因。

### 为什么 1.10 不可能真正"直接运行"YSM

反编译后的 1.10 只有 107 个类，没有 mixin 配置，也没有任何 `MinecraftForge.EVENT_BUS.post(...)` / `KeyboardHandler.keyPress` / GLFW 按键注入代码。它的 access transformer 只放开了两个字段：

```
public net.minecraft.client.KeyMapping f_90818_            # clickCount
public net.minecraft.client.gui.screens.controls.KeyBindsList$KeyEntry f_193910_  # key
```

也就是说 KeyFlow 能碰到的"按键状态"就只有 `clickCount`，外加公开的 `setDown()`。它没有任何手段去制造一个真实的 `InputEvent.Key`。

顺带说明：即便以后加了注入，也必须**先把界面关掉再派发**——YSM 的 `canHandle()` 里有 `mc.screen != null → return false`（`work/ysm_dec/.../o00oO0Ooo00oo0ooO0oOOOoO.java:22-34`），在 KeyFlow 界面还开着的时候发事件依然会被丢掉。KeyFlow 现在 `PaletteScreen.execute()` 是先 `setScreen(null)` 再排队到下一 tick 执行（`PaletteScreen.java:451-458`、`ActionExecutor.tick()`），这个时序对打补丁是合适的。

### 你可以自己验证

1. KeyFlow 里搜 `@yes_steve_model`；
2. 选中"玩家模型"，`Shift+Enter` 看详情：**Mode = CLICK**；
3. 把它改成 `Bind only`，再加轮盘会提示 `Bind only` 并不允许放入（`WheelModel.canAssign()`，`WheelModel.java:258`）；
4. 而"打开动画调试"从默认就是 `BIND_ONLY`。

## 可以怎么做

1. **先把 KeyFlow 开关键从左 Alt 改掉**（控制 → KeyFlow → Open KeyFlow，或直接改 `options.txt` 的 `key_key.keyflow.open`）。不要用右 Alt，Forge 的 `KeyModifier.ALT` 左右都算。改完 `Alt+Y`、`Alt+P` 会恢复正常。
2. **不要在 KeyFlow 轮盘/搜索里指望能执行 YSM 动作**。这是执行层限制，CLICK/PULSE/BIND_ONLY 三种模式都无效。想让列表显示得符合实际，可以在详情里把 YSM 动作手动切成 `Bind only`（只影响显示与拒绝执行，不会让它变得能跑）。
3. **需要的话用 KeyFlow 给 YSM 重新绑定按键**：`RebindService` 走的是 `mapping.setKeyModifierAndCode()` + `KeyMapping.resetMapping()` + `Options.save()`（`work/keyflow/.../conflict/RebindService.java:67-91`），YSM 读的是映射当前键，所以重绑定有效；可以把 `extra_animation.0~7` 之类从"未绑定"绑到可用键。
4. 若一定要"一键触发 YSM"，需要 KeyFlow 增加"真实按键注入"执行模式（用 `KeyboardHandler.keyPress` / GLFW 事件派发），或作者针对 YSM 写专门的 `CustomAction`（`KeyFlowApi` 只对其它 mod 开放，普通配置无法注册）。可以把本文的分析作为 issue 反馈给 KeyFlow 作者。
