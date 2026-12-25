# 测试

## 构建自检

```powershell
# 1.20.1 Forge（把 <JDK17_HOME> 换成你的 JDK 17 安装目录）
$env:JAVA_HOME = '<JDK17_HOME>'
cd projects\1.20.1-forge
.\gradlew.bat clean build

# 1.21.1 NeoForge（把 <JDK21_HOME> 换成你的 JDK 21 安装目录）
$env:JAVA_HOME = '<JDK21_HOME>'
cd ..\1.21.1-neoforge
.\gradlew.bat clean build
```

应当产出：

- `projects/1.20.1-forge/build/libs/ysm-quick-menu-1.0.0-forge-1.20.1.jar`
- `projects/1.21.1-neoforge/build/libs/ysm-quick-menu-1.0.0-neoforge-1.21.1.jar`

可选的静态检查（不需要启动游戏）：

```powershell
# 两个界面类是否都是 public Screen 子类 + public 无参构造
python tools/find_ysm_screens.py <YSM jar> --check com/elfmcys/yesstevemodel/<候选类>

# Forge 产物是否已被 reobf 到 SRG（应出现 f_96543_ / f_96544_）
javap -c -p -classpath projects/1.20.1-forge/build/libs/ysm-quick-menu-1.0.0-forge-1.20.1.jar "skpc9.ysmqm.ClientInit"

# NeoForge 产物应保留官方名（width / height / builder）
javap -c -p -classpath projects/1.21.1-neoforge/build/libs/ysm-quick-menu-1.0.0-neoforge-1.21.1.jar "skpc9.ysmqm.ClientInit"
```

`--check` 输出 `USABLE: True` 表示类可用。1.0.0 的两个平台候选：

| 平台 | `model` | `extra_player_render` |
|---|---|---|
| 1.20.1 / YSM 2.6.5 | `O0o0oOO0OOO0O0OooOooOo0o` | `oO0o0o0OOOo0OoOOo0OoO0o0` |
| 1.21.1 / YSM 2.6.5 | `O0o0Oo0Oo0Ooo0oO000o0OOO` | `oOOo0o000OOOoo0oO0OoOO00` |

还应确认 jar 内含：`ysm_quick_menu/screens.json`、`ysm_quick_menu/config_template.json`、`assets/skpc9_ysm_quick_menu/lang/{en_us,zh_cn}.json`、`META-INF/*.toml` 里 `modId="skpc9_ysm_quick_menu"`。

## 游戏内测试

### 1.20.1 Forge

前置：

- Forge 47.x 客户端；
- `ysm-2.6.5-forge+mc1.20.1-release.jar`；
- 构建出的 Forge jar。

步骤：

1. 启动游戏，进入任意世界（按钮只在 `PauseScreen`）；
2. 按 `Esc`；
3. 菜单左下角应出现**两个**按钮：“YSM 模型”和“额外玩家渲染设置”；
4. 分别点击：应打开 YSM 模型选择界面 / 额外玩家渲染配置界面；关闭后游戏不崩；
5. 暂停菜单 → **Mods** → “YSM Quick Menu” 条目上应有设置按钮，点击打开设置界面；
6. 检查 `config/ysm-quick-menu.json` 已自动生成（中文注释教程），`logs/latest.log` 里有 `YSM Quick Menu: config ...` 和两个 `resolved to ...`。

### 1.21.1 NeoForge

前置：

- NeoForge 21.1.x 客户端；
- `ysm-2.6.5-neoforge+mc1.21.1-release.jar`；
- 构建出的 NeoForge jar。

步骤同上。

### 配置项测试（至少各做一次）

| 改动 | 预期 |
|---|---|
| `buttons.model.text` 填 `"测试"` | 左侧按钮显示“测试” |
| `buttons.model.anchor` 改 `top_left` | 该按钮移到左上角，另一个仍按自己的锚点排 |
| `buttons.model.anchor` 改 `custom`，`x=40, y=40` 或 `offsetX/offsetY` | 按钮落在预期位置；超出屏幕会被 clamp |
| `buttons.extra_player_render.enabled` 改 `false` | 只剩一个按钮，日志有 `disabled by config` |
| `screens.model` 加一个不存在的类名 | 启动正常，候选按顺序跳过；日志列出尝试列表 |
| 故意写坏 JSON | 日志 `failed to load ... Falling back`，按钮仍用内置默认值；文件未被覆盖 |
| 把 `configVersion` 改成 99 | 启动正常，日志提示版本比模组新；文件未被改写 |
| 模组列表打开设置界面，改文字/锚点/启用后「保存并应用」 | 返回模组列表；配置文件被写回且 `_comment*` 字段保留；暂停菜单下次打开时按新配置重建 |
| 游戏内把两个 YSM 按钮都设为禁用并保存 | 暂停菜单不再出现 YSM 按钮；重启后依旧 |
| 游戏内在候选类名里追加一个错误类名并保存 | 正常保存；对应按钮候选全部失效时隐藏并有 ERROR 日志 |

## 失败排查

| 现象 | 可能原因 | 处理 |
|---|---|---|
| 某个按钮不出现，日志有 `none of the known classes for screen '...'` ERROR | 该界面的候选类全部失效（YSM 更新后重新混淆） | 按日志里的候选列表，用 `find_ysm_screens.py --check` 找新类名，加到 `config/ysm-quick-menu.json` 对应数组后重启；随模组发布则更新 `screens.json` |
| 两个按钮都不出现，日志有 `YSM Quick Menu disabled` | 所有启用界面的候选都失效 | 从模组列表打开本模组的设置界面更新候选并保存，重启；确认配置里的类名不是拼错的 |
| 按钮不出现，游戏正常且无 ERROR | YSM 未安装（可选依赖，模组直接 no-op） | 正常现象；装 YSM 后按钮才会出现 |
| 按钮出现在错误位置 / 重叠 | 锚点或 `offsetX/offsetY` 配置 | 检查 `config/ysm-quick-menu.json`；不同锚点的按钮会各自成组 |
| 按钮不出现，暂停菜单被其它 mod 替换 | 其它 mod 的暂停界面不是 `PauseScreen` | 临时禁用替换类 mod 验证 |
| 点击后聊天栏提示打开失败 | 构造器抛异常（YSM 界面构造依赖未就绪） | 看 `logs/latest.log` 里 `Failed to open the YSM screen` 的堆栈；必要时换 `screens` 候选 |
| 启动报 mod 加载错误 | 平台/版本依赖不匹配 | 检查 `mods.toml` 的 `versionRange` 与实例版本 |
| 多人服务器拒绝 | `displayTest` 配置 | 已设为 `IGNORE_ALL_VERSION`，客户端 mod 不会导致踢出 |

排查时在 `logs/latest.log` 搜索 `YSM Quick Menu`。配置解析问题会带字段路径（如 `buttons.model.width`）；类名问题会带配置路径和候选列表。

## 已知未覆盖

- 关闭 YSM 界面后不一定回到暂停菜单（取决于 YSM 屏幕的关闭逻辑）；
- 额外玩家渲染界面在“没有选择任何模型”时的行为依赖 YSM 自身，需要实测；
- 小尺寸窗口下两个按钮会触发自动上下堆叠，这条路径只做了代码审查，建议在低分辨率/大 GUI 缩放下实测一次；
- 未覆盖 en_us / zh_cn 之外的本地化；
- Gradle 产物需要在发布前用真实客户端各点一次两个按钮。
