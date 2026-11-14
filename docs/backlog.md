# 待办与改进想法

按优先级排列，供后续开发参考。YSM 依赖方式的评估见 [ysm-dependency-options.md](ysm-dependency-options.md)。

状态标注基于 1.0.0（2026-11-14）。

## 高优先级

1. ~~**候选类名外置（配置 / 资源）**~~ ✅ 1.0.0 完成
   YSM 每个版本都会重新混淆（见 [ysm-integration-notes.md](ysm-integration-notes.md#类名稳定性实测)），
   候选类名外置后，YSM 更新时只需改配置或替换 `screens.json`，不必改源码：
   - jar 内 `ysm_quick_menu/screens.json` 提供每平台的默认候选；
   - `config/ysm-quick-menu.json` 的 `screens` 数组可追加候选，**排在默认候选之前**（追加语义，已有配置不会压住内置默认值）；
   - 配置缺失时自动生成带教程注释的模板，已有文件不覆盖；`configVersion` 供将来迁移；
   - 找不到类时的错误信息带 key、候选列表、配置路径和 jar 内资源路径。
   - 仍可改进：`tools/find_ysm_screens.py --json` 直接输出可粘贴的 `screens.json` 片段。

2. **日志细化**（部分完成）
   已实现：配置路径、每个界面解析到的类名、配置解析失败/字段非法、点击失败（只记日志，不抛到游戏）。
   还可以补：
   - 按钮添加每个屏幕只打一次（目前是 DEBUG，每次开暂停菜单都会打）；
   - 配置覆盖情况（哪些候选来自用户、哪些来自 jar）；
   - 打开界面的成功日志（目前失败才打）。

3. ~~**按钮可配置**~~ ✅ 1.0.0 完成
   文字、锚点/坐标、尺寸、每个按钮单独启用/禁用。
   不提供"跟随 YSM 按钮"（YSM 的暂停菜单按钮只在 Android 运行时出现）；
   替代方案是"同一锚点的按钮自动并排/堆叠"，效果上等价于跟随本模组的另一个按钮。

## 中优先级

4. ~~**本地化**~~ ✅ 1.0.0 完成
   `assets/skpc9_ysm_quick_menu/lang/en_us.json` / `zh_cn.json`，按钮和打开失败提示都走 `Component.translatable`。

5. **更多入口**（部分完成）
   - ✅ 额外玩家渲染设置按钮（`extra_player_render`）；
   - 暂停菜单里再加"动画轮盘"按钮（1.20.1 的 `oooOO0o0ooo0O000Oo0ooOoo` 需要 capability，见笔记）；
   - 女仆界面 / 背包界面入口；
   - 可选的自定义按键（不占用 YSM 的键）。

6. **自动化冒烟测试**
   把 `tools/find_ysm_screens.py --check` 接进 Gradle 的 `check` 任务，构建前校验候选类；
   如果候选全部失效，让构建直接失败，而不是等到游戏启动。

7. **共享源码 / 多项目构建**
   两份源码 95% 相同，可以抽一个 `common` 目录 + 两套占位符生成，减少重复修改。
   也可以尝试把两个工程合并成一个 Gradle 多项目构建（需要统一 Gradle JVM，目前 Forge 用 17、NeoForge 用 21）。

## 低优先级 / 探索

8. **运行期自动发现候选类**
   启动时解析 `mods/` 里的 YSM jar（自写 class 解析或 ASM），按"Screen 子类 + 常量池含 `gui.yes_steve_model.skin`"识别模型界面。
   好处是 YSM 更新后无需人工改类名；代价是要在 mod 里实现 class 解析。适合作为"配置外置"之后的长期方案。

9. **发布配套**
   - 图标 `logoFile`；
   - `issueTrackerURL` / `displayURL`；
   - Modrinth/CurseForge 的版本元数据；
   - GitHub Actions（联网 runner 上可用标准 Gradle 构建）。

10. **Fabric 支持**
    YSM 没有官方 Fabric 版；如果以后有，事件 API 需要换成 Fabric 的 `ScreenEvents.AFTER_INIT`。

11. **配置体验**
    - 提供游戏内配置界面（目前只能手改 JSON + 重启）；
    - `/ysmqm reload` 之类的客户端命令，改完配置不用重启。
