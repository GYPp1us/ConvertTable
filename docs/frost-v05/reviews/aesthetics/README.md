# 雪巅渲染盲审 · 独立美学裁决

候选：`rev-art-assets` v1 · `ccf3fb75e2edd469550031a480b5bcf82376ae93` · [图文版入口](./index.html) · [逐图数据](./plate-register.csv)

**结论：退回本次渲染候选。** 观测卡写着「漏口 2」，玩家却找不到一块该补的墙。五章羊皮纸在原生字号都有读不清的正文。发光克制等长处值得保留，不抵消定位和阅读功能的缺失。

| 性质 | 证据与玩家影响 | 本轮最小修正 |
|---|---|---|
| 硬阻断 · 世界定位 | 图 57 / 58 的同机位夜景只增加 HUD。2× 中 HUD 矩形外 430,720 像素，1× 外 107,680 像素，全部与无观察夜景相同；两处缺口、三圈都没有世界内指引。图 59 / 60 的稳定场景也只有 HUD。 | 对准一个破口，用一次持镜显影说明该补哪块。收起、手持、举起用相同相机和光照，各留一帧。只在需要时显影，不画全亮方块壳。 |
| 硬阻断 · 原生阅读 | 图 32 / 34 / 36 / 38 / 40 为 440×250 原件；五张书页右页第一行首四字的最深墨色均只到 4.03:1，达 4.5:1 的像素为 0。五幅 2× 对照同区均为 6.74:1。 | 让 1× 的中文字格保有落在整像素上的深墨，优先保证步骤和材料名；不必换纸色或加外框。 |
| 硬阻断 · 工程内容外露 | 图 17 的正面印着「Albedo / normal XY + AO / material channels / emission」，下排是内部材质名。这里指最终渲染目录里的画面，并未认定游戏界面会显示它。 | 整张移到开发附录，玩家图册仍用实物昼夜视图。不要只换标题。 |
| 未证齐 · 新旧同场 | 图 05 是两新一旧，其余现场图仍只见旧黑金台。另取五张旧桌逐一对看：材质与角收边有亲缘，但没有旧五台、新方块与四种阵石同光同尺度合影。 | 补一张真正可以比较高度、材质和焦点的家族照，避免重复制作五张各自打光的概念图。 |
| 须改 · 状态的形状 | 图 09 的祭坛原有四个似灯的小角，就绪只微微提亮。图 13 萎缩态好认，但扩张／成熟的轮廓近乎相同，石板在图上粘在银拱上。图 16 三态的样本窗都像空洞。 | 把就绪交给一个正面嵌件；成熟石板腾出一个负形；至少以一件样本展示收获座的窗口用途。切忌给整个方块套提示框。 |

**保留三处：**图 14 的冻结态只在板沿局部结冰，不用看数字；图 35 的羊皮插画用三圈和一处缺口就把补墙说清；图 51 的三格果实与「正在收获」相互印证。没有理由把这一批全部推倒重画。

**评分口径：**10 分制，仅评眼前这一张的减法、信息、自明性和画面完整度。9–10 保留；7–8 微调；4–6 返修；1–3 直退。门禁逐条判决，不给 61 张求平均。工程图中的黑话、缺少世界定位、实测阅读对比度不足，性质分开记。

**取证：**从冻结 Git 提交只提取 61 张最终 PNG/WebP 与五张既有工作台参考图。没有查阅美术源码、模型 JSON、作者解释或生成脚本，没有代作者修图。下文是静帧视觉裁决；不从静帧推断游戏内脉冲、性能或 shader 运行结果。

## 可复验的原图像素

