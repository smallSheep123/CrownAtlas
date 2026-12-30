# 自愿报名与和平退役（B02e）

`ServiceConsent` 只回答本人在这次会面是否同意办理。玩家不报名就一直是平民。报名后可以带伙伴离营数天、错过普通战斗或拒绝日常军务，这些都不产生服役事件。小兵没有公兵指挥权。合法退役后恢复自由身份，原服役期归档。此规则不改玩家位置、同伴、战功或军饷。

## A 端提供的事实

- 按世界和玩家 UUID 隔离。由服务端验证当前军营、军团、接待人是否仍可办理和双方是否仍在现场。`Desk(camp, legion, revision)` 的前两项是稳定 ID，正整数 revision 在告知条款改变时更新，不回退复用。离场、跨维度、接待人离开均令 `Visit.desk` 为空。
- `Visit.serving` 来自现役军籍，无现役时为空。军团与服役期 UUID 必须同时相符才能退役。`atPeace` 由所属军团给出，只约束和平退役。`bindingDuty` 表示现在有阻止变更的正式义务，例如已落实送达且仍需履行的重大召回。普通邀约、预警、他军调令和自由离营不算。不借退役清除既有责任。
- `Form` 由服务端签发。报名预留未使用过的新服役期 UUID，退役使用现役 UUID。每玩家的会话号从 1 递增，跨军团和服役期共用同一序列，允许跳号，到 `Long.MAX_VALUE` 停发，不能回绕。身份、会话和军籍事实不得由客户端自报。

## 一次办理

1. 服务端已向本人展示该军团当前版本的重大召回义务，才以 `recallDutyShown=true` 调用 `present` 受理报名。退役无需重读报名说明。新会话即使资格不符也会取代旧会话，展示本身没有军籍效果。
2. 会面结束、军籍、条款或责任发生变化就调用 `refresh`，用返回值替换旧状态。不能等回到原地才检查。断开、读档只按玩家恢复 `resume(player, lastSession)`，不恢复未回答的表单。存储示例为玩家 UUID 与 `lastSession=17`，下次会话至少为 18。
3. 以发包者、会话号、明确选择及重新核实的现场事实调用 `answer`。异人或过期回答不消耗当前表单。本人关闭、拒绝传空选择，选错操作、资格已变也会关闭本次办理。只有相符的明确确认才返回 `approved`。
4. 例如会话 18 在北营为玩家 P 预留新一期 T，说明后本人确认 `ENLIST`。A 串行校验并保存 `Decision.after`，同一事务内仅一次将允许的操作交给 [军籍规则 #24](https://github.com/smallSheep123/CrownAtlas/pull/24)。T 从平民开始，收到第一条入伍事件后成为小兵。会话号与军籍事件序号独立。退役只向该现役期传一次 `RETIRE`，公兵归建另由 A 处理。下次入伍换期。不可在同一份旧状态上并发结算或重复使用批准结果。

独立规则不依赖其他评审分支。未接实体、军营、交互界面、存档或网络。

```powershell
javac --release 17 -encoding UTF-8 -d build/check-service src/main/java/cn/crownatlas/service/ServiceConsent.java src/test/java/cn/crownatlas/service/ServiceConsentCheck.java
java -ea -cp build/check-service cn.crownatlas.service.ServiceConsentCheck
```
