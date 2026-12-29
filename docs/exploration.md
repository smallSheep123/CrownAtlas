# 个人探索记录（B01）

每个存档世界在服务端线程独立持有一个 `ExplorationLedger`。只存已到达的固定地点，空间随已发现的键数增长。服务端负责验证玩家实际到达、地点目录和维度。移动敌军属于临时观测，过期与视野交给侦察层，永远不把它的实体 ID 或最后位置作为地点写入。地图、标记、问路、命令和重登均不得触发 `arrive`。

```java
var ledger = new ExplorationLedger();
var key = new ExplorationLedger.Key(playerUuid, "minecraft:overworld", "town/birch");
boolean changed = ledger.arrive(key, 42L); // 仅实地采样调用。首次为 true
OptionalLong tick = ledger.firstVisit(key); // 未抵达为 empty，无写入
var restored = ExplorationLedger.restore(ledger.snapshot());
```

## 快照 v1

下表是一条记录的逻辑结构。编码、原子落盘、UUID 和整数的严格解析由 A 的适配层负责。

| version | visits[].key.player | key.dimension | key.placeId | firstTick |
| --- | --- | --- | --- | --- |
| 1 | 00000000-0000-0000-0000-000000000001 | minecraft:overworld | town/birch | 42 |

- 游戏刻为非负 long，0 有效。重复抵达保留最先写入的值，即使重放的刻更小。地点 ID 由 A 固定，区分大小写，不随显示名或列表顺序变化。负坐标样例仅用于测键隔离。
- 维度采用带命名空间的小写资源键。地点 ID 非空，拒绝空白、控制字符和未配对代理字符。按 UUID 的 Java 自然序、维度、地点 ID 升序输出。构造快照会复制、排序并验证，不可通过列表修改。恢复返回新实例。
- 未知版本、重复键（含同刻）、非法值或空引用报错。调用方保留原档和当前实例，禁止静默当空档覆盖。规则层无法识别语法有效但伪造的到访、错世界或目录缺项。

## 在项目根目录单独验证

```powershell
javac --release 17 -encoding UTF-8 -d build/check-exploration src/main/java/cn/crownatlas/exploration/ExplorationLedger.java src/test/java/cn/crownatlas/exploration/ExplorationCheck.java
java -ea -cp build/check-exploration cn.crownatlas.exploration.ExplorationCheck
```

仅验证纯 Java 模型。尚未接入 Forge、存档文件、客户端视野与地图，不覆盖实机步行、遮挡和开关地图原位。
