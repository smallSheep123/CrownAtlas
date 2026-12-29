# 绕盾时两条路在半途相交

[目的地分配的复核意见](https://github.com/smallSheep123/CrownAtlas/pull/38#issuecomment-8197970208) 指出，两个空位不同，抵达时仍可能撞人。本实验只检查近战角色下一步的空间。无旧版实现或资源，无前置分支依赖。不会移动玩家、修改寻路或参与扣血。

## 交给服务端的接口

- A 按世界、维度与交战区域建立唯一的 `scene`。两支队伍、不同目标、共用过道的角色一起取样。只收附近同一刻的完整输入，不能按阵营各算一份。
- `Step(actor, waitingSince, body, sweep)` 使用 UUID、连续等待开始的服务端运行刻、当前碰撞箱与本步完整占用范围。坐标用世界方块，`Box` 按最小 XYZ、最大 XYZ 排列，三个轴上都须有正长度。面接触允许，体积重叠拒绝。
- `sweep` 是包含当前、途中和结束姿态的轴对齐包围盒。直走时可沿本步位移扩展实体碰撞箱。上台阶、先横走再前进、动作带位移时要覆盖全部中间位置。只给终点会漏判。输入不足以确定安全范围时不要提出移动。玩家、旁观者和停步者将当前占用区域同时填给两个字段，只作阻挡，结果不包含其移动建议。
- `new MeleeClearance(scene, -1)` 开始。调用 `propose(scene, now, batch)` 得到本批建议。先保存 `Plan.next` 中的场景和刻，再按 `moves` 复核本刻动作。恢复时拒绝同刻、旧刻或其他场景，不重放历史指令。首次时间、等待资格与生命期由服务端校验。

## 一次交叉

两人同层。甲从西向东，乙从北向南。两条路线在中间一小块空地交叉。

| 测试输入 | 甲 | 乙 |
| --- | --- | --- |
| 甲等候更久，或同时等待且甲的 UUID 排在前面 | PROCEED | YIELD |
| 等候时间交换 | YIELD | PROCEED |
| 第三人挡住甲的终点，不挡乙 | OCCUPIED | PROCEED |
| 两人对向换位，都要穿过对方当前的位置 | OCCUPIED | OCCUPIED |

`OCCUPIED` 表示碰到当前身体，即使对方已准备离开也要等。`YIELD` 只让给已经获准的本步，未走成的请求不会另占一条路。`PROCEED` 允许尝试，执行前还要核实生命期、地形、视线、实际动作、碰撞和当前批次。若人突然停步，后者也不能踩进那人的起点。下一刻清除旧建议，按新位置重算。成功通过或取消意图后，A 重置该角色的等待起点。

整步包围盒可能让斜走的人多等，换来对中断和不同执行顺序的保守处理。已经挤在一起或面对面堵死时，双方需要重新选路，此处不强行挤开。单批最坏做平方级比较，存储量随附近人数线性增长，不扫描世界。

## JDK 17 验证

```powershell
javac --release 17 -encoding UTF-8 -d build/check-combat src/main/java/cn/crownatlas/combat/MeleeClearance.java src/test/java/cn/crownatlas/combat/MeleeClearanceCheck.java
java -ea -cp build/check-combat cn.crownatlas.combat.MeleeClearanceCheck
```

测试独立枚举 3 × 3 小场地上两人各自的起终点，用经过的小格集合核对 6561 种组合，反转每批输入复测。另验交叉、让行、阻挡、换位、错层、刚好接触、负坐标、异常、重送与重载。
