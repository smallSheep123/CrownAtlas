# 山河行记 · Crown Atlas

一张可以在 Minecraft 里亲自走完的原创大陆。出青禾村往东，过苇湾，翻过山脊到白帆港。远处的山、城墙、宅邸和桥都由世界中的方块构成。

[开发顺序](../docs/roadmap.md) · [双机分工与旧版对照](../docs/parallel.md) · [第二台电脑从这里开始](../CONTRIBUTING.md) · [任务](https://github.com/smallSheep123/CrownAtlas/issues) · [代码评审](https://github.com/smallSheep123/CrownAtlas/pulls)

## 试玩

使用 Minecraft Java 1.20.1、Forge 47.4.10 和 JDK 17。安装本仓库编译出的主 JAR，在新世界的「世界类型」里选择「山河行记」。建议先用和平难度、12 区块视距体验。内置资源包「石灰与亚麻」可以单独开关。改动地形后请用新世界验证，保留旧档。

目前以实地探索为主。168 处聚落中有 9 座王都、15 座其他城市。港口与水道是地理设施，大船操作、购票、雇佣与海运尚未开放。游戏内的探索地图和居民作息是下一阶段工作。

## 从源码运行

```powershell
git clone https://github.com/smallSheep123/CrownAtlas.git
Set-Location CrownAtlas
.\gradlew.bat build
.\gradlew.bat runClient
```

macOS 和 Linux 使用 `./gradlew`。首次构建需联网取得 Gradle 和 Forge 依赖。构建包含地形与路线检查，JAR 在 `build/libs/`。首次打开开发客户端后再建世界，源码中没有玩家存档。

## 项目边界

| 位置 | 内容 |
| --- | --- |
| `src/main/java/cn/crownatlas` | 世界生成、街区、道路、水系与地标 |
| `src/main/resources` | 世界预设、模型、路面数据和内置资源包 |
| `tools` | 地图核验、实机巡检、离线图册的生成工具 |
| `docs` | 版本次序与系统接口约定 |

根目录的 `README.md` 是给离线发布包的玩家手册，里面的本地图册链接在完整发布包内使用。历史实机照片、外置游戏库和本机存档不放在源码仓库。正常构建无需旧项目。

仓库公开用于协作。模组的许可信息见 [mods.toml](../src/main/resources/META-INF/mods.toml)。
