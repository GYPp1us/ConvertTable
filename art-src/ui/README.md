# 雪线手记：原生像素界面与手刻图录

第四版[纸面实字、触媒与拆核提示](../../docs/frost-v05/reviews/art-assets/fourth.md)接续[第三版的原生图册、FontProvider 与完整触媒检索](../../docs/frost-v05/reviews/art-assets/third.md)。以下首版说明为历史设计记录。实际新界面使用附带 OFL 的 Snowline 10/12px 字模，完整运行资源为原生 font provider，旧界面没有被替换。

[打开独立图录](../../docs/frost-v05/art-previews/renders/ui/index.html) · [三组状态并排](../../docs/frost-v05/art-previews/renders/ui/states.png) · [三个机位](../../docs/frost-v05/art-previews/renders/ui/field-views.png) · [完整像素坐标](../../docs/frost-v05/art-previews/renders/ui/ui_layout_coords.json)

本分支只制作 GUI 美术，不实现游戏菜单。运行资源位于 `src/main/resources/assets/convert_table/textures/gui/frost/`；没有改动旧五台工作台或任何 Java 游戏类。预览背包、环境和状态是示例输入，雪地景观是真实三维模型的离屏渲染，不是游戏内截图或光影包实拍。

## 玩家会看到什么

| 使用场景 | 原生尺寸 | 画面上用什么说明状态 |
|---|---:|---|
| 雪线仪式 | 176 × 166 | 铜肩的双侧输入、中央抬高的器物盘；缺少雪巅时出现叉形缺失图记和原因，环境就绪后展示结果。 |
| 雪巅气候 | 196 × 192 | 场地和气候是两组独立选择；触媒锁与生态状态分开，右侧的三圈、四个阵石席位、只出不进的凝结槽有各自的位置。 |
| 自动收获 | 176 × 158 | 左侧单件样本及归属，右侧九格输出；运行、暂停、已满有不同图形以及配套文字。 |
| 野外手记 | 276 × 188 | 五幅独立 112 × 84 双页木刻。雪峰与仪式、跟随与安置、三圈缺口、铜环与触媒、阵石与转运；相同底版可绘制任意语言和将来的数据表。 |
| 手持观测 | 116 × 20 | 稳定或破口有不同轮廓与文字，方位留给世界，角落只给状态与数量。 |

三套容器共享 9×3 背包、9 格快捷栏和 16 像素物品格。石板的矿物色来自现役物品模型和实际 tint，而不是任意选色。木刻以整数网格逐笔构造：墨线、镂空、交替走向的排线、克制的铜绿色与破口处一点赭红；游戏用透明版画，没有烘焙任何文字或字体。

## 给后续 Screen/Menu 开发者

- 屏幕坐标均为 **相对于界面左上角的逻辑像素**。所有 `box` 是左、上、宽、高，右下界不含；截图的居中位置不是槽位坐标。每格 `box` 18×18，`item` 从左上角各加 1 开始，严格 16×16。三个界面的 36 个玩家槽分别按 `player_9..35`（背包三排）和 `player_0..8`（快捷栏）命名。机器槽另带 input、sample、extract_only 等语义；由菜单实现转移与提取约束。
- `ui_layout_coords.json` 位于同一审查目录，由生成器单点导出。用 `assets` 加屏幕文件名读取整纹理，原始大小绘制；材质既不是 256 方图，也不是 GUI sprite-atlas 注册项。用直接纹理接口时显式传入**真实纹理宽高**，直接取像素，用最近邻采样。不同尺寸的底图未被合图。
- `frost_controls.png` 为 256×128 的独立控件集。62 个具名状态裁片之间留透明间隔，坐标见 `states.cells`。上色时维持 RGBA，不用线性滤镜或平铺。克制的静态符号让暂停、警示、不匹配和选中不用闪烁也能识别。
- 气候调节每页最多显示两行，按 `axis_panel` 的两个轴位置显示实际定义。第三个轴及以后翻页；少一行就隐藏该行文字与按键。页数 = (轴数+1) 整除 2。只在多页时显示翻页，自首尾禁用越界。加减键提供 normal、hover、pressed、focused、disabled。气候探索候选的“高地／温凉·向阳／粉色郁金香”是普通双行示例，展示第三轴的图片只是另一种布局，不冻结玩法。
- 对于长生态名或翻译，先测字宽、按词/字折行；紧凑数值区域使用短显示并在悬停展开，控件和焦点不随文本移动。书页正文、现行触媒表、图注、数字和状态字样应由游戏语言资源／服务端实际数据绘制；`forest_book.json` 只是图册排版样例，不能当作权威规则表。
- 健康条、HUD 使用实际比例横裁 `bar_*` 填充（不拉伸或平铺端点），0 时不画。气候页有单独的三圈密封／漏口示意、四个生效／空席及当前状态文字；图示不是世界测量数据。手持观测工具时才绘 HUD，世界线框另由玩法侧负责。手持和摆放的指南复用同一套底图，开页时由玩家数据恢复上次页码。
- 经典容器和指南纸面不透明；HUD 保持透明边缘与半透明暗底。文字对比度测试按各区域**最差像素**，在黑／白两个极端场景合成背景上穷举。最小 6.382:1（要求 4.5:1）。此值只针对约定正文前景与背景，并非声称所有装饰都通过文字标准。实际最终翻译和 UI 的全部可操作语义需要集成后复验。

