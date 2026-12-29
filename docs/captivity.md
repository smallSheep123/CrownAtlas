# 被俘与免费获释的计时边界

按 [P2b 军籍](https://github.com/smallSheep123/CrownAtlas/blob/f60e9331f496bfb549b5cfa3cf56f0eeb9a05069/docs/roadmap.md) 做的纯 Java 验证。P1 和 P2a 保持关闭。无旧版代码、存档、依赖或全局时钟。

## 服务端顺序

1. A 按世界和玩家各保留最近一条记录。用当前倒地时的玩家 UUID 和生命期组成 `Defeat`，核实当前生命期、倒地状态、追击和救护。只有 `ENABLED`、`DOWN`、`CAPTOR_CONFIRMED` 三项同时成立，且没有有效救护或恢复保护时才可调用成功。救护、俘获、直接脱险三选一。旧事件不能充当新事实。
2. `capture` 只尝试入俘。关押中不得改派新败绩或重置起算刻。获释记录须保留，下一次只接受同一玩家更大的生命期、更晚的时刻，仍须重做资格检查。
3. 从入俘当刻开始，每个在线服务刻和读档恢复时都先对已有记录调用 `advance`。使用服务端累计的个人在线运行刻，离线和真暂停不增加，睡眠跳日不加速。被俘与失能重叠时关押计时继续，召回暂停。没有输入时传 `Optional.empty()`。有免费放行请求时传请求对应的败绩，时刻仍取当前服务端值。无需钱、操作菜单或等待才能选择放行。
4. 只有 `HELD` 首次变成 `RELEASED_FREE` 或 `TIME_LIMIT` 时提出一次获释。A 同次保存败绩、关押和恢复状态，沿用原败绩，禁止重复扣损。先解除追击，再按现场同侧安全点、后备脚点与保护规则恢复，禁止跨区传送。保护期内禁止再次俘获。恢复操作后处理召回，保留原消耗，必要时按被迫增加的合法路程补差一次。

## 快照与时限

`Captivity(Defeat(player, life), enteredAt, observedAt, status)` 是不可变值。例，生命期 7 在第 100 刻入俘，四种输入独立起算。

| 当前在线刻 | 匹配的免费请求 | 状态 | observedAt |
| ---: | --- | --- | ---: |
| 100 | 有 | RELEASED_FREE | 100 |
| 2499 | 无 | HELD | 2499 |
| 2500 | 有 | TIME_LIMIT | 2500 |
| 2700 | 无，跨过上限才再次采样 | TIME_LIMIT | 2500 |

`observedAt` 在终态冻结为实际的放行刻。关押区间为左闭右开，最多 2400 在线运行刻。延迟采样时按截止刻拆分，不把迟到的 200 刻额外计作关押，仍失能的时段单独停召回。重建时拒绝非正生命期、逆序、超时仍关押、错位的超时终态及无法表示截止刻的输入。A 负责持久化版本、完整字段校验、世界隔离和幂等落账。这里不生成新存档，也不启用实际俘获。

## 独立复测

在仓库根目录使用 JDK 17。

```powershell
javac --release 17 -encoding UTF-8 -d build/check-recall src/main/java/cn/crownatlas/recall/Captivity.java src/test/java/cn/crownatlas/recall/CaptivityCheck.java
java -ea -cp build/check-recall cn.crownatlas.recall.CaptivityCheck
```
