# 公开近战对照（B03a）

来源为 [BlockCrown 0.3.6 的 sim 目录](https://github.com/smallSheep123/BlockCrown/tree/d32a0c2279ed169f7eb69f9b45a9350d58f10554/BlockCrown/src/main/java/cn/blockcrown/sim) 中的 Motion、Fencing，以及同一提交的 FencingChecks。旧版 mods.toml 标注 All Rights Reserved。本次按项目授权在本地验证公开行为，独立编写测量入口，仅记录输入输出。未复制旧实现或资产，不假定拥有其再分发许可。未使用 rc.4。

| 动作 | 从起手至接触（服务端刻） | 总时长（刻） | 最远接触（方块） | 朝向余弦下界 |
| --- | ---: | ---: | ---: | ---: |
| CUT、REVERSE | 8 | 18 | 2.78 | 0.15 |
| CHOP | 11 | 21 | 2.78 | 0.58 |
| THRUST | 7 | 17 | 3.65 | 0.55 |
| BASH | 6 | 16 | 2.47 | 0.15 |
| RIPOSTE | 6 | 16 | 2.95 | 0.55 |
| BREAK | 14 | 27 | 3.08 | 0.90 |
| JAB | 8 | 18 | 2.72 | 0.67 |

- Motion.within 接收距离平方，边界可中。小于 0.36 方块² 时背向也能命中，恰为 0.36 时背向失效。该例外供 B03b 复核。动作重新附着时恢复已过刻数，过期封顶于总时长。这里没有验证旧存档是否保留反击窗口。
- 对正面 CUT 举盾 2 至 10 刻有效，朝向余弦必须大于 0.48。刻 40 成功截击，最晚刻 63 可答，刻 64 失效。刻 45 对原对手的输入伤害 8 产生额外 4，重送为 0，换对手为 0。下一次有效截击最早刻 55。
- 此表只描述历史行为。新作不读按键、不自动追击或清场，B03b 另验实际接触、遮挡、移动及风险，最终参数待实机授权。

## 复现

默认命令只检查样本结构。第二段需要可信、干净、单独检出的指定提交和 JDK 17。四个旧类只存在本地临时输出目录，未加入项目构建。

```powershell
javac --release 17 -encoding UTF-8 -d build/check-combat src/test/java/cn/crownatlas/combat/MeleeBaselineCheck.java
java -ea -cp build/check-combat cn.crownatlas.combat.MeleeBaselineCheck

$repo = '../BlockCrown'
if ((git -C $repo rev-parse HEAD) -ne 'd32a0c2279ed169f7eb69f9b45a9350d58f10554' -or (git -C $repo status --porcelain)) { throw 'Check reference' }
$sim = "$repo/BlockCrown/src/main/java/cn/blockcrown/sim"
javac --release 17 -encoding UTF-8 -proc:none -d build/check-combat/old "$sim/Motion.java" "$sim/Fencing.java" "$sim/SiegeBallistics.java" "$sim/Windlass.java"
if ($LASTEXITCODE) { throw 'Compile failed' }
java -ea -cp 'build/check-combat;build/check-combat/old' cn.crownatlas.combat.MeleeBaselineCheck --legacy
```