- 坐标从图左上角起算，矩形含起点、不含终点。图 57、59 的全部变化均在 `[14,246) × [14,54)` 内；图 58、60 为 `[7,123) × [7,27)`。2× 比较原尺寸；1× 的无观察参照按 2×2 面积均值缩至 440×250。四次结果见 [逐像素差值表](./evidence/world-difference.csv)。
- 书页 1× 采样矩形 `[230,262) × [72,80)`；2× 取四个坐标的两倍，测的是同一段字。均匀纸色 #D2AE7E，原生样区最深 #5A4B3A；2× 主墨 #332A24。按 sRGB 线性化相对亮度计算 (L高+0.05)/(L低+0.05)。这里量的是画面实际像素，而非预设颜色，也不是拿单个抗锯齿边缘替代文字：每块 1× 样区内**连最深的笔画像素**也低于 4.5。详见 [十个原图样区](./evidence/parchment-contrast.csv)。
- 需要从头复核时，在有候选 Git 对象的本地仓库执行 `python3 docs/frost-v05/reviews/aesthetics/verify_pixels.py --repo .`（需 Pillow）。它只读取本报告列出的图像，不运行候选工程。[66 张原件大小／SHA-256](./evidence/sources.csv)。图册中的小样仅为导航，裁决使用冻结原图。

## 61 张逐图记录

### 方块与阵石

**01 · [blocks/collection-day.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/collection-day.png) · 微调 8/10**

白坛的双凹槽、核心的穿空铜环、两薄两高的阵石，在白底上仍是四种不同的剪影。右上白刻板的金纹比石面先消失。

**改法：**保留体量，把金纹底部压暗一阶；不要给全组勾亮边。

**02 · [blocks/collection-night.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/collection-night.png) · 返修 6/10**

夜里能循淡蓝晶核找到器物；上排黑灰方块的两面却几乎并在一起，余烬像贴在黑方块上的孤点。

**改法：**只拉开煤灰两个侧面的粗糙中间调，保持窄缝不发通体光。

**03 · [blocks/collection-rake.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/collection-rake.png) · 微调 7/10**

斜角仍能看出圆环穿过晶体；右下摊开的纸从这一侧更像两条并排木板，一条中缝与四角铆钉最抢眼。

**改法：**保留压石；用一道卷起的薄边或一条连贯星路取代中间的碎方点。

**04 · [blocks/collection-rear.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/collection-rear.png) · 微调 8/10**

从背面能辨出收获座封闭的一侧，前后有用。白刻板的浅金在这个角度贴进了白石。

**改法：**保留背板；让金纹本身有一处稳定暗面，不增设背面灯。

**05 · [blocks/comparison-three-works.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/comparison-three-works.png) · 返修 4/10**

昼夜两排都只有新核心、新祭坛、旧黑金桌。重底与金属收边相通；另四座旧台与四款阵石并排时会不会抢眼，图中看不到。

**改法：**补同光、同地面、同尺度的家族照：旧五台＋新核心器物和四种阵石。旧五图分别对看不能代替同场。

**06 · [blocks/facing-and-fracture.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/facing-and-fracture.png) · 微调 7/10**

四方向里收获座是靠窗和实墙区分的；书页只剩两列孤点，转半圈后不容易认出哪头是书首。四块灰的裂缝有变化。

**改法：**给书首保留单一折角或一行可追踪的短纹，少画一组点；收获座的前窗不要再加边。

**07 · [blocks/hotbar-native-1x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/hotbar-native-1x.png) · 返修 5/10**

原生 182×22 热栏里第 3 格像一块几乎没内容的黑槽，第 4 格白印与第 8 格纸都只剩扁亮点；第 9 格旧黑金桌的边角反而清楚。

**改法：**先在原热栏尺寸给炭块保留一条灰色受光面，让卷纸露出一侧卷沿；不要放大整物或加光晕。

**08 · [blocks/inventory-scale.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/inventory-scale.png) · 微调 7/10**

放大行能分出第 4 格白金薄板、第 5 格深色薄板及右端旧桌；上面的真尺寸行说明小图不能靠放大行代读。

**改法：**把第 3、8 格按上行读图优先重画灰面与卷边；继续使用这一对比例，不必加更多倍率。

