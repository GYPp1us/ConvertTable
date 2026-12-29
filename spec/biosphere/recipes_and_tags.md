# 从第一本图录到第一座阵石
**冻结 1 · Minecraft 26.4.1**　此处是配方唯一真源，下面 JSON 可机器读取。三个工作台配方均 shaped，可按原版规则平移/左右镜像，产出 1。表中物料短 ID 为 minecraft:，新物件短 ID 为 convert_table:。不向旧五台注入任何入口配方、改动既有钓鱼权重或改造旧槽位。

| 从哪里开始 | 玩家实际投入 | 为什么这样选 |
|---|---|---|
| 图录 | 一白羊毛、两线、一木棍 | 无书、皮革、纸或甘蔗前置。白羊毛可用线合成。|
| 雪坛 | 五圆石、两铁锭 | 不需进雪地、去下界、开晶洞或先有钓鱼石板。|
| 雪祀杖 | 两木棍、一铁锭、一线 | 与图录、祭坛配方无歧义。只校验持握，不消耗。|

## 雪巅，三条路
仅主世界；以祭坛**方块 Y**、维度 [minY,maxY)、发生地海平面为准。不需要下雨或夜晚。实时重新验证，断服不加进度。向玩家分别指出“再搭高几格”“打开上方”“还差几处覆雪”，不要显示内部阈值代码。
1. **天然**：祭坛上方露天；原始生成群系有降水且定义的基础温度 < 0.15 即通过。读取自然群系而非玩家刚刷的最终群系 ID；普通平原提高 Y 不自动冒充天然雪山。
2. **自带冰雪**：minY+8 ≤ Y < maxY−2 且 Y ≥ min(sea+64,maxY−12)（标准海平面 63 → Y127）。以坛中心 7×7 范围，对 y−1 固定层上的指定冰雪（薄雪可放在下层坚实支撑上）检查露天与横向四邻连通。至少一组含 25 列、X/Z 各跨 ≥5 个坐标，最近列到中心切比雪夫距 ≤1。坛下中心可做底座但有坛遮挡，不计露天；如普通对称布局，可用 5×5 面再外延一格补回中心。堆高一柱、25 格散点、室内铺白羊毛均不算。
3. **完全没有雪**：同上高度，未启动且槽空的坛，脚下 y−1 的八邻环是八个**普通闪长岩**，上方对应位置为露天空气。玩家持一水桶主动给坛供水，扣水、退空桶，开始一次绑定覆霜。每满 200 有效加载刻，按（相对 z、相对 x）升序在未用冷床点亮一处，八处全亮即形成另一种合格人造雪巅。绑定覆霜是该祭坛的可见状态，不改地形、无物品、不可挖取。拆掉/遮掉一个垫就失效；未消耗点等待条件恢复。已消耗点被拆则本轮不补发，清空待行仪式并再付一桶水可重起。八垫完整时可长期使用，无逐仪式付水；拆坛清除绑定。读取快照和显示不能反复取水桶。**不要求先取得冰、雪球、雪人或合适天气**。否决固定 Y192（矮维度不可造）、必须找自然雪、大量用可采雪层刷免费雪球。

**冷启动边界。** 平原可砍树；沙漠用本地可及矿井木材；海岛可用本地沉船木材。都允许地下原石/铁、可重复取水、可得线或自带基础工具、可建高度与合法施工空间。没有木头/结构/初始工具的全空地图不是“原版单群系可玩起点”。没有自然砂时，用下述普通铁块密封，不把还没创建的生态当作冷启动输入。获三块板＋一紫水晶块时，64 种三板序列都有一条两种不同板路线。只有 AA 即使有晶块也不够：重铸后只剩一枚。紫晶碎片从基线开放水域宝藏或可及晶洞取得；普通投竿次数没有最坏上界。

