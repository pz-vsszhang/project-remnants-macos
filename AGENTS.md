# Project Remnants MacOS 开发规则

以下规则适用于整个仓库。

## 逻辑开发

- 所有功能开发、缺陷修复和游戏版本兼容逻辑只在 Lua 与 Java 源码中实现。Lua 入口位于 `42/media/lua/`，Java 框架源码位于 `java/src/npcfw/`。
- 修改 Java 与 Lua 之间的接口时，同步检查两端的调用和参数。构建脚本与测试工具不得承载游戏运行逻辑。

## 原始 JAR 仅用于基线对比

- 根目录的 `NPCFW.jar` 是冻结的 MacOS v0.3.2 基线，仅用于校验、差异比较和隔离对照测试。禁止修改、覆盖、替换或在其上直接打补丁，也不得将其作为新版本的构建输入或发布产物。
- 基线 SHA-256 为 `c8cd5c140b586af0d9e4066de856535f7eae446458885bee245ed65bdb5c3567`。发现不匹配时先核实来源，不要自动从 Git 恢复或重新生成。
- Java 改动从源码构建，默认运行 `./java/build.sh --compare`。新版本测试和打包使用成功构建的 `java/build/NPCFW.jar` 与配套 Lua 文件。不要使用默认会覆盖基线的旧脚本 `patches/build.sh`。
- 实机回归使用独立配置、模组副本和测试存档。具体步骤及有意更改字节码转换逻辑时的验证方式见 [Java 开发指南](java/README.md)。