**09 · [blocks/states-limen_buvega.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-limen_buvega.png) · 返修 5/10**

祭坛两列的顶槽和轮廓相同。遮住图注，就绪的依据只剩前脸一小格翻白和四个本来就带青色的角头；侧看尤其含糊。

**改法：**把已有正面嵌件做成唯一启闭信号，如暗槽变成横向连亮的一道；角头保留为铜件，不同步抢亮。

**10 · [blocks/states-litura_andasa.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-litura_andasa.png) · 微调 7/10**

四块的炭纹与细红缝没有变成熔岩，方向也有变化；夜排近侧的炭面层次比热缝更早消失。

**改法：**留现在的低饱和红，不扩缝；用冷灰面差找回一眼能辨的体积。

**11 · [blocks/states-lux_liosa.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-lux_liosa.png) · 返修 6/10**

亮态用金纹替代暗纹，轻薄的轮廓合适；但白天未点亮的深纹反比已点亮的金纹更好读。

**改法：**让亮态在纹路端头形成一处连续收束，并压一点金边暗部；不加浮空的特效。

**12 · [blocks/states-origo_bjorda-climates.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-origo_bjorda-climates.png) · 微调 7/10**

暖档的琥珀晶核一眼可辨；冰蓝与温凉绿放在两张夜图里很接近，铜环也处在同一姿态。

**改法：**只给冷、温两档留一个可从明度或晶核内部轮廓识别的差别，稳住暖档。

**13 · [blocks/states-origo_bjorda.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-origo_bjorda.png) · 返修 5/10**

萎缩靠倾斜环和炭红核最鲜明。扩张与成熟却近乎同一个轮廓；成熟的银片贴在后方银拱上，像拱的一道高光。

**改法：**不要把成熟态整体调白；把那块银片与拱在投影上留一道负形，让它能单独读成正在形成的石板。

**14 · [blocks/states-recessus_flota.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-recessus_flota.png) · 保留 9/10**

缓行是中心图纹变亮；冻结时左、右与下缘另结几段冰，从形状上也能辨。昼夜都没有额外发光边框。

**改法：**保留几段不连续的边冰，不把它们接成环绕整块的提示框。

**15 · [blocks/states-vallum_herma.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-vallum_herma.png) · 微调 8/10**

粗腰带、白色山纹与厚板给了护地柱重量。启动时侧缝见青、顶印由实变空，比把整柱染蓝更克制。

**改法：**保留侧缝与顶印即可；若要让状态更明显，先留足侧缝与白纹的间距。

**16 · [blocks/states-venatus_vidima.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/states-venatus_vidima.png) · 返修 6/10**

顶晶的暗、青、琥珀可分。最需看样本的中央窗口却在三态都读成暗通洞，收获中的两根亮柱比窗内内容醒目。

**改法：**在有样本的同一状态给前窗一件可认的样本剪影，减掉一处抢眼的铜亮条；空仓时留空。

**17 · [blocks/surface-register.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/blocks/surface-register.png) · 直退 1/10**

副标题直接印出「Albedo / normal XY + AO / material channels / emission」，还有「lith 0」「tide off」等内部名与彩色通道片。这是盲审最终图本身，不是源文件名。

**改法：**移出面向玩家的最终图集，另存工程附录；不要仅把英文改成中文。材质观感用昼夜实物图已经说清。

### 道具与灵体

**18 · [items/01-family.webp](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/items/01-family.webp) · 微调 8/10**

木杖敞口的叉形与短镜筒很容易分开；右侧灵体是一枚窄刻片，薄环也没有包住旁边方块。左边旧黑金台的亮金先抓住眼睛。

**改法：**保留三件器物各自的空隙与比例。若做封面，把旧桌后移半步即可，不提亮全组。

**19 · [items/02-held.webp](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/items/02-held.webp) · 微调 8/10**

