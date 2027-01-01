# SinCrown · Development

Minecraft 1.21.1 · NeoForge 21.1.268 · Mojmap · JDK 21 · Gradle 9.3.1。开发约束见 [AGENTS.md](AGENTS.md)，安装与游戏说明见 [README.md](README.md)。

整合包作者请参阅 [整合包接入指南](MODPACK_INTEGRATION.md)：配置、估值与怪物标签、技能树、指令返回值、FTB Quests 进度和 KubeJS 事件示例。

## v0.8.0-phase3 · 路西法 · 协议 14

`FirmamentRealm.summon` 校验维度、权限、触及和六域通关记录；`kindle` 在生成成功后才消耗同叠三印。`Lucifer` 以王座为原点，生命为 `世界位阶单人生命（340/460/620/820/1050/1320/1620）× (1 + 0.5 × (人数 − 1))`，再应用服务端倍率与上限。`LivingDamageEvent.Pre` 在承伤系数后调用 `SlothDamage.limit`，`Post` 先于傲慢追加穿甲伤害记账。只有 `CORES` 期本体损血和破盾累计 12% 打断进度。机关靠 UUID 恢复，`lights` 的低六位保存亮柱，第七位保存王庭旋转方向。`LuciferFx` 使用同步的锁线、亮柱和结束刻渲染；服务器在最后一刻重新检查遮蔽与水平距离。

| 状态 | 服务端时序 |
| --- | --- |
| `MIRRORS` | 120 刻，两镜冠；打断 80 刻承伤 140%，前三次掉片；失败对全队施加 30% 最大生命的威压并震退，恢复 8% 生命、20 盾。 |
| `CORES` | 120 刻，常态承伤 80%，破三核或打满进度后 100 刻承伤 150%。失败末刻判定未亮柱，`SKYFALL` 为 30 刻后摇。 |
| `SWEEP` | 常态承伤 65%，三次独立锁线，每 20 刻一次穿甲结算。`IMBALANCE` 50 刻承伤 160%，`JUDGMENT` 30 刻，终点半径含 5.5 格，命中造成目标最大生命 85% 的基础伤害并恢复 5% 生命、18 盾。 |

`LuciferRewards` 按 UUID 快照发放，`pride_rewards` 可累计，`winners_pride` 用于核验个人进度。`PrideItems.ASCENDED` 为持久化、同步的布尔组件；`pride_guard` 保存重击保护的下次可用刻。`LuciferTests` 包含临时维度献印、阶段锁和嵌套伤害、实景柱体、读档、定向掉落及锻造回归。`tools/art_pipeline/lucifer.py` 校验 24 骨与动作首尾帧，预览见 [图集](tools/previews/lucifer_atlas.png)、[横斩](tools/previews/lucifer_sweep.png)、[奖励](tools/previews/lucifer_rewards.png)。`LUCIFER` 的 12 条单声道音效由 `sfx_builder.py` 混录，原版辅音在 `ModSounds` 分层播放。

## v0.8.0-phase2 · 倒悬天穹 · 协议 14

`FirmamentIslands` 以 Y=111 为地面，48 格一座主岛。`firmament_structures.py` 生成刚性单件，模板底层与地面齐平，塔箱和王座相对高度分别为 29、5。王庭六柱相对王座中心为 (±11,0)、(±5,±9)，各 3×3×10，半径 13～16 为无障碍环道。`FirmamentTests` 在临时存储中加载正式维度，检查双向传送目标、回调、开箱跳过和王庭环道；客户端换维动画另验。

`firmament_art.py` 从本地 `firmament_ivory.png` 分离王冠并生成周期天球。`firmament_mobs.py` 打包两套 64 像素骨架。`FIRMAMENT` 含 12 个事件、13 个文件，蓄力和吟唱分别长 24、20 刻。`SinResonanceManager` 为每个目标上的傲慢玩家独立计时，六罪主修接力仍使用原有池。`PrideEcho` 只传递数值；`PrideReflection` 复用射线裁剪与位移落点。

## v0.8.0-phase1 · 傲慢 · 协议 14

`Pride` 使用服务端伤害容器移除防御减量，在 `LivingDamageEvent.Pre` 保留非通用保护、封顶并消耗轻蔑盾。`pride_pierce` 绕过护甲和受击间隔，继续走魔君阶段锁。六域奖励采用各自的有效贡献名单，其他首领按实际损血或吸收记录。`pride_karma` 保留最近 1200 刻的发放记录，前 40 全额、随后减半、上限 60，跨死亡保存。仅本人收到 `pride_hud`。

`PrideTests.sustainedWither` 使用原版 300 最大生命凋灵，每轮记录实际损血并补回。1100 业力、9 攻、空印记槽，240 刻内 20 次满蓄、4 次剑压、2 次裁决、1 次敕令，不开王座。技能节点 `required_realms` 取 0～6，缺省 0。`/sincrown boss clear pride` 只赠予王座，不改变世界通关数。

## v0.7.1 · 六途径、六罪域与六魔君 · 协议 13

`envy`、`greed`、`wrath`、`gluttony`、`sloth`、`lust` 各开放 12 个节点，对应倒影裂隙、沉没黄金圣库、烬裂熔渊、腐蜜饕渊、沉眠钟域、残香花苑。六域平行开放，不以主途径或既有通关顺序设门槛。七树校验和傲慢的 2/4/6 阶梯仍保留。`Milestones.world` 按不同罪域的世界通关数判定三冕，不按位阶或个人击杀数推算。

### 色欲 · 协议与结算

- `SinNetwork` 的 `cast_skill` 只提交按键意图。`LustState` 在服务端裁剪视线、维护以施法者为单位的魅惑关系；`lust_hud` 仅发本人，`lust_links` 发给追踪者和自己，新追踪者补快照。换维、退出或死亡清空连线、痴痛、剧场和绯红盾；滚动业力 `lust_karma` 与替死冷却 `lust_oath` 持久化并跨死亡保留。`LustHud`、`LustFx` 与 `LustOutlineMixin` 仅在客户端表现，不向服务端回传伤害或目标列表。
- `LustState.canMark` 对非队友玩家始终通过 `SinTargets.canTarget` 校验 PvP，已建立的连线也会复核。创造玩家不可连线，同队玩家由 `lustAllowAllyTransfer` 控制。非玩家目标仅在该开关关闭时走常规目标规则，含 `allowSkillsHitVillagers`。`LustCombat.redirect` 在护盾前分摊，主修觉醒将单敌与多敌的代伤分别放大至 2.2 倍和 1.5 倍，再乘本次受击前的主业力倍率。同队玩家保留原份额。剧场逐个镜像完整份额，单首领保留单标倍率并额外积蓄 50% 代伤痴痛。`LustTransferDamage` 走正常伤害与阶段锁，不递归触发武器、共鸣或代伤。`LustSkills` 先冻结各目标的痴痛池，再结算引爆与传递，避免同次施法重复兑现。
- `lustPowerScale` 控制代伤和技能等倍率。痴痛上限、誓约伤害、棘吻基础与引爆伤害读取主倍率，常态主修代伤使用防御倍率。`SinResonanceManager` 注册六途径共 15 对，`CrossSkills.garden` 分派五种色欲组合，保留 PRE/POST、混搭、三罪与双冕；色欲的代伤、引爆、击杀和共鸣业力经过 `KarmaWindow`。`LustEcho`、`LustReflection` 限制嫉妒 Z/B 的 240 刻快照与一次轮换重施，来源是色欲玩家、瓷面舞偶或棘冠花妖，不搬运原连线。

### 残香花苑 · 阿斯蒙蒂斯

