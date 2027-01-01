# 罪冕：蚀天 v0.9.0 · 整合包接入指南

联机协议 **15**。客户端与服务端同时替换为同一构建的 `sincrown-0.9.0.jar`。傲慢新增仅发本人的 `pride_hud`。保留懒惰的 `skill_press`、`skill_release`、`sloth_hud`、`sloth_field`，色欲增加 `lust_hud` 与 `lust_links` 两个服务端下行通道。不要混用旧版或同协议的阶段测试包。

终局任务请监听个人进度 `sincrown:defeat_lucifer`。`sincrown:lucifer` 属于 `#c:bosses` 和 `#sincrown:bosses`；`pride_mirror_crown` 与 `sin_pillar_core` 是可攻击机关。六域通关按不同世界记录计数，强制设置位阶 6 不会代替通关。王庭胜利不发第七域通关事件、不改变位阶；调试指令 `/sincrown boss clear pride` 仅赠予技能，不能代替实战进度。

每场胜利按贡献者发放 `pride_core` 和 `mark_of_pride`，离线或阵亡者重登、复活或换维时领取，满包定向掉落。请勿额外添加同物品实体掉落表。保留 Curios `sin_mark` 标签和 `sincrown:ascend_blade` 锻造配方；迁移断冠长剑时保留 `sincrown:ascended` 布尔组件。协议 15 更新世界进度和傲慢 HUD 同步，客户端与服务端必须同时更新。

嫉妒、贪婪、暴怒、暴食、懒惰、色欲六条途径均可参与双罪共鸣与三罪蚀天。倒影裂隙、沉没黄金圣库、烬裂熔渊、腐蜜饕渊、沉眠钟域、残香花苑六域平行开放。任务线若要保留自由顺序，请按不同罪域的通关数量解锁后续目标，不要强制指定主途径。

Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21。双方只需罪冕及 Curios、GeckoLib、Patchouli。KubeJS、FTB Quests 与下文提到的内容模组均可缺省。建议先备份存档，在测试服用 `/reload` 验证数据包和日志，再推送整合包。

## v8 任务主线

移除旧追踪条、提醒和 J 键，使用协议 15 同步。F6 首页读取 `sincrown_pack` 进度。服务器每秒同步主途径、觉醒、真实 1～6 域记录。手工制作军需、联动铸兵和亲自触发异界掉落分别解锁行军、淬锋和追猎契。团队任务不代发个人收益；旧存档需重新完成未记录的操作。

## 配置

NeoForge 负责加载。编辑该实例实际生成的 `sincrown-server.toml`（检查 `config/` 和存档 `serverconfig/` 的世界覆盖），服务端同步；各玩家使用本机 `config/sincrown-client.toml`。字段均在 TOML 顶层，改完重启相应端。`/reload` 用于数据包，不要把它当作 TOML 更新命令。

