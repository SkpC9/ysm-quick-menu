# AGENTS.md

给在本仓库工作的 AI/开发者的项目约定。先读这里，再看 `docs/`。本机专属信息在 `AGENTS.local.md`（未入库）。

## 项目是什么

Minecraft 客户端小模组：在暂停菜单加按钮，点击用反射打开 Yes Steve Model（YSM）的模型选择界面和额外玩家渲染配置界面。支持 1.20.1 Forge 与 1.21.1 NeoForge 两个平台。

包名 `skpc9.ysmqm`，modId `skpc9_ysm_quick_menu`。

## 硬性规则

1. **不要试图模拟按键来触发 YSM。**
   YSM 的每个功能键都只在 `InputEvent.Key` 里处理，从不读 `KeyMapping.clickCount` / `isDown`。KeyFlow、FastBind 之类的“模拟按键”对 YSM 全部无效。打开 YSM 界面的唯一可靠方式是直接构造它的 `Screen` 并 `Minecraft.setScreen(...)`。

2. **YSM 没有公开 API，类名是混淆的。**
   候选类名不在源码里：默认值在 `src/main/resources/ysm_quick_menu/screens.json`（每平台各一份），用户可在 `config/ysm-quick-menu.json` 的 `screens` 数组追加（追加值优先）。这些名字只对特定 YSM 构建有效，且 YSM 每个版本都会重新混淆（实测相邻版本仅 2.4% 类名相同）。不要假设名字稳定，也不要在没有验证的情况下改。
   如果 YSM 已安装但某个界面的候选全部失效，`ClientInit.register()` 只隐藏该按钮并打 `ERROR`（带 key、配置路径、候选列表）；全部失效才禁用本模组（不阻断启动）。不要改成静默 return。

3. **两个平台源码必须同步。**
   `projects/1.20.1-forge` 和 `projects/1.21.1-neoforge` 逻辑相同，只差加载器 API（事件总线、事件包名、`@Mod` 注解包、`FMLPaths` 包）。改一个功能时两个都要改；`screens.json` 因 YSM 类名不同也必须分别维护。

4. **不要在源码里写 SRG 名。**
   两边都编译在官方映射下；Forge 的 SRG 重映射由 MDG 的 `reobfJar` 完成（见 `docs/architecture.md`）。

5. **不要把 YSM 作为编译期依赖。**
   评估见 `docs/ysm-dependency-options.md`：编译期引用只能把混淆名从字符串搬进字节码，YSM 更新后反而变成编译失败，且构建机必须放对应版本 jar。

6. **`dist/` 不入库。** 构建产物在 `projects/*/build/libs/`；需要分发时从那里取。

7. **隐私：公开仓库不写可识别到具体机器的信息。**
   - 不提交本机绝对路径（如 `D:\...\jdk`、用户目录下的实例路径）、真实邮箱、用户名、token、密钥；
   - 本机路径、游戏实例、代理等只写在 `AGENTS.local.md`（已在 `.gitignore`）；
   - Git 提交邮箱使用 GitHub noreply（`<id>+<username>@users.noreply.github.com`），不要用真实邮箱；
   - 提交前自查：

     ```powershell
     git grep -n -I -E '([A-Za-z]:\\\\|/Users/|/home/)|@gmail\.com|ghp_|github_pat_|AKIA|BEGIN .*PRIVATE KEY'
     ```

     有命中就改成占位符或删掉。

## 构建

每个平台是独立 Gradle 工程，wrapper 固定 Gradle 8.14。

```powershell
# 1.20.1 Forge（必须 JDK 17；把 <JDK17_HOME> 换成你的 JDK 17 目录）
$env:JAVA_HOME = '<JDK17_HOME>'
cd projects\1.20.1-forge
.\gradlew.bat clean build

# 1.21.1 NeoForge（必须 JDK 21；把 <JDK21_HOME> 换成你的 JDK 21 目录）
$env:JAVA_HOME = '<JDK21_HOME>'
cd ..\1.21.1-neoforge
.\gradlew.bat clean build
```

首次构建需要联网（Maven）。如果直连不可用，可以走本地 HTTP 代理，或用 `tools/http_to_socks.py` 把 SOCKS5 转成 HTTP CONNECT：

```powershell
# 起一个本地 HTTP CONNECT -> SOCKS5 桥（示例：SOCKS5 在 127.0.0.1:10808）
python tools\http_to_socks.py 18080 127.0.0.1 10808

# 让 Gradle 和 NeoForm 子进程都走它
$env:JAVA_TOOL_OPTIONS = '-Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=18080 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=18080'
```

NeoForm 的 `java.net.http.HttpClient` 不认 `socksProxyHost`，所以必须走 HTTP 代理或上面的桥。

## 验证

静态检查：

```powershell
python tools/find_ysm_screens.py <YSM jar> --check com/elfmcys/yesstevemodel/<候选类>
javap -c -p -classpath projects\1.20.1-forge\build\libs\<jar> "skpc9.ysmqm.ClientInit"
```

- `--check` 输出 `USABLE: True` 表示类可构造；
- Forge 产物里应出现 `f_96543_` / `f_96544_` 等 SRG 名；
- NeoForge 产物里应是 `width` / `builder` 等官方名；
- 两个 jar 都应包含 `ysm_quick_menu/screens.json`、`config_template.json` 和 `assets/skpc9_ysm_quick_menu/lang/*.json`。

游戏内验证步骤见 `docs/testing.md`。无头环境无法验证按钮是否真的弹出，发布前需要实际启动客户端把两个按钮各点一次。

## 代码地图

- `skpc9.ysmqm.YsmQuickMenu`：`@Mod("skpc9_ysm_quick_menu")` 入口，检测客户端环境后注册。
- `skpc9.ysmqm.ClientInit`：`ScreenEvent.Init.Post` 监听，`PauseScreen` 上按配置加按钮；负责锚点布局、本地化文字、点击回调。
- `skpc9.ysmqm.QuickMenuConfig`：读取/生成 `config/ysm-quick-menu.json`，校验字段，提供 `ButtonSpec`；已有文件绝不覆盖。
- `skpc9.ysmqm.YsmScreens`：反射桥，合并配置候选 + jar 内 `screens.json`，`available(key)` + `open(key)`。

## 版本与发布

- 版本号改各自 `build.gradle` 的 `version`；`mods.toml` / `neoforge.mods.toml` 用 `${version}` 占位，由 `processResources` 注入。当前 1.0.0。
- jar 文件名保持 `ysm-quick-menu-<version>-<loader>-<mc>.jar`。
- Git 提交用 `feat:` / `fix:` / `docs:` / `chore:` 前缀；发版打 `vX.Y.Z` 标签。
- 不在仓库里提交 jar；发布时把 jar 挂到 GitHub Release。

## 本机路径

见 `AGENTS.local.md`（未入库，包含 JDK、游戏实例、代理等本机信息）。
