# RosiEchoes

**个人异闻、原址追忆和积分兑换。**<br>
Personal exploration events, memory trials at cleared sites and a points shop.

0.2.0 · Paper / Folia 1.21.11 · Java 21 · [MIT](LICENSE)

## 0.2.0 文件迁移 / Storage upgrade

从 `plugins/RosiEchoes/` 迁移配置。积分、每日上限和场地记录继续使用玩家持久数据键 `rosiechoes:points_v1`。请同时备份世界的玩家数据。

The upgrade copies the configuration from `plugins/RosiEchoes/`. Balances, daily limits and site records keep the same `rosiechoes:points_v1` player data key. Include world player data in your backups.

| 旧目录内 / Legacy path | 相对于 `plugins/rosidis/public/` / New relative path |
|---|---|
| `config.yml` | `config/echoes.yml` |

1. 停服并备份插件目录和世界。首次迁移需额外空间存放备份和工作副本。替换 JAR，完整启动。每个插件可独立升级。<br>
   Stop the server and back up plugins and worlds. Allow disk space for both a snapshot and a working copy. Replace the JAR and start the server. Each plugin upgrades independently.
2. 有旧文件时，先按新路径生成 `backups/echoes-v1/files/` 和 `SHA256SUMS`。在 `backups/echoes-v1/` 下运行 `sha256sum -c SHA256SUMS` 可核对快照。源文件保持原样。<br>
   The first migration snapshots legacy files under their new paths. Run `sha256sum -c SHA256SUMS` in `backups/echoes-v1/` to verify that snapshot. Originals stay in place.
3. 符号链接、不同内容的同名文件或校验失败会中止迁移。根据日志检查冲突后重启。保留 `system/migration/echoes-v1.done`。完成后只编辑新目录。<br>
   Links, differing files at the same path or failed checks stop migration. Resolve the reported conflict and restart. Keep `system/migration/echoes-v1.done`. Edit only the new paths once complete.

首次快照只反映升级时的状态。平时请备份整个 `plugins/rosidis/public/` 和世界。回滚前先保存最新进度，再恢复同一时间点的插件、配置和存档。

The snapshot covers the upgrade only. Back up the entire `plugins/rosidis/public/` tree and worlds regularly. Preserve new progress before restoring a matched set of plugins, data and worlds.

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

[config/echoes.yml](src/main/resources/config.yml) 设置重置时区、每日上限、活动积分、邀请间隔和商店。默认异闻 4 分、追忆 8 分，每日合计最多 16 分。邀请间隔设为 0 可关闭自动邀请。商店只生成普通物品，不使用自定义名称或物品标签，不提供鞘翅。分数、每日限额和场地记录保存在玩家持久数据 `rosiechoes:points_v1`。升级前请备份玩家数据和原配置。

Configure the daily time zone and cap, participation rewards, invitation interval and shop prices in `plugins/rosidis/public/config/echoes.yml`. Defaults are 4 points per event and 8 per memory, capped at 16 per day. Set the invitation interval to zero to disable invitations. The shop delivers plain items and disallows elytra. Balances and daily limits use the player's persistent `rosiechoes:points_v1` record. Back up player data and configuration before upgrading.

## 构建 / Build

在本项目目录使用 JDK 21 和 Maven 执行 `mvn clean verify`。产物为 `target/RosiEchoes-0.2.0.jar`。

Use JDK 21 and run `mvn clean verify` at the project root. The output is `target/RosiEchoes-0.2.0.jar`.
