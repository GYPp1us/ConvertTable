# 雪线手记 · 第四版整合候选

从第三版 `aa7cda8` 延续。封墙材料、工具视野与核心的几何关系沿用已验证的实物；这次集中修正玩家要读懂或据此行动的说明。[102 张原图](../../art-previews/renders/index.html) · [触媒检索](../../art-previews/guide/index.html) · [原版资源包](frost-merged-preview.zip)。

## 玩家会看到的变化

- 书中文字换作稳定的深褐墨。绿、红只留给材料印记，不再承担“能封”“不能封”等信息。所有页码从卷边上抬了 5 个原生像素，纸纤维、页脊和留白保留。
- 气候章现在先交代“高地 · 温凉向阳”，再列「矢车菊 → 草甸」「粉郁金香 → 樱花树林」，均出自同一真实档位。橡树苗仍在自己的阔叶档；并不是这两种花的替用品。16 档的 57 条索引按原顺序等分排列，小档也会铺开两页。
- 对着核心用杖时，浮签直接显示「潜行右键拆核，不返还核心。」书中在同一处告知“触媒和石板会掉落”，把可取回的物件与消耗的核心分开。浮签实图现在从同一份原版组件样例绘制，日后只需维护一处。
- 雪坛就绪行补了「持杖启动」；收获物标签移至实际输出架上方。密封章的小图从已有实景取轮廓和两处缺口辅助辨认。核心各态、雪坛几何、炭烬与观测镜世界画面保持不变。

## 为什么重新测了整本书

旧结论检查了暗墨在标准纸底的理论颜色，却遗漏角色字色，以及已经落到书边的字。本次从实际图版反向读回每个打印点，把字模对应到该图可见的相邻纸像素，并与对应原生纸纹核对。即便把记录的色号和图片一起伪造为浅色，检测也会失败。移动过版面的复测点按**相同文字、档位和倍率**重定位；没有拿旧坐标的空白冒充修复。

| 检查对象 | 原版实测 | 本版实测 |
| --- | ---: | ---: |
| 18 个双页、两倍率、54 组同字对照 | 2.604–3.311∶1 | 6.382–6.742∶1 |
| 21 个双页、两倍率的全部可见文字 | 新发现卷边页码 4.232∶1 | 586 行，243,060 个笔画像素，549,690 对笔墨/纸面边缘，最低 6.382∶1 |
| 手杖浮签代价句 | 缺失 | 26.4.1 原版 Unifont 实图 690 个笔画像素；右侧原物品浮签与第三版逐像素相同 |

[54 点逐项](evidence/fin-54-spots.tsv) · [全本逐行及最低位置](evidence/fin-all-printed-lines.tsv) · [实图、负控和文义核对](evidence/fin-print.json) · [冻结 BIO 源](evidence/fin-climate-source.json)。在本机隔离副本注入浅墨伪记录、跨档触媒、单页堆放、动作与代价断开、浮签警告被擦除五种错误，均检测到对应问题。无权威来源的美学偏好不作为工程阈值。

## 完整候选与可复建资产

- 102 张原图中，50 张与第三版**文件字节**完全相同；52 张重出。每一张的新尺寸、字节数及散列在[原图清单](evidence/plates.json)。轻量网页在原分辨率显示，82 张逐像素无差（含全部界面与关键对照），其余 20 张摄影用有损预览；独立审阅请使用原图，不以网页摄影副本取样。
- [完整工程检查](evidence/fin-integrated.json)：原有 364 个源路径及旧五台工作台不变；三路资产无所有权冲突，汇总为 248 个新增运行资源。495 个命名空间文件、9,194 个单位像素密度面、94 套材质、41 帧粒子通过；原 12 项注错检查仍按预期拒绝。
- [界面](evidence/fin-ui-layout.json)：123 个槽、62 控件、31 个文字区、358 次宽度检查，12 个 GUI 构建输出字节可复现。[字体](evidence/fin-fonts.json)保留已有 966 个 10/12px 原生字格，另补 20 个。原生字库的许可证与来源保存在 `art-src/ui/fonts/`。
- 真实 26.4.1 资源读取：[工作树](evidence/fin-native-tree.json) 355 张纹理 / 549,504 像素；[ZIP](evidence/fin-native-archive.json) 162 张 / 399,584 像素；两处均 986/986 字模 advance、15 个标题与 45 行浮签组件正确。独立[资源包](evidence/fin-archive.json) 272 项，262,275 字节，SHA-256 `992a0ec6b26c1e35dc120ca7d65be59aabb75362b38082743aaf814e3b2c7797`。
- Chromium 151 在 320／390／1280 三个视口各解码 102 张、无横溢或脚本错误；[图册](evidence/fin-gallery-browser.json)及[检索](evidence/fin-guide-browser.json)的键盘、锚点、移动端原像素平移与条件筛选已实跑验证。独立美学决定交下游；此卡不包含生产 `Screen/Menu`、游戏世界或 Bliss/Photon 实拍。

## 离线复跑

从保留上游 Git 历史的本版候选根目录执行，Python 需 Pillow、NumPy。原版资源及上游字体下载文件不随项目分发。

~~~sh
D=docs/frost-v05/reviews/art-assets
python3 "$D/verify.py"
python3 art-src/ui/verify.py
python3 "$D/fin-proof.py" --unifont /path/to/official-unifont.zip --out-dir /tmp/fin-print
python3 "$D/pack.py" --out /tmp/frost-merged-preview.zip
python3 "$D/originals.py" /tmp/frost-originals.zip
python3 "$D/native.py" --client /path/to/26.4.1.jar --meta /path/to/26.4.1.json \
  --jars /path/to/libraries --java /path/to/jdk25/bin/java --pack /tmp/frost-merged-preview.zip
~~~

没有原版 Unifont 也可执行 `fin-proof.py` 检查所有纸面像素及四个非浮签负控；传入上面参数才会独立核验浮签的真实字形及其第五个负控。原版检验程序锁定官方客户端散列。归档中的 `fin-*` 是第四版实测；未加前缀的历史回执保持原状。

另行尝试冻结整模组的 Gradle 9.8.0 / Fabric Loom 1.19.7 构建，官方插件与依赖可解析；此 Linux 沙箱在 Loom 的 `CurrentPlatform.isUnixDomainSocketsSupported` 初始化时返回 `java.net.SocketException: Operation not permitted`，未产出整模组 JAR。本交付可直接复验的是资源包、真实 26.4.1 资源/字模/组件读取和离屏图版。
