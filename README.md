# YSM Quick Menu

给 [Yes Steve Model](https://modrinth.com/mod/yes-steve-model) 加**暂停菜单按钮**，点击直接打开 YSM 的界面——**不需要给 YSM 绑定任何按键**。

本模组提供两个按钮：

- **YSM 模型** → 模型选择界面；
- **额外玩家渲染设置** → 额外玩家渲染（位置/显示）配置界面。

支持：

| Minecraft | 加载器 | 测试过的 YSM |
|---|---|---|
| 1.20.1 | Forge 47.x | ysm-2.6.5-forge |
| 1.21.1 | NeoForge 21.1.x | ysm-2.6.5-neoforge |

## 原理（一句话）

YSM 的按键走 `InputEvent.Key`，但它的界面只是普通 `Screen`。本模组在 `ScreenEvent.Init.Post` 里识别 `PauseScreen`、加按钮，点击时用反射 `new` 出 YSM 的对应界面并 `Minecraft.setScreen(...)`，完全绕过按键层。

详见 [docs/architecture.md](docs/architecture.md) 和 [docs/ysm-integration-notes.md](docs/ysm-integration-notes.md)。

## 安装

1. 构建或取得对应平台的 jar；
2. 放进 `mods/`；
3. 安装对应版本的 YSM；
4. 进游戏按 `Esc`，菜单底部中间会出现两个按钮。

YSM 未安装时按钮不会出现，也不会报错。

modId 为 `skpc9_ysm_quick_menu`，Java 包名为 `skpc9.ysmqm`。

## 配置

首次启动会生成 `config/ysm-quick-menu.json`（带中文教程注释字段）。**已存在的文件不会被覆盖**；改完需要重启客户端。

```json
{
  "configVersion": 1,
  "screens": {
    "model": [],
    "extra_player_render": []
  },
  "buttons": {
    "model": {
      "enabled": true,
      "text": "",
      "anchor": "bottom_center",
      "x": null, "y": null,
      "offsetX": 0, "offsetY": 0,
      "width": 120, "height": 20
    },
    "extra_player_render": {
      "enabled": true,
      "text": "",
      "anchor": "bottom_center",
      "x": null, "y": null,
      "offsetX": 0, "offsetY": 0,
      "width": 120, "height": 20
    }
  }
}
```

- `screens.*`：追加 YSM 界面类名（全限定名），排在 jar 内置默认值之前；数组顺序即优先级；
- `text`：留空用内置中/英文，填了则原样显示；
- `anchor`：`bottom_center` / `bottom_left` / `bottom_right` / `top_left` / `top_right` / `custom`；同一锚点的按钮自动并排，横向不够时上下堆叠；
- `x`/`y`：仅 `anchor` 为 `custom` 时生效（左上角为 `0,0`）；
- `offsetX`/`offsetY`：在锚点位置上的微调。

JSON 不支持注释，文件里所有说明都放在 `_comment*` 字段中，可以删除。

## YSM 更新后怎么修

YSM 的类名是混淆的且每次构建都可能变化。如果按钮消失：

1. 看 `logs/latest.log` 里的 `YSM Quick Menu` ERROR，会列出当前尝试过的候选类名和配置路径；
2. 用 `tools/find_ysm_screens.py` 扫描新版 YSM jar，找对应的 `Screen` 子类（模型选择界面通常约 33 KB bytecode；额外玩家渲染界面约 8 KB，class 里含 `YSM Extra Player Render Config GUI`）；
3. 用 `--check` 确认它有 public 无参构造；
4. 把类名加到 `config/ysm-quick-menu.json` 的对应数组，重启客户端；或者改 `src/main/resources/ysm_quick_menu/screens.json` 后重新构建发布。

详见 [docs/ysm-integration-notes.md](docs/ysm-integration-notes.md)。

## 构建（Gradle）

两个平台是**独立的 Gradle 工程**，因为运行的 JDK 不同：

| 工程 | JDK | 产物 |
|---|---|---|
| `projects/1.20.1-forge` | 17 | `build/libs/ysm-quick-menu-<ver>-forge-1.20.1.jar` |
| `projects/1.21.1-neoforge` | 21 | `build/libs/ysm-quick-menu-<ver>-neoforge-1.21.1.jar` |

```powershell
# 1.20.1 Forge（把 <JDK17_HOME> 换成你的 JDK 17 安装目录）
$env:JAVA_HOME = '<JDK17_HOME>'
cd projects\1.20.1-forge
.\gradlew.bat build

# 1.21.1 NeoForge（把 <JDK21_HOME> 换成你的 JDK 21 安装目录）
$env:JAVA_HOME = '<JDK21_HOME>'
cd ..\1.21.1-neoforge
.\gradlew.bat build
```

Gradle 版本由 wrapper 固定为 8.14。

### 网络 / 代理

首次构建需要从 Maven 下载 Forge/NeoForge、Mappings 和 Minecraft 工件。如果直连不可用，可以走代理：

- **HTTP 代理**（推荐，Gradle 和 NeoForm 都认）：

  ```powershell
  $env:JAVA_TOOL_OPTIONS = '-Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=18080 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=18080'
  ```

- **只有 SOCKS5 代理**：NeoForm 运行时的 `java.net.http.HttpClient` 不认 `socksProxyHost`，可以用 [tools/http_to_socks.py](tools/http_to_socks.py) 在本地把 HTTP CONNECT 转发到 SOCKS5：

  ```powershell
  python tools\http_to_socks.py 18080 127.0.0.1 10808
  ```

  然后按上面的 HTTP 代理方式设置。

依赖会缓存在 `~/.gradle/caches`，后续离线构建不需要代理。

## 仓库结构

```
.
├── AGENTS.md               # 给后续 AI 开发者的项目约定与命令
├── docs/                   # 架构、YSM 逆向笔记、测试、待办
├── projects/
│   ├── 1.20.1-forge/       # Gradle 工程（ModDevGradle legacyforge）
│   └── 1.21.1-neoforge/    # Gradle 工程（ModDevGradle）
└── tools/
    ├── find_ysm_screens.py # YSM 更新后重新定位界面类
    └── http_to_socks.py    # 本地 HTTP CONNECT -> SOCKS5 桥
```

`dist/` 不入库；需要分发的 jar 从各工程的 `build/libs` 取。

## 许可

MIT，见 [LICENSE](LICENSE)。
