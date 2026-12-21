# RosiEchoes

**个人异闻、原址追忆和积分兑换。**<br>
Personal exploration events, memory trials at cleared sites and a points shop.

0.1.0 · Paper / Folia 1.21.11 · Java 21 · [MIT](LICENSE)

## 使用 / Play

输入 `/echoes` 开始。蓝色光点围绕起点出现。按照动作栏提示转身，对准浮光并按住潜行键一秒，直到完成全部目标。每轮一分钟，离起点超过八格、下线或离开原场地即结束。粒子和声音只发给本人。

Use `/echoes`. Turn toward each blue light and hold sneak for one second while aiming. Each trial lasts up to a minute. Leaving the site, moving over eight blocks away or disconnecting ends the trial. Only the participant receives particles and sounds.

| 指令 / Command | 中文 | English |
|---|---|---|
| `/echoes event` | 在当前位置开始异闻，每日最多奖励两次 | Start a personal event. Up to two rewarded events per day. |
| `/echoes memory` | 在已通关的场地追忆。同一原址仅一场，复召会中止追忆 | Start a memory at a cleared encounter. One trial per site. Reactivating the encounter ends the trial. |
| `/echoes shop` | 每次兑换一个普通原版物品，请预留背包空位 | Redeem one plain item at a time. Keep one inventory slot free. |
| `/echoes leave` | 结束当前活动 | End the current activity. |
| `/rosiechoes status` | 控制台、OP 或 `rosiechoes.admin` 查看联动状态 | Check integrations from the console or with operator or admin permission. |

追忆有逆行和分影两种变化。逆行要求人按原路返回，分影会出现紫色干扰。每人每天每处奖励一次，最多八处。超过当日分数上限仍可练习。活动不召唤实体，不修改世界、战斗、箱子、原首领或其他玩家的状态。

Memory trials either retrace a sequence or add purple decoys. Rewards are limited to one per player per site per day, up to eight sites. Practice remains available after reaching the daily limit. Trials leave the world, entities, original encounters and loot unchanged.

## 配置与联动 / Configuration and integrations

安装在 `plugins/`，完整重启。可选的 `RosiStructGPT` 提供 `encounterAtV1(Location)` 只读场地查询。可选的 `RosiCodex` 提供 `registerPageV1` 图鉴入口。缺少场地接口时追忆关闭，异闻和商店仍可使用。插件按公开接口检测能力。

Install under `plugins/` and restart fully. The optional RosiStructGPT integration uses `encounterAtV1(Location)`. RosiCodex can provide a journal entry through `registerPageV1`. Events and the shop remain available without either dependency. No client resource pack is required.

[config.yml](src/main/resources/config.yml) 设置重置时区、每日上限、活动积分、邀请间隔和商店。默认异闻 4 分、追忆 8 分，每日合计最多 16 分。邀请间隔设为 0 可关闭自动邀请。商店只生成普通物品，不使用自定义名称或物品标签，不提供鞘翅。分数、每日限额和场地记录保存在玩家持久数据 `rosiechoes:points_v1`。首个公开版本使用独立账本，不会自动读取其他实现的余额。升级前请备份玩家数据和原配置。

Configure the daily time zone and cap, participation rewards, invitation interval and shop prices in `plugins/RosiEchoes/config.yml`. Defaults are 4 points per event and 8 per memory, capped at 16 per day. Set the invitation interval to zero to disable invitations. The shop delivers plain items and disallows elytra. Balances and daily limits use the player's persistent `rosiechoes:points_v1` record. This initial public version does not import balances from other implementations. Back up player data and configuration before upgrading.

## 构建 / Build

在本项目目录使用 JDK 21 和 Maven 执行 `mvn clean verify`。产物为 `target/RosiEchoes-0.1.0.jar`。

Use JDK 21 and run `mvn clean verify` at the project root. The output is `target/RosiEchoes-0.1.0.jar`.
