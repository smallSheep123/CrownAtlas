# 陆上近战试玩记录

试验问题是玩家持续正面挥剑，能否让同一个路匪一直够不着自己。混战中受伤也可能来自远处的箭和另一个敌人，因此按战斗员分别统计。

## 现场规则

- 玩家手里的第一刀仍然有效。路匪在地面上迈步举剑时能稳住一部分冲力。收刀、脱力、水中、背后及侧面的攻击保留正常击退。额外的冲刺和附魔推力仍然单独计算。全程保留原来的伤害、甲胄、无敌帧和体力支出。
- 同一个对手在短时间内正面追击时，持剑路匪可以借着下一步还手。这个反应由已经扣血的主目标伤害触发。挥空、横扫旁人、隔墙、弓箭、打另一人都不会替他积累反击。站稳后有间隔，不能无限吸收击退。
- 交手前可在剑距外开始一步。追步要有可落脚的实地，出刀末段锁向。后撤能让刀落空，横移能脱出刀锋。挡在中间的人也会挡住这一击。实际接触仅由服务端 `RoadFighter.cut` 结算一次。格挡、扑空和打在免伤期分开记录。
- 近身真的挨了一刀后，持剑路匪会记住出手的人。对方挥剑和收手间的动作变化不会让同一次反应不断从头开始。对手举盾仍会改变判断，路匪掉头、失去目标或体力不够，也不能强行反击。
- 出刀前五刻锁定朝向。已经举剑前冲的路匪可以在前三刻沿原方向踏完这一小步，步点至多在身前 0.78 格。轻微受击时可以等落地再踏步，滞空期间没有移动指令，出刀时刻不顺延。最后两刻不再给移动指令。障碍、强推、失足、同伴挡路、偏离刀路都会打断脚步。没有改动接触距离 2.34 格。
- 角色抬剑时用一次姿态同步传给客户端这次动作的时长和步法。丢失目标、收队和卸载后不积攒下一刀。弓手挨到近身一刀时会放下弓换剑。没有新增世界存档字段。

## 代码参考

- Thelnfamous1 的 [Better Mob Combat 1.20.1](https://github.com/Thelnfamous1/Better-Mob-Combat/tree/d89f45baf4aef6b25b1fcfba89b33ae4b27ddef6)，固定至 `d89f45baf4aef6b25b1fcfba89b33ae4b27ddef6`。比对 [MobCombatHelper](<https://github.com/Thelnfamous1/Better-Mob-Combat/blob/d89f45baf4aef6b25b1fcfba89b33ae4b27ddef6/common/src/main/java/me/Thelnfamous1/bettermobcombat/logic/MobCombatHelper.java>) 的起手判定和按攻速计算的击退，以及 [MobTargetFinder](<https://github.com/Thelnfamous1/Better-Mob-Combat/blob/d89f45baf4aef6b25b1fcfba89b33ae4b27ddef6/common/src/main/java/me/Thelnfamous1/bettermobcombat/logic/MobTargetFinder.java>) 的刀路和遮挡检查。仓库该提交附有 [CC0 1.0](<https://github.com/Thelnfamous1/Better-Mob-Combat/blob/d89f45baf4aef6b25b1fcfba89b33ae4b27ddef6/LICENSE>)。项目页的许可标注与该源码树有别。本项目自行实现实伤间隔、稳步次数和目标判定，未搬入其源码、动画、资源、二进制或第三方依赖。
- 本团队旧版 BlockCrown 的 BattlePose 和 SoldierRenderer 提供了肩胯联动、格挡支点和持剑插值的做法。现在的模型按实际前摇、接触和收势采样。保持原有方块人模型、衣袖、甲片与臂带。
- [Awakened Mobs](https://www.curseforge.com/minecraft/mc-mods/awakened-mobs) 列出的默认对象不含本项目路匪。[Indestructible](https://www.curseforge.com/minecraft/mc-mods/epic-fight-indestructible) 支持配置自定义实体，需要 Epic Fight 和对应数据包。没有把这两套战斗处理同时装进默认客户端。若另测兼容版，先对齐命中归属、盾挡、体力、队友和挥空，再评估接入。

## 复现

1. 使用 JDK 17、Forge 47.4.10 和新世界。运行 `./gradlew roadMeleeCheck roadBladePoseCheck duelistCheck guardLaneCheck woodlandWatchCheck`。
2. 在独立客户端执行 `./tools/RunSurvey.ps1 -Route regional_picket -NextWorld regional_hunt -Profile Blade01 -Distance 6`。另起 `regional_day` 复核无盾战、清营和战利品。请为每次运行选择新 Profile。
3. 在现场追打同一个目标。查看 `RIPOSTE_HIT` 的主要目标、角度和上一刀间隔，`PUSH` 的每笔冲量，`MOVE` 的峰值后退，`WIND` 的预备刻数，以及 `CUT` 的距离、目标、伤害或落空。后退位移也包含脚步与坡度。比较同一敌人的记录，不把战斗中合计失血归因给他。
4. 另试持盾、侧后追打、越过掩体、连续后退和主动脱离。不能为了增加命中率让敌人穿墙、瞬移、强制锁定或消除收刀破绽。此测试只覆盖陆上护粮、守营和猎棚，甲板内部另有一套脚步约束。
