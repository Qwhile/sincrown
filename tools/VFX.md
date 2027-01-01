# SinCrown VFX Engine

`CombatHud` 完成服务端判定后的反馈经 `CombatFx.receive` 进入 `SinCrownVfxEngine.play`。不增加网络包。`damage_hit`、`pierce` 和 `navigate` 分别走原有的数字或导航路径。`VfxTimeline.cue` 将技能 ID 映射到可复用形状、持续 tick 和视觉半径；未指定的施法使用七角印阵。半径不是命中范围。位移是施法瞬间的方向线，不采样移动历史。Boss 危险区继续由各自战斗渲染器负责。

`vfxQuality`（客户端）：0 关闭本管线，1/2/3/4 对应低、中、高、极致，默认 4。最多 16/24/32/40 个实例，优先保留本机效果；12、24 格降档，32 至 40 格淡出。光束按长度修正距离。颜色相加、深度测试、只写颜色；没有全屏泛光。主体和光晕分批提交，卸载世界时释放。若需新效果，在 `cue` 选型或扩展 `Shape`，在 `draw` 中按局部 +Z 前向输出四边形。`python tools/art_pipeline/vfx_preview.py` 使用 PATH 上的 JDK 21 编译正式几何代码，输出 `tools/previews/vfx.png`（归一化时间 12%、42%、78%，Java2D 模拟混合，不代表 GPU 实测）。

## Photon 2 评估（2026-12-31）

[作者发布页](https://www.curseforge.com/minecraft/mc-mods/photon)提供 1.21.1 NeoForge 2.2.15，要求 LDLib2。[源码和 API](https://github.com/Low-Drag-MC/Photon)提供效果生命周期与 Java 绑定。版本匹配仅指目标平台；未在本模组安装验证。当前测试包对三个前置做名单校验，不随包增加 Photon 或 LDLib2。

- 保留原生：事件、时钟、预算、法阵边界、方向、命中和导航。无 Photon 时玩家仍能读懂全部技能。避免重复触发原生和 Photon 的光束及冲击波。
- 优先试验：让独立客户端适配模块在 `play` 成功后按同一锚点为 `trinity` 添加短时点光，为 `hoard_vortex` 添加扭曲。只在高档近景启用；同一施法只启动一次，实例淘汰、过期及换世界时停止。Photon 类型仅留在适配模块。动态光与体积雾不能决定遮挡、伤害或仇恨。
- 接入门槛：锁定对应 LDLib2 版本，验证 `.fx` 资产可由 tools 自动生成或复现；分别测试未安装、双端安装和仅客户端安装的登录与资源重载。用固定机位对比四人连放时帧时间、透明排序、亮部溢出和光影兼容性。测试通过前仅作候选，分发前核对作者许可。

## 七罪爆发与材质

七个四槽技能走 `Apotheosis` 的 40 tick 时间轴：前 6.4 tick 收束，随后裂环与独立造型展开，尾段淡出。`tools/previews/ultimates.webp` 为正式三角形的离线加法混合投影，不含场景折射、材质或真实持械动作。执行 `./gradlew checkVfxShaders` 在有显卡的工作站检查两套 GLSL 程序的编译和链接。

- `vfxQuality >= 2` 启用动态发光材质；低档保留基础加色。无全屏 Bloom。
- `vfxRefraction=true` 且画质 ≥ 3 时，24 格内大招和冲击波仅在短暂爆发段复制主场景颜色，所有折射环共用一张纹理；其他帧缓冲跳过。Fabulous 和第三方光影可能不显示此层。
- `vfxWeaponTrails=true` 且画质 ≥ 1 时，六件近战神器按手持模型变换采样，保存 3.4 tick。第一人称与第三人称分开，按武器和玩家隔离。武器端点按 handheld 贴图对角线估算，不读取模型顶点。切换资源包、左右手、视角、暂停、传送与四人同时施法为实机复核重点。

默认极致档，`vfxAuraIntensity=1.0`，折射和挥动拖尾默认开启。局部光晕从中档开始，光柱从高档开始。`./gradlew checkVfxShaders` 在本地 GPU 上绘制正式光效几何和局部光晕至 `tools/previews/vfx_gpu.png`。正交投影，无场景和折射背景。

## 途径普通技能

`PathArt` 按 `Cue.action` 绘制七途径 21 个普通主动技能；`PROJECTION` 为撕咬、酸液与荆棘的前向演出，使用施法快照和水平朝向，不代表实际命中判定。`./gradlew checkVfxShaders` 同时输出 `tools/previews/path_skills.png`，按嫉妒、暴怒、贪婪、色欲、怠惰、暴食、傲慢排列，每行依次对应 1、2、3 槽。各格在自身时长 38% 处取样，预览缩放随技能调整。