## 三槽仪式：石板 A / 中央物 / 石板 B
左右不分次序；每次从所需的左右槽各扣 **1**，多叠无额外奖励；one_any 恰一侧为任一石板，另一侧为空。中心数量是最低数量，扣表定量，任何额外种类或含不兼容组件的替代材料不匹配。触发前同时检查雪巅、手持杖、权限、输入修订、产出空间/实体落点；唤灵额外检查玩家没有另一只待护送灵体。失败不收料。同板＋一紫晶块→均匀从另三种抽一，先固定该笔结果，再结算；恢复、重复点击或开关 GUI 不重抽。树＋岩两种板＋中央 **4 钻石块（36 钻）** 的 Venatus，仅一座，兼容真正单群系和自身矿床，不以去下界找远古残骸为前提。拒绝单一漏斗/1 钻等低价自动机。一次只认一项规则，无“先命中者”，配置出现重叠则拒载。

## 密封标签
data/convert_table/tags/block/biosphere_seals.json 的基础 replace:false、values 逐项等于下表；数据包可按 ID 扩展。**这是方块标签，不是物品、颜色或名称匹配**。整块/玻璃板均按该体素完全阻断，本版不模拟玻璃板形状微孔。所有 16 色硬化混凝土入列，粉末、矿石本身、楼梯、切制铜、普通石、容器及未声明方块不因材质近似被加入。红石块等作为墙时仍受更严的红石与邻域保护。数据包 reload 原子更换标签世代，重查受影响前沿与密封证书；缺失基线或无效 ID 报错、继续使用上一套有效书；不可默认“所有空气都密封”。

