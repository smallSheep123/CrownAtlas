# 一次放箭对应一支实箭（B03q）

本实验只验证普通单发弓的一次交接。由 A 选择唯一的生成和消耗入口，B 只给出不可变的候选状态。试验不包含穿透、多重射击、无限、拾取、伤害与存档格式。

## 先确定归属

- A 按世界、维度、射手 UUID、生命期、动作号找到**同一份**记录。生命期与动作号从 1 起。每个动作只建一次，保存原先选定的来源，不能为另一来源另开记录。旧动作退场后仍须拒绝旧号。动作来源见 [动作交接 #34](https://github.com/smallSheep123/CrownAtlas/pull/34)。
- `arm(shot, due, expected)` 记录预计离弦的服务端运行刻与弓、弹药两个修订号。修订号从 0 起，换回原物也要变更。换来源、失去控制、收弓或失去连续性时用原动作 `cancel`。取消只能终止还没交出的动作。
- 本次放箭回调传 `Release(shot, current, candidate, cleared)`。候选 UUID 由服务端分配，与射手和其他箭均不同。A 核实来源、当前资格、弓箭和资源、[射界 #81](https://github.com/smallSheep123/CrownAtlas/pull/81) 与 [动作窗口 #12](https://github.com/smallSheep123/CrownAtlas/pull/12)。全部通过才传真。不得根据动画阶段、准星或客户端自报放行。

## 哪一步能动用实箭

第 20 刻放箭，装备修订为 7 和 3。第 19 刻提前回调不消耗机会。第 20 刻有效回调将状态从 `ARMED` 推至 `PENDING` 并锁定箭 A。相同动作再提议箭 A 或 B 都不获准。到第 21 刻才第一次提议、当刻条件不符或装备已变更都转为 `CANCELLED`。来源不符的回调不能抢占或取消原动作。

1. 只有 `propose(now, release)` 返回 `submit=true` 且成功核对旧状态、原子换入新状态的调用方能继续。两份旧快照都可能提出请求，不能各执行一次。先锁定动作与候选箭，再交给唯一入口。
2. A 在原入口核实一支箭的生成与对应的一次资源消耗。若原版或动作模组已经负责，不要再生成或扣箭。仅观察回调时本规则不能代为阻断重复实体。实体加入世界本身不能证明库存也已正确更新。
3. `confirm(now, shot, candidate, evidence)` 只接受原动作和原箭。在两项均已确认时用 `COMMITTED` 得到 `FIRED`。确认均未发生或已完整撤回时用 `NOT_COMMITTED` 得到 `FAILED`。终态不补射。只完成一部分、区块未加载、箭消失或回执迟到时用 `UNKNOWN`，保留 `PENDING` 并由 A 对账。不能靠超时决定重试、退款或扣款。
4. 恢复时按值重建 `(shot, due, expected, state, arrow)`。只有待确认、成功和失败的状态含箭 UUID。已交出的箭保留旧射手归属，不能改绑重生后的射手。未交出的动作在断开时取消。持久化和崩溃恢复需由 A 验证。
5. `owns` 只用来核对原箭的归属。箭实际碰到谁、盾是否生效仍由当场物理事件确定，交给 [接触判定 #36](https://github.com/smallSheep123/CrownAtlas/pull/36)。不可将放箭等同于命中预瞄的目标。

## JDK 17 独立检查

```powershell
javac --release 17 -encoding UTF-8 -d build/check-combat src/main/java/cn/crownatlas/combat/ArrowHandoff.java src/test/java/cn/crownatlas/combat/ArrowHandoffCheck.java
java -ea -cp build/check-combat cn.crownatlas.combat.ArrowHandoffCheck
```