左图能看见手握在杖下而悬晶仍留空；右图镜筒的青镜片与握持方向清楚。右图又占了大半画面的平色手臂。

**改法：**略收右侧前臂的占比，留出镜口；不要再添说明箭头。

**20 · [items/03-escort.webp](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/items/03-escort.webp) · 微调 7/10**

灵体回身能读出前后厚度；在夜栏，暗体与夜色贴得较近，先读到的几乎只有中央一点青与那道薄环。

**改法：**从刻片的一片银刻面找回轮廓；保持环细，禁止用增粗发光替代体积。

**21 · [items/04-hover.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/items/04-hover.png) · 返修 6/10**

两个悬浮提示的第一行都是符文样笔画，普通名称居次。左栏把发动、跟随、种核、拆核连在两行，还把「潜行」断开。正文没有肉眼可见的 TEST 等测试词。

**改法：**让玩家名称先于仪式文字；常用右键与潜行右键分行，避免破坏性操作淹在连续句里。

**22 · [items/05-sequences.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/items/05-sequences.png) · 微调 8/10**

火星、裂霜、晶屑、寒花的首帧有不同形状，暗底亮底都能分。尾列细点不足以在实景区分全部种类，本页也不展示散布密度。

**改法：**保留稀疏末帧；别为了便于看图把所有粒子放大，需验实景就只补一张同尺度实景。

**23 · [items/06-sight.webp](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/items/06-sight.webp) · 返修 5/10**

「举起」靠圆形暗角就能读作镜筒，但孔内看到的是同一组陈列静物，右边灵体还被截去。里面没有墙面缺口或三圈可以观察。

**改法：**把静物换成一个真实可见的待修缺口与远侧边界，沿用干净镜圈；不新增准星面板。

**24 · [items/07-inventory.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/items/07-inventory.png) · 微调 8/10**

杖、镜、卷在深浅底下有三种剪影；小尺寸的杖头像一颗封闭泪滴，与手持图的敞口叉略有脱节。

**改法：**给杖画像素级开口；镜筒和卷纸不需要通用描边。

### 界面与现场

**25 · [ui/field-views.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/field-views.png) · 微调 7/10**

日、夜、高位三个小窗能扫到同一列器物，场地里最醒目的旧桌始终只有黑金款。小窗不够拿来读祭坛前脸。

**改法：**作为索引保留；家族对照另用同幅合影，不能把三个机位当成三份旧台证据。

**26 · [ui/field/day.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/field/day.png) · 微调 7/10**

白坛与雪面有前后层次，前景黑底冰纹板清楚，未看到冲天光柱。左下护地柱被裁，灰石面细颗粒与细银边抢视线。

**改法：**同场对照时后退一点纳入护地柱，收掉无意义画面颗粒；不把祭坛四角提到纯白。

**27 · [ui/field/night.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/field/night.png) · 返修 6/10**

夜景里黑金炉口、祭坛四角、阵座帽晶能定位；核心环和底框贴入暗地，右下白阵板与左端柱同时被裁。

**改法：**给核心保留侧面分离度，稍退机位；别靠整体曝光把所有夜色抬起来。

**28 · [ui/field/overlook.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/field/overlook.png) · 微调 8/10**

俯角把核心、白坛、黑金台串在同一地面上；两种薄板与厚重阵座读得开。右上白板与雪地的边带仍近色，护地柱只露边角。

**改法：**选阵石体量对照时让四种都完整，优先调整摆放或地砖，不给白板描粗轮廓。

**29 · [ui/plates/axis-overflow-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/axis-overflow-2x.png) · 微调 7/10**

第二页的湿度档与已锁触媒能读清，页码也如实写「第 2 页」；湿度下方大片留白，翻页按钮落在远处，像另一组调档箭头。

**改法：**把页码与翻页箭头靠在一起并与「湿度」分组，不再套新框。

