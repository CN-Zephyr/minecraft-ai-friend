# QiandengHudPilot (v0.5.0)

零客户端 Mod 的 Paper `1.21.1` 星轨 HUD、3D `ItemDisplay` 战斗特效与「云城罗盘」交互原型插件，配套全功能对等的原生/基岩 `FALLBACK` 降级通道。

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `src/QiandengHudPlugin.java` | 插件主入口、玩家实时 HUD、双情境底栏、右上角目标追踪条、3 标签「云城罗盘」菜单、3D 全息终端及 `FALLBACK` 降级调度 |
| `src/HudPackGenerator.java` | 纯 Java 4D RGBA Median-Cut 资源包生成器（输出 `< 512 KB` `qiandeng-hud.zip`，含核心着色器 `rendertype_text.vsh` 与像素字库） |
| `src/VfxPackBuilder.java` | 34 个 3D `ItemDisplay` 曲面几何模型与程序化纹理/流光动画（挂载于 `minecraft:echo_shard` `CustomModelData` `9100..`） |
| `src/VfxDirector.java` | 四系武器技能与平 A 刀光、盾反星盾、命中星芒及 `SERENE/COMPACT/FULL/OFF` 档位编排 |
| `src/CombatEngine.java` | 4 类武器数值原型、测伤木桩、`TargetSnapshot` 5s 滑动 `DPS` 统计、闪避/盾反与技能触发 |
| `src/WeaponArchetype.java` | 武器原型参数（重剑/长枪/星光法杖/连发手弩）与面板快照计算 |
| `src/PacketBridge.java` | `PacketEvents` 协议桥接（编译期依赖，运行时为 `softdepend`），用于屏蔽原版 `DAMAGE_INDICATOR` 与法杖雪球实体发包 |
| `mythicmobs/` | 示例 MythicMobs 怪物与技能配置（`qiandeng_mobs.yml`、`qiandeng_skills.yml`） |
| `plugin.yml` | Paper 插件清单（`api-version: '1.21'`，`softdepend: [packetevents, MythicMobs]`） |
| `build.sh` | 便携构建脚本（纯源码仓库默认不提交 `.jar`/`.zip` 构建产物） |

## 依赖与构建

- **编译要求**：JDK 21、`Paper 1.21.1` 服务端依赖 JAR（`PAPER_SERVER_DIR` 或 `PAPER_CLASSPATH`）以及 `PacketEvents` Spigot API JAR（`PACKETEVENTS_JAR` 或位于 `$PAPER_SERVER_DIR/plugins/packetevents*.jar`）。
- **运行时软依赖**：`packetevents`、`MythicMobs`（未安装时仅关闭对应可选拦截或演武召唤，不影响 HUD 与基础战斗循环）。

```sh
cd paper/integrations/qiandeng-hud-pilot
chmod +x build.sh
PAPER_SERVER_DIR=/path/to/paper-server \
PACKETEVENTS_JAR=/path/to/packetevents-spigot.jar \
./build.sh
```

默认输出至 `./build/qiandeng-hud.zip`（自动校验体积 `< 524,288 bytes`）与 `./build/QiandengHudPilot.jar`。可通过 `OUT_DIR` 指定其他输出路径。

## 指令速览

- `/hud <demo|mode|menu|bless|event|holo|cast|style|pack>`：切换实时/演示 HUD、打开 3 标签「云城罗盘」菜单（`profile|maid|compass|close`）、切换观星赐福与公共微事件胶囊、切换 `CORNER/FALLBACK` 渲染模式及 3D 全息终端。
- `/combat <kit|equip|dummy|cast|combo|dodge|parrydemo|spar|showcase|serenedemo|vfx|clear>`：领取四系试挥套装、部署测伤木桩、演练武器战技与三段连击、切换战斗特效清晰度档位（`serene|compact|full|off`）。

## 关联策划文档

- [总策划与系统架构](../../../docs/cloud-city/SERVER-MASTER-DESIGN.md)
- [日常体验与核心机制细案](../../../docs/cloud-city/DAILY-EXPERIENCE-AND-MECHANICS.md)
- [Phase 1–2 内容配表与 FTUE 脚本](../../../docs/cloud-city/CONTENT-TABLES-AND-FTUE.md)
- [千灯云城浮岛主城资产](../../../assets/cloud-city/README.md)
