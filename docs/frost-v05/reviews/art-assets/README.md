# 雪巅人工生态 · 资产整合记录

**当前发布候选是[第四版：羊皮书与拆核提示](fourth.md)**。[第三版](third.md)保留作历史基线。下文记录已冻结的早期版本历史，引用的早期数值请按 Git 对应祖先提交复现。

**历史第二版：** [返修实证和新图册](rework.md)。以下第一版记录保留作历史追溯，其中 61 张、9,186 面及资源包散列为第一版观测值；现行实测与新包回执以第二版附录为准。

先看当前第四版作品：[102 张中性图版](../../art-previews/renders/index.html)。如需逐像素观察，请下载或本地打开仓库，GitHub 的源码页不会直接执行 HTML。离线版解压后打开 `index.html` 即可，不用服务器。盲审图册只有编号、对象和拍摄条件，不附工程判断或作者信息。

## 可以直接使用的东西

- [全部图版及各自的原始散列](evidence/plates.json)：方块 17 张、器物与灵体 7 张、界面 37 张。涵盖新旧转换桌同景、昼夜与侧光、核心四态、16 种 GUI 场景各自 1× 与 2×。保留静帧原尺寸，可切成原始像素平移。
- [Java 26.4.1 资源包](frost-merged-preview.zip)：将 ZIP 原样放入游戏的 `resourcepacks` 目录并启用。在允许命令的本地世界中，可执行 `/give @s minecraft:stick[minecraft:item_model='convert_table:proof/origo_bjorda/idle']` 查看核心静态外形。[另 22 个状态](evidence/archive.json)采用同样的预览方式。它只改变测试物品的外观，没有注册假方块、假实体或生态逻辑。
- [修订前后同机位](evidence/compare-hand.webp)：左为冻结输入，中为整合后，右为逐通道绝对差 ×4，同一裁切。受控的 CPU Cycles、1080×810、72 spp、无降噪；材质修订在手杖表面产生了真实像素级变化。图仅用于工程追踪，不能代替独立美学盲审。

## 哪些东西变了

输入为 `beff00b`（方块）、`e6f7da6`（器物）、`48ca04e`（界面），分别有 26、10、38 个交付文件经原始清单验真。三者保留为汇总提交 `0bb300e` 的三个父节点。整合时没有改写任何输入分支。

| 实测问题 | 修订及复验 |
| --- | --- |
| 纹理是 16²，模型面仍会拉伸 | 手持/灵体 528 个面定义中，514 个不符合每格 16 纹素。修正 UV 尺寸和必要的 90° 转向，模型与 Blockbench 源同步。合入后对 9,186 个新几何面逐面检查跨度。 |
| 银件用了铝的编号 | 根据 [LabPBR 规范](https://shaderlabs.org/wiki/LabPBR_Material_Standard) 把 108 个银像素的 G 从 232 修为 237。224 个铜像素保持 234。 |
| 照明下的坡面方向错误 | 435 个可测 Y 梯度在原道具纹理中均与绘制高度反号；纠正 MC 下向法线和 Blender 上向读取，两边匹配。检查 X/Y 梯度及法线盘，不以“单位化后总长为 1”代替坡向测试。 |
| 道具描述只存在于作者的示例包 | 将 4 个原有分派描述逐字节挂到原生资源入口；原版客户端真实加载。 |

## 工程证据和边界

- [合并资源审计](evidence/integration.json)：命名空间内 490 个文件、137 份 JSON/元信息；模型继承、纹理别名、16,340 个纹理引用和粒子帧均可解析。94 套 LabPBR 三图、24,064 个镜面通道像素，A=255 为零。黑灰 1,024 个像素中 14 个是暗裂光，最亮 A=40。项目禁止使用 A=255；规范自身对 255 的定义是保留值，不能笼统解释为任意光影下的“亮爆”。
- 对独立副本注入 12 种错误，包括悬空、循环、非法材质、非单位 UV 和丢失入口，全部按对应原因拒绝。冻结基线 364 个 `src/` 文件（含 83 个 Java 文件）未改；原五台工作台 UI 未动，未引入新的信标柱或大型提示框实现。
- [全工作树](evidence/native-all.json)和[实际 ZIP](evidence/native-archive.json)分别经 Mojang 26.4.1 原版资源与组件类读取；工作树 353 张 PNG / 426,528 个像素、ZIP 160 张 / 276,608 个像素，均与 ImageIO 逐个 ARGB 匹配。完整集合还含历史资产；ZIP 只装 243 个新版资源、23 个展示分派和一份元数据，两个数字不应混用。ZIP 格式 104.0、267 项，两次打包逐字节相同。
- 原版文本编解码器实际解析 15 项拉丁 `minecraft:alt` 标题和 45 行 Tooltip 样本（包括 15 个空行）。证明的是[表现契约](presentation-fixtures.json)可读，并未宣称在成品游戏中已注册或绑定。GUI 为离屏场景合成，不是游戏 `Screen/Menu` 截屏。
- [网页复验](evidence/browser-qa.json)：原图册与轻量版在 320、390、1280 三种视口分别解码所有 61 张，抽查真实控制、原像素平移和刷新直达。轻量版不缩小图像：43 张 RGB 逐值相同，其余 18 张为有损摄影展示。离线 ZIP 与仓库保留 61 张原始字节，[验证记录](evidence/offline-edition.json)可用于回放。
- 游戏世界、冷启动、密封泄漏、资源收获、破坏规则与 Bliss/Photon 实机摄影不属于这批静态资产的已证实结果。独立审美决定留给下一张卡，本记录只交工程与视觉材料。

## 复跑

在保留三个输入提交历史的克隆根目录执行。Python 依赖 Pillow、NumPy；导出不需要图形终端，不需要下载游戏到仓库。

~~~sh
D=docs/frost-v05/reviews/art-assets
python3 "$D/verify.py"
python3 "$D/pack.py" --out /tmp/frost-merged.zip
python3 "$D/originals.py" /tmp/frost-original-plates.zip
# 可选：已有正版 26.4.1 安装；参数分别为官方客户端、版本清单、依赖库目录：
python3 "$D/native.py" --client /path/to/26.4.1.jar --meta /path/to/26.4.1.json \
  --jars /path/to/libraries --java /path/to/java --pack /tmp/frost-merged.zip
~~~

方块重建、可编辑道具模型及用户界面的专项入口分别位于 [blocks](../../../../art-src/blocks/)、[items-vfx](../../../../art-src/items-vfx/) 与 [ui](../../../../art-src/ui/)。界面作者的范围检查须在原界面提交上单独执行；不要把它当作多分支仓库总校验。
