# 雪线协议 · 人工生态规格冻结 v1

**给第一批实现者。** 不必先读完三条研究线。先看这张表，然后按自己的模块进入相应契约。可在浏览器直接打开 [交互索引](index.html)，按群系、触媒或物产查 57 行数据；不联网也可使用。

| 要回答什么 | 权威输入 |
|---|---|
| 玻璃角算不算漏？何时改真实群系？一刻能花多少？ | [传播、存档与性能](architecture.md) |
| 哪些自然材料可改？矿怎么付费？一格地能不能产三层收益？ | [防拆家、再生与萎缩](regen_and_wither.md) |
| 玩家选哪两个轴？每种群系要什么触媒、产什么、记哪块板？ | [完整气候矩阵](climate_biomes.json)，4 场地 / 16 可用预设 / 57 互斥群系 / 52 触媒种 / 13 岩床条目 |
| 炎热单群系怎样点着第一座坛、哪些材料可封墙、终局价是什么？ | [配方与密封表](recipes_and_tags.md)（文中 JSON 是唯一机器真源） |
| 谁维护状态？接口失败/重播/卸载怎样处理？ | [Java 契约与实现线边界](java_contracts.md) |

**裁决中最重要的四处收口。**
1. 三圈的 −5/−10 是起步时外圈领先距离，而不是永远固定的壳厚。几何采用带护角的 10/14/17 距离桶，服务热页与 FIFO 使用实证较好的原生表示；更强的几何不靠偷穿玻璃角。已有外溢保留，不继续从断开的浮岛扩张。
2. 八块闪长岩+主动供水的绑定覆霜不要求先有雪；普通实冰雪的二十五列方案仍在，高度共用海平面相对口径。不可信旧岩床不能当建材去改；老存档可在空置许可区专门建设新的可维护床。
3. CLM 的随面积加权**四类各自记账**保留，拒绝将 2400 体素信用与 NRG 的 16W 石板两台印钞机并排放。新经济只给一块水平封闭面积付一次、每批划8%；满仓不刷票。稀矿与高价样本可跨周期专账，避免“钻石32W、阵石每分4W，于是永远收不到”。
4. 有效预设取代 48 个生硬温湿组合中的29个空格；无触媒可看见全池，受控抽样不耗触媒、不按 UI/加载重掷。热带开阔水可钓第一枚，概率不是若干投竿后必中；完整结构可达的前提与不可能的荒空地图都写明。

## 复验
仓库根，在任何 Python 3.10+ 环境，不联网、不依赖游戏包：
~~~sh
python3 -B spec/biosphere/verify.py
python3 -B spec/biosphere/verify.py --witness desert:cherry_grove
~~~
核查了全部 57 个围绕自身形成循环的假设：对每一目标，禁掉该群系的自然产物/矿产、全部精锁与精准采集后，仍能从**其他来源**取得指定触媒。三起点各 242 个原始目标 + 12 个独立入口及工业所需目标均可达。可达指满足文档的基本生存/场地、持续有效生长与正概率取得材料；不是全种子实玩、有限时间必得或新模组已经安装。验证还有将祭坛故意改成需要樱花树苗、移除自愿生态床、无木沙地、夺取满仓/重放账单、垂直叠三层、切气候分账等负控。

如持有上游三个精确提交，可加 --upstream 指向独立 git archive 的共同 explorations 目录。三个上游 verify.py 已从其独立版本复跑，另以 Java 25 在临时无头世界/运行时重做三套**原生**验证，见 [native.json](evidence/native.json)。游戏发行包不入仓。
~~~sh
java -XX:ActiveProcessorCount=2 -Xmx512m spec/biosphere/tests/FrontierProbe.java
python3 -B spec/biosphere/tests/vanilla_contract.py /path/to/26.4.1/server.jar --java /path/to/jdk25/bin/java
python3 spec/biosphere/tests/build_atlas.py   # 仅重建已提交的离线 HTML，需本机 pandoc
~~~

### 冻结方案本身的运行时证据
[本次原版核验](evidence/vanilla-contract.json)：真实临时世界逐一放置 74 个封墙块并从 block tag 读取，74/74；5 个非墙负控全部排除。新入口三种物料矩阵由 26.4.1 自身 ShapedRecipe codec、matcher 与 assemble 执行，含 12 个左右镜像/平移正例、24 个缺料或换素材反例。用三个原版标记产物替代尚未注册的新物件，不能当作整模组已实装。早期红石自动合成器夹具虽然通电却连原版木头转木板的阳性都未输出，已舍弃其阴性结果，改用直接匹配/组装并留下清楚的测量边界。
[交付页面](index.html) 在 1280×840、390×844 的 Chromium 真控件经过查樱花、切空结果、查钻石矿、改变面积/阵石、键盘打开正文及 reduced-motion 验证；[两种视口](evidence/atlas-ui.json) 无横向溢出或脚本错误。

### 依据和局限
- [MYC 4db69ea](https://github.com/GYPp1us/ConvertTable/tree/4db69ea56b101b8cd291f50b061239f61ece886d/docs/frost-v05/explorations/mycelial-bfs)：较轻的原生页与队列。独立实服回放 2/2，64³ 夹具稀疏页 P95 0.858ms 对 BigInteger 4.162ms；按列合并 1,440→23 包。实服版本的单步传播仍是六面参考；我们另以 Java 25 实测带护角距离，148,955 个未调参位置与优先队列对照，六项孔/角反例。本轮纯算法计时不是全服务器费用。
- [NRG c340aa4](https://github.com/GYPp1us/ConvertTable/tree/c340aa4e33fe0dc9d6a84a599d7765ffed05a15a/docs/frost-v05/explorations/biome-noise-regen)：两种子地形、原生矿/树，独立重建6个文件逐字节一致。禁止 live-world 地物放置；0/360 的误写对照限于样本。面积与黑灰按模型而非真实游玩调过平衡。
- [CLM 2739d2f](https://github.com/GYPp1us/ConvertTable/tree/2739d2f2e2cad264ec30e7a4d82daa32418f6ec6/docs/frost-v05/explorations/climate-matrix)：57群系/108物品/20 掉落重新经原版运行时验证；两类错误读回对照。本版独立按最终配方和经济约束复算，不把上游图上的“核心可用”当作免费前提。
- 下一关是真实实现的双客户端压力、断电回账、来源追踪/整株副作用、多个玩家从三种世界实际起步与视觉验收。**这张卡只冻结规格与验证器，不放行生产实现或替其他审批卡判定通过。**

公开基线 ac95bc8484df07c4b003132c67dc7824cf63b1d8；全部改动只在 spec/biosphere/，没有修改生产 Java 或旧五台。
