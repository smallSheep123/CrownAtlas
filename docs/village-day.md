# 青禾的一天

从出生地沿路北行，走近马丁时先别点他。观察他什么时候抬头，离开几步，再看他会去哪里。穿过路口，转进东边的面包房。白天，面包师会到炉边和案台前做事。天黑后跟他走到靠窗的棕床。青禾客栈的住户要走另一条路，沿楼梯上二层。清晨，他们会各自回到工作处。

## 居民可以做什么

- 陆上居民短暂看向视野内的人。路过、遮挡、走远和交谈的优先级不同。迎面经过时可能互相看一眼。行走中的人保留原来的路线，不会跟着玩家掉头。船员、运粮向导、交战和入睡状态不参与。
- 马丁、玛莎、舆图商和车夫在岗位附近走动，分别查看麦子、账簿、地图和挽具。来客靠近约 4 格时停下，走远到约 5 格时继续。附近有人挡路会等一等。夜间保留交货和乘车服务。
- 青禾和白桦驿各有一名客栈住户会走到楼上的蓝床。青禾面包师和白桦铁匠各有一张新棕床。日间工作结束后沿实际通道走到床边，检查方块、位置、碰撞和占用，再调用原版睡眠。起身时等待床边能站人。睡着时不能开启对话。
- 只认指定房间的指定床。玩家放下的床、在线玩家的重生床和已有睡客的床会让给玩家。旧图区块保留原貌，不会补造床或拆改内装。没有合用床位时居民在房间里等候。想看完整两间作坊请用新世界。
- 夜间从 12500 刻开始，23000 刻后陆续起身。正在交谈时可先谈完。短暂离开后仍按同一人的岗位与路线恢复。此轮未给全图每个居民分配住房。

## 哪些逻辑可以复用

| 来源 | 取舍 |
| --- | --- |
| [原版 LookAtPlayerGoal](https://mappings.dev/1.20.1/net/minecraft/world/entity/ai/goal/LookAtPlayerGoal.html) 和 [LivingEntity](https://mappings.dev/1.20.1/net/minecraft/world/entity/LivingEntity.html) | 直接调用。VillageGlance 只申请 LOOK，交给原版控制器转头。HearthRest 使用 startSleeping、stopSleeping 和床边起身位置计算。世界里的床位与客户端姿态都跟随实际状态。 |
| [SmartBrainLib](https://github.com/Tslat/SmartBrainLib) 及 [Forge 1.20.1 版本](https://www.curseforge.com/minecraft/mc-mods/smartbrainlib/files/5654964) | 可供后续拆分感知、记忆和行为。当前居民已有岗位、行程、会话和离场恢复，暂不增设一个同时发出移动指令的系统。 |
| [Minecraft Comes Alive Reborn](https://github.com/Luke100000/minecraft-comes-alive) 和 [MineColonies 住宅](https://minecolonies.com/wiki/buildings/residence/) | 参考人物生活和住所分配。现有身份仍按本地图住户、旅人和岗位保存。不会整套替换村民、写入殖民地或新增家庭剧情。 |
| [Guard Villagers](https://www.curseforge.com/minecraft/mc-mods/guard-villagers) 和 [Human Companions](https://github.com/justinwon777/HumanCompanions) | 分别参考守卫协作与同行、巡守。原有战斗员仍由服务端结算命中和体力，跟随者不能瞬移追赶。 |

本轮没有新增外部运行依赖，也没有打包上述项目的源码、资源或动画。后续如接库或移植，按选中版本的源码协议和资源许可分别核对。

## 开发复验

1. JDK 17、Minecraft 1.20.1 和 Forge 47.4.10。运行 `./gradlew streetAttentionCheck counterShiftCheck householdCheck householdSleepCheck`。
2. 使用未占用的 Profile，运行 `./tools/RunSurvey.ps1 -Route regional_village -Distance 6 -Profile Home01`。测试世界用生存模式。不打开交谈菜单，先查来客注视、离开后走动和工作，再跟到作坊。
3. 仅测试世界把时刻切到 13200、25500。检查同一名居民走到床边前后的坐标、原版睡眠、床头占用、晨起释放和返岗。客栈旁证取自服务端实际走过的台阶和住户，镜头留在面包房。运行包不含改时间或拍摄辅助。
4. 再跑 `regional_picket` 和 `regional_hunt`，验证开局能向马丁买武器、可以离开大路，动作不会打断交互。近战取舍见[陆上近战](road-riposte.md)。
