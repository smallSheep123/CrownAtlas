# B03i 弓手的可见位移与预判

一个弓手只保留上一次合法观察。玩家忽然转向、停步、进入掩体或在箭离弦后举盾，都可能改变实际结果。预判不会追踪已经飞出的箭。

## 接入约定

- A 按世界、维度、弓手和生命期隔离状态。服务端每个运行刻至多采样一次，给出实际离弦点、初速和当刻可见的合法目标。位置用世界方块坐标，速度用方块每刻。不得输入玩家按键、未来位置或视野外的目标。
- `Sight` 包括目标 UUID、从 1 开始的生命期和瞄点。看不见时传 `Optional.empty()`，下一状态立即清除目标。同一生命期连续两刻且三维位移不超过 0.65 格才采用水平速度。换人、失去视线、漏刻和位移跳变后只瞄当前点。高度取本刻瞄点。
- `sample` 返回更新后的状态和可选的 `Flight`。重复或过期输入没有新建议。快照只含上一刻和可选观察，初始为 -1 和空。重新接入时若无法证明观察连续，保留已处理刻，清空观察。不得恢复未发出的预判或据此补箭。
- `velocity` 为建议初速度。`ticks` 可有小数。只看无风空气中的前 34 刻。每刻先按速度移动，再乘 0.99f，竖直分量再减 0.05f。水平预判最多 7 格。逐段求箭在固定初速下能到达目标的最早时间，达到提前量上限的那一刻分两段计算。在世界坐标较大时，分段端点允许最多十亿分之一格的数值误差。无解或起点重合时没有建议。
- `path` 从离弦点开始，给出每个整刻位置和预计相遇点。A 应按实际出手参数逐段检查方块、友军及其他阻挡。射手自身速度、散布或模组改变了轨迹时需重新核对实际路径。水、风、自定义箭、跳跃预判和移动掩体均不在本模型内。

例子中离弦点为 (0, 0, 0)。同一目标在第 8、9 刻分别位于 (-0.25, 0, 18)、(0, 0, 18)。以 1.83f 格每刻发射时，预计相遇点在 X 正向 2 格以外。若目标停在 X 为 0 的位置，先前发出的箭仍沿原轨迹飞行。

预判不授予出手权。A 复核起手、可见性、弹药、射界及同一次动作后决定是否发射。命中以真实箭实体的碰撞为准，沿用唯一伤害入口。不能按预计相遇刻扣血。

## 来源与独立验证

依据项目所有者授权，参考公开 [BlockCrown 0.3.6 的 BowShot](https://github.com/smallSheep123/BlockCrown/blob/d32a0c2279ed169f7eb69f9b45a9350d58f10554/BlockCrown/src/main/java/cn/blockcrown/sim/BowShot.java) 和 [BowShotChecks](https://github.com/smallSheep123/BlockCrown/blob/d32a0c2279ed169f7eb69f9b45a9350d58f10554/BlockCrown/src/test/java/cn/blockcrown/sim/BowShotChecks.java) 中的单位、空气阻力、重力、观察上限和飞行对照。试验沿用 0.65、7、34 三个边界，初速由调用方提供。旧版多刻平滑、迭代逼近与场景状态没有迁入。这里使用连续可见样本和分段二次方程，不依赖旧工程或其他待审 PR。实验值待主审复核。

在仓库根目录用 JDK 17 运行。测试按每刻实走的结果核对折线、速度和相遇点，并覆盖同刻两次相交、切线、临界距离、负坐标、急停、转向、坏输入和重载。

```powershell
javac --release 17 -encoding UTF-8 -d build/check-combat src/main/java/cn/crownatlas/combat/ArrowForecast.java src/test/java/cn/crownatlas/combat/ArrowForecastCheck.java
java -ea -cp build/check-combat cn.crownatlas.combat.ArrowForecastCheck
```
