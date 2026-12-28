# 雪巅：道具、灵体与微粒

适用于 **Minecraft Java 26.4.1**。这是可复建的美术资产，而不是将 v0.5 逻辑装进旧版模组的补丁。冻结基线为 `ac95bc8484df07c4b003132c67dc7824cf63b1d8`。不改旧工作台、方块模型、既有 GUI 或 Java 注册表。

- [打开原图册](../../docs/frost-v05/art-previews/renders/items/index.html) · [原版预览资源包](../../docs/frost-v05/art-previews/renders/items/frost-preview.zip)
- 源数据在 `build.py`（16 × 16 字模、材质曲线、逐体素造型）和 `legacy-particles.json`（历史像素、来源 SHA）。`blockbench/*.bbmodel` 内嵌纹理并保留可编辑几何；灵体的 `body`、`orbit` 可分开调整。
- 工程接口见 `bindings/vfx.json`、`bindings/items/*.json`，实际证据在 `evidence/`。

## 直接查看

把 `frost-preview.zip` 放入 **26.4.1** 客户端的 `resourcepacks` 并启用。在自己的有命令权限的测试世界，执行：

```mcfunction
/give @s minecraft:stick[minecraft:item_model='convert_table:quaestio_kytiai',minecraft:tooltip_style='convert_table:frost_silver']
/give @s minecraft:stick[minecraft:item_model='convert_table:intuitus_oguna',minecraft:tooltip_style='convert_table:frost_silver']
/give @s minecraft:paper[minecraft:item_model='convert_table:arcanum_valama',minecraft:tooltip_style='convert_table:frost_silver']
/give @s minecraft:stick[minecraft:item_model='convert_table:adventus_faeda',minecraft:tooltip_style='convert_table:frost_silver']
```

物品栏中看图标，切换到手中看立体；第四条只是查看灵体造型，不生成会寻路的游戏实体。原版预览不安装模组，不替代注册，不会主动释放粒子。基本物品仍保留原版名称与文本：银河文字的最终文案及 Lore 由玩法卡绑定。原生物品分派既在预览包中，也在此整合分支的 `src/main/resources/assets/convert_table/items/` 下；源描述符与运行副本按字节核对。独立美术作者的冻结分支仅在 `bindings/items/` 提供分派。

## 集成契约

| 对象 | 资源/接口 |
| --- | --- |
| 雪祀寻途、幽暗所觅 | 物品模型根据原生 `minecraft:display_context` 分派；GUI/落地/固定/陈列架用 16² 图标，手持状态使用 `*_in_hand`。光照贴图的分色基础来自同一 16² 手工材质库。木拼接、握环和悬浮铃芯可逐件编辑；前者全长 **24px**。 |
| 慧眼密语 | 卷起的羊皮纸及斜扣为 16² 图标。摊开和图录交互由对应卡消费，本卡没有改动容器或图录 GUI。 |
| 终至定数 | 以两个原生模型 `convert_table:item/adventus_faeda_body` / `…_orbit` 提供渲染几何；完整预览为 `…:item/adventus_faeda`。实体贴图在 `textures/entity/adventus_faeda.png`。本体 **6 × 8 × 1.5px**，在 z 轴倾斜 22.5°，模型本地锚点 [8,8,8]。光环是八段真实横截面约 0.2px 的细边，不是包围方框、贴屏广告牌或粒子立方体。分离后可使用实体半透明渲染层，让薄环看得见后景；世界深度测试、环境光照与跟随机制由实体渲染者负责。 |
| 举镜暗角 | `convert_table:textures/item/optics/intuitus_oguna_aperture.png`。仅举起时按 min(画幅宽,高) 以**正方形居中**绘制，画幅余边用角像素颜色覆盖，不拉成椭圆。中心透明不会调色或画准星。128² 是屏幕遮罩，不是道具基础贴图。 |
| 15 份 Tooltip | `minecraft:tooltip_style = convert_table:frost_silver`。新 11 项与旧 4 项列表见 `bindings/vfx.json`。旧第四种在冻结基线的 registry ID 是 `unwrought_facet`，不因命名表出现 The Unwrought Facet 而重命名。两张 32² 原版精灵均带 9px 边宽的 nine-slice，边中段可拉伸，四个微雕角原样复制。 |
| 12 组粒子 | 保留旧七组原 ID 和三帧时序；新增 `cinder_drift`（炭灰）、`golden_ascent`（暖金）、`indigo_still`（靛蓝）、`harvest_glint`（采收）、`silver_trail`（银霜）。给 5 个新名字注册相应 ParticleType / 单一 spriteset，在普通原版粒子提供者里按 age 选帧；JSON 只声明纹理，不会代为注册和设置寿命。每帧恰有 4 个非透明色阶。 |

