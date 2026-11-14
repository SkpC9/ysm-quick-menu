# YSM 依赖方式评估

问题：**能不能把 YSM 作为编译期依赖，从而避免混淆带来的类名问题？**

结论：**技术上可以编译，但不能避免混淆，反而更脆弱。** 下面是在本机做的实际验证和几种方案的对比。

## 实验：直接引用 YSM 类

在 1.20.1 Forge 工程里加：

```groovy
dependencies {
    compileOnly files('.../ysm-2.6.5-forge+mc1.20.1-release.jar')
}
```

并写一个直接引用的类：

```java
Screen screen = new O0o0oOO0OOO0O0OooOooOo0o();
Minecraft.getInstance().setScreen(screen);
```

`gradlew build` 能通过，`reobfJar` 后的字节码是：

```
new com/elfmcys/yesstevemodel/O0o0oOO0OOO0O0OooOooOo0o
invokespecial ...O0o0oOO0OOO0O0OooOooOo0o."<init>":()V
```

也就是说：编译期依赖确实可行（至少"类名 + 无参构造"这一层）。

## 但这并没有解决混淆

1. **类名仍然是混淆名。**
   `Direct.java` 里写的还是 `O0o0oOO0OOO0O0OooOooOo0o`。YSM 下次发版换名字，源码直接编译失败——从"按钮悄悄消失"变成"构建报错"，只是更早暴露，不是消除问题。

2. **构建依赖一个具体的 YSM jar。**
   YSM 没有发布到 Maven，只能 `files(...)` 指向本地 `mods/` 里的 jar。构建机必须放一份对应版本的 YSM，且 Forge/NeoForge 两个平台各一份。CI 上还要考虑分发许可。

3. **Forge 的映射错位。**
   Forge 1.20.1 生产环境是 SRG 名。YSM 的 Forge jar 内部方法也是 SRG 名，而我们的开发环境用官方名编译。只 `new` 构造器没问题（`<init>` 不参与重映射），但一旦要调用 YSM 的其它方法（数字、字符串、`setScreen` 除外），源码里就得写 `m_xxx_` 这类 SRG 名，NeoForge 又用官方名——两边无法共用一套源码。

4. **运行期缺少 YSM 会直接炸。**
   直接引用会让 JVM 在加载引用类时解析 YSM 类型；YSM 未安装就是 `NoClassDefFoundError`。必须额外包一层"只在检测到 YSM 后才加载"的 holder 类。当前反射方案天然没有这个问题。

5. **无法做"无 YSM 时静默降级"之外的版本兼容。**
   不同 YSM 构建的构造器签名也可能变；编译期依赖只能绑定一个构建。

## 真正能降低维护成本的方案

| 方案 | 做法 | 更新 YSM 后 | 评价 |
|---|---|---|---|
| A. 反射 + 硬编码候选 | 把类名写死在源码里 | 改源码、重编译 | 维护成本高 |
| B. 反射 + 外部配置 | jar 内 `ysm_quick_menu/screens.json` 默认值 + `config/ysm-quick-menu.json` 追加候选 | 改配置，不重编译 | **当前实现**；用户/整合包作者可自救，追加语义保证已有配置不压住内置默认值 |
| C. 构建期扫描 | Gradle 任务扫描 YSM jar，自动挑 `Screen` 子类并生成 JSON/常量 | 重新构建即可，不需手改 | 不错；构建机要有 YSM jar |
| D. 运行期扫描 | 启动时解析 `mods/` 里的 YSM jar（自写 class 解析或 ASM） | 自动适配 | 最省心，但代码量和风险最高 |
| E. 编译期依赖 | `compileOnly files(ysm.jar)` | 编译失败，需改源码 | **不推荐**（见上） |

C + B 可以组合：构建时自动发现并写入 JSON，运行时可被配置覆盖。这样既不需要人工找类名，也保留了"用户可覆盖"的兜底。

## 建议

- **不要**把 YSM 作为编译期依赖；
- 保持反射，候选列表已做成资源/配置（B）；
- 如果希望"YSM 更新后不用手改"，再加构建期扫描（C），在构建时从本地 YSM jar 生成资源；
- 运行期扫描（D）作为长期可选项，适合以后想做成"装什么版本都能用"的通用模组。

在本机验证过的数据：YSM 2.6.5 的 1.20.1 与 1.21.1 构建类名完全不同，说明混淆名跨平台/跨构建都不稳定；任何依赖固定类名的方案都必须有更新路径。
