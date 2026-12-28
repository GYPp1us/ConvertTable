# 雪巅方块 · 源工程与接入

基线：ConvertTable `port/26.4`，`ac95bc8484df07c4b003132c67dc7824cf63b1d8`，Minecraft Java 26.4.1。这个目录交付方块**美术资产**。没有在此注册方块、设置碰撞、改变原版或本模组的界面，也没有编写业务逻辑。

[先看与原有黑金转换桌同景的昼夜图](../../docs/frost-v05/art-previews/renders/blocks/comparison-three-works.png) · [看全套视图](../../docs/frost-v05/art-previews/renders/blocks/README.md)

## 在 Blockbench 打开与编辑

直接打开 `sources/<名称>/<状态>.bbmodel`。每个文件内嵌对应的 16×16 albedo；同一工程的实体部件分组可独立选择。参数化源是 `forms.py`（造型）与 `textiles.py`（逐像素材质、纹样和高度）；要把手工编辑带回整套生成流程，将改动同步至这两个文件再构建。原版模型以压合后的可见面出货；可编辑源有实体厚度，不要用 Blockbench 通用导出原样覆盖运行时结果。

```sh
python -m pip install numpy Pillow
python art-src/blocks/build.py
python art-src/blocks/audit.py
python art-src/blocks/rebuild_check.py
```

两条脚本都按自身位置找仓库。从空输出可完整重建 23 份可编辑工程、23 份可达模型、26 份可独立渲染的子部件、8 份原版方块状态分派和全部 16×16 albedo/normal/specular 三件套。不写入其它美术泳道。半像素仅用于纸折、晶面等局部几何；所有面的模型单位和纹素均为 1:1，一个完整 16 单位的面对应 16 像素。

## 资源和状态契约

运行时美术在 `src/main/resources/assets/convert_table/{blockstates,models/block,textures/block}/frost/`。在这一冻结的文件布局下，原版查找的方块 ID 是 **`convert_table:frost/<名称>`**。如果后续注册选择根 ID `convert_table:<名称>`，集成阶段需要把相应 blockstate 映射到根路径；两者不会自动互通。纹理和模型继续保留 `block/frost/` 前缀。

| 名称 | 原生状态（大小写、枚举值须一致） | 造型 / 使用提示 |
|---|---|---|
| `limen_buvega` | `ready=false/true` | 16×14×16。两个低于外唇的托槽，中央银盘高一像素。四角留空铜耳位于上檐下方。|
| `origo_bjorda` | `phase=idle/expanding/stable/withering`；`climate=cold/temperate/hot` | 16³。只在扩张期换气候色；其它三期不依赖气候。静态时环体姿态和冠顶亦可区分状态。|
| `litura_andasa` | 无属性；4 个等权旋转候选 | 16³。四条独立断口，分配 0/90/180/270 度水平转角。|
| `lux_liosa` | `active=false/true` | 14×3×14。光来自太阳图纹和极小刻度，方解石本身不发光。|
| `recessus_flota` | `phase=off/slow/frozen` | 14×3×14。冻结额外改变外缘，静态即可识别。|
| `vallum_herma` | `active=false/true` | 14×16×14。四面山形体素浮雕；铜箍将深色主体分成两段。|
| `venatus_vidima` | `phase=idle/working/paused` × `facing=north/east/south/west` | 主体 14×16×14，棱镜至 Y=20。北面是样本口，不含样本假模。碰撞应止于 Y=16。|
| `arcanum_valama` | `facing=north/east/south/west` | 12×2×14。薄叠羊皮、不齐纸沿、双页星路、四角铜镇。|

生态核心的组合模型无需方块实体渲染器即可显示完整静态外观。需要转动细环时，改用 `models/block/frost/parts/origo_bjorda/<状态>/{body,outer_ring,meridian,crystal[,crown]}.json`：只渲染一个路径，避免完整模型与部件叠画。原点为块坐标，建议以 `(8,8,8)` 为环体系中心。只有生成了内容的姿态有 `crown`。原生部件保留自身暴露面，支持转动后换观察角；在生产游戏代码中决定运动、随机粒子、光照、掉落及生效条件。这批美术没有发光长方体、半透明提示框或大范围效果层。

## 材质