**30 · [ui/plates/axis-overflow.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/axis-overflow.png) · 返修 6/10**

原生宽度下，两对箭头比「湿度」「第 2 页」的字更显眼；玩家能看到档位，却要猜哪组换页。

**改法：**让翻页组留一枚方向箭头＋相邻页码；按本尺寸核对中文字重。

**31 · [ui/plates/book-1-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-1-2x.png) · 保留 9/10**

首章雪山、祭坛和图右的雪巅就绪步骤能串起来，字与纸有层次，没有为章节另架一圈重框。左图注与右下提示有些重复。

**改法：**保留雪山插画与动作顺序；右下只留搬到何处的直接线索。

**32 · [ui/plates/book-1.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-1.png) · 直退 3/10**

同章原生字小而淡。右页第一行「左右两格」所在样区最深 4.03:1，连最深笔画像素也没到 4.5:1。

**改法：**不用加粗羊皮纸边框；给 1× 正文字形独立像素对齐或重排，保留 2× 的深墨。

**33 · [ui/plates/book-2-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-2-2x.png) · 微调 8/10**

人物、牵引线和远处的种核点组成可追踪的路线，回头确认灵体的句子落地；图注与页脚重复提醒跟随。

**改法：**删一处重复提醒，用留白突出转弯或落种这一步。

**34 · [ui/plates/book-2.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-2.png) · 直退 3/10**

雪脊的走向在小图仍能读，右页「手持牵引」起笔却像浅褐网纹，抽样字的最高对比仍只有 4.03:1。

**改法：**保留图，减少断行；把可读的墨色直接落到原生低分辨率字格。

**35 · [ui/plates/book-3-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-3-2x.png) · 保留 9/10**

双页以三圈和右侧缺口解释「该到哪里修」，比实际观测图更会指路。圈线够细，内外边界能分。

**改法：**保留图画和缺口，不再补第四条线；把同一个指向语法带回实际观测画面。

**36 · [ui/plates/book-3.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-3.png) · 直退 3/10**

左页三圈缩小后还连贯；右页第一行「举起观测」处最深只到 4.03:1，说明「沿缺口补墙」时读者先得眯眼找字。

**改法：**先让 1× 提示行保有稳定深墨的整笔，再考虑加插图细节。

**37 · [ui/plates/book-4-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-4-2x.png) · 保留 9/10**

「粉色郁金香 → 樱花树林」比气候术语更直白，铜环插画也没有围一圈装饰性方框。功能层级在 2× 成立。

**改法：**留这一条可操作示例，少写抽象的「方向」，不要加气候徽章。

**38 · [ui/plates/book-4.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-4.png) · 直退 3/10**

铜环在原生尺寸还像铜环，玩家需要照着操作的第一行四字样区却无一笔达到 4.5:1。

**改法：**给小尺寸的说明行独立字重；优先保住触媒名称与结果，而非星点修饰。

**39 · [ui/plates/book-5-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-5-2x.png) · 微调 8/10**

两座小台、通往漏斗的路线和右页的暂停提示可前后对照。「输出」「缓存」连用，读者在最需要取物时要自己翻译。

**改法：**把末句换成可执行的话，如「收获栏满了，先取走产物」。

**40 · [ui/plates/book-5.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/book-5.png) · 直退 3/10**

原生尺寸的两座细柱还可区分；右页首四字样区最高 4.03:1，收获流程比下方页码更难读。

**改法：**给实际阅读尺寸的流程字排足笔画，保留卷页，不用增加满格警示颜色。

**41 · [ui/plates/climate-healthy-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/climate-healthy-2x.png) · 微调 8/10**

花、锁、樱林与右边已有产出能串出因果，健康条还配了文字。三圈下的数个小阵石符号却紧贴背包分界线。

**改法：**保留锁和产出；给这些小符号留一行共同基线，别再加独立图例框。

**42 · [ui/plates/climate-healthy.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/climate-healthy.png) · 返修 6/10**

