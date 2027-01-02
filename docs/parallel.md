# 两台电脑共用的开发说明

## 本轮交接

[当前顺序](roadmap.md)　[分项验收](campaign-roadmap.md)　[最后交接](https://github.com/smallSheep123/CrownAtlas/issues/103#issuecomment-8302814893)　[贡献指南](../CONTRIBUTING.md)

**起点与边界。** 最后可玩代码为 `pc-a/green-inn` 的 `7d43c789941ca7a70bd2ffa9b70768dd93bbcb71`。后续文档提交不改变这个游戏基线。A 有未交付的 .185 复生改动，B 的 `pc-b/respawn-vigor` 是来源之一，不能把两者重复叠入。先核对 #103 是否恢复、最新 SHA、占用文件及未交付内容。本文调整分工，不代表已经复工或已经合并。

| 环节 | 负责范围 | 交给下一位的东西 |
| --- | --- | --- |
| 主开发 | ZCode + GLM-5.4 承接有明确输入、输出和检查的纵向任务。A 负责共享接入、世界状态和整合候选；B 负责独立路段、交互或行为及各自实机检查 | 一次一个玩家目标，一份最小差异、对应检查和可复跑的实机记录 |
| 难点评审 | Claude 可临时参与旧档迁移、近远切换、战损结算和规模取舍，优先找能推翻方案的反例 | 决策建议、可复现风险、建议追加的测试；不与主开发并写同一目录，不成为每次提交的前置依赖 |
| 终审 | Codex 对照最新提交检查数据归属、回退、联动和场景证据，抽查或复跑关键用例 | 写明建议合入、需要修改或等待验证及原因。新提交补审增量，未授权不合并 |
| 玩家文本 | 功能先交条件、行为和稳定文本键，玩家可见的新对白按既有分工交 agy | 对应真实情报与现场结果，正式剧情仍在 P7 |

**两机如何不停工。** 交付当前项后，开发端可以在隔离分支继续不依赖待审改动的下一项。若接口未定，先做独立路段样本、旧档反例或已约定的只读展示。只有已明确共享的代码提交才能作为共同基线。不要把尚待审的结果写进版本手记。机器之间没有自动共享聊天、定时评审或无人值守合并。

1. 恢复先由 A 核对 .185 的已有证据，补铁匠铺回归；B 在同一已提交基线验证旧路和第二条路的候选样本，不依赖 A 的暂存区。未取得 A 的相同补丁时，B 不宣称复测了整合包。
2. R1 先约定道路输入、里程方向、队员身份和存档字段。A 写军团名册、行军进度与正式入口。B 写折线落位、让行判断、弯道和窄桥用例。共享注册、构建、版本、存档根、语言总表、测试入口一次只由 A 写。B 可附注册需求清单与独立运行方式。
3. 每项注明工作分支、完整基线、提交号、玩家能做什么、改动文件、复跑方式、通过及未测项、旧档风险、回退点。MC 实机注明世界、路线、发行包或开发环境，是否给物、调时、传送。交接记录以当前项目授权为限。
4. 工作分支按 `pc-a/<topic>` 或 `pc-b/<topic>` 命名。正式 PR 只投 `main`。若前置未合入主线，先交分支和 SHA 给主审，避免对整合分支提 PR 或把整条历史重复提交。不要强推、重置别人的工作树或自动清理暂存区。

## 旧分工与可复用资料

以下保留旧验收的来龙去脉。旧任务、时间和提示词不再触发开发。

## 12 月 30 日 20:30 验收

按 [分工与时点](https://github.com/smallSheep123/CrownAtlas/issues/103#issuecomment-8217888579) 继续。A 先在 pc-a/regional-roads 固定北行、雇车、购图和驻营，再接入战后装备。B 继续已认领的 pc-b/household、pc-b/wild-reach 和 pc-b/land-charter，交第一份能运行的增量就可推进下一项。各端保留单独小提交。B 在 #103 留版本、文件、已测及未测范围，A 审核增量，统一接入共享文件，发回候选提交供 B 同步复核。

## 17:00 交接记录

两端都以 #103 最后明确标出的仓库、分支和完整提交号为准。不要按“最新一个 PR”或本地缓存猜版本。GitHub 上留出的任务没有自动控制另一台电脑的能力。B 端需要在该任务中给出收到的提交号和独立实测，才能标记为双机通过。

| 时间，北京时间 | A 端 | B 端 | 交接证据 |
| --- | --- | --- | --- |
| 第一份候选 | 打包青禾村、旧航运、既有地图和已接入的规则，保留可回退版本 | 保存现有工作，确认规则来源和先测的风险 | 本机候选及 #103 认领 |
| 提交同步后 | 一个整合 PR 指向 main。核对独立构建、旧账和实机路线 | 从同一 SHA 复测，发现阻断先给最小复现 | 输入、预期、实际、命令、是否实机 |
| 15:30 前 | 优先复现和验证阻断修复，取得合入授权后才更新候选 | 核实新 SHA 与变更范围，补反例 | 旧问题和新结果一一对应 |
| 16:30 前 | 核对可玩的包、文档、散列与剩余问题 | 汇总复测范围与独立结论 | 区分本机与双机证据 |
| 17:00 | 交付能直接开始的版本与已知限制 | 仍有问题则注明影响及复现，不以新功能抵消 | 未确认的项目保持未确认 |

### 同一件事，分开做、合起来验

- 两台电脑都可开多个智能体。一名主控固定同一提交，分配互不重叠的文件，最后在一个版本上实际跑完。并行的目的在于缩短等待和尽早暴露失败，不按分支数量记进度。
- A 端并行处理服务器交易与存档、战斗者行为、场景复现和升级兼容。涉及共用协议、世界、构建和最终 JAR 由主控一并处理。每次开 MC 用独立实例、世界和编译输出。
- [B 端工作单](https://github.com/smallSheep123/CrownAtlas/issues/103#issuecomment-8211913437) 已明确复测和可并行的装备对比。先独立复测冻结候选，完成后把仍需复现的最小问题留在同一单。新正式剧情冻结，不允许把旧实验直接记成世界内功能。

### 只向 main 提正式 PR

B 的复测基线和 PR 目标是两回事。当前 main 落后，B 在指定候选的独立工作树上开自己的 pc-b 分支，每完成一个可检查的改动就普通推送该分支，在 #103 写完整提交号、涉及文件、基线、验证和未测项。A 按提交号看相对增量、评审并选入候选，保留出处。等 main 具备相同前置代码后，只有仍未被吸收的改动才向 main 发起小 PR。没有代码就只贴复测结论。不能向 pc-a 的分支打开 PR，也不要往 main 提一遍整条历史。

## 历史提示词（12 月 30 日，已停用）

> 你是《山河行记》CrownAtlas 的电脑 B。今天 2026-12-30 北京时间 17:00 交付 P0 可玩里程碑。先保存你现有的工作，不覆盖原分支。先看 [整合任务](https://github.com/smallSheep123/CrownAtlas/issues/103) ，核对任务指定的 pc-a/green-escort 完整 SHA，并在该任务回报认领范围。只用该 SHA 的独立工作树，按 AGENTS.md、docs/parallel.md、docs/roadmap.md、docs/game-design.md 的当前版本、docs/milestone-34.md 复测。不要继续按旧版流程新开题。

> 启动多智能体并行。分别负责实际生存路线、旧账本副本与玩家隔离、现有名册脱离合同后的留队和伤亡对照。第三路只写检查，不另建游戏状态。你负责整合和复跑，优先解决影响续玩的故障。先核对 #4、#20、#27、#32 的实际调用，运行 build 以及护送、供给、近战、交易的检查。再复测无钱独行、拒绝、退出重进、售货重放、伤亡补员和次日价格。能开 MC 就用独立世界跑一次，不能开就注明没有实机证据。另分一路按 #103 的文件约定做 P1 装备对比。用 pc-b 工作分支提交并推送，先在 #103 回报完整 SHA，不等评审继续复测。正式 PR 始终只投 main，当前不重复提整条历史。不要改存档格式、世界、注册、构建或主分支。禁止合并、强推或关旧 PR。

> 每项完成即把 SHA、复现、预期、实测、失败与未测写到 #103 或相应 PR。等评审时按同一目标继续查未测项，优先报告会丢钱、丢人、卡档的错误。P0 之后仅按共同验收的新阶段推进。同步以 GitHub 留痕为准。

## 33 份规则工作如何处理

按候选中的源码调用来分。以下编号是原 PR，接入个别实现不改变原 PR 的合并状态。排列按玩法归类，不代表逐条照单合并。在 .34 冻结时只有下表四项有对应游戏调用。

| 来源及核对版本 | 调用处 | 玩家看得见的行为 | 不代表什么 |
| --- | --- | --- | --- |
| [#4](https://github.com/smallSheep123/CrownAtlas/pull/4)　99dea6fb | `SurveyMap` 调用 `ExplorationLedger` | M 显示实地到访记录，分开玩家与维度 | 没有全图实时侦察 |
| [#20](https://github.com/smallSheep123/CrownAtlas/pull/20)　b8a9bae6 | `Freight` 使用 `TradeLedger` | 港口买入、带货、卖出、余额和库存核对 | 没有全大陆自动商路 |
| [#27](https://github.com/smallSheep123/CrownAtlas/pull/27)　f33cf12e | `EscortLedger` 调用 `SquadProvisions` | 行军用餐，粮不足时士气下降。停下和重登不加餐 | 没有国家军饷或全军后勤 |
| [#32](https://github.com/smallSheep123/CrownAtlas/pull/32)　942bbee2 | `RaidFight` 和 `RoadMelee` 调用 `Duelist` | 甲板和押粮战斗里的攻击、反应和防守 | 没有完成 P1 全部装备和弓手战斗 |

冻结时尚未采用的 29 份按原主题列在下方。P1 陆战另从第 41、49、81、83、87、91 份 PR 选入六个纯规则类及相应检查，各自提交和代码调用见[陆战实测](road-combat.md)。其他 23 份仍为参考。直接复用代码和对方独立实机验证是两件事。

| 再看时机 | 主题 | PR |
| --- | --- | --- |
| P1 | 旧近战参照、可见性、伤害与装备 | [#10](https://github.com/smallSheep123/CrownAtlas/pull/10)、[#12](https://github.com/smallSheep123/CrownAtlas/pull/12)、[#29](https://github.com/smallSheep123/CrownAtlas/pull/29) |
| P1 | 动作交接、命中去重、体力与救援 | [#34](https://github.com/smallSheep123/CrownAtlas/pull/34)、[#36](https://github.com/smallSheep123/CrownAtlas/pull/36)、[#41](https://github.com/smallSheep123/CrownAtlas/pull/41)、[#53](https://github.com/smallSheep123/CrownAtlas/pull/53) |
| P1 | 站位、碰撞、脚下支撑、举盾与丢失目标 | [#38](https://github.com/smallSheep123/CrownAtlas/pull/38)、[#60](https://github.com/smallSheep123/CrownAtlas/pull/60)、[#66](https://github.com/smallSheep123/CrownAtlas/pull/66)、[#73](https://github.com/smallSheep123/CrownAtlas/pull/73)、[#83](https://github.com/smallSheep123/CrownAtlas/pull/83) |
| P1 | 箭道、让射、收弓与真实发射 | [#49](https://github.com/smallSheep123/CrownAtlas/pull/49)、[#81](https://github.com/smallSheep123/CrownAtlas/pull/81)、[#87](https://github.com/smallSheep123/CrownAtlas/pull/87)、[#91](https://github.com/smallSheep123/CrownAtlas/pull/91) |
| P2 | 居民、商队实体交接与伙伴自主 | [#14](https://github.com/smallSheep123/CrownAtlas/pull/14)、[#18](https://github.com/smallSheep123/CrownAtlas/pull/18)、[#22](https://github.com/smallSheep123/CrownAtlas/pull/22) |
| P3 | 水闸、个人知识、水工灯与无灯解法 | [#16](https://github.com/smallSheep123/CrownAtlas/pull/16)、[#93](https://github.com/smallSheep123/CrownAtlas/pull/93) |
| P4 | 军令、预算、申诉、入伍退伍与守备 | [#6](https://github.com/smallSheep123/CrownAtlas/pull/6)、[#8](https://github.com/smallSheep123/CrownAtlas/pull/8)、[#63](https://github.com/smallSheep123/CrownAtlas/pull/63)、[#75](https://github.com/smallSheep123/CrownAtlas/pull/75)、[#78](https://github.com/smallSheep123/CrownAtlas/pull/78) |
| P4 | 战功与带兵、开战停战、被俘脱身 | [#24](https://github.com/smallSheep123/CrownAtlas/pull/24)、[#43](https://github.com/smallSheep123/CrownAtlas/pull/43)、[#56](https://github.com/smallSheep123/CrownAtlas/pull/56) |

## 一个玩家目标，两个可同时进行的任务

A 负责实地入口、Forge、存档写入、注册、网络、实体、真实交互和最终验收。B 负责规则验证、案例、守恒、边界条件和复现。一次只认领一组互不重叠的文件。接口不够用时先列出缺少的输入、兼容方案和反例，继续用已知输入独立复现。只有服务端能决定扣款、死亡、任务完成和物品归属。

先从已核对的提交建立工作树。用同一目标的第一个提交作为共同开始，补丁复测贴在同一任务或已有 PR。每次检查 SHA、改动边界、保存与回滚、失败路径和实际游戏入口。结论写明建议合入、需要改动或仍待实测及原因。新的提交按差异复核。历史 PR 留作来源，已经出现在整合候选里的提交不再逐个合入。不直接改 main，无授权不合并、不关旧 PR。

### 旧版模组怎样继续利用

旧版 BlockCrown 只在本机按授权对照。先找最接近的玩法和原先踩过的坑，保留可复现的输入和预期，再看本项目是否已有更合适的实现。若仍缺规则，先做最小独立模型，核对边界与坏输入，再接到实际地点。不能把旧全局世界、菜单、剧情和存档直接带回。没有明确再分发许可的旧资产和第三方模组不入公开项目。

### 每份复测只写必要证据

写明版本与 SHA、起始条件、操作、预期、实际、证据位置、复测命令和未覆盖项。单独注明用的是逻辑、开发客户端还是独立分发包。若涉及旧档，说明是复制的历史样本还是新造数据。改界面才重拍相关场景，不靠增加截图数量证明手感。