贴图使用共享手绘微图样而非高频噪声；石纹、铜锈和墨迹按局部纹素聚簇。正反向法线均直接来自同一张逐纹素高度场。`_n`：RG 为 DirectX 切空间法线 XY（+Y 朝图下），B 为 AO，A 为非零高度。`_s`：R 为感知光滑度；G 在电介质段是 F0，在金属段用指定枚举（铜 234、银 237）；B 在 0–64 为孔隙、65–255 为次表面散射；A 只在局部给出克制自发光。黑灰普通纹素 A=0，单张 256 纹素中仅 3 或 4 个断口纹素发光，A 在 25–45 内。没有 A=255。按出货模型所有实际外表面采样，最大发光面积为 8.01%（冻结状态的 Recessus Flota）；详见 `surface-results.json`，可用 `surface_metrics.py` 复算。编码参考：[shaderLABS LabPBR 1.3 标准](https://shaderlabs.org/wiki/LabPBR_Material_Standard)。

## 可重复验证

- `audit.py` 从**实际生成文件**读取，校验尺寸、所有分派组合与方向、源工程内嵌 PNG、1:1 UV、DirectX 法线方向、金属枚举、若干重要结构，以及每半纹素每个方向的外表面与可编辑实体是否完全一致。独立无输出目录复建结果为 170/170 文件逐字节相同，见 `rebuild-results.json`。四个反例：错误的自发光 255、缺状态、UV 拉伸、重叠共面。详见 `audit-results.json`。
- `verify_blockbench.cjs` 用真正的 Blockbench 网页应用打开每个项目，复核已载入的贴图、分组、体素和导出件数；再经原生 Java Block codec 导入每个出货 JSON。可在已安装 Playwright/Chromium 与本地 Blockbench Web 发行版的机器上运行：`BLOCKBENCH_WEB=/path/to/offline-build CHROME=/path/to/chromium node art-src/blocks/verify_blockbench.cjs /tmp/blockbench-results.json`。私有模型只在 loopback 测试页读取，拦截所有外部请求。本次为 Blockbench 5.2.4。
- 真正的 Minecraft **26.4.1 客户端**还能独立读取这批文件。使用已按 Mojang 版本清单校验的该版本 client JAR（SHA‑1 c51ee711a01fe08367403248f57ab6be85b372ac），Java 25 和对应依赖，把 `MC_CLASSPATH` 设为 client.jar 与本地 libraries 的 classpath，然后运行：

```sh
java -Djava.awt.headless=true -cp "$MC_CLASSPATH" art-src/blocks/check/VanillaAssets.java src/main/resources/assets/convert_table
```

`check/VanillaAssets.java` 是离线复验入口，不打进模组。实际调用原版 `CuboidModel.fromStream` 与 `BlockStateModelDispatcher.CODEC`，并用 `NativeImage` 逐像素复验 90 张 PNG（23,040 个 ARGB 值完全相同；5,817 个零自发光纹素的非零 RGB 数据正确保留）；结果见 `vanilla-results.json`。此步骤验证客户端资源读取，不启动游戏、不替代物品注册后的世界内验收。

## 离屏图重建

```sh
mkdir -p /tmp/frost-block-frames
blender -b -t 4 -P art-src/blocks/render_blender.py -- --repo "$PWD" --out /tmp/frost-block-frames --threads 4
blender -b -t 4 -P art-src/blocks/render_blender.py -- --repo "$PWD" --out /tmp/frost-block-frames --threads 4 --rotation-studies
python art-src/blocks/plates.py --raw /tmp/frost-block-frames --out docs/frost-v05/art-previews/renders/blocks
python art-src/blocks/inventory_study.py --repo . --client-jar /path/to/26.4.1-client.jar --out docs/frost-v05/art-previews/renders/blocks
```

渲染输入为游戏要读取的 JSON 与 PNG（不是示意图或既有图再绘）。固定 Cycles CPU、正交相机、72 samples 和冻结昼夜灯位；使用最近邻材质采样、AO、法线、铜/银反射及局部自发光。没有超分、降噪重画或仿冒光影包截图。Blender 预览近似材质，不模拟运行时雨湿、POM、体散射或 Bliss/Photon 的完整着色管线。按钮/提示、原 GUI 和物品纹理未改动；1:1 快捷栏是用官方 26.4.1 界面素材及父模型 GUI 变换算出的 16×16 格位模拟，旁边附最近邻放大。

**尚未现场验证：** 完整 Stage III 注册后的世界内放置、状态逻辑、动画、真实玩家视角，以及装载 Bliss / Photon 的 GPU 画面；请在独立合规/美学节点和后续游戏实机集成中验证。