## 重建与证据

Python 3.10+、Pillow；本次验证使用 Pillow 13。无网络或游戏安装也可重建所有 11 个运行 PNG 及同一份坐标清单：

```sh
python3 art-src/ui/build.py
python3 art-src/ui/verify.py
```

[复验结果](verification.json)包括 123 个槽位、31 处文字区的最差比值、62 个状态、五张不同原生木刻、16 个样例各 1×／2×、111 次实际字宽摆放。空临时目录中重建 12 个文件逐字节一致。五种故障注入：移动槽口、低对比文字、丢键盘焦点精灵、丢章节图、文字区重叠，均被拒绝。复验读入生产 PNG 实际边线及方位，不只是检查 JSON 能否解析。

[客户端资源读回](native-results.json)使用 Mojang **Minecraft 26.4.1** 的 PathPackResources 实际枚举 11 项资源，再由 NativeImage 解码，对比独立 ImageIO 的 228,672 个 ARGB 像素（含 2,297 个半透明像素），不存在的资源必须返回空。PackProbe 是仓库外层的离线检查程序，不包含 Screen 或 Menu，不打入模组。用当地已安装的 26.4.1 客户端、Java 25、游戏库目录和官方版本 JSON 重做：

```sh
python3 art-src/ui/native.py --client /path/to/26.4.1.jar --meta /path/to/26.4.1.json --jars /path/to/libraries --java /path/to/jdk-25/bin/java
```

完整重做图册（普通复验无需此步）：先取 [BLK 功能提交](https://github.com/GYPp1us/ConvertTable/commit/beff00bd7c12b55d9829f5defe677f709621f774) 到独立目录，再使用 Blender 4.3.x/Cycles；脚本校验复用的面和 UV 读取器文件 SHA-256。旧黑金桌取自本分支父版本，新器物来自 BLK 的真实几何及材质，两者共用地块、光源与相机。本卡的背景模型、山体、植被和镜头由 `field_scene.py` 生成。场景的刻度为每方块一单位，桌面和仪式器物不做任意后期缩放。

```sh
D=docs/frost-v05/art-previews/renders/ui
blender -b --python-exit-code 1 -P art-src/ui/field_scene.py -- --blocks /path/to/block-art-checkout --out "$D/field"
python3 art-src/ui/proof.py --client /path/to/26.4.1.jar
python3 art-src/ui/boards.py
python3 art-src/ui/verify.py
```

`proof.py` 从官方资产读取物品和 unihex 16 像素字模，1× 版本按逻辑像素合成，2× 版本重新排字。原版 JAR、字体、模型库及游戏源贴图均未重新打包。图册可脱网使用，支持方向键、原生／双倍、直达某页和刷新。下载本分支后用浏览器打开 `index.html` 即可。

**交接边界：** 本卡没有在客户端注册或打开五套新界面，没有实测服务端交互、库存同步或真实 Bliss／Photon。现有工作台、方块美术、触媒规则和世界渲染均未改动。美学盲审和实际游戏整合由独立后续工位完成。