|服务端字段|默认值|范围与用途|
|---|---:|---|
|`crownDominance`|false|v7 包内开启：敌对目标与木偶，近战专武 ×2（觉醒 ×2.5），罪技 ×1.5，外部伤害 ×0.45 且单击封顶 8；觉醒施法后 4 秒内外部近战或铁魔法弹体可接击一次 +6。`#sincrown:expedition_bosses` 独立控制远征掉落。|
|`karmaMultiplier`|1.0|0–100，正向业力获取；不改消耗和绝对设值|
|`karmaPassiveScale`|1.0|0–5，主途径被动的业力成长，0 关闭|
|`gluttonyPowerScale`|1.0|0–10，暴食能力倍率|
|`gluttonyMaxScale`|3.2|1.5–4，暴食体型上限|
|`gluttonyMobilityScale`|1.0|0–3，胀体移速/挖掘速度/跳跃/免摔/跨步/触及增强与攻速削弱倍率，0 关闭|
|`gluttonyImpactScale`|1.0|0–5，暴食冲撞、践踏与落地冲击的伤害倍率|
|`gluttonyMassDestruction`|true|布尔，是否允许胀体冲撞与落地冲击破坏方块（false 仅保留属性与伤害）|
|`gluttonyMassBlockDrops`|true|布尔，冲撞撞碎与落地震碎的方块是否掉落物品（行走践踏不破坏方块）|
|`slothPowerScale`|1.0|0–10，懒惰技能、怠势加成与防护倍率；设为 0 不降低武器基础伤害|
|`pridePowerScale`|1.0|0–10，傲慢百分比附伤和主动技伤害倍率，不影响武器基础面板|
|`lustPowerScale`|1.0|0–10，色欲代伤、伤害及治疗等效果倍率；主修常态代伤最多 65%，剧场最多 75%，设为 0 不等于禁用连线|
|`lustAllowAllyTransfer`|true|允许色欲连线同伴、宠物及友善生物；关闭后按常规技能目标规则筛选|
|`bossHealthMultiplier`|1.0|0.1–100，人数、位阶缩放后应用|
|`bossDamageMultiplier`|1.0|0–100，罪冕魔君攻击属性|
|`bossHealthCap`|4096|整数 1–16384，罪冕魔君生命上限，不修改全局属性|
|`envyEssenceScale`|1.0|0–10，精粹属性与吸收|
|`greedWealthScale`|1.0|0–10，购买力；2 表示门槛减半，0 停止供点|
|`wrathPowerScale`|1.0|0–10，薪血加成，减伤最高 90%|
|`resonanceDamageScale`|1.0|0–10，共鸣基础伤害倍率|
|`allowCrossModElites`|true|布尔，是否自动识别第三方强敌；不影响显式标签|
|`allowSkillsHitVillagers`|false|常规技能可否选中村民与流浪商人；不为它们开放战利品奖励，色欲连线另见下文|
|`chaoticKarmaPerPoint`|150|整数 10–10000，每点无序点所需无序之业，历史发放量不倒扣|
|`crossPathPassiveScale`|0.45|0.10–1，跨途经被动基准倍率|
|`crossPathActiveScale`|0.70|0.10–1，跨途经主动技基准倍率|
|`sinSeedEnabled`|true|在非罪域维度启用罪种；村民、宠物和命名生物也参与|
|`sinSeedChance`|0.80|0–1，首次判定的埋种率，调整后不重掷已有结果|
|`sinSeedRadius`|16|整数 1–128，施法成功或业力增长时的唤醒半径（格）|
|`sinSeedPrimeRadius`|20|整数 1–128，原罪冲击波半径（格），不受普通冷却和数量限制|
|`sinSeedCooldownTicks`|80|整数 0–72000，玩家普通唤醒冷却（tick）|

管理员使用 `/sincrown seed inspect <目标>` 查看，`/sincrown seed set <目标> <innocent/guilty/fallen/prime>` 指定等级，`/sincrown seed awaken <目标>` 强制唤醒。每次选择一个生物。各途径怪池见 `data/sincrown/tags/entity_type/sin_seed/<途径>.json`，仅填本模组非 Boss 普通怪或精英怪。

|客户端字段|默认值|用途|
|---|---|---|
|`nativeRealmSkies`|true|Iris 1.8.x 兼容：七个无天光罪域使用罪冕原生天空、光照和雾，暂不套用第三方光影包；离开后自动恢复所选光影。已有针对七域的光影适配时可改为 false，重启客户端生效。|
|`statPanelMode`|`"ALWAYS"`|常驻；另可选 `"COMBAT_ONLY"`、`"OFF"`，默认 O 切换|
|`vignetteIntensity`|0.65|0–1，边缘光晕强度，0 关闭|
|`floatingFeedbackEnabled`|true|世界飘字和对应战斗特效|
|`damageNumbersEnabled`|true|仅显示自己造成的实际扣血，不计吸收和溢出。暴食橙、懒惰蓝、贪婪金、色欲粉、嫉妒绿、暴怒红、跨罪共鸣紫，原版及未知来源白。受 `floatingFeedbackEnabled` 总开关控制，单独关闭不影响其他提示。|
|`procFeedEnabled`|true|被动触发快报，独立于雷达与横幅|
|`slumberStarsEnabled`|true|沉眠钟域镜头附近的上升星尘，不影响服务端机制|
|`gardenPetalsEnabled`|true|残香花苑飘瓣，不改变服务端战斗|
|`lustMarkGlowEnabled`|true|魅惑目标的额外轮廓辉光|
|`lustThreadsEnabled`|true|色欲魅惑连线，不改变实际代伤|
|`packHudLayout`|false|整合包 v6 开启。技能和混搭仪表沿左侧排列，右侧数值栏为小地图、坐标和快报留空；空间不足时轮显单行。|
|`hudScale`|1.0|0.5–1.5，整套罪冕 HUD 按锚点缩放；世界飘字不参与|
|`hudOpacity`|1.0|0.2–1，整套罪冕 HUD 不透明度；光晕与飘字不受影响|
|`hudSkillBarEnabled`|true|左上技能槽、业力条、途经计量与计时|
|`hudTargetPanelEnabled`|true|屏幕中央目标读数（体魄、印记、血烬、估值）|
|`hudBannersEnabled`|true|施法/战力反馈横幅|
|`hudPulseAnimationsEnabled`|true|HUD 告警脉冲动画；关闭后使用固定亮度|