1× 下「锁定」与花还可找，底部四个阵石记号更像短横和脚钉，健康与产出的字比背包物品图标更难读。

**改法：**把不需常看的阵石说明收至指向查看，只让能辨的形状占常驻位。

**43 · [ui/plates/climate-strained-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/climate-strained-2x.png) · 微调 8/10**

一张图同时给出「不符」「吃紧」，两处三角和文字让错触媒与生态健康不至于混成一个状态；不过没有示例告诉玩家换什么。

**改法：**在触媒提示里给一种适用材料，常驻面板不增第三个告警。

**44 · [ui/plates/climate-strained.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/climate-strained.png) · 返修 6/10**

小尺寸主要靠两枚橙色符号抓眼；「不符」与「吃紧」分别属于中央和右栏，但两栏相距很近。

**改法：**把触媒错误靠回样本槽下方，优先保持两词在 1× 的像素字重。

**45 · [ui/plates/climate-withering-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/climate-withering-2x.png) · 微调 8/10**

低位短条、萎缩文字与红色图形相互印证；旁边未锁与自然演化是另一件事，分栏基本成立。右侧圈图与状态符号挤得近。

**改法：**保留短条与文字；把圈图上的警号压成一个清楚的缺口即可。

**46 · [ui/plates/climate-withering.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/climate-withering.png) · 返修 6/10**

在夜间背板上红色短条很清楚，「未锁」与「自然演化」缩小后像两条孤立的小注。四个底部小符号已难区分。

**改法：**用文字和图标优先说明萎缩，次要阵石移至可展开处；不要把红光扩散到面板。

**47 · [ui/plates/harvest-full-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/harvest-full-2x.png) · 微调 7/10**

九格装满红果与左下警号因果对得上，但最醒目的字写「缓存已满」，从玩家视角就是收获栏满了。

**改法：**写「收获栏已满，取走产物」，替换原句而非再加说明条。

**48 · [ui/plates/harvest-full.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/harvest-full.png) · 返修 6/10**

原生图九个红果读得清，左侧「缓存已满」反而弱。不开大图时颜色先于处理办法。

**改法：**把处理动词放在告警开头，让果子数量保留为佐证。

**49 · [ui/plates/harvest-paused-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/harvest-paused-2x.png) · 微调 8/10**

暂停图标和「已暂停」相符，右边只存一格果子，与满仓图区别明确。看不到恢复动作应落在哪里。

**改法：**若此处只能看状态，用短提示指到能恢复的实际控件；不要把状态冒充按钮。

**50 · [ui/plates/harvest-paused.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/harvest-paused.png) · 微调 7/10**

小尺寸仍靠双竖线区分暂停，左侧锁、消耗小符号与归属文字挤在样本旁。

**改法：**把归属作为第二层信息；暂停的状态行先留够空间。

**51 · [ui/plates/harvest-working-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/harvest-working-2x.png) · 保留 9/10**

三格红果、三角运行符号和「正在收获」讲的是同一件事；不用百分数或大动效就能明白。

**改法：**保持现在这条简短信号，把剩下空间留给储物格。

**52 · [ui/plates/harvest-working.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/harvest-working.png) · 微调 8/10**

1× 的三格已占用与空格对比强，绿三角比后面的字醒目；这一页不用记数字也能读懂。

**改法：**保留空格的暗底，只改善状态字笔画，别画满格子边角。

**53 · [ui/plates/rite-missing-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/rite-missing-2x.png) · 微调 8/10**

红叉和「需要天然或人造雪巅」告诉人缺的是环境。同时中央槽也空着，初见者可能把两个条件合成一个。

**改法：**补一张只变环境不变材料的对照；维持一行环境提示，不叠两个红框。

**54 · [ui/plates/rite-missing.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/rite-missing.png) · 微调 7/10**

1× 红叉小但后面给了具体地点；中间空槽与下方文字在视觉上离得远，仍不能排除只是少放一件物品。

