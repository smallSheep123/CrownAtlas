# 报到后的守备与解散（B02f）

每世界每玩家留一格 `Optional<DefenseDuty>`。空格无战后限制。只处理已报到且实际参加的本次守备。战前送达、暂停、改派、豁免和缺席按 [#8](https://github.com/smallSheep123/CrownAtlas/pull/8) 判定。平民路过、预警、普通邀约、尚未报到或已撤令均不填入这个位置。玩家可以自由离开，规则不移动人物，也不按距离自行判逃兵。

## 报到与战斗

- A 核对当前角色、服役期和军团、本军正式重大召令的最终报到记录、集结点和有效战位。仅在均成立时提供实际报到的 `Order(player, term, legion, id)`，否则传空。召令 ID 按同一玩家递增，换军团、换期不重置。A 用稳定战斗 ID 和目标 ID 组成 `Assignment`。战斗 ID 不复用。
- `muster` 返回更新后的槽。无效报到、旧令、同场、上场未解散或休整未满均保留原值。休整检查既在发令时提供给 #8，也在进入守备时再查。任何在线守备状态和旧状态都不能替代真实报到。
- 事件按同一场分配的独立序号从 1 连续提交，时间为单调服务端运行刻。同刻以顺序号为准。先验战斗、目标、军团、人物、服役期与召令，再应用事件。拒绝缺号、倒走时钟。其他场次或已处理的序号不消耗本场顺序。重载保留完整槽，不能将同一场任务重新初始化。
- 只收服务端核实的守住目标、救护伤员或掩护撤退证据。每类最多计入一次。不从击杀、待在附近或站了多少刻推算。正当撤退完成时交 `Withdrawal.AUTHORIZED`，途中已完成的掩护先交。到这一步解除本人任务，不罚、不加分，不再收新功劳。撤退后仍需接收战役结束，不因退场、重登或跨军团提前开始下一场。

## 解散与休整

`Dismissal(restTicks)` 由 A 在战役结束时提供，休整长度为正，未定正式数值。无论在线与否，按实际战役结束运行刻消费，不能等重登才开始。只有首次解散返回 `dismissedNow=true`。仅在 `recommendation()` 非空时，以原服役期、原战斗 ID 和汇总证据向 [#24](https://github.com/smallSheep123/CrownAtlas/pull/24) 建议一笔战功，分值由 A 提供。解散与和平退役不同，保留军籍和原有责任。

示例中第 10 刻报到，第 12 刻先掩护再正当撤退，第 20 刻战斗结束。采用 9 刻测试休整，至第 28 刻仍禁止再次召回，第 29 刻允许进入 #8 的其他送达检查。期间 `onDuty()` 为假，普通活动不受限制。用相减判定边界，睡眠跳过的世界时间不进入运行刻。持久化示例为原分配、序号 3、运行刻 20、阶段 DISMISSED、证据 [COVER_RETREAT]、休整长度 9。

A 需按权威旧状态串行核对事件，将新槽、事件消费和可选的战功通知一次性提交。不要依据已落盘的证据重新发奖。被俘、失能、申诉、停战和军籍归建由各自规则处理。这里没有存储、奖惩执行、实际兵员或 Forge 接入。

```powershell
javac --release 17 -encoding UTF-8 -d build/check-service src/main/java/cn/crownatlas/service/DefenseDuty.java src/test/java/cn/crownatlas/service/DefenseDutyCheck.java
java -ea -cp build/check-service cn.crownatlas.service.DefenseDutyCheck
```