## 数据包

把下列相对路径放进 `<世界>/datapacks/my_pack/`。根目录 `pack.mcmeta`：

```json
{"pack":{"pack_format":48,"description":"SinCrown pack rules"}}
```

**私库。** `data/sincrown/tags/item/greed/value_40.json`：

```json
{
  "replace":false,
  "values":[{"id":"#c:gems/ruby","required":false},{"id":"example:star_gem","required":false}],
  "remove":[{"id":"example:cheap_gem","required":false}]
}
```

按单件 2340、360、260、120、108、40、36、12、9、4、1 从高到低取首档，不叠加。标签名为 `value_数字`，不能只新建 `value_99`。降档时还需从高档移除原项，`replace:true` 会覆盖整个档。通用标签和可选专属物品的实际映射见 [默认估值](src/main/resources/data/sincrown/tags/item/greed)。未打通用标签、也未列名的物品不会按模组名猜价。

`data/sincrown/tags/item/greed/blacklist.json` 优先于全部档位，适合禁用无限产物；它只让估值归零，不会删除物品或禁止掉落。

```json
{"replace":false,"values":[{"id":"example:free_ruby","required":false},{"id":"#example:replicas","required":false}]}
```

**点石成金熔炼。** 技能范围采掘的真实掉落中，带 `#c:raw_materials` 标签的物品会查服务端 `minecraft:smelting` 配方，以单件原料 `assemble` 的实际结果替换（结果数量 × 原料数量；未打标签、无配方或结果为空则原样保留）；配方结果若也是金粒，并入本波金粒池。`minecraft:raw_gold` 始终直接成金锭。金粒整波合计后按一次随机偏移折算：总数 `floor(总粒数 / 9 + offset)`，天然部分 `floor(天然粒数 / 9 + offset)` 计 fresh，差额为非 fresh；放置矿只转锭、不付业力。单人 `merchant_tycoon` 由该次采掘触发的分红不再入包，改为折进本波非 fresh 金粒池（保留热度与 40 刻分红冷却，并按原 1 粒估值即时结算业力）；队友分红与其他渠道不变。`doTileDrops=false` 时不生成折算金锭；超过整组的金锭按最大堆叠拆栈。

**点石成金连锁。** 以矿石、晶簇、粗铁/粗金/粗铜块或成品矿物块（铁、金、铜、煤、钻石、绿宝石、青金石、红石、下界合金）起手时，按 26 邻接（含对角）广度优先跨矿种连锁，含起点至多成功破坏 64 块。石头、深板岩以及干草捆、骨块等非矿物块不参与；被保护、取消、未加载、世界边界外或破坏失败的方块不能作为通路继续。粗铁块、粗金块、粗铜块的真实掉落按 1:1 转为铁块、金块、铜块，成品矿物块保持正常掉落且不计作天然矿石。瞄准石头或深板岩仍走原 3×3×3 范围与概率，不进入连锁。该连锁也会挖穿沿途玩家建筑，需向玩家提示。

**实体。** 使用实体类型注册 ID，不能用铁砧改名来改变分类。`data/sincrown/tags/entity_type/bosses.json`：

```json
{"replace":false,"values":[{"id":"cataclysm:ignis","required":false},{"id":"#example:raid_bosses","required":false}]}
```

Boss 包含 `#c:bosses`、`#sincrown:bosses`、凋灵、末影龙、六域魔君和路西法。精英包含所有 Boss、`#sincrown:elites`，以及开启自动识别时非和平难度下最大生命 ≥80 的第三方 `Enemy`。用词缀增强的原版实体仍是 `minecraft` 类型；若希望整个类型走精英逻辑，可在 `data/sincrown/tags/entity_type/elites.json` 添加：

```json
{"replace":false,"values":[{"id":"twilightforest:minoshroom","required":false},"minecraft:vindicator"]}
```

`data/sincrown/tags/entity_type/resonance_immune.json` 排除共鸣标记、易伤、连携爆发与范围波及，保留独立技能伤害：

```json
{"replace":false,"values":[{"id":"example:ritual_dummy","required":false}]}
```

**武器。** 监听 NeoForge 实际伤害，原版 `player_attack` 不限装备类。第三方非投射直接持械攻击、`irons_spellbooks` 的玩家归属法术可触发武器被动；本模组自伤/追加伤害、荆棘及 `indirect_magic` 不作为武器连击。第三方自定义远程攻击可在 `data/sincrown/tags/damage_type/weapon_hits.json` 按伤害类型加入，必须能追溯到服务端玩家。避免加入持续光环、反伤或二次伤害。绕过 NeoForge 事件直接写生命值的武器不会自动触发。

