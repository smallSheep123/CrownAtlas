# 两台电脑如何同时开发

[开发阶段与验收](roadmap.md)　[仓库约定](../AGENTS.md)　[提交和评审](../CONTRIBUTING.md)　[首个任务](https://github.com/smallSheep123/CrownAtlas/issues/1)

《山河行记》是一款以个人成长和自由探索为主的低魔开放世界角色扮演游戏。玩家在真实三维世界赶路，M 图用来查询和标记，侦察影响迷雾。可以不参军，入伍后也能自由远行。普通委托自愿参加，只有本军团正式下达的重大集结令才要求归队。晋升才有公兵指挥权。往后逐步加入伙伴、商队、攻守城和领地治理。

## 现在各做什么

| 主审端 A | 协作端 B |
| --- | --- |
| 地图、建筑、道路、资源、实体、注册、存档和实机联调 | 纯 Java 规则、玩法机制、数值实验和异常输入 |
| 从青禾村经苇湾走到白帆港商船船头，复查九港，记录性能 | 从 [Issue 1](https://github.com/smallSheep123/CrownAtlas/issues/1) 开始。先做个人探索记录和隔离测试 |
| 提供地点标识与实地观测，服务端只结算一次 | 提供快照格式和状态转换，输出结算建议与可重复的测试 |

可以同时开工。阶段顺序控制何时接入游戏、何时验收。离线规则通过后，仍要实测玩家看到的效果。两台电脑各自克隆和构建，不同步存档、启动器与缓存。

## 交给协作端的第一件事

> 在 [CrownAtlas](https://github.com/smallSheep123/CrownAtlas) 读取仓库约定、开发阶段、双机分工和 Issue 1。已有本地修改先保留。从最新 origin/main 单开 pc-b/exploration-ledger，只做玩家亲自到达地点的首次发现、快照还原和测试。用例覆盖重复到达、不同玩家和维度、损坏与未知版本快照。记录接口、复现方式、未测项，提 PR 请主审复测，不自行合并。等待评审时可以另开分支做召回预算或公开旧版的近战对照。

首次克隆可在空目录执行以下命令。

```powershell
git clone https://github.com/smallSheep123/CrownAtlas.git
Set-Location CrownAtlas
git fetch origin
git switch -c pc-b/exploration-ledger origin/main
git status --short --branch
```

本指南还在评审时可在仓库根目录执行 `git worktree add --detach ../CrownAtlas-guide origin/pc-a/design-parallel`。从独立副本阅读计划与运行工具，Issue 1 始终以主线为起点。工具合入主线后无需另开副本。

## 后续可以独立认领的工作

一次一条分支。以下为分工建议，开工前检查已有 Issue 和 PR，避免重复提交。共享字段有变化时先约定版本与单位，避免直接改动对方的模块。

| 工作 | 交付与边界 | 何时接入游戏 |
| --- | --- | --- |
| B01 探索 | 世界由存档层隔离。按玩家、维度与地点只记首次到访，查看地图不写入 | P1a 实地采样，重登与原地开关地图 |
| B02 军籍 | `pc-b/recall-rules`，记录送达、剩余时间、改派和免责原因。基准为服务端运行刻。必要等待和已停表的时段不能重复计算。覆盖睡眠、重登、被俘及重叠暂停 | P2b 先验军籍，P2c 再验召回 |
| B03 近战 | `pc-b/combat-baseline`，比较公开旧版中可观察的起手、盾防与反击。给出输入、反例和差异，避免通过读取玩家按键来判断反应 | P2a 实测碰撞与动画 |
| B04 作息和机关 | 交谈中断和恢复。区分共享的机关位置与个人已知信息 | P1b、P1c 分开验证 |
| B05 商队与成长 | 空车先行，核对唯一进度、货物和余额。训练与伙伴分开测试 | P3 比较近处、远处、途中接管 |
| B06 军队与国家 | 分开验证军功、粮饷、伤亡与停战，拒绝同一事件重复记账 | P4 小队，P5 双方战事和单城攻防 |

## 不开游戏也能检查的东西

JDK 17 可在本指南所在的仓库根目录运行以下命令。新设计的[合成算例](../dev/fixtures/return-v1.tsv)只检查路线时间、必要等待、临界点和进位。它们由设计公式构造，未取用游戏日志。预算为 `T + max(12000, ceil(T / 2)) + R`。每次改动分别列出新规则的实际输出、旧预期和差异原因。

```powershell
java "-Dfile.encoding=UTF-8" dev/RuleCheck.java
```

B01 交付后，若使用同包的 `src/test/java/cn/crownatlas/exploration/ExplorationCheck.java` 作为测试主类，可在检查过代码的副本里运行 `java "-Dfile.encoding=UTF-8" dev/RuleCheck.java --suite exploration cn.crownatlas.exploration.ExplorationCheck`。该入口要求测试类已存在。跨包联调与 Forge 构建仍需要 Gradle。

## 旧项目可选对照

单独参考公开的 [BlockCrown 0.3.6](https://github.com/smallSheep123/BlockCrown/tree/d32a0c2279ed169f7eb69f9b45a9350d58f10554/BlockCrown)。先比较战斗、名册、军役、给养、交易与攻城规则和测试。新工程独立构建，不加载旧 JAR 或旧存档。保留当前三维世界中的位置与实体，禁止迁入旧式切场、自动行军或范围清场。若取用具体代码或素材，分别核实许可并注明来源及改动。

[对照工具](../dev/LegacyCheck.py)只读取上述公开提交，从本地克隆中临时提取所需输入。先审阅可信代码。需要 Git、JDK 17、Python 3.9 以上和本机的 Gson 2.10.1。在本指南所在的仓库根目录执行。有现成克隆可直接指定旧仓库根目录。

```powershell
git clone https://github.com/smallSheep123/BlockCrown.git ../BlockCrown-reference
$cache = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { "$HOME/.gradle" }
$jar = Get-ChildItem "$cache/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10.1" -Recurse -Filter gson-2.10.1.jar -ErrorAction SilentlyContinue | Select-Object -First 1
if (!$jar) { throw '请为 --gson 指定已有的 gson-2.10.1.jar 的完整路径' }
python -B dev/LegacyCheck.py --repo ../BlockCrown-reference --gson $jar.FullName
```

缺少旧仓库或 Gson 时仍可做 B01 和 B02。旧版测试通过只证明历史行为可复现。每份 PR 记录基线提交、输入及单位、预期与实际、未测项和旧档影响。主审核对最新提交、复测并给出建议，获授权后再合入。