- `GardenRealm.LEVEL` 为 `sincrown:crimson_garden`，`GardenTerraces` 生成地形。`GardenPortal` 独立保存 `garden_return`。`Guidance` 与 `Wayfinding` 按 `garden_key`、`vow_seal` 在 `rose_pavilion` 和 `crimson_theater` 之间切换。`GardenRealm.summon` 检查维度、触及距离和权限，`kindle` 检查同叠三印、难度、附近首领与净空，只有 `addFreshEntity` 成功才消耗生存玩家的花印。
- `GardenMob.BOSS / DECOY / CENSER` 注册 `asmodeus`、`puppet_decoy`、`scent_censer`。`Asmodeus.initialize` 锁定祭坛与位阶；48 格内有效参战人数按 1～4 缩放，人数变化保留生命比例，无人暂停。生命基数取 `BossScaling.RITUAL` 的世界位阶表，每多一人 +50%，再经 `SinCrownConfig.scaleBoss` 缩放、封顶。`GardenLink` 保存所有者 UUID、同步实体 ID。
- `Asmodeus.listen` 在 `LivingDamageEvent.Pre` 先算当前承伤倍率，再调用 `SlothDamage.limit` 锁 65% / 30%；`Post` 只按实际损血和破盾向来源玩家记贡献。两类机关都能记贡献，但只有 `CENSERS` 期间本体损失才推进 12% 打断计量；按当次最大生命折算进度，避免增减队员时重置。

| 服务端动作 | 结算边界（20 刻/秒） |
| --- | --- |
| `DECOYS` | 120 刻内破两偶，`STAGGER` 80 刻、承伤 ×1.4，前三次各掉 1 份瓷偶丝束；超时回 8% 最大生命、补 18 盾并震退。 |
| `CENSERS` | 常态 ×0.8。120 刻内拆三灯或本体实损达标，`STAGGER` 100 刻、承伤 ×1.5，参战者各回 6 血、得 6 盾。否则当刻按 `sheltered` 裁决，`CURTAIN` 仅后摇 30 刻；射线须穿过指定玫瑰柱并通过实际柱体检查。 |
| `WALTZ` → `BOW` → `STRANGLE` | 常态 ×0.65。60 刻三刺，每刺独立锁线；鞠躬 50 刻承伤 ×1.6，随后绞杀 30 刻。红环用后两段共 80 刻计时，固定金线按水平距离 ≤5.5 格在末刻结算一次，命中回 5% 最大生命、补 16 盾。 |

`AsmodeusRewards.complete` 先按贡献者 UUID 快照调用 `SinEngine.completeDimension`，再逐人 `reserveLust`、`claimLust`。个人首胜才推进位阶，`lust_rewards` 按人累计待领份数；重登或重生只补领，不重放通关事件。每份发一枚迷心权柄和一颗核心，背包已满时剩余物品定向掉落；`grantCapstone` 永久赠予槽 4。`Milestones.refresh` 根据 `hasTheater()` 补两项个人进度。

### v0.7.1 资源与回归入口

- [色欲装备与 HUD](tools/art_pipeline/lust.py)、[花苑美术](tools/art_pipeline/garden_art.py)、[原生怪](tools/art_pipeline/garden_mobs.py)和[建筑](tools/art_pipeline/garden_structures.py)由资源管线生成。回读花亭藤阶与中心箱、剧场四处 3×3×10 玫瑰柱及环道净空。对照[原生怪图集](tools/previews/garden_mob_atlas.png)和[魔君图集](tools/previews/asmodeus_atlas.png)及各动作四视图复查轮廓、关节与发光层。[阿斯蒙蒂斯生成器](tools/art_pipeline/asmodeus.py)采用 128×128、24 骨、八种动作加死亡动画；两种机关各用独立骨架与循环 `idle`。按 20 Hz 含首尾帧回读几何与动作，检查离地净空。
- **全量核对口径，不是通过记录**：48 方块、115 物品、40 种实体、36 套骨架、14 座结构、48 配方、44 项进度（含 `stasis_bow`）。声音事件 238 个、OGG 文件 245 个，环境变体分开计。核对 `lust_*`、`garden_*` 与 12 个 `asmodeus_*` 事件的注册、双语字幕、44.1 kHz Vorbis 实际解码和原版叠音。
- `LustTests.sustainedBossDuel`：1100 初始业力、9 攻击、无剧场，固定凋灵 12 秒，按每 12 刻一次普攻、每秒 8 点来伤及各两次 R/V/Z 检查存活与 65～85 DPS。此场景不模拟魔君阶段锁。
- `LustTests`、`sin.CrossPathTests`、`LustEchoTests` 覆盖连线、代伤、五组双罪双向触发、混搭、三罪和技影。`GardenTests`、`GardenMobTests` 检查维度、寻路、建筑和原生怪。[AsmodeusTests](src/gameTest/java/com/sincrown/garden/AsmodeusTests.java) 检查献印、缩放封顶、代伤和懒惰溢出锁血、末刻破偶、双路线打断、实景遮蔽、金线边界、暂停读档、离线补领与重复胜利。
- **仍需单独实测**：在普通存档做自然生成、往返和三印召唤；用同构建的独立服与多客户端核对各自轮廓、绯丝与原版发光、柱后读条、鞠躬计时、视听同步、背包溢出和重连补领。资源静检或 GameTest 不替代这些体验检查。

### 懒惰 · 输入、伤害与共鸣

- `SinNetwork` 保留 `cast_skill` 给非懒惰绑定。懒惰原生与混搭都走 `skill_press` / `skill_release`，只上传槽位、配对序号和释放时的取消标志。`SlothInput` 按服务端游戏刻计时，5 刻入架势、40 刻自动释放；释放时复核绑定、资格与冷却。主手停摆长弓由 `SlothBow` 独立服务端状态机处理：24～100 刻拉弓、根数 1～6、15～40 刻冷却、每轮共享一次 `SlothDamage.Attack`，首根命中才扣怠势；`sloth_bow` 载荷下发拉弓、根数、冷却与最多 3 个目标。`sloth_field` 仅向追踪者广播领域半径和剩余刻数。新增/变动的通道均需同协议版本。
- `SlothState` 分开保存怠势和本次架势的有效值，预紧不回写。`SlothPower.curve` 在 50 / 75 / 100 点时提供 35% / 95% / 230% 基础增伤；`slothPowerScale` 默认 1，范围 0～10，不缩放武器基础伤害。`sloth_karma` 的滚动窗口跨死亡保留；怠势、架势、独立盾和领域计时不存档。
- `SlothDamage` 在主手发射时标记投射物，同一轮共享扣费与奖励；长弓在放箭时预建 Attack 并把 `sincrown:sloth_arrow` 加入原版 `bypasses_cooldown`，多箭不被受击无敌帧吞伤害，且每轮仅按目标去重一次共鸣。`LivingIncomingDamageEvent` 处理增伤与穿甲，六域首领在 `LivingDamageEvent.Pre` 经 `SlothDamage.limit` 保留阶段倍率之后、锁血之前的金额；`Post` 只按生命与吸收的实际损失结算。击杀或触及阶段线的溢出返还取单次攻击中的最高值，不逐目标叠加。
- `SinResonanceManager.PATHS` 覆盖六途径。`CrossSkills.slumber` 按另一途径分派冷却返还、金盾掉宝、血盾震荡或治疗护盾；`SlothCombat.still` 将无法减速的目标转为易伤。`SlothEcho` 读取攻防快照，`SlothReflection` 只重施单次点按技影，不模拟长按、不转移怠势。`sin_seed/sloth.json` 只收发条守梦人与垂幕织梦者。

### 沉眠钟域 · 停摆之主贝尔芬格