```json
{"replace":false,"values":[{"id":"example:wand_bolt","required":false}]}
```

**技能树。** 整个文件覆盖，不能按节点合并。从 [原树目录](src/main/resources/data/sincrown/skill_trees) 复制完整 `envy.json`、`greed.json`、`wrath.json`、`gluttony.json`、`sloth.json`、`lust.json` 或 `pride.json` 到 `data/sincrown/skill_trees/`。可选整型 `required_realms`（0～6，默认 0）按世界不同魔君通关数校验，`karma` 是业力门槛，`cost` 是技能点价格。下例是完整的暴怒树，将重劈冷却从 120 改为 100 刻。保留已有 ID、主动技 `id=action`、前置和大招，以便旧档装配、转途经与首通赠予继续生效。

```json
{
  "nodes": [
    {"id":"wrath_awakening","branch":"trunk","x":0,"y":0,"prerequisites":[],"karma":0,"rank":1,"cost":1,"icon":"sincrown:textures/skill/wrath_awakening.png"},
    {"id":"blood_furnace","branch":"trunk","x":0,"y":24,"prerequisites":["wrath_awakening"],"karma":100,"rank":2,"cost":1,"icon":"sincrown:textures/skill/blood_furnace.png"},
    {"id":"blood_cleave","branch":"cleave","x":-52,"y":48,"prerequisites":["blood_furnace"],"karma":100,"rank":2,"cost":1,"icon":"sincrown:textures/skill/blood_cleave.png","slot":1,"action":"blood_cleave","cooldown":100},
    {"id":"hemorrhage_edge","branch":"cleave","x":-52,"y":72,"prerequisites":["blood_cleave"],"karma":200,"rank":3,"cost":1,"icon":"sincrown:textures/skill/hemorrhage_edge.png"},
    {"id":"execution_verdict","branch":"cleave","x":-52,"y":96,"prerequisites":["hemorrhage_edge"],"karma":300,"rank":3,"cost":1,"icon":"sincrown:textures/skill/execution_verdict.png"},
    {"id":"fissure_leap","branch":"bone","x":0,"y":48,"prerequisites":["blood_furnace"],"karma":100,"rank":2,"cost":1,"icon":"sincrown:textures/skill/fissure_leap.png","slot":2,"action":"fissure_leap","cooldown":160},
    {"id":"scorch_trail","branch":"bone","x":0,"y":72,"prerequisites":["fissure_leap"],"karma":200,"rank":3,"cost":1,"icon":"sincrown:textures/skill/scorch_trail.png"},
    {"id":"relentless_fury","branch":"bone","x":0,"y":96,"prerequisites":["scorch_trail"],"karma":300,"rank":3,"cost":1,"icon":"sincrown:textures/skill/relentless_fury.png"},
    {"id":"crimson_roar","branch":"oath","x":52,"y":48,"prerequisites":["blood_furnace"],"karma":100,"rank":2,"cost":1,"icon":"sincrown:textures/skill/crimson_roar.png","slot":3,"action":"crimson_roar","cooldown":200},
    {"id":"undying_ember","branch":"oath","x":52,"y":72,"prerequisites":["crimson_roar"],"karma":200,"rank":3,"cost":1,"icon":"sincrown:textures/skill/undying_ember.png"},
    {"id":"blood_oath","branch":"oath","x":52,"y":96,"prerequisites":["undying_ember"],"karma":300,"rank":3,"cost":1,"icon":"sincrown:textures/skill/blood_oath.png"},
    {"id":"cataclysm_incarnate","branch":"trunk","x":0,"y":122,"prerequisites":["execution_verdict","relentless_fury","blood_oath"],"karma":1100,"rank":4,"cost":1,"icon":"sincrown:textures/skill/cataclysm_incarnate.png","slot":4,"action":"cataclysm_incarnate","cooldown":1200}
  ]
}
```

`rank` 为 1–4；`cost` 为点数；`karma` 为业力门槛。被动默认 `slot=0, action=passive`。主动槽 1–4 对应 R/V/Z/B，每槽唯一，`cooldown` 为 1–72000 刻。节点名限小写英文、数字和下划线，前置必须存在且无环。数据包可调整已有行为的参数；新增行为仍需 Java 实现。`/reload` 后用 K 检查新树。

