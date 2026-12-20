# SinCrown · Development

Minecraft 1.21.1 · NeoForge 21.1.268 · Mojmap · JDK 21 · Gradle 9.3.1。开发约束见 [AGENTS.md](AGENTS.md)，安装与游戏说明见 [README.md](README.md)。

## 构建与运行

安装 JDK 21 和 Python 3.10～3.13。首次检出后在根目录执行（Windows PowerShell）：

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r tools/requirements.txt
./gradlew build
./gradlew runClient
```

Gradle 默认使用项目 `.venv`，也可传 `-PpythonExecutable=解释器路径`。Windows 未指定 `JAVA_HOME` 时，启动脚本会优先使用 `PATH` 上的 `javac` 所属 JDK。构建会检查正式资产，产物位于 `build/libs/`。普通服开发入口为 `./gradlew runServer`。

## 扩展接口

- 技能树位于 `src/main/resources/data/sincrown/skill_trees/`，以 `envy.json` 为例。`/reload` 会校验七棵树和前置图，再同步在线玩家。坐标是树内相对坐标。`slot` 为 1～4，同一途径不可重复；省略 `slot` 和 `action` 是被动节点。`cooldown` 单位为游戏刻。新增主动效果须在 `SkillActions` 注册。
- 世界通关统一调用 `SinEngine.completeDimension`。前六维度首次通关各计一次，位阶为 `min(6, 1 + 通关数)`。OP 手动位阶在下次首次通关时恢复自动计算。傲慢在通关 2/4/6 个维度时分别多 1/2/3 个副罪槽；增幅接口为 `SinWorldData.markMultiplier`。
- 新的 Curios 物品通过 `data/curios/tags/item/sin_relic.json` 或 `sin_mark.json` 声明可佩戴。`mark grant` 写入印记取得记录，不创建物品。

## 资产生产与回归

```powershell
./gradlew generateAssets
.\.venv\Scripts\python.exe tools/self_test.py --game-test
./gradlew clean build
.\.venv\Scripts\python.exe tools/verify_assets.py --jar build/libs/sincrown-0.1.0.jar
```

`generateAssets` 等价于执行 `tools/build_assets.py --self-test`：先在临时目录测试导出、解码和错误检测，再更新发布资源与 `tools/previews/`。`--game-test` 在临时目录清理前启动 NeoForge 测试服，用 GeckoLib 解析模型和两段动画，并运行玩家、世界、共鸣、发书、双语多方块虚影、仪式和生存测试。只运行服务端逻辑测试可直接用 `./gradlew runGameTestServer`。`build` 编译 GameTest、执行正式资源和成品 JAR 质检，不自动启动游戏。

方块几何与贴图由 [altar.py](tools/art_pipeline/altar.py) 生成，[seals.py](tools/art_pipeline/seals.py) 绘制七枚徽记与精装书封，[gothic.py](tools/art_pipeline/gothic.py) 绘制 UI。预览包括实际模型 JSON 的正面、斜视图，4× 贴图拼图与星环合成图。音效、元数据与字幕由 [sfx_builder.py](tools/audio_pipeline/sfx_builder.py) 维护；原版声音分层在 `ModSounds` 和 `GothicGui` 中播放。

嫉妒装备和图标由 [envy.py](tools/art_pipeline/envy.py) 绘制；三种实体及其骨骼动画见 [reflections.py](tools/art_pipeline/reflections.py)。`GeoBuilder` 以模型像素为单位接收中心点、尺寸与旋转轴，自动排布 Box UV。`Animation` 曲线参数为归一化时间，采样结果为秒、角度和模型像素。`preview_renderer.py` 接受 `模型.geo.json 贴图.png 发光层.png --animation 动画.animation.json --clip 片段全名 --time 秒数`。交付前打开预览检查轮廓、关节、发光区域和材质对比度。

在 [build_assets.py](tools/build_assets.py) 接入正式资源。`sfx_builder.publish` 接受单声道数组或双列立体声数组，更新本模组的音效文件、事件及中英文字幕；另在 `ModSounds` 注册同名事件。核查脚本检查本模组静态路径、模型父级、贴图、语言键与 Vorbis 实际解码；运行时拼接的路径和其他命名空间由对应的游戏环境验证。

[sanctum.py](tools/art_pipeline/sanctum.py) 生成魔君、立镜、真镜星环及各动作四视图。`verify_assets.py` 每秒采样 20 次检查六段魔君动画的地面净空及背镜与各身体立方体的包围盒，核对崩塌动作与预警声均为 3.5 秒。

[rift_art.py](tools/art_pipeline/rift_art.py) 烘焙裂隙天穹、方块模型、材质及物品动画。[rift_mobs.py](tools/art_pipeline/rift_mobs.py) 使用 `model_space=True` 的骨骼坐标转换和 `compact=True` 的 Box UV 打包，保留细部像素，按动作输出四视图。[structure_builder.py](tools/art_pipeline/structure_builder.py) 生成压缩结构 NBT、刚性拼图池和结构集，并从落盘模板回读检查踏步、净空与掩体。`GameTestServer` 使用固定超平坦预设，测试会另行解析维度注册数据；自然世界生成与实际传送需用普通游戏世界验收。