LabPBR 1.3：基色按 sRGB 读，`_n` 与 `_s` 按数据读。`_n` 的 R/G = 切线空间 X/Y，B = AO，A = 高度；`_s` R = 平滑度、G = 金属/F0、B = 孔隙、A = 自发光。只有冰青部位使用小范围自发光（本系列最大 106，零个 255）。不为原版 GUI 或粒子虚构渲染器不会读取的材质通道。七组旧粒子来自 `feature/frozen-earth-ecology@e27b696f8ae803823dc460454fcb91f17621bcf2`；只取贴图及其 ID，未移入该分支的实现。21 张旧图共 1,344 个像素，因为严格四色仅需改变 10 个；其中两张的最后一帧原来只有 3 个非透明像素，各补 1 个。其他轮廓不动。

## 复建与复验

在仓库根运行，Python 3.10+、Pillow 10+（本次 13）：

```bash
python3 art-src/items-vfx/verify.py
python3 art-src/items-vfx/build.py --root /tmp/vfx-replay --pack /tmp/frost-preview.zip
```

首条检查独立生成的 89 份文件逐字节相同、资源包 digest 相同，核对每帧像素/色阶与 15 个样式绑定、六种九宫格尺寸、材质通道、UV、灵体尺度和每个模型的实体边面，使用四项破坏性*临时拷贝*负控防止空绿灯。不会修改工作树。旧四种物品显示时正常从冻结基线沿用 native tints，而非替换库存色。

真实客户端格式（核验 SHA1 的 26.4.1 玩家 jar，JDK 25）：

```bash
python3 art-src/items-vfx/native-probe.py --client /path/to/26.4.1.jar \
  --meta /path/to/26.4.1.json --jars /path/to/game/libraries /path/to/gradle/module-cache \
  --java /path/to/java25/bin/java
```

用官方 `CuboidModel.fromStream`、`ClientItem.CODEC`、`GuiMetadataSection.CODEC`、`ParticleDescription.fromJson` 及物品命令解析器读回。不是把 JSON 交给普通解析器后就称玩家端可用。不随包分发游戏 jar、原版资源纹理、光影包或账号。

离屏摄影（Blender 4.3.2/Cycles CPU，未使用额外光影包），从实际资源重拍：

```bash
blender -b -noaudio -t 4 --factory-startup --python art-src/items-vfx/render.py -- \
  --root . --base . --out /tmp/frost-passes --width 1080 --samples 72 --receipt /tmp/render-inputs.json
python3 art-src/items-vfx/plates.py --root . --base . --passes /tmp/frost-passes \
  --client /path/to/26.4.1.jar --unifont /path/to/official/unifont.zip
```

图册中黑金转换桌从冻结基线实际 952 个元素读出；手是原创建模的尺寸参照。昼夜/背面仍是同一几何、同一纹理。界面图使用 26.4.1 自带的原生容器像素、`minecraft:alt` 字形与该版本的 Unifont，按游戏逻辑单位分层合成。已有证据为资源解析、编辑器/重建、像素验证和离屏运行；完整模组的角色行为、Bliss / Photon 实机画面与独立美学评价仍属于后续验收。

**补充复验。** `legacy-probe.py --repo <含历史提交的仓库>` 把保存的 21 张逐像素源与 Git 原始 PNG 散列、解码像素核对。`editor-probe.py --editor <本地离线 Blockbench 网页目录> --chrome <Chromium>` 实际打开三份 Blockbench 5.2.4 工程：34 / 32 / 11 个体素、六面 UV、嵌入贴图和灵体两层骨组，重新导出至 Java 模型无几何数量丢失。图库支持逐帧、播放/暂停、键盘和减少动态效果；`gallery-probe.py --chrome <Chromium>` 在 1440 × 900 和 390 × 844 两个视口把暗亮两画布的 41 帧逐像素与原生 PNG 排队核对；两处均成功。外部编辑器、浏览器、官方字体只在验收机器上使用，不作为模组运行依赖。

### 整合候选的通道与比例修订

整合器保留全部输入分支。只在汇总候选纠正了银材质对应的编号（237）、与下向高度梯度相反的 DirectX 绿通道、以及体素亚像素部分的 UV 伸缩。所有五份手持／灵体模型（完整、分件均含）均按 **16 纹素/格** 映射；需转向的细长面在同一 4×8 材质格内旋转 UV，不缩放实体。采图器将下向法线转换为 Blender 的上向表示。实际差异与新版盲图见[整合记录](../../docs/frost-v05/reviews/art-assets/README.md)。