**懒惰绑定。** `sloth.json` 的 `heavy_slump`、`sloth_blink`、`stasis_veil`、`eternal_slumber` 依次占槽 1–4，默认冷却 100 / 120 / 160 / 1200 刻。混搭懒惰技能也须走按下、释放配对；只发 `cast_skill` 不会触发。服务器计时，5 刻进入架势、40 刻自动释放。降低终章的 `karma` 或 `cost` 不能替代个人通关和槽 4 免费赠礼。

**色欲绑定。** `lust.json` 中 `thorn_kiss`、`silk_step`、`thorn_vow`、`crimson_theater` 对应 R/V/Z/B，默认冷却 120 / 140 / 180 / 1200 刻，走 `cast_skill`。保留 `lust_awakening`、`crimson_bond` 两个主干和三条分支的 ID、前置关系。槽 4 只认个人通关与永久赠礼，不能改低 `karma` 或 `cost` 代替；满序还需 1100 业力。混搭不开放凝视和大招，最多维持两条连线。

## 残香花苑接入

下列注册 ID 省略 `sincrown:`。结构 `crimson_theater`、技能和进度同名；维度为 `crimson_garden`，魔君实体为 `asmodeus`。

- **开门与寻路**：4 黑曜石、4 深板岩砖、1 玫瑰丛合成 4 个 `garden_frame`，内空 2×3；`garden_key` 用玫瑰丛、紫水晶碎片、金锭、线、末影珍珠各 1 个。两配方均无序。保留独立回程记录 `garden_return`。潜行用钥找 `rose_pavilion`，三座花亭的 `chests/rose_pavilion` 各提供 1 枚 `vow_seal`，集齐后改寻剧场。不要将箱子换成无花印的通用战利品。
- **召唤与场地**：非和平难度，由一人手持同叠 3 枚 `vow_seal` 使用 `garden_summon_altar`；须有建造与交互权限。确保台面上方容得下宽 2.6、高 4.4 格的本体，祭坛周围 48 格检查区内无存活的同种魔君。加入世界成功后才扣 3 印（创造不扣）。别用脚本重复扣印或直接召唤，保留相对祭坛 (±8, ±8) 的四根实心玫瑰柱和环形退路。
- **标签**：`asmodeus` 同属 `#c:bosses` 与 `#sincrown:bosses`；不要把 `puppet_decoy`、`scent_censer` 标成首领。`sin_seed/lust.json` 只含 `porcelain_dancer` 与 `thorn_siren`，不含机关、首领和 `perfume_bolt`。保留瓷偶丝束 `porcelain_silk` 与花妖的绯棘花瓣 `thorn_petal`。
- **战斗**：生命为 `世界位阶单人生命（280/380/510/670/860/1080/1320）× (1 + 0.50 × (人数 − 1))`，再乘 `bossHealthMultiplier`、按 `bossHealthCap` 封顶。攻击属性走 `bossDamageMultiplier`。保留 65% / 30% 阶段锁。第二阶段 6 秒内击破三灯或本体实损达到最大生命的 12% 即打断；灯柱伤害不折算本体伤害。失败在第 6 秒末判定遮蔽，第三阶段金线固定半径 5.5 格，不随红环收缩。
- **独立奖励**：在祭坛 48 格内，有效玩家让本体或任一所属机关实际损血或损盾即可记贡献。有效贡献者按 UUID 记入 `lust_rewards`，离线或阵亡者重连或复活后补领。每次各得 `mark_of_lust`、`lust_core`，四阶赠礼永久保留。不要按最后一击、战利品表或全队任务重复发奖。锻造配方 `charge_whip` 依次使用 `lust_core`、`thorn_whipblade`、`thorn_petal`，将物品组件 `sincrown:lust_energy` 设为 100；替换配方 ID 时也要改进度条件。

**连线与共鸣。** 非队友玩家始终遵循服务器 PvP 规则，创造和旁观玩家不可连线。`lustAllowAllyTransfer=true` 时，同队玩家即使关闭友伤也能代伤，按原份额分摊，不享受主修反伤放大。若要保护村民与同伴，请同时设置 `allowSkillsHitVillagers=false`、`lustAllowAllyTransfer=false`。`lust_transfer`、`lust_pierce`、`lust_strike`、`lust_sting` 都是内部结算，不要加入 `weapon_hits`。`resonance_immune` 用于排除共鸣，并不是免疫魅惑的标签。

色欲与嫉妒、贪婪、暴怒、暴食、懒惰分别触发镜花水月、一掷千金、血色浪漫、蜜毒交欢、沉溺长梦。双罪、混搭和三罪沿用下文 `SinResonanceEvent`；不要另写脚本将折射、代伤再次当作首击。色欲共鸣业力也计入滚动一分钟限额，35 点后减半、50 点封顶，再应用 `karmaMultiplier`。嫉妒技影仅借攻防快照和一次轮换的 R/V/Z，不转移原玩家的连线。