<!-- recipe-contract -->
~~~json
{
  "workbench": [
    {
      "out": "arcanum_valama",
      "pattern": [
        "WS",
        "ST"
      ],
      "keys": {
        "W": "white_wool",
        "S": "string",
        "T": "stick"
      }
    },
    {
      "out": "limen_buvega",
      "pattern": [
        "I I",
        "CCC",
        "C C"
      ],
      "keys": {
        "I": "iron_ingot",
        "C": "cobblestone"
      }
    },
    {
      "out": "quaestio_kytiai",
      "pattern": [
        " IS",
        " T ",
        "T  "
      ],
      "keys": {
        "I": "iron_ingot",
        "S": "string",
        "T": "stick"
      }
    }
  ],
  "altar": [
    {
      "out": "adventus_faeda",
      "slates": "different",
      "center": null,
      "count": 0
    },
    {
      "out": "different_slate",
      "slates": "equal",
      "center": "amethyst_block",
      "count": 1
    },
    {
      "out": "intuitus_oguna",
      "slates": "one_any",
      "center": "spyglass",
      "count": 1
    },
    {
      "out": "lux_liosa",
      "slates": "one_any",
      "center": "gold_block",
      "count": 1
    },
    {
      "out": "recessus_flota",
      "slates": "one_any",
      "center": "clock",
      "count": 1
    },
    {
      "out": "vallum_herma",
      "slates": "different",
      "center": "iron_block",
      "count": 2
    },
    {
      "out": "venatus_vidima",
      "slates": "wood_and_rock",
      "center": "diamond_block",
      "count": 4
    }
  ],
  "summit": {
    "floor_from_min": 8,
    "headroom_exclusive": 2,
    "sea_delta": 64,
    "near_ceiling_delta": 12,
    "natural_temperature_lt": 0.15,
    "snow_apron_half": 3,
    "snow_connected_columns": 25,
    "snow_span_xz": [
      5,
      5
    ],
    "snow_nearest_chebyshev": 1,
    "bound_substrate": "diorite",
    "bound_neighbors": 8,
    "loaded_ticks_per_pad": 200,
    "one_water_bucket_per_priming": 1,
    "ordinary_snow_tag": [
      "snow",
      "snow_block",
      "ice",
      "packed_ice",
      "blue_ice",
      "frosted_ice"
    ]
  },
  "seal_tag": "convert_table:biosphere_seals",
  "seal_values": [
    "minecraft:glass",
    "minecraft:glass_pane",
    "minecraft:tinted_glass",
    "minecraft:reinforced_deepslate",
    "minecraft:bedrock",
    "minecraft:white_stained_glass",
    "minecraft:white_stained_glass_pane",
    "minecraft:white_concrete",
    "minecraft:orange_stained_glass",
    "minecraft:orange_stained_glass_pane",
    "minecraft:orange_concrete",
    "minecraft:magenta_stained_glass",
    "minecraft:magenta_stained_glass_pane",
    "minecraft:magenta_concrete",
    "minecraft:light_blue_stained_glass",
    "minecraft:light_blue_stained_glass_pane",
    "minecraft:light_blue_concrete",
    "minecraft:yellow_stained_glass",
    "minecraft:yellow_stained_glass_pane",
    "minecraft:yellow_concrete",
    "minecraft:lime_stained_glass",
    "minecraft:lime_stained_glass_pane",
    "minecraft:lime_concrete",
    "minecraft:pink_stained_glass",
    "minecraft:pink_stained_glass_pane",
    "minecraft:pink_concrete",
    "minecraft:gray_stained_glass",
    "minecraft:gray_stained_glass_pane",
    "minecraft:gray_concrete",
    "minecraft:light_gray_stained_glass",
    "minecraft:light_gray_stained_glass_pane",
    "minecraft:light_gray_concrete",
    "minecraft:cyan_stained_glass",
    "minecraft:cyan_stained_glass_pane",
    "minecraft:cyan_concrete",
    "minecraft:purple_stained_glass",
    "minecraft:purple_stained_glass_pane",
    "minecraft:purple_concrete",
    "minecraft:blue_stained_glass",
    "minecraft:blue_stained_glass_pane",
    "minecraft:blue_concrete",
    "minecraft:brown_stained_glass",
    "minecraft:brown_stained_glass_pane",
    "minecraft:brown_concrete",
    "minecraft:green_stained_glass",
    "minecraft:green_stained_glass_pane",
    "minecraft:green_concrete",
    "minecraft:red_stained_glass",
    "minecraft:red_stained_glass_pane",
    "minecraft:red_concrete",
    "minecraft:black_stained_glass",
    "minecraft:black_stained_glass_pane",
    "minecraft:black_concrete",
    "minecraft:coal_block",
    "minecraft:iron_block",
    "minecraft:gold_block",
    "minecraft:diamond_block",
    "minecraft:emerald_block",
    "minecraft:redstone_block",
    "minecraft:lapis_block",
    "minecraft:quartz_block",
    "minecraft:amethyst_block",
    "minecraft:netherite_block",
    "minecraft:raw_iron_block",
    "minecraft:raw_gold_block",
    "minecraft:raw_copper_block",
    "minecraft:copper_block",
    "minecraft:exposed_copper",
    "minecraft:weathered_copper",
    "minecraft:oxidized_copper",
    "minecraft:waxed_copper_block",
    "minecraft:waxed_exposed_copper",
    "minecraft:waxed_weathered_copper",
    "minecraft:waxed_oxidized_copper"
  ]
}
~~~
<!-- end-recipe-contract -->

**来源与否决。** [CLM](https://github.com/GYPp1us/ConvertTable/tree/2739d2f2e2cad264ec30e7a4d82daa32418f6ec6/docs/frost-v05/explorations/climate-matrix) 已验证八垫无雪与三次同板数量；[NRG](https://github.com/GYPp1us/ConvertTable/tree/c340aa4e33fe0dc9d6a84a599d7765ffed05a15a/docs/frost-v05/explorations/biome-noise-regen) 验证相对海平面及25列形态；本版将两条可见人工路线在同一相对阈值汇合。具体 200 刻、材料数量和终局价是本次平衡决策，不是已实装掉率；[验证器](verify.py)按实际表重跑冷启动、配方互斥与负控。