`SlumberRealm.LEVEL` 为 `sincrown:slumber_realm`。`SlumberIslands` 提供浮岛地形，`SlumberPortal` 复用 `FramedPortal` 并独立保存 `slumber_return`。`SleepCloud` 在服务端处理弹起、潜行停留和运动豁免；`slumberStarsEnabled` 只控制客户端星尘。`Guidance` 与 `Wayfinding` 用 `slumber_key`、`clockwork_seal` 在 `stopped_clocktower` 和 `eternal_belfry` 之间切换指引。

玩家持同一叠 3 枚发条印交互 `slumber_summon_altar`，由服务端校验召唤，成功后才扣印。`slumber_lord_belphegor` 的基础生命为 `世界位阶单人生命（280/380/510/670/860/1080/1320）× (1 + 0.50 × (人数 − 1))`，再乘 `bossHealthMultiplier`，最后按 `bossHealthCap` 封顶。阶段分别锁血于 65% 和 30%，不能用过量伤害跳过机制。

| 阶段 | 服务端判定（20 刻/秒） |
| --- | --- |
| 浅眠敷衍 | 压圈与梦泡。120 刻内击破两枚 `waking_core`，本体 80 刻承伤 ×1.4，前三次成功掉材料。超时回血、补盾、震退。 |
| 委派代劳 | 常态免伤 20%。120 刻内拆三个 `proxy_anchor`，或本体实际损失（含破盾）≥ 最大生命的 12%。成功全队治疗、得盾，本体 100 刻承伤 ×1.5。失败结算沉睡重压，四柱遮蔽判定对应「已遮蔽」提示。 |
| 起床气 | 常态免伤 35%，不加速。两次慢拍后力竭 50 刻，承伤 ×1.6。收缩红环只计时；翻身安全距离严格大于固定金线半径 5.5 格，命中回血补盾。 |

本体、醒梦核或代劳锚点的实际生命或吸收损失均可登记个人贡献，机关损失不计入本体的 12% 阈值。`SinEngine.completeDimension` 提交世界战果，仅首胜推阶。`sloth_rewards` 按 UUID 记录待领份数，阵亡或离线不丢失奖励；补领不再提交通关。个人结算发放 `mark_of_sloth` 与 `sloth_core`，并将 `eternal_slumber` 作为第 4 槽零价永久赠礼，洗点保留。`SinData.hasSlumber()` 同时要求 `sloth_cleared`（旧档默认 false）和赠礼；树上 1100 业力不是购买入口。

### 懒惰资源与回归入口

- [sloth.py](tools/art_pipeline/sloth.py) 生成装备、技能图标和 HUD；[slumber_art.py](tools/art_pipeline/slumber_art.py)、[slumber_mobs.py](tools/art_pipeline/slumber_mobs.py) 负责钟域方块、天空与原生怪。[slumber_structures.py](tools/art_pipeline/slumber_structures.py) 回读 NBT，检查四向入口、塔梯与中心箱可达性、钟殿四根厚柱和环形退路。
- [slumber_boss.py](tools/art_pipeline/slumber_boss.py) 生成 24 骨九动作的 128×128 魔君、两套 64×64 机关及发光层。[图集](tools/previews/slumber_boss_atlas.png)与各动作四视图用于人工复查。`validate()` 从落盘几何与动画按 20 Hz 采样，包含首尾帧，核对地面净空、关节间隙、部件重叠和外廓。
- `cues.tsv` 中 `sloth_*`、`slumber_*`、`belphegor_*` 对应技能、钟域与魔君。12 项 `belphegor_*` 事件使用 44.1 kHz 单声道 Vorbis，由 `ModSounds` 叠加原版音效。核对 `sounds.json`、中英文字幕、注册与实际解码；环境变体不能只按事件数统计。Patchouli 的 `slumber` 分类含双语 `sloth`、`slumber_realm`、`belphegor` 三篇，检查门框虚影、实体页及合成、锻造引用。
- 逻辑回归入口见 `SlothTests`、`SlothEchoTests`、`sin.CrossPathTests`、`SlumberTests` 和 `DreamMobTests`。`BelphegorTests` 覆盖召唤失败不扣印、多人缩放、阶段锁、两种委派打断、遮蔽与金线边界、离线补领和重复击败。自然生成、实际往返、多人读条与客户端视听需在游戏内单独验收。

## 构建与运行