## 沉眠钟域接入

以下注册 ID 省略 `sincrown:`。修改世界生成、配方或任务奖励时，保留这条生存路线：

- `slumber_frame` 围成内空 2×3 的竖门，用 `slumber_key` 点亮，进入 `slumber_realm`。潜行使用钟钥先寻 `stopped_clocktower`，携三印后改寻 `eternal_belfry`。不要移除塔顶箱的 `clockwork_seal` 或钟殿外圈四根遮蔽柱。
- 由一人持同一叠 3 枚 `clockwork_seal` 右键 `slumber_summon_altar`，不用任务脚本另扣印或直接生成实体。`slumber_lord_belphegor` 属于 `#c:bosses`；不要把 `waking_core`、`proxy_anchor` 标为 Boss。`sin_seed/sloth.json` 默认只有 `clockwork_dreamkeeper`、`veil_dreamweaver`，不含机关和投射物 `dream_bubble`。
- 贝尔芬格生命按 `世界位阶单人生命（280/380/510/670/860/1080/1320）× (1 + 0.50 × (人数 − 1))` 计算，再乘 `bossHealthMultiplier`，最后受 `bossHealthCap` 限制；攻击属性使用 `bossDamageMultiplier`。保留 65% / 30% 锁血。委派打断所需的 12% 按本体实际损血与破盾计算，不能用锚点伤害或攻击面板代替。
- 本体、醒梦核和代劳锚点任一实际掉血或损盾即可记个人贡献。`sloth_rewards` 按 UUID 补发 `mark_of_sloth`、`sloth_core` 和永久赠礼，不依赖最后一击或实体战利品表。`charge_hammer` 用星眠晶（`slumber_crystal`）、`stasis_hammer`、紫水晶碎片把 `sincrown:sloth_energy` 充至 100。不要用任务重复发奖或重置玩家的待领奖励。

## 指令、记分板与 FTB Quests

均需权限等级 2。命令方块、服务端函数和任务奖励执行时去掉开头的 `/`。无玩家上下文时为 `[player]` 指定一个在线玩家，或用 `execute as <玩家> run ...`。同一任务若会按队员重复发奖，请勿为每人执行一次世界位阶增量。

|指令|服务器结果|
|---|---|
|`/sincrown tier get`|返回当前整数位阶，可 `execute store result`|
|`/sincrown tier add <delta>`|接受正负整数，结果限制 1–6，返回新值|
|`/sincrown tier set <1..6>`|覆盖当前位阶，返回新值；下一次新罪域世界首通后恢复自然位阶|
|`/sincrown guidance reset [player]`|清除持久提醒与指引缓存，按真实进度重算；不清业力或技能|
|`/sincrown stats [player]`|主途经与其业力、HUD 同源攻防、韧性、百分比免伤、总盾及个人通关|
|`/sincrown path set <途径>`|选择已开放主途径，如 `lust`；作用于执行玩家|
|`/sincrown karma add [途径] <整数>` / `/sincrown karma set [途径] <非负整数>`|增减或设定业力；省略途径时要求已选主途径|
|`/sincrown mark grant <途径>` / `/sincrown skill reset [途径]`|写入取得记录（不发实物）或洗点；保留已赠大招与冷却|
|`/sincrown info [player]` / `/sincrown track info [player]`|查询角色记录或各途径满序、封存及无序点状态|
|`/sincrown chaotic grant <正整数>`|给执行玩家无序点并显示途径状态，不等于授予业力|
|`/sincrown debug sound [on]` / `/sincrown debug sound off`|开关执行玩家的实时音效调试，省略参数则切换，退出清除|
|`/sincrown boss clear <途径> [sanctum]`|六个已开放途径均可；记录个人及世界战果，发核心和印记，附加 `sanctum` 同时赐予四阶。仅在测试世界使用|

例如 `/sincrown boss clear sloth sanctum` 赠迟缓领域，`/sincrown boss clear lust sanctum` 赠猩红剧场。**模拟通关也走世界通关入口**，可能触发首次事件和推进位阶，不能用作普通任务奖励。罪种 `seed inspect/set/awaken` 的参数见配置表下方；每次只接受一个目标。

```mcfunction
# 仅初始化一次
scoreboard objectives add sc_world dummy
# 在任务检查或更新函数中调用
execute store result score #tier sc_world run sincrown tier get
execute if score #tier sc_world matches 3.. run tag @a add pack_tier_3
execute if score #tier sc_world matches ..2 run tag @a remove pack_tier_3
```

