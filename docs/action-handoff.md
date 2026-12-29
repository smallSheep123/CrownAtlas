# B03e 跑步、交战与收势

本项验证 P2a 的交接规则。动作由当前模组或基础客户端播放。B 不加载第三方类，不重写按键、位移、伤害、体力和碰撞。建议 A 先在隔离实例决定配置和攻击归属，再做正式接入。

## 角色与时序

1. A 每个角色维护一份 ActionFlow。服务端每个运行刻传来当前姿态、设备组合 Binding 和已验证的请求序号。序号按人物生命周期严格递增，0 表示本刻没有新动作。按住按键不产生新请求。观察端不能从玩家按键推断敌意。
2. Driver.select 选择唯一攻击来源。未装时使用 BASE，Better Combat 和 Epic Fight 同时启用时拒绝双重控制。移动动画由独立姿态层或同一动作模组负责。跑步过程中进入交战，切换站姿和步法不会重复触发正在播放的动作。只有 started 才允许提交一次新的播放请求，使用 swing.request 标识该动作。画面平滑混合由播放端完成。阶段仅供展示和对照，不能作为命中或扣血事件。
3. A 按装备和动作提供真实阶段。样例 Timing(5, 7, 12, 3) 的第 0 至 4 刻为起手，5 至 6 刻为动作有效段，7 至 11 刻为收势。仅 9 至 11 刻可预留一次下一招，第 12 刻才能衔接。同一窗口取第一个有效请求，后续按键不能排一长串。A 在衔接前仍须检查体力、控制权和装备。动作模组自行管理连击时，使用它认可的请求序号，不能额外模拟一次点击。
4. 举盾取消预留动作，不能靠举盾取消现有动作占用。受伤、失能、装备版本或控制来源变化、缺失采样时清掉动作及队列，保留已消费序号和占用截止刻。换回同一武器也须改变装备版本。断线、卸载及重新附着调用 detach，拒绝旧动作补发。重复或过时采样不启动动作。禁止用动作时长修正人物坐标。

## 本机复测组合

均在 Minecraft Java 1.20.1、Forge 47.4.10、JDK 17 的独立开发实例中测试。新世界种子 143748，视距 12、模拟 6，Wayfarer 开、无光影，起点沿 tools/first.tsv 第一条路线，第三人称、铁剑，先走后跑，停稳再分两次攻击。无外部模组另测同一路线。临时世界与 QA 接线不进入正式项目。

- 组合一采用 [Better Combat 1.9.0](https://modrinth.com/mod/better-combat/version/rnhiaw3t)、[Serious Player Animations 1.1.1](https://modrinth.com/mod/serious-player-animations/version/ywhw0Jyb)、[Player Animator 1.0.2-rc1](https://modrinth.com/mod/playeranimator/version/xe2EVE6q) 和 [Cloth Config 11.1.136](https://modrinth.com/mod/cloth-config/version/t8TXrZvZ)。对照预设仅在独立客户端关闭移动动画模组的 swordAttack，running.speedMultiplier 试用 0.97。战斗模组接管挥剑，攻击速度、实际移动速度和伤害配置保持原值。
- 组合二单独使用 [Epic Fight 20.9.7](https://modrinth.com/mod/epic-fight/version/20.9.7)。分别检查赶路与战斗状态，不能只凭启动成功或挥手认定已切到战斗姿态。
- 组合选自项目授权对照的 [BlockCrown 0.3.6](https://github.com/smallSheep123/BlockCrown/blob/d32a0c2279ed169f7eb69f9b45a9350d58f10554/BlockCrown/README.md) 及新增加的移动动画。只在本机调用已发行的外部模组并测试配置。Serious Player Animations 与 Player Animator 项目标注 MIT，Cloth Config 标注 LGPL，Epic Fight 的代码和[素材条款](https://github.com/Antikythera-Studios/epicfight/blob/1.20.1/LICENSE-ASSETS)分开。Better Combat 的发布页和该版本包内声明存在差异。未复制其代码、动画或其他资源，不附模组和配置文件，发行前由项目负责人逐项核对许可。

未验证正式多人联机、真实伤害结算、安装包和长期存档。时长为实验参数，独立入口 ActionFlowCheck 不需要动作模组。