安装 JDK 21 和 Python 3.10～3.13。首次检出后在根目录执行（Windows PowerShell）：

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r tools/requirements.txt
./gradlew build
./gradlew runClient
```

Gradle 默认使用项目 `.venv`，也可传 `-PpythonExecutable=解释器路径`。Windows 未指定 `JAVA_HOME` 时，启动脚本会优先使用 `PATH` 上的 `javac` 所属 JDK。构建会检查正式资产，产物位于 `build/libs/`。普通服开发入口为 `./gradlew runServer`。

### 联机测试包发布

`./gradlew build` 同时生成 `build/distributions/sincrown-<版本>-test.zip`；只打测试包可运行 `./gradlew testRelease`。`verifyTestMods` 核对四个模组的 ID 和版本，并生成 SHA-256 清单。前置来自 `requiredMods` 的直接依赖，版本随 `gradle.properties` 更新。包内使用正式 JAR，不包含 GameTest 类、游戏本体或加载器。

发布正式版时先将 `sincrown-<版本>.jar` 上传到 `v<版本>` 草稿，再发布。GitHub Actions 的 `Test release with required mods` 会下载并校验该附件，自动发布独立的 `v<版本>-test` 预发布版，保留正式版 Latest。若需补发，在 Actions 中选择对应版本的分支或标签，手动运行该工作流。已存在的测试版不会被覆盖。

## 主途径被动（feat/karma-scaling）

`KarmaScaling` 只读取当前主途径的业力。非负业力 k 的额外收益为 `0.40 × min(k,1100)/1100 + 0.35 × excess/(excess+2200)`，其中 `excess=max(0,k-1100)`。`karmaPassiveScale` 默认 1，范围 0～5，设 0 关闭；`primary` 加完整收益，`defense` 加半额。新主途径使用带 `SinType` 的重载；副罪继续使用 `markMultiplier`，混搭走原分支倍率。

协议 9：精粹护甲改用 double 同步，保留战斗反馈与矿物雷达数据包。贪婪按已同步的 SinData 和服务端配置计算分项收益，急速走防御倍率；里程碑先写 peakBudget 再授业，业力变动立即刷新属性与战力。暴怒按缺血比例和防御倍率计算免伤，再依次执行 75% 软顶、wrathPowerScale、90% 硬顶。回归见 `KarmaScalingTests`。

## 扩展接口

- 技能树位于 `src/main/resources/data/sincrown/skill_trees/`，以 `envy.json` 为例。`/reload` 会校验七棵树和前置图，再同步在线玩家。坐标是树内相对坐标。`slot` 为 1～4，同一途径不可重复；省略 `slot` 和 `action` 是被动节点。`cooldown` 单位为游戏刻。新增主动效果须在 `SkillActions` 注册。
- 世界通关统一调用 `SinEngine.completeDimension`。世界通关和傲慢解封保留全服记录。个人位阶按获胜者 UUID 与旧档个人通关标记取并集，前六维度首次参战获胜各计一次，位阶为 `1 + 通关数（最高 7 级）`。OP 手动位阶在下次首次通关时恢复自动计算。傲慢在通关 2/4/6 个维度时分别多 1/2/3 个副罪槽；增幅接口为 `SinWorldData.markMultiplier`。
- 新的 Curios 物品通过 `data/curios/tags/item/sin_relic.json` 或 `sin_mark.json` 声明可佩戴。`mark grant` 写入印记取得记录，不创建物品。

## 暴食圣殿 · 别西卜

`RotBanquet.summon` 是玩家交互入口；包内 `kindle` 在超平坦测试服单独验证放置事务。`StarEaterBeelzebub` 以召唤台为中心扫描 48 格内生存玩家；基础生命 `世界位阶单人生命（280/380/510/670/860/1080/1320）× (1 + 0.50 × (人数 − 1))`，再应用 Boss 配置。`LivingDamageEvent.Pre` 在护甲之后、吸收之前锁定 65% / 30% 阶段线，Post 按生命与吸收的实际损失累计贡献和反刍进度。首次世界通关与个人奖励分开：`gluttony_rewards` 记录每个 UUID 待领份数，旧档缺省为空。

`BanquetLink` 持久化所有者 UUID，运行时同步实体 ID。动作剩余时间存相对刻数；客户端从同步的截止刻绘制连线和咬合圈，负值表示冻结。`SanctumFx` 和战斗逻辑共用柱体射线、5.5 格半径，不增加 payload。`BeelzebubTests` 覆盖献印、缩放、打断、阶段锁、遮蔽、暂停、读档及奖励。

`tools/art_pipeline/banquet_boss.py` 生成 24 骨、九动作和两种机关，`sample_clearance` 从落盘几何、动画及膨胀量逐刻检查关键部位。`beelzebub_cues()` 生成九项单声道音效；吸风和沸爆各 264600 帧，狂暴沸爆以 4/3 速度播放。预览见 [图集](tools/previews/banquet_boss_atlas.png)。

## 资产生产与回归

```powershell
./gradlew generateAssets
./gradlew runGameTestServer
./gradlew clean build
.\.venv\Scripts\python.exe tools/audio_pipeline/sfx_coverage.py
.\.venv\Scripts\python.exe tools/verify_assets.py --jar build/libs/sincrown-0.9.0.jar
```

`generateAssets` 等价于执行 `tools/build_assets.py --self-test`：先更新发布资源与 `tools/previews/` 并校验，再运行独立夹具测试导出、解码和错误检测。`tools/self_test.py --game-test` 在临时目录清理前启动 NeoForge 测试服，用 GeckoLib 解析模型和两段动画，并运行玩家、世界、共鸣、发书、双语多方块虚影、仪式和生存测试。只运行服务端逻辑测试可直接用 `./gradlew runGameTestServer`。`build` 编译 GameTest、执行正式资源和成品 JAR 质检，不自动启动游戏。

如需同时验证临时导出物，另执行 `.\.venv\Scripts\python.exe tools/self_test.py --game-test`。执行 `clean` 前先将验收日志暂存到 `out/`。

### 采样音效（当前管线）

在项目根目录运行 `.venv/Scripts/python.exe tools/audio_pipeline/sfx_builder.py`，再执行 `./gradlew build`。离线构建只需本地素材；不依赖外部接口或旧合成器。

- `tools/audio_pipeline/foley/sources.json` 记录每条 CC0 素材的作品名、来源页、文件和 SHA-256。Freesound 使用高质量 OGG 预览，OpenGameArt 使用发布文件，另复用库内已有的实录教堂钟声。
- `cues.tsv` 每行依次为事件、帧数、首个文件名、主音与辅助音、中文字幕、英文字幕。首个文件保留原路径，后两个为 `_2` 和 `_3`。`foley_mix.py` 选择录音、剪辑并混音；`sfx_builder.py` 负责限幅、编码、注册和字幕。
- Minecraft 按相同权重选取三个版本之一；客户端 `SoundVariationMixin` 在选定声音后独立随机调整响度和音高，同一次播放不再重抽。时序敏感事件变调限制为 ±0.3%。
- `.venv/Scripts/python.exe tools/audio_pipeline/sfx_coverage.py` 检查清单、文件、解码后的变体差异、时长、声道和电平。试听可运行 `sfx_showcase.py --group skill_ui`。

以下旧分支的合成、母题和素材编号仅作历史记录。

### 音频家族母题（分支 `audio/family-motifs`）

目标：把“改一类音效”的入口从分散的 cue 函数收拢到家族主题。`sfx_builder.py` 只保留编排（何时触发、用哪些音、叠加与响度），`sfx_themes.py` 保存每类声音的泛音配方、脉冲/噪声单元与技能界面主题；改一处主题即可让同类所有 cue 换音色或动机。通用 DSP 抽到 `sfx_dsp.py`，并保持 `sfx_builder` 既可作模块导入，也可直接执行。

- `sfx_dsp.py`：`RATE`、`timeline`、`envelope`、`additive`、`filtered_noise`、`rms`、`periodic_noise`、`circular_reverb`、`loop_crossfade`、`stereo_ambient`、`reverb`。
- `sfx_themes.py`：主题包括 `ENVY`（碎镜玻璃）、`RESONANCE`（原罪共鸣）、`ALTAR`（祭坛青铜与基座晶石）、`GREED`（金币敲击）、`WRATH`（铁/心跳/炉渣）、`RIFT`（门、金属、气流）、`BOSS`（D–A–Eb 玻璃、合唱、裂纹、下沉）、`TREASURY`（黄铜/重铁泛音表）、`SOVEREIGN`（玛门钟声）、`FISSURE`（矿鸣/沸泡）、`MOLOCH`（血炉金属/冲击）、`GUIDANCE`（指引钟声）、`CROSS`（碎金/坠击）、`SKILL_UI`（技能解锁四音、石键主体、财力加点音粒）、`AMBIENT`（环境循环与变体），以及 `GLUTTONY`、`BANQUET`、`SLOTH`、`SLUMBER`、`BELPHEGOR`。各家族的 cue 在函数入口以别名接入，例如 `envy_cues` 的 `glass = sfx_themes.envy_glass`。
- `sfx_catalog.py`：事件到用途分组到主题的清单。用途分组包括 `altar`、`skill_ui`、`exploration`、`envy`、`greed`、`wrath`、`cross`、`ambient`、`sin_seed`、`gluttony`、`banquet`、`beelzebub`、`sloth`、`slumber`、`belphegor`；一个 cue 可绑定多个主题，例如 `greed_allocate` 使用 `SKILL_UI` 音粒与 `GREED` 敲击音色。
- `sfx_coverage.py`：覆盖检查。校验 `sounds.json` 与清单事件一一对应、所有 OGG 均登记、每个事件的主题都存在于 `sfx_themes.THEMES`、每个主题都有事件使用，扫描 `sfx_builder.py` 禁止 `additive()` 接收内联泛音表，并核对每个非排除事件都有 AnyAudio rework profile、所有引用的 bank 层存在。`verify_assets.py` 在项目资源上调用它，`self_test.py` 另做缺事件的反例。
- `sfx_showcase.py`：黑底深红字幕试听视频，支持 `--group`、`--family`、`--event`、`--scope`（all/reworked/unchanged）过滤和 `--list` 查看分组；过滤后的视频保留原全局编号以对应全量视频。脚本依赖 `Pillow` 与 `imageio-ffmpeg`（已写入 `tools/requirements.txt`）。
- 技能加点的可调点集中在 `SKILL_UI` 的专用 bank 层规格（`unlock_layers`、`click_layers`、`allocate_choir`、`allocate_coins`、`allocate_heart`、`stat_rise_layers`）；`greed_allocate` 的敲击音色由 `GREED["strike_partials"]` 决定，`guide_milestone` 仍在 `GUIDANCE` 主题下。
- 初版迁移记录：当时的 99 个事件、102 个文件全部归入清单与主题；顶层单发、环境循环与变体、此前 6 处内联层（`envy_ultimate`、`envy_resonance`、`portal_open`、`greed_boss_heart_open`、`wrath_boss_death`、`eclipse_trinity`）均已上提到主题，`sfx_builder.py` 不再有内联泛音表。

常用命令：

```powershell
.venv/Scripts/python.exe tools/audio_pipeline/sfx_builder.py
.venv/Scripts/python.exe tools/audio_pipeline/sfx_coverage.py
.venv/Scripts/python.exe tools/audio_pipeline/sfx_showcase.py --list
.venv/Scripts/python.exe tools/audio_pipeline/sfx_showcase.py --group skill_ui
.venv/Scripts/python.exe tools/audio_pipeline/sfx_showcase.py --family SKILL_UI
.venv/Scripts/python.exe tools/audio_pipeline/sfx_showcase.py --scope reworked
```

以下为 v0.4.1 音频迁移与验收记录，数量仅对应当时版本。当前清单以 `sfx_coverage.py` 和 `verify_assets.py` 为准。

1. 从 `main` 建分支 `audio/family-motifs`；第一阶段抽 DSP 与家族主题，第二阶段补目录、覆盖检查与试听过滤。
2. 每次改动前对全部 102 个 `.ogg` 解码并记录 PCM SHA-256 作为基线。
3. 第一阶段逐家族把闭包与内联泛音表移入 `sfx_themes.py`；第二阶段把顶层单发、环境声及 6 处内联层继续上提，并保持公式、随机种子、混响、归一化参数不变。
4. 重跑 `.venv/Scripts/python.exe tools/audio_pipeline/sfx_builder.py`，两次迁移后 102 个解码 PCM 均与基线一致，`sounds.json` 与字幕未变化。
5. 覆盖与回归：`sfx_coverage.py` 报告 `99 events, 8 usage groups, 15 themes, 102 files, 63 AnyAudio-reworked`；`tools/self_test.py`、`tools/verify_assets.py`、`./gradlew build` 均通过（产物 `build/libs/sincrown-0.4.1.jar`）。
6. 后续工作流：先用 `--list` 找分组，用 `--group`/`--family` 导出该类短视频试听；选定事件后按“改主题 / 改单事件 / 加主题变体”修改；每次改完先跑覆盖检查，再跑全量回归。响度或均衡需求优先在 `publish` 加类别母带预设。

### 音频重置（AnyAudio 层，非 Boss / 非环境）

目标：在不改 Boss 与环境声的前提下，用 AnyAudio 实录层重置其余非技能界面事件，压低高频、缓和起音、增加音色层次，同时保留主题、目录、覆盖检查与试听框架。

- 范围：`sfx_rework.applies(event)` 由 `sfx_catalog` 决定。`ambient` 分组（6 事件、9 个文件）与 `BOSS`/`SOVEREIGN`/`MOLOCH` 主题（24 事件）保持不动；另由 `RAW_EVENTS` 排除 6 个改用专用 bank 层直接编排的事件（`ui_skill_unlock`、`ui_click`、`greed_allocate`、`stat_rise`、`greed_ledger`、`greed_midas`），当前为 63 个事件重新生成。
- 素材：`tools/audio_pipeline/anyaudio_bank/` 保存 47 段经 `anyaudio_sfx`/`anyaudio_music` 提取或渲染、裁切并转为 44.1 kHz 16-bit 单声道或立体声的 WAV；其中 28 段来自 AnyAudio BaseSFX，5 段来自 GeneralUser GS 6/7 组（Harpsichord、Coupled Harpsichord、Harpsichord noVel、Coupled Harpsi noVel、Clavinet），另 1 段为 SinCrown 自参考的 `plate_low`，13 段为专用编排层（钢琴、碎镜、石落、金币、合唱、小军鼓、号角、翻页、钟声、深鼓、立体声脉冲响应等，见下节）。`manifest.json` 记录来源、裁切区间、SoundFont 与 AnyAudio 工程。构建只读取本地 bank，不依赖联网或插件在线。
- 处理：`sfx_rework.revoice` 对每个事件做高频搁架衰减与低频垫底、软起音前导、AnyAudio 实录叠层、亚低频主体、短混响尾巴，并按事件名做确定性的音高/起点/增益微差；`sfx_builder.publish` 对命中范围的 cue 自动调用。
- 主题入口：`sfx_rework.PROFILES` 按 11 个非 Boss/非环境主题配置；`EXACT_OVERRIDES`、`PREFIX_OVERRIDES` 与 `_hurt` 短尾规则处理个别事件；Boss 与环境主题没有 profile。
- 嫉妒记忆点：`ENVY` 与 `RIFT` 家族的 19 个事件统一叠加 GeneralUser GS 6/7 的竖琴键与小键琴动机（E–B♭–E–B♭，跨音区镜像）；`MOTIFS` 按主题配置，`MOTIF_OVERRIDES` 覆盖个别事件。`envy_overload_burst`（#011）改用 Sub 27 Hz + `impact_drum` 的低频重击、提高高频撕裂层；`mirror_sentinel_hurt`（#022）加入 `plate_low` 钢板低频与 `body_thud`，参考 #021 的低频冲击。
- 指标（重做前 69 事件解码音频均值）：频谱重心约 828→612 Hz，>6 kHz 能量占比约 0.42%→0.15%，平均时长 2.03→2.62 s；排除的 30 个事件/33 个文件解码 SHA-256 全部未变。
- 回归：`sfx_coverage.py` 额外验证 11 个主题都有 profile、所有引用的 bank 层存在且列入 manifest、排除主题不在 `PROFILES`；`verify_assets.py` 与 `self_test.py` 沿用覆盖检查。
- 试听：`sfx_showcase.py --highlight` 输出 #011/#021/#022 三条决策音效视频，`--event` 或 `--family ENVY` 可导出其余嫉妒相关音效；全量视频仍覆盖 102 个文件。

### 技能加点音效调整（分支 `audio/skill-ui-feedback`）

针对技能加点分组 5 个音效的试听反馈，改 #005/#040/#095 并重做 #006；#096 保持原有 reworked 版本。4 个改动事件不进入 `sfx_rework.revoice`，由 `sfx_builder` 用专用 bank 层直接编排，避免旧叠层盖住新设计。

- `ui_skill_unlock`（#005）：纯钢琴低音动机 E2–B2–E3–B3（较原晶音四音下移），开头叠半秒内的碎玻璃声；对应 bank 层 `skill_piano_unlock`（GeneralUser GS Grand Piano，AnyAudio `prj_yjiu15ow`）与 `skill_glass_shatter`（Freesound 861044，低通 5 kHz）。总长约 2.4 s。
- `ui_click`（#006）：用 `skill_stone_thud`（`punch_dull` + `body_thud` + 低频 thump + 泥噪声合成，低通 900 Hz）做沉重闷响，总长约 1.1 s，几乎无高频。
- `greed_allocate`（#040）：合唱团长音 C4–E4–G4–C5（`skill_choir_c5`，GeneralUser GS Concert Choir，AnyAudio `prj_tb8nbfx6`，C5 为主音、约中央 C 高八度），开头有力后渐弱；25 枚 `skill_coin_soft`（`coins` 降调 0.45× 并低通，源自记录金币层）密集错位铺到 1.66 s；两下 54/49 Hz 低鼓心跳垫底；主时长 1.85 s 后接 0.55 s 淡出，总长约 2.09 s。
- `stat_rise`（#095）：开头约 1.1 s 密集小军鼓滚奏（`skill_snare_roll`，GeneralUser GS Standard Kit 25 击由慢到密），随后接入号角花彩（`skill_horn_fanfare`，French Horns + Trumpets 同时奏 F#5(740 Hz)/C#6(1109 Hz)，与原音高一致）并持续到收尾；整段两端淡入淡出。总长约 3.4 s。
- 回归：`self_test.py` 的主题联动测试改测 `click_layers`；`sfx_rework` 断言改为 63 个事件并校验 6 个 RAW 事件不进入 rework；`sfx_coverage.py` 基线改为 63 并禁止 RAW 事件保留无效 override。解码 PCM SHA-256 对比确认仅技能界面 4 个与 `greed_ledger`、`greed_midas` 的 `.ogg` 变化，其余逐字节不变。

### 贪婪 · 账簿翻页与钟声（`greed_ledger` #034）

针对 #034 的试听反馈重写为两段交叠的立体声提示音，不再走 `sfx_rework.revoice`，由 `greed_ledger()` 用专用 bank 层直接编排：

- 翻页：`ledger_page_turn`（Freesound 692902 `pages flipping`，CC0，取 4.80 s 处约 0.86 s 连续快翻段），900 Hz 高通、9 kHz 低通后形成多声清脆翻页，按 0.055 的 RMS 定响，明显轻于钟声。
- 钟声：`ledger_bell`（Freesound 219047 `Church Clock Strikes 1`，CC0）真实敲钟实录，重采样到 0.335 倍使主音落在原金锤 253 Hz 附近，150 Hz 以下 +6 dB 补偿低频主体；左右声道经短反射 tap 去相关，声场更宽。
- 交叠与回音：钟声在 0.33 s 切入，正在翻页过半处；`ledger_hall_ir` 为派生立体声脉冲响应，卷积后按 38% 湿声混入。成品为 44.1 kHz 16-bit 立体声 OGG，总长 2.0 s，末 0.6 s（1.4–2.0 s）淡出；字幕为“账簿翻动，钟声响起”。
- 覆盖检查放宽到允许 44.1 kHz 16-bit 单声道或立体声 bank 层；`REWORK_EVENT_BASELINE` 与 `self_test` 断言同步降为 63。

### 贪婪 · 点金震波鼓点替换（`greed_midas` #035）

只替换开头的低沉“杜”，原有金色高频泛音原样保留，事件退出 `sfx_rework.revoice`，由 `greed_midas()` 直接编排：

- 深鼓：`midas_drum`（Freesound 345635 `Frame drum_oneshot_RAW_15`，CC0），取首击 0.62 s，90 Hz 高通去闷声、9 kHz 低通，350 Hz 与 2.5 kHz 各 +3 dB 提亮起音与鼓身，峰值归一后置于 0 秒；鼓驱动增益 2.6、高频泛音增益 0.68，鼓点明显更响更亮。
- 高频：原有 370/554/740/1109/1480/2218 Hz 六音粒按 45 ms 间隔依次触发，增益提高到 0.62，保证金色高频清晰；原噪声 crack 去掉。
- 成品为 44.1 kHz 16-bit 单声道 OGG，约 1.7 s。

### v0.5.0 发布整理

协议 9 是业力成长开发阶段的中间版本。暴食发布时 `SinNetwork` 注册协议 10，联机两端使用 `sincrown-0.5.0.jar`。`Milestones.world` 按世界已通关的不同罪域数量判定三冕，`ModpackApiTests` 分别覆盖原三域与暴食作为第三域。

### v0.4.1 发布整理

v0.4.1 是 v0.4.0 之后的维护版本，把两条已验证的功能分支合并进发布分支：

- `hud-display-options`：整套罪冕 HUD 的缩放（`hudScale` 0.5–1.5）、透明度（`hudOpacity` 0.2–1）与四类显示开关（`hudSkillBarEnabled`、`hudTargetPanelEnabled`、`hudBannersEnabled`、`hudPulseAnimationsEnabled`）；光晕与世界飘字不受影响。实现集中在新的 `HudStyle` 及 `SinHud`/`LiveHud` 的锚点缩放、着色与脉冲分支，`SinCrownConfig` 新增对应客户端项。
- `audio/family-motifs`：音频管线重构与实测层重置。`sfx_dsp.py` 收敛通用 DSP，`sfx_themes.py` 定义 15 个家族主题，`sfx_catalog.py`/`sfx_coverage.py` 建立事件—分组—主题清单与覆盖检查，`sfx_rework.py` 对 69 个非 Boss/非环境事件叠加实录层，`sfx_showcase.py` 导出按分组/家族/范围过滤的试听视频。
- 版本元数据：`gradle.properties` 的 `mod_version` 升至 `0.4.1`；`README.md` 与 `MODPACK_INTEGRATION.md` 的版本号和 JAR 名同步更新。`build/libs/sincrown-0.4.1.jar` 由 `./gradlew build` 生成并通过 `verifyAssets`。
- 构建与 `verifyAssets` 使用 JDK 21 与工作区 `.venv` 的 Python。网络协议为 8，保留 `f391ada` 的技能详解、跨途经鉴定、被动快报与矿物雷达。`SinHud` 在缩放前单独绘制暗角，`LiveHud` 为屏幕底部的快报留出空间。


### v0.4.0 阶段二

- 协议 6：`CombatHud` 按服务端实际属性构造首帧，受击/施法时标脏，常规每 5 刻比较，按位图只发送变化字段。`Field` 序号为线协议的一部分。`Guidance` 每 10 刻核对进度，持久化首次提示和建造成就。
- `Wayfinding` 读取当前世界 random_spread 放置规则，最多校验 12 个结构起点，仅请求 STRUCTURE_STARTS。三个塔的中心宝箱高度取自 `structure_builder.py`。模板或放置类型变更时同步调整寻路。
- `LiveHud`、`CombatFx` 仅在客户端入口注册。新增界面图集见 [live_hud.png](tools/previews/live_hud.png)。

### v0.4.0 阶段一

- `SinCrownConfig` 通过 `ModContainer` 分别注册 `sincrown-server.toml` 和 `sincrown-client.toml`。服务端配置由 NeoForge 同步。`karmaMultiplier` 作用于正向增加的业力，绝对设值不变。`bossHealthMultiplier` 在人数和位阶之后应用，再按 `bossHealthCap` 截断（默认 4096，最高 16384）。七个首领只对自身超出原版范围的生命属性还原修饰器；`bossDamageMultiplier` 作用于首领攻击属性。`BossScaling` 按世界位阶取单人血量，攻击倍率依次为 1/1.06/1.13/1.21/1.30/1.40/1.50。召唤、人数变化时读取世界位阶，战斗中每 20 tick 复查，保留剩余血量比例。
- `envyEssenceScale` 缩放精粹的攻击、护甲、韧性和吸收，`greedWealthScale` 以购买力换算门槛（2 表示减半，0 停止供点），`wrathPowerScale` 缩放薪血（免伤上限 90%），`resonanceDamageScale` 缩放共鸣穿甲爆发。`allowCrossModElites` 默认将非和平难度下第三方最大生命 ≥80 的 `Enemy` 纳入精英判定，关闭不影响显式标签。客户端的 `statPanelMode`、`guidanceTrackerEnabled`、`vignetteIntensity`、`floatingFeedbackEnabled`、`hudScale`、`hudOpacity`、`hudSkillBarEnabled`、`hudTargetPanelEnabled`、`hudBannersEnabled`、`hudPulseAnimationsEnabled` 由客户端独立读取。

### HUD 缩放、透明度与显示选项（分支 `hud-display-options`）

- `SinCrownConfig` 新增客户端项：`hudScale`（0.5–1.5，默认 1.0）、`hudOpacity`（0.2–1.0，默认 1.0）、`hudSkillBarEnabled`、`hudTargetPanelEnabled`、`hudBannersEnabled`、`hudPulseAnimationsEnabled`（均默认 true）。原有 `vignetteIntensity`、`floatingFeedbackEnabled`、`statPanelMode`、`guidanceTrackerEnabled` 保留原义。
- `HudStyle` 在 `SinHud.render` 内统一管理本次 HUD 层的缩放、透明度和脉冲状态。`hudOpacity` 用 `RenderSystem.setShaderColor` 的 alpha 乘算覆盖 `SinHud` 与 `LiveHud` 的图集、文字和填充色；`HudStyle.tint` 保留自定义着色时的透明度，`HudStyle.end` 先 `flush()` 再恢复白色，避免影响后续界面。光晕在 `HudStyle` 之前绘制，世界飘字在 `CombatFx` 中独立渲染，两者不受 HUD 透明度影响。
- `hudScale` 按锚点应用：左上技能槽、途经计量与主线指引以 `(0, 0)` 为锚点；屏幕中央目标读数（嫉妒体魄、暴怒血烬、贪婪估值）以屏幕中心为锚点；右侧实时战力面板以右上角为锚点并继续按屏幕尺寸收缩；横幅以自身中心为锚点，宽度按 `hudScale` 反算避免溢出。世界飘字不参与缩放。
- `hudSkillBarEnabled` 只控制左上技能槽、业力条、途经计量与计时；`hudTargetPanelEnabled` 只控制屏幕中央目标读数；关闭 `hudBannersEnabled` 后施法/战力反馈与主线提醒不绘制，`LiveHud.bursting()` 同时返回 `false`，不再为横幅让位隐藏目标读数；关闭 `hudPulseAnimationsEnabled` 后过载、高热、狂怒与暴富脉冲改用固定中间透明度。
- 相关文件：`src/main/java/com/sincrown/config/SinCrownConfig.java`、`src/main/java/com/sincrown/client/HudStyle.java`、`src/main/java/com/sincrown/client/SinHud.java`、`src/main/java/com/sincrown/client/LiveHud.java`、`README.md`、`MODPACK_INTEGRATION.md`。
- `SinResonanceManager` 将双罪接力与三罪印记分开；按目标记录主途径和副罪实际触发者，按当前角色的通关记录及 Curios 实装复核单人资格。双罪锁 60 刻，交叉技能锁 80 刻，三罪锁 160 刻。`CrossSkills.Impact` 区分主动命中和普通金壳掉落；`ReactionDamage` 隔离追加伤害。双冕每 5 刻额外恢复 1 刻剩余冷却。交叉回归见 `CrossPathTests`，音效生成见 `cross_cues()`。

### v0.3.0 暴怒终章

- `CinderFissure.summon` 校验维度、祭坛、距离和权限。`kindle` 检查交互手单叠三印、非和平、48 格唯一性、边界及净空，只有 `addFreshEntity` 成功才扣印。`BloodFurnaceBehemoth` 按祭坛周围 48 格内的生存参战人数缩放，人数变化保留血量比例。`世界位阶单人生命（280/380/510/670/860/1080/1320）× (1 + 0.50 × (人数 − 1))` 与前两座圣殿一致。
- `LivingDamageEvent.Pre` 在护甲之后、吸收之前结算免伤或易伤，阶段决定 65% / 30% 锁血下限。`Post` 记录伤及本体或 `BloodLink` 的玩家，包括打掉护盾和致死伤害。击败后按 UUID 累加 `wrath_rewards`，领取时发权柄、核心及零价四阶技能。登录、复活、换维度都会尝试补发。重复击败仍有个人奖励，个人位阶仅首胜推进。
- 自残沸血 120 刻，两颗囊泡或破甲打断，硬直 80 刻。开膛饮血 120 / 90 刻，断三柱或对本体累计造成最大生命 12% 的有效伤害（含护盾）触发 100 刻瘫痪。三扑后露怯 50 刻。保存动作、时长、剩余刻数、朝向、目标、脐带 UUID、贡献及掉渣计数。读档按剩余刻数同步结束时间，不重复生成关联实体。无人时暂停。`SanctumFx` 共用 `sheltered()` 的铁柱射线和咬合半径；客户端只显示预警。
- [fissure_boss.py](tools/art_pipeline/fissure_boss.py) 输出 24 骨九动作、两套辅助骨架及[图集](tools/previews/fissure_boss_atlas.png)。`verify_assets.py` 从落盘数据按 20 Hz 采样 577 帧，包含每段的首尾，按父子变换和实际膨胀量检查地面及关键部件 AABB。`moloch_cues()` 生成九项音效；预警为 264600 帧、44.1 kHz 单声道 Vorbis，三阶段变速至 4/3。见 [BehemothTests](src/gameTest/java/com/sincrown/fissure/BehemothTests.java)。

### v0.3.0 暴怒阶段二

- `SinResonanceManager` 按无序途径对匹配，服务端记录 120 刻接力和 60 刻目标锁。暴怒组合单人需同一人佩戴对方副罪印记并连续命中。附加穿甲伤害不建立新接力。淬锋使用独立临时攻击属性，80 刻后移除。
- `WrathEcho.innatePower()` 返回当前增伤、免伤小数比例。Z/B 对玩家只借一半，对普通原生怪按有效借用记录压制一半，多人不叠加压制；摩洛克带 `c:bosses` 标签，只读复制。技影 240 刻，3 号槽先校验耗血，再消费技影。见 [CrossPathTests](src/gameTest/java/com/sincrown/envy/CrossPathTests.java)。
- `CinderPortal` 复用 `FramedPortal`，独占 `fissure_return`。`BoilingBlood` 挂在服务端维度，逐刻检查飞行段与方块、生物的碰撞；聚宝漩涡可以拦截飞行中的脓弹，血池持续 80 刻。`MawStalker` 在 `LivingDamageEvent.Pre` 结算狂化或卡颚，原版盾挡和铁砧反制共用 `lockJaw()`。见 [FissureTests](src/gameTest/java/com/sincrown/fissure/FissureTests.java)。
- [fissure_art.py](tools/art_pipeline/fissure_art.py) 生成方块、物品、动态条和无缝天空；[fissure_mobs.py](tools/art_pipeline/fissure_mobs.py) 输出两套 64×64 发光骨架和八张动作四视图。`NativeRenderer` 共用 GeckoLib 自发光层。`structure_builder.py` 从 NBT 回读 72 个踏步、平台净空、四处厚掩体与环道，`sfx_builder.fissure_cues()` 生成 12 项音效。

### v0.3.0 暴怒阶段一

- `SinData.CODEC` 的 `wrath_cleared` 缺省为 `false`。`/sincrown boss clear wrath` 发测试核心和权柄、记录个人通关。`sanctum` 额外调用 `grantCapstone`，把 `cataclysm_incarnate` 以 0 点购入价绑定到第 4 槽。树上 1100 业力 / 4 阶描述节点位置，实际施放要求个人通关和赐予。模拟指令不调用 `completeDimension`。
- `WrathCombat.prepare` 在 `SinEngine` 提交冷却前验证价格；战斧复用同一检查。有效施法直接扣红心。`WrathDamage` 用 `LivingIncomingDamageEvent` 处理攻击和护甲曲线，在 `LivingDamageEvent.Pre` 结算最终免伤、独立盾、分伤及保底。`wrath_flame` 与 `wrath_pierce` 都能追加命中，只有后者穿甲。处决返还当前剩余技能冷却的 30%，首领记录已经跨过的生命分段。
- `FoodDataMixin` 只针对 1.21.1 的 `FoodData.tick` 两处 `Player.heal`，`require=2` 防止更新时漏掉饱和或慢速回血。`WrathState` 管理按攻击者区分的血烬、共享熔甲、足迹、瞬态修饰器和 HUD 变化。`WrathHudPayload` 用服务端游戏刻作为截止时间。转途、移除技能、退出或换维度时释放临时效果。
- [wrath.py](tools/art_pipeline/wrath.py) 生成装备、模型、12 枚图标和 HUD；检查 [装备](tools/previews/wrath_gear.png)、[技能](tools/previews/wrath_skills.png)、[HUD](tools/previews/wrath_ui.png) 及 [星环](tools/previews/ring_composite.png)。`sfx_builder.wrath_cues` 合成 9 个单声道音效。`verify_assets.py` 校验树、注册、图标、双语配方引用与生存可达性，含摩洛克的独立掉落。回归见 [WrathTests.java](src/gameTest/java/com/sincrown/wrath/WrathTests.java)。

方块几何与贴图由 [altar.py](tools/art_pipeline/altar.py) 生成，[seals.py](tools/art_pipeline/seals.py) 绘制七枚徽记与精装书封，[gothic.py](tools/art_pipeline/gothic.py) 绘制 UI。预览包括实际模型 JSON 的正面、斜视图，4× 贴图拼图与星环合成图。音效、元数据与字幕由 [sfx_builder.py](tools/audio_pipeline/sfx_builder.py) 维护；原版声音分层在 `ModSounds` 和 `GothicGui` 中播放。

嫉妒装备和图标由 [envy.py](tools/art_pipeline/envy.py) 绘制；三种实体及其骨骼动画见 [reflections.py](tools/art_pipeline/reflections.py)。`GeoBuilder` 以模型像素为单位接收中心点、尺寸与旋转轴，自动排布 Box UV。`Animation` 曲线参数为归一化时间，采样结果为秒、角度和模型像素。`preview_renderer.py` 接受 `模型.geo.json 贴图.png 发光层.png --animation 动画.animation.json --clip 片段全名 --time 秒数`。交付前打开预览检查轮廓、关节、发光区域和材质对比度。

贪婪装备、技能图标、私库与计量条由 [greed.py](tools/art_pipeline/greed.py) 生成，见 `tools/previews/greed_*.png`。估值通过 `data/sincrown/tags/item/greed/value_<分值>.json` 扩展，同一物品只取匹配的最高档。`GreedState.setSeizedWealth(player, amount)` 在服务端调整临时扣押，传 `0` 释放。`/sincrown boss clear greed [sanctum]` 测试通关与免费赐予，请使用测试存档。

圣库方块、物品和天穹由 [treasury_art.py](tools/art_pipeline/treasury_art.py) 生成；[treasury_mobs.py](tools/art_pipeline/treasury_mobs.py) 输出两种原生怪和各四组动作。`structure_builder.py` 回读两座建筑的 NBT，检查阶梯净空、回廊和环形通道。六个罪域共用 `FramedPortal`，回程附件独立。

`SunkenTreasury.summon` 检查交互手上的三枚金印，成功加入世界后才扣除。`GildedSovereign` 负责阶段、锁血、参战登记和奖励；`TreasurySeizure` 管理扣押和枷锁的生命周期，与税吏分开计时。未领取的战利品按 UUID 记入 `greed_rewards`。四人 Tier 6 按原公式为 1032.5，再应用服务端倍率与生命上限。

[treasury_boss.py](tools/art_pipeline/treasury_boss.py) 生成玛门、24 骨骼和九段动作，复用 20 Hz 净空检查。`heart_open` 与音效 `greed_boss_heart_open` 均长 6 秒，狂暴时使用 4.5 秒窗口。客户端按同步的合闸时刻绘制收缩波纹与固定安全线。

在 [build_assets.py](tools/build_assets.py) 接入正式资源。`sfx_builder.publish` 接受单声道数组或双列立体声数组，更新本模组的音效文件、事件及中英文字幕；另在 `ModSounds` 注册同名事件。核查脚本检查本模组静态路径、模型父级、贴图、语言键与 Vorbis 实际解码；运行时拼接的路径和其他命名空间由对应的游戏环境验证。

[sanctum.py](tools/art_pipeline/sanctum.py) 生成魔君、立镜、真镜星环及各动作四视图。`verify_assets.py` 每秒采样 20 次检查六段魔君动画的地面净空及背镜与各身体立方体的包围盒，核对崩塌动作与预警声均为 3.5 秒。

[rift_art.py](tools/art_pipeline/rift_art.py) 烘焙裂隙天穹、方块模型、材质及物品动画。[rift_mobs.py](tools/art_pipeline/rift_mobs.py) 使用 `model_space=True` 的骨骼坐标转换和 `compact=True` 的 Box UV 打包，保留细部像素，按动作输出四视图。[structure_builder.py](tools/art_pipeline/structure_builder.py) 生成压缩结构 NBT、刚性拼图池和结构集，并从落盘模板回读检查踏步、净空与掩体。`GameTestServer` 使用固定超平坦预设，测试会另行解析维度注册数据；自然世界生成与实际传送需用普通游戏世界验收。

### 倒影裂隙 · 万目天穹

在仓库根目录执行 `python -c "import sys; sys.path.insert(0, 'tools'); from art_pipeline.rift_art import sky; sky()"` 可单独重建背景、图集和[开合分镜](tools/previews/rift_eyes.png)。完整资源构建同样调用这个入口。

[rift_eyes.py](tools/art_pipeline/rift_eyes.py) 从随库的 [翡翠印章原画](tools/art_pipeline/envy_seal.webp)（GPT Image 2.6 Sunburst 生成）分离虹膜和镜框，程序化绘制小眼。无需联网。1536×1664 图集上方 1152 行是镜框，左下 512×512 是虹膜，右下两行各四格，依次为三种常态眼、三种血丝眼、眼睑和血泪。改布局时同步更新 [EnvySky](src/main/java/com/sincrown/client/EnvySky.java) 的 UV 与资源校验。

仅 `mirror_rift` 在原天球绘制后追加一个透明批次；48 个独立计时器各自按错开的 15 秒窗口抽取。每次重新在球面按面积均匀选点，最多尝试 8 次选出不与其他眼睛重叠的位置。小眼连同血泪须在主眼中心 42° 之外，距主眼外框至少留出 5°。绘制前剔除闭合和视锥外的眼睛。玩家视角验收：环视一周确认主眼仅一只、颤动不露底，转向主眼背面、天顶和脚下，观察小眼至少两个窗口，检查扫视时眼眶不动、眼睑遮住而非压缩虹膜；再检查失明、黑暗、浸水及切换维度时均不残留。

## 阶段 2.5 · 变轨与混搭

- 服务端 `sincrown-server.toml`：`chaoticKarmaPerPoint=150`（10–10000），`crossPathPassiveScale=0.45`、`crossPathActiveScale=0.70`（0.10–1.0）。倍率用于分支基础效果，独立的冷却、层数、低预算与硬性生命限制仍生效。`GreedStat` 保持原五维。
- `SinData.CODEC` 缺省 `chaotic_points`、`chaotic_earned` 为 0，`chaotic_unlocked` 和 `loadouts` 为空。原生解锁和槽位留在 `PathProgress`。跨途经购买键为 `path:id`，各主途经装配只覆盖 `1`～`3`。`SinEngine.update` 统一核对满序、原生返点与历史高水位；登录时同样核对旧档。封存不删数据，修改换算率不会追扣点数。
- 主途经专属两主干和 B。`skillMode` 统一查询，树的非主干分支按同分支前置深度计算 0/150/300 门槛。装配和施放在服务端校验，冷却归属来源途经。当前网络协议 14，客户端需同步更新。`CrownEffects` 管理 12 秒大招的回放、压制领域和血爆，瞬态状态不写盘。
- OP：`/sincrown track info [player]` 查看各途经进度及封存状态；`/sincrown chaotic grant <points>` 给自己增加调试点，不提高自然获取的高水位。回归覆盖见 `TrackAndCrossBuildTests`。