FTB Quests 里新建 **Advancement / 进度** 任务，按下表选原版进度 ID。世界进度发给在线玩家，之后登录也会补发；原版进度获得后不会因降阶撤销。要做可逆门槛，使用上面的查询或下文的事件脚本。

|ID|授予条件|
|---|---|
|`sincrown:two_crowns`|已通关至少两个不同罪域且位阶 ≥3；只改位阶无效|
|`sincrown:awaken_gluttony`|选择暴食主途径|
|`sincrown:enter_banquet`|进入 `sincrown:rot_banquet`|
|`sincrown:three_feast_seals`|背包中同一叠至少三枚 `sincrown:feast_seal`|
|`sincrown:star_eater_beelzebub`|个人领取暴食圣殿战利品并获得免费蚀星巨相；支持补领|
|`sincrown:awaken_sloth`|选择懒惰主途径|
|`sincrown:stasis_hammer` / `sincrown:veil_crown`|分别通过对应配方制作停摆巨锤 / 垂幕眠冠|
|`sincrown:enter_slumber`|进入 `sincrown:slumber_realm`|
|`sincrown:three_clockwork_seals`|背包中同一叠至少三枚 `sincrown:clockwork_seal`|
|`sincrown:defeat_belphegor`|个人结算贝尔芬格战果时授予，补领时也会触发；不是世界首胜信号|
|`sincrown:eternal_slumber`|懒惰个人通关并获得免费迟缓领域，支持补领；不要求懒惰为当前主途径|
|`sincrown:awaken_lust`|选择色欲主途径|
|`sincrown:thorn_whipblade` / `sincrown:crimson_veil`|分别通过同名配方制作棘玫瑰鞭剑 / 绯泪面纱|
|`sincrown:enter_garden`|进入 `sincrown:crimson_garden`|
|`sincrown:three_vow_seals`|背包中同一叠至少三枚 `sincrown:vow_seal`|
|`sincrown:defeat_asmodeus` / `sincrown:crimson_theater`|个人花苑通关且获免费猩红剧场；补领时也授予，不要求当前主修色欲|
|`sincrown:charge_whip`|完成同名锻造配方，单纯持有满能鞭剑不算|
|`sincrown:three_crowns`|世界通关任意三个不同罪域，含暴食、懒惰、色欲；只改位阶无效|
|`sincrown:tri_sin_resonance`|参与一次单人或多人三罪蚀天；旁观不计|

别西卜同时属于 `#c:bosses` 和 `#sincrown:bosses`。不要把 `sincrown:star_morsel` 与 `sincrown:gastric_gland` 标为 Boss。副罪印记和核心按有效参战者发放，不依赖击杀者或战利品表；勿用任务重复发奖。世界首胜监听 `SinDimensionClearEvent` 的 `GLUTTONY`，个人任务用上表进度。`bossHealthMultiplier`、`bossHealthCap` 和 `bossDamageMultiplier` 均适用。

个人魔君进度可选 `sincrown:faceless_mimic`、`sincrown:gilded_sovereign`、`sincrown:blood_furnace_behemoth`、`sincrown:star_eater_beelzebub`、`sincrown:defeat_belphegor`、`sincrown:defeat_asmodeus`。任务是否跨队员共享由整合包决定。

## NeoForge API

均在逻辑服务端主线程通过 `NeoForge.EVENT_BUS` 同步派发，不可取消。类型位于 `com.sincrown.api.event`，`SinType.getSerializedName()` 返回小写 ID。集合是只读快照。不要在伤害回调中再次对目标调用 `hurt`，或在位阶回调里无条件改位阶。

- `SinPathChangeEvent`：主途经提交后。`getPlayer()`、`getOldPath()`（首次为 null）、`getNewPath()`；重复选择不发。
- `SinTierChangeEvent`：`getServer()`、`getOldTier()`、`getNewTier()`。世界首通或管理员修改导致实际数值变化时派发，同值不发。
- `SinDimensionClearEvent`：世界首通或本次存在新个人首通时每场一次，发生在世界提交之后、个人战利品发放之前。`getServer()`、`getPath()`、`isWorldFirst()`、`getOldTier()`、`getNewTier()`；个人首通可能不变阶。`getPlayers()` 是在线参战者，`getContributorIds()` 是全部 UUID，`getFirstClearIds()` 只含本次个人首通 UUID。补领不重复触发；旧档无历史 UUID 表时以在线玩家已有通关记录辅助判定，无法还原离线历史。管理员模拟通关也可能触发此事件，不能据此区分真实击杀与测试。
- `SinResonanceEvent`：双罪（含混搭）和三罪各派发一次 `PRE` 与一次 `POST`，不为每个溅射目标重复派发。`getPhase()`、`getTrigger()`、`getPlayers()`、`getPaths()`、`getTarget()`、`isTrinity()`。PRE 的 `getDamage()` 已包含配置倍率，尚未施加目标领域等倍率；只在此阶段可 `setDamage(float)`，忽略负数、非有限值和 POST 写入。0 只取消伤害，仍消耗冷却并结算奖励。POST 返回主目标实际生命损失，不含护盾消耗。

