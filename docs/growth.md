# 训练与伙伴（B05c）

公开 [BlockCrown 0.3.6](https://github.com/smallSheep123/BlockCrown/tree/d32a0c2279ed169f7eb69f9b45a9350d58f10554/BlockCrown/src/main/java/cn/blockcrown/sim) 的 Roster、Honour 和 RosterChecks 仅按项目授权本机对照。旧版标示 All Rights Reserved，本项独立编写，不复制源码、资产或旧存档。保留稳定身份和重复事件检查。训练与同行分开，不移植旧军籍、付费晋级、初始兵员或荣誉总账。

## 导师授艺

以世界、学员 UUID 和技能键保存 Training。required 是 A 提供的目标运行刻，attended 为确认的有效学习刻，through 为最后处理的区间终点。例中目标 100，参加 99 刻后离开三天，再上 1 刻课才掌握。固定目标仅为测试值。

按 [from, until) 顺序输入，缺席、未自愿或没有导师不累计。完整重送忽略，部分重叠报错并保留原状态。仅在首次达到目标时由 A 确认技能。无军籍门槛、日常强制活动和离线衰减。

## 伙伴

每名玩家一个 CompanionSlot，记录 player、sequence、companion 和 mode。A 核对双方身份、同意与角色的风险判断，并保证同一 NPC 不同时加入多个队伍。每位玩家按序处理所有请求，包括拒绝。

邀请同意后可跟随、停留。拒绝危险时停留且保留伙伴身份。PART 表示任一方已决定分开，不要求另一方批准，只释放同行槽。A 保留 NPC 本人及其成长。没有公兵权限、传送、叙事或关系强制选择。真实导师、实体、信任依据、技能效果和存档待接入。
