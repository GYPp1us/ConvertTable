# 雪巅器物志 · 第三版 / 原生、真正视野、可选材料

第三版仍属于 Stage II 美术整合。第二版冻结父 e7a25a146bee 保留原样。本次四项独立退回意见均从实际产品问题处理，不用单独打分或全局亮度替代原生品质。

## 1. 真正的小字号，不是把 16px 缩成一团

采用 [Fusion Pixel Font](https://github.com/TakWolf/fusion-pixel-font/releases/tag/2026.11.10) 的真实 10/12px 简中字模，源自其 BDF 发布 2026.11.10；开源 OFL 及相关上游字体许可随资源包保留。导入脚本 art-src/ui/fonts/build_font.py 固定两份原始 BDF 的 SHA-256，取本作所需字形形成独立命名的 Snowline 位图资源。由 Minecraft 的 bitmap / space / reference font providers 直接加载，不替换原有全局字体，未收入的文字回退至正常 Minecraft 字体。编辑器、复跑截图和正式资源都使用**同一套实际字格**。

- 官方 26.4.1 GlyphProviderDefinition 加载 2 份位图字面、共 966 个实际字模，逐个真实 GlyphInfo.getAdvance() 与独立 PNG 端测的右侧空白相同。全部五个字体相关资源从空目录逐字节再建。
- 逐行复验实际最终界面 PNG 中 752 条 1×/2× 字行、290,715 个实际墨像素，全与位图字模的投影一致；阻断了三处原本被轴按钮覆盖的笔画。关键原大图如雪巅气候、雪巅仪式、收获栏满的字形已经实际逐像素查看。
- 五章正文的墨色最差 6.742:1，12px 原生字面单个字仍保持空列，不从2×截图推断1×。游戏 Screen 后续按生成的 ui_layout_coords.json 每个区域的实际 font/矩形绘制，不得缩放整个文字行。

[原版读取回执](evidence/native-all.json) · [实际PNG字模与正文](evidence/third-visual.json) · [字体文件的再建](evidence/third-font-rebuild.json) · [字体许可](../../../../art-src/ui/fonts/OFL-and-notices.txt)。

## 2. 举镜有新的外沿，不是盖第二个镜圈

示例围墙现在使用 BIO 冻结标签明确许可的浅灰混凝土，并实际从本地原版客户端读取相应纹理。墙的可见 geometry 不再把普通石误示为可密封材料。收镜和持镜使用 31mm 同机位；举镜是真正的 18mm 透视镜头，同一几何、同一相机位置与旋转，投影世界同两处漏口。外缘两座实际角柱进入视野，在两倍率下仍看到两个短红角对应原来的缺口。

同一独立评审抽样框 [96,86,351,197) 内，原生漏口图变化 28,297/28,305，双倍图变化 113,172/113,220；稳定态分别为 28,301/28,305、113,211/113,220。额外验证物理广角原场景本身发生变化，而不是只加遮罩。收镜等于实际普通镜头背景，稳定态无漏口，三圈沿实际地面投影并射线遮挡。实际投影数据、普通/广角原帧均独立保存；非实际连接游戏生态的实机图。

[空间/透视证据](evidence/survey-world.json) · [普通镜头原世界](evidence/survey-leaking-world.png) · [广角原世界](evidence/survey-leaking-raised-world.png)。

## 3. 指南是真的查物

引入已接受 BIO 冻结 c0bd756cf2b3f989a26f85c19d6d2efb904e28c8 的原任务契约，以真实源码 blob 逐项投影为本卡的界面样本，不重复实现服务器规则：

- 74 项有效密封方块。原生第三章有三种实际有效材料（玻璃、玻璃板、硬化混凝土）及三种明确不可用的普通石、混凝土粉末、楼梯实例，图标从本地正式客户端的真实资源模型生成。
- 4 类场地、16 个气候档、总共 57 个触媒和群系的实际对应。原生图册第四章可逐档翻阅，每个档都有原生1×和单独2×图。另提供[可搜索图文索引](../../art-previews/guide/index.html)，可以直接搜索物品、群系、档位，或按场地筛选并跳转正确原大档页。索引同时列出完整密封表和4块阵石。
- 五章图文均以真确的操作步骤为先。第五章直接以各阵石真实 native geometry 的1×投影呈现四种体量，分别标明加速、缓停、护地、采收，并保留按实际样本及暂停恢复的原则。实际 Screen 使用 Biosphere CatalogView 更新真实表，冻结 UI 样本不成为第二个服务端规则源。

[目录源数据](../../../../art-src/ui/guide-catalog.json) · [实际页面、映射和字形](evidence/third-visual.json) · [可搜索索引浏览器验证](evidence/third-guide-browser.json)。

## 4. 凝结薄片与银环有真正的背景间隙

成熟态的环在顶端收低，实体微缩板取远端顶部位置，不做全新发光罩、不增加方块高度。用实际生成的 crown/body 等模型投影检查两个展示角：重叠 0，背景间距 34.438 和 44.598 个原始 520px。再对实际 520px PNG 的 Alpha 独立连通区求距：两块可分开轮廓，实际背景间距 **35.777px**，不是以色差代替负形。

[实际成熟帧](evidence/third-stable-day.png) · [两角投影与原生连通区](evidence/third-core-gap.json)。同时保留独立认可的祭坛窄青灯、炭灰暗纹与冻结薄冰。家族照还读取了旧三桌的实际冻结动画模型，补齐末地紫环、幽匿晶体、黑金动态核（同组几何取固定时间，不改原有工作台或运行时代码）；13个同场模型仍保持1:1。

## 5. 完整交付与复跑

102张原始图，方块18、道具7、界面77（包括真实16档图录共32张）。工程图不进入盲审图册。原始ZIP内的102个图文件均逐个核对SHA-256；在线压缩保留全部原始分辨率、82张完整RGB相同，58张通过共背景无损合成进一步压缩。后续每个读图身份可以直接用原图或经散列的在线无损图。

正式合规：248个新版路径，495个命名空间文件，9,194个实体面的1:1 UV、94组 LabPBR 与12种破坏性负控、旧364源文件完全未改、原版工作树355 PNG 549,504 个ARGB逐值核对、新资源包272项 162 PNG 399,584个像素、独立真实Blockbench 23个编辑模型。可视字体没有被注入旧五台工作台。实际生态行为、联网多人、完整 Screen 和 Bliss/Photon 仍留后续工作；这不是美学放行。

~~~sh
D=docs/frost-v05/reviews/art-assets
python3 "$D/verify.py"
python3 "$D/third-proof.py"
python3 "$D/crown_gap.py"
python3 art-src/ui/fonts/build_font.py
python3 "$D/pack.py" --out /tmp/frost-third.zip
python3 "$D/originals.py" /tmp/frost-102-originals.zip
~~~
