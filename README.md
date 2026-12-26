# ZeroRoadExtract（《零号公路：迷雾撤离》）

[![License: SSPL v1](https://img.shields.io/badge/License-SSPL%20v1-red.svg)](./LICENSE)
[![Version](https://img.shields.io/badge/Version-2.1.0-blue.svg)](#)
[![Platform](https://img.shields.io/badge/Platform-LegacyNukkit%20(MCPE%200.14.3)-green.svg)](#)

一款专为 **LegacyNukkit（MCPE 0.14.3 / 内置 Java Bridge）** 打造的轻量化、零 NBT 依赖 **PvP 对抗搜打撤** 副本插件，附带 200×200 零号公路地图与可进入的改装房车安全屋生成脚本。

## 核心特性

- **PvP 玩家对抗搜打撤**：支持中途空降加入对抗、自定义武器伤害与护甲减伤、击杀爆全套物资供舔包、赏金 +300 金币；中途退出/断线一律判为撤离失败，不保留物品且重连自动传回改装房车。
- **剑长按/右键远程飞刀**：战局内手持任意剑长按屏幕（或右键）发射 16 格破雾飞刀（冷却 1.2s，撞墙即停不穿墙），可命中人机与 PvP 对手。
- **防穿墙平衡 AI 与多阶段 BOSS**：四点碰撞箱检测与视线检测彻底杜绝穿墙及隔墙攻击；守卫与核心 BOSS 具备侧步走位、防风筝远程震荡波、蓄力震地 AOE 与半血狂暴二阶段。
- **多品质随机战利品池 + 开箱读条**：白 8 种 / 绿 8 种 / 蓝 7 种 / 紫 7 种 / 金 6 种 + 实战装备/补给 + 8 盘记忆磁带，两阶段品质抽卡；开箱需 2s / 3s / 5s 读条（高危箱惊动周围守卫，移动或受击打断），未开始行动的玩家严禁搜箱或撤离。
- **房车三分类实体箱子商店（双击防误触）**：出售商店（按白绿/蓝紫/金分类回收或一键全卖）、官方商店（武器防具/医疗抗雾/永久套装升级，新玩家初始赠送 1000 金币）、全服共享玩家黑市（`blackmarket.yml` 持久化）；全商店点第 1 下预览、5 秒内点第 2 下成交。
- **自定义物品堆叠上限**：急救绷带限 4、抗雾肾上腺素限 2、压缩干粮限 6、战利品/磁带/纳米医疗箱限 1。
- **深度不重复剧情 & 0 命令快捷栏**：副驾小雾（采用安全的 `EntityVillager` 彻底规避 MCPE 0.14.3 `EntityHuman` 闪退）提供 10 段不重复对话、8 盘记忆磁带电台、4 个一次性副本里程碑剧情与终局双抉择；显式绑定 MCPE 0.14.3 快捷栏槽位偏移。

## 仓库目录结构

```text
ZeroRoadExtract/
├── LICENSE                                  # Server Side Public License v1 (SSPL-1.0) 许可证
├── README.md                                # 项目说明文档
├── pom.xml                                  # Maven 项目配置
├── build.sh / build.bat                     # 一键编译脚本
├── release/
│   └── ZeroRoadExtract-2.1.0.jar            # 预编译好的独立插件 JAR
├── tools/
│   └── build_zeroroad_world.py              # 200x200 零号公路 + 改装房车地图生成脚本
└── src/main/
    ├── java/com/zeroroad/extract/
    │   ├── ZeroRoadExtractPlugin.java       # 主入口与事件监听
    │   ├── RaidManager.java                 # PvP 战局、飞刀、开箱读条与撤离校验
    │   ├── GuardianManager.java             # 防穿墙 AI 与多阶段 BOSS 引擎
    │   ├── ChestShopManager.java            # 三分类箱子商店与玩家黑市（双击确认）
    │   ├── LootCatalog.java                 # 多品质战利品池与 8 盘磁带目录
    │   ├── StackLimiter.java                # 自定义物品堆叠上限控制器
    │   ├── StoryDirector.java               # 不重复剧情、电台与终局演出导演
    │   └── PlayerDataStore.java             # YAML 玩家数据持久化（初始 1000 金币）
    └── resources/
        ├── plugin.yml
        └── config.yml
```

## 自行编译

将你的 `LegacyNukkit` 核心 JAR 作为编译依赖传入即可（核心代码不会被打包进插件 JAR）：

```bash
# Linux / macOS
./build.sh /path/to/LegacyNukkit-Java26.jar

# Windows
build.bat C:\path\to\LegacyNukkit-Java26.jar
```

重新生成地图与默认配置：

```bash
python3 tools/build_zeroroad_world.py
```

## 许可证

本项目基于 **Server Side Public License, Version 1 (SSPL-1.0)** 发布，详见 [LICENSE](./LICENSE)。

- **强传染性开源义务**：任何修改、衍生或分发本项目的行为，都必须以相同 **SSPL-1.0** 许可证公开完整源代码。
- **服务端/开服连坐条款（第 13 条）**：只要你将本项目或其修改版作为网络服务提供给第三方使用（包括但不限于公开或商业开服供玩家游玩），你不仅必须免费公开本插件及其修改版的完整源码，还必须将**整套用于支撑该服务运行的相关软件源码**（包括配套服务端核心/管理软件、界面、API、自动化运维、监控、备份、存储与托管程序等）一并在 **SSPL-1.0** 许可证下免费向公众公开下载。