**改法：**保持三槽位置，在同一光照、同样物品下再次给出未就绪态。

**55 · [ui/plates/rite-ready-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/rite-ready-2x.png) · 微调 8/10**

就绪绿勾、三件物品、右侧结果很直接；左边温绿和右端预览接近，结果悬在行末没有归属词。

**改法：**在同一行给结果一个短引导或明确方向，去掉一段多余的装饰线。

**56 · [ui/plates/rite-ready.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/rite-ready.png) · 微调 7/10**

缩小后最清楚的是中央紫晶和左下勾，行末的小绿图与背包里那一颗很像。

**改法：**让预览在位置上接着三槽的输出方向，不给结果再套一层框。

**57 · [ui/plates/survey-leak-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/survey-leak-2x.png) · 直退 1/10**

HUD 写着「漏口」并报 2，但整幅雪地上没有一处可指认的红框。与同机位夜景逐像素比较，变化全在左上角 232×40 矩形里。

**改法：**在缺口所在世界表面画短红角标；补同机位收起、持镜、举镜三帧。不要用第二张 HUD 卡替代地点。

**58 · [ui/plates/survey-leak.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/survey-leak.png) · 直退 1/10**

小图也只能知道有两个问题，不能选中哪块墙。与夜景等比例缩小比较，HUD 外 107,680 个像素全部相同。

**改法：**用原生视距确认同一个缺口仍能定位；标记非全方块外罩，收镜后完全隐去。

**59 · [ui/plates/survey-sealed-2x.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/survey-sealed-2x.png) · 返修 5/10**

「稳定」与 0 读得清，画面干净；和白天普通画面比较，左上卡以外完全一致，三圈前沿没有出现。

**改法：**保留正常态的安静，只在持镜时给前沿细线；另给收起后的同机位基准。

**60 · [ui/plates/survey-sealed.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/plates/survey-sealed.png) · 返修 5/10**

1× 左上绿标是唯一观察线索，0 旁没有普通词说明是零个漏口。与白天原场景相比没有边界能循。

**改法：**可将单独的 0 写成「无漏口」；远景仍需有能追踪的前沿，别用 HUD 代替它。

**61 · [ui/states.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/docs/frost-v05/art-previews/renders/ui/states.png) · 微调 7/10**

总览按仪式、气候、收获分行，可一眼对比勾叉和三种运行形态。中排底边的阵石符号紧靠裁边，这张又没有背包，无法看出安全间距。

**改法：**保留作索引，不用它替代完整界面；收紧气候信息，把微小图标与分界松开。

## 五张既有参考（另计，不进入 61 张打分）

- **黑金转换桌** · [assets/readme/black_gold.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/assets/readme/black_gold.png)：一圈重金箍把视线送到中央暖孔。新核心借得到暗石基座与金属收边，不必照抄亮金。

- **末地转换桌** · [assets/readme/end.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/assets/readme/end.png)：浅石带夹在深色台身与紫角之间，明暗大块先于细纹。白阵板要保住同样的材料分界。

- **幽匿转换桌** · [assets/readme/sculk.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/assets/readme/sculk.png)：青光只落在顶端几枚晶体和一条嵌带上，暗体仍是实体。新灵体没有必要再围一道亮壳。

- **晶石转换桌** · [assets/readme/crystal_table.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/assets/readme/crystal_table.png)：淡紫晶簇穿过白色台框，顶面一眼有中心。成熟核心的银片也需要这样清楚的负形。

- **触媒座** · [assets/readme/catalyst_pedestal.png](https://github.com/GYPp1us/ConvertTable/blob/ccf3fb75e2edd469550031a480b5bcf82376ae93/assets/readme/catalyst_pedestal.png)：四角立标围出一块低矮的紫色工作面。新坛与它同属低台；新坛应靠真实凹槽和就绪灯分清对象。