**花苑任务。** 世界首胜筛选 `event.getPath() == SinType.LUST && event.isWorldFirst()`；位阶已封顶时仍可首胜。首通者用 `getFirstClearIds()`，确认个人奖励到账用 `sincrown:crimson_theater` 进度，不要用 `sincrown:asmodeus` 实体 ID。

**钟域首胜与个人任务。** `SinDimensionClearEvent` 中筛选 `getPath() == SinType.SLOTH` 且 `isWorldFirst()`，不要只看位阶变化。按人统计首通用 `getFirstClearIds()`，按人确认赠礼到账用 `sincrown:eternal_slumber` 进度；`sincrown:slumber_lord_belphegor` 是实体 ID。下方 KubeJS 示例若改为钟域门禁，将 `Path.ENVY` 换为 `Path.SLOTH` 并同步修改提示，保留原位阶条件时仍需达到 III。

## KubeJS 2101（NeoForge 1.21.1）示例：暮色森林入口

保存为 `kubejs/startup_scripts/sincrown_gate.js` 后重启。此例要求世界已通关嫉妒且当前位阶至少 III。世界首通和管理员调阶都会刷新门禁，降阶重新锁定。服务器启动时从存档恢复条件，已有世界不必重打。没有安装暮色森林时不会引用它的 Java 类。请按自己的包修改目标维度 ID 和门槛。

```js
// kubejs/startup_scripts/sincrown_gate.js
(() => {
  const WorldData = Java.loadClass('com.sincrown.data.SinWorldData')
  const Path = Java.loadClass('com.sincrown.sin.SinType')
  const Player = Java.loadClass('net.minecraft.server.level.ServerPlayer')
  const Text = Java.loadClass('net.minecraft.network.chat.Component')
  const Started = Java.loadClass('net.neoforged.neoforge.event.server.ServerStartedEvent')
  const Travel = Java.loadClass('net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent')
  const Clear = Java.loadClass('com.sincrown.api.event.SinDimensionClearEvent')
  const Tier = Java.loadClass('com.sincrown.api.event.SinTierChangeEvent')
  const destination = 'twilightforest:twilight_forest'
  let open = false

  function update(server) {
    const state = WorldData.get(server)
    open = state.tier() >= 3 && state.cleared().contains(Path.ENVY)
  }

  NativeEvents.onEvent(Started, event => update(event.getServer()))
  NativeEvents.onEvent(Clear, event => {
    if (event.isWorldFirst()) update(event.getServer())
  })
  NativeEvents.onEvent(Tier, event => {
    update(event.getServer())
    console.info('[SinCrown] ' + event.getOldTier() + ' -> ' + event.getNewTier() + ', gate=' + open)
  })
  NativeEvents.onEvent(Travel, event => {
    const player = event.getEntity()
    if (!(player instanceof Player) || open) return
    if (String(event.getDimension().location()) !== destination) return
    event.setCanceled(true)
    player.displayClientMessage(Text.literal('先通关倒影裂隙，并将世界堕落位阶提升到 III。'), true)
  })
})()
```

联调：在未通关的存档尝试进入，通关嫉妒和另一个罪域后重试，再用 `/sincrown tier set 2` 测回锁，重启复核。仅限制经过 `EntityTravelToDimensionEvent` 的入境，不会把已在维度中的玩家踢出。绕过该事件的自定义传送需要在来源模组另设条件。脚本依赖 KubeJS 允许加载上述类；如使用类白名单，应只开放实际需要的类。

接口依据：[KubeJS 2101 的 NativeEvents 注册](https://github.com/KubeJS-Mods/KubeJS/blob/2101/src/main/java/dev/latvian/mods/kubejs/plugin/builtin/BuiltinKubeJSPlugin.java)、[原生事件包装](https://github.com/KubeJS-Mods/KubeJS/blob/2101/src/main/java/dev/latvian/mods/kubejs/plugin/builtin/wrapper/NativeEventWrapper.java)。实际发布前请在目标包中验证 KubeJS 版本、越维事件与 FTB Quests 队伍共享设置。
