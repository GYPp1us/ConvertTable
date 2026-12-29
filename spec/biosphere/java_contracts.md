# 实现线握手协议 / revision 1
目标：在相同版本下能把一条真实请求从祭坛推进到世界上一个安全斑块和一次石板交付，而不是七套互相猜测的对象模型。新模块文件依各卡实际独占目录 com/conval/converttable/biosphere/{registry,altar,escort,engine,core,arrays,survey,guide} 放置，Java 包名与目录一致。现有基线公共类在 com.example.converttable，跨包显式 import 或由整合卡添加窄适配；不要批量改名或复制旧五台。以下均是 **v0.5 新接口契约**，不是声称基线里已经存在这些类；与 MC 签名交界处以 26.4.1 真实映射为准。模块不直接修改别人的实体内部状态。现有五套工作台交互与现有配置均保留。

## 单一责任与调用方向
|卡/唯一实现归属|产出|依赖的协议，禁止替代的行为|
|---|---|---|
|core-naming-tooltips|现役4板+新11项的注册键、拉丁 alt 名称、三段式 Lore；一份只读 KeyCatalog、三件工作台入口配方与基础标签（唯一写者）|读正式15项语义与既有 CraftMaterials，绝不注册第二套旧板。真实 ID 是 convert_table:unwrought_facet，展示名 The Unwrought Facet。纯实体/不可采块的 Game ID 可存在但不能因此发可搬物。|
|core-altar-and-escort|消费三入口配方，独占三槽祭坛 Menu/Screen、雪巅预检、仪式令牌、只属于玩家的随行实体、一次种核/安全解体|消费键表、recipes_and_tags；只请求 Engine.seed / dismantle，不自行启动隐形核心。持杖主动随行、收杖悬停，无倒计时/短暂掉线惩罚；重新举杖继续。种核必须持杖、有交互权、合法空位且一次；解体须潜行+杖，弹出已存触媒/已交付石板，不掉核心。|
|core-biosphere-engine|本契约数据类型、配置加载器、真实前沿/最终 ID、来源账、闭合证明、床、经济、掉电恢复、按列同步|其他卡只通过接口，唯一运行时进度/账本作者。配置加载一次供 GUI/图录读取；不能 GUI 中另写一张气候表。|
|core-climate-gui|核心经典容器与四态浑天仪 BER，气候、适配触媒、健康和本地出板库存；在建设模式显示确切拟登记床|送带期望修订的命令，消费真实只读 Snapshot，不以客户端预测记账。|
|feat-arrays-and-harvester|四阵石、归属/模式/生效提示、样本与输出缓存、漏斗/连接棒适配|登记/查询工程石，提交唯一 HarvestIntent，成品只按返回的真实回执；不自算第二套面积与资金。|
|feat-survey-and-parchment|仅持有镜时的显示与可读漏口提示、同份数据生成五章图录、手持/桌上共用页码|只读 Survey / Catalog；查询不领预约、不触发刷新、不加载区块、不写进度。此卡同时维护实际成就触发及 JEI/REI 可选接入。|
|art-* 与两门禁|独立材质/动效/图录布局资产与复验|按注册键/中性 UI 状态联结，与业务写入隔离；int-biosphere-e2e / rev-biosphere-release 使用相同边界和证据。|

## 必须相互兼容的值与索引
- CoreRef=(worldUUID,dimensionId,coreUUID)，不可用方块位置代替身份。Pos=(dimensionId,int x,int y,int z)，所有序列化 ResourceLocation 用规范 namespace:path，UUID 小写标准带连字；排序用无符号字节。环枚举 OUTER/MIDDLE/INNER；Seal=CLOSED/OPEN/UNKNOWN，Origin=WORLDGEN/ENROLLED/ECO/HARVEST_VOID/PLAYER/UNKNOWN，Phase=SPROUTING/HEALTHY/STRAINED/DORMANT/SUSPENDED/RETIRED。账用 W，物品要求完整 ItemStack 组件、真实槽位与数量。
- Command=(sessionNonce,actionCounter,expectedStateRev,coreRef?,payload)，服务端由已认证连接取实际 playerUUID/维度/手/权限，不能信来自 payload 的角色/模型。opId=(worldUUID,真正 actor-or-machine UUID,persistedSessionNonce,unsigned counter)；后台提案另含 absolute site id、epoch、expected provenance rev。重放同 ID 同负载回原回执；同 ID 异负载→CONFLICT；错误分类 BAD_INPUT / DENIED / STALE / UNLOADED / UNSUITABLE_SITE / UNSEALED / OVER_CAP / OUTPUT_FULL / WAITING_IO / CONFLICT / CORRUPT；拒绝和挂起均不改变游标或收费。客户端用人话翻译，不能显示枚举/版本信息。
- Snapshot=(coreRef,sourceSeq,stateRev,climateRev,sealRev,loadedTick,phase,seal,lastSampleAge,reach[3],A,appliedStones,setting,keySlot,outputSlot,reason)。reach 为真实已承诺的轴向/加权范围和“仍在生长/等待”状态，绝不把拟算半径当作已长到。只读未加载→上次观测及年龄，绝不伪装实时。气候 UI 两级选择 landform→该类下 preset；空槽继续该池自然轮次，匹配的一件物品锁定单一成员且不消耗；换大类与留在槽里的触媒不匹配→保持旧状态、物品不丢，直到玩家取出/换为适配。

接口是 Java 风格规范签名；实际包内构造器可等价，字段含义、唯一作者、失败/重放含义与顺序不可各自改写：
~~~java
interface Catalog {
  CatalogView get(String schema);                       // immutable, includes stamps and habitat rows
}
interface Altar {
  Preview preview(AltarRef altar, PlayerRef actor);
  Receipt evoke(Command cmd, AltarRef altar, Intent intent);
  EscortState escort(PlayerRef actor);                  // NONE, HOVERING, FOLLOWING, SEEDED
}
interface Biosphere {
  Receipt seed(Command cmd, EscortRef escort, Pos root);
  Receipt dismantle(Command cmd, CoreRef core);
  Snapshot inspect(CoreRef core);
  Receipt configure(Command cmd, CoreRef core, TerrainId landform, PoolId pool, SlotRev heldKey);
  Receipt enroll(Command cmd, CoreRef core, List<BedConsent> exactlyTheseCells);
  Receipt placeStone(Command cmd, CoreRef core, StoneRef stone, StoneMode mode);
  Eligibility eligibility(CoreRef core, Pos p, Ring ring, Epoch expected);
  Receipt proposePatch(PatchIntent patch);               // immutable read-set + payment + write-set
  Receipt harvest(HarvestIntent harvest, OutputRef buffer);
  Survey survey(PlayerRef player, CoreRef core, SurveyQuery nearby);
}
~~~
所有 mutation 先解析 KeyCatalog/数据包世代；拿实际玩家接触/方块实体与合法距离复核。GUI=只读投影+显式动作，客户不能提交面积、付款金额、闭合证明或物品清单。后台纯计算只持不可变副本，严禁持 Level、BlockEntity、ItemStack 可变引用。服务线程处理同一世代注册及已经准备好≤64块的短事务，随后向追踪者暴露修订；磁盘/全图/沙盘工作后台执行，尚未持久化意图只能显示“等待”。

配置变更应先生成新代：暂停旧目标签发，保留已付且已完成的结果；尚未提交的旧票作废。以新的中/内圈次序渐变，不整片重置、不追认新目标生境、不把显示不同步当作实物完成。四态 BER 映射：DORMANT 优先显示萎缩，SUSPENDED/RETIRED 显示待机；SPROUTING 或有真实待推进且已获预算的前沿显示扩张；其余有效 HEALTHY/STRAINED 显示稳态，紧张可用色温/人话单独告知。状态修订单调，客户端只插值视觉，不改变服务器状态。

## 槽位、库存、网络
- 祭坛旧接口之外新容器：后端固定 0左板、1中央、2右板；预览是虚拟物，不能抽。触发结果留独立一次性交付邮箱或真实产出实体，只有可确认落地时扣款。杖只用作触发，不作为中心原料。灵体暂停后不攻击/刷怪，不用“像素模型方块柱”代替实体。
- 核心：0 单个定标物（仅人手、最多1、非消耗），1 成品出口（只出不进；可侧/底抽）。阵座：0 玩家样本，仅一件，不通过漏斗连线写入；1–9 为 3×3 成品，供合法面漏斗/连接棒抽出。解绑不会吞库存。自动操作保留目标输入组件并按目标实际掉落，拒绝不完整交易；未取得、容器锁定或外部重复投递不发奖励。用基线 ContainerLinks.RADIUS=16、LIMIT=8（输入输出合计）/去重双箱/连接面/权限检查；阵座只接受输出链接，接口改造附加分派，原五台与连接棒其他输入规则不变。ContainerLinks.OutputPlan 在副本上计划但没有跨 tick 乐观并发保证，应用前在同一主线程临界段重新核对容量/期望槽内容。不得在轮询链接时挖取生态物。
- 服务端读回：真实 Level.getBiome 与世界变化是事实；客户端接受新 Snapshot 仅在相同 core、sourceSeq 更大时，新打开容器初始全量。原生群系更新走独立原生包，不把自定义 HUD 数据当作换群系。HUD 持镜/追踪/距离适配；普通游玩、换手和切维度立即隐藏。统一“休养”“缺口未封”“样本不适合此地”“库存已满”等人话；持久化 active cursor 用于续接，不暴露给普通 HUD。

## 集成契约测试向量
1. 空槽 meadow 的下一目标以规范排序种子生成；单次预览/重开/无床/同票重放均零推进。放精锁→生成→撤回，回到原空槽游标，不跳抽。
2. 同刻两核争同一负 X 区块，切片顺序互换最终归属不变；纸图查询不出现 chunk ticket。一格洞流出、补洞冻结已断片，旧外侧群系不倒回；上下两层只能领一列。
3. 天然&两种人工雪巅，八垫未满/遮掉一垫/水桶重放/AAA 重铸；持杖→收杖→重连→种核、重复落地零核心。普通玩家只有“结果已就绪”不够，要核对真实方块/实体与物品。
4. 整株提案准备完之后玩家放普通石墙、容器或红石，或卸载任一依赖区：整株拒绝、差分物品=0。原生矿写不能绕开沙盘；同一退款/提交多次只影响一次账。
5. 过采→萎缩→休养→复产；同笔 Venatus 送满库存失败后腾出空间只产一次。挖掉核心不返本体，吐完现有触媒及未取板；成功 ticket 不得在重进时再成立。领域实服最后验跨区块崩溃、原生多人追踪、实际掉落及真实限制。此冻结不代替实现/后续验收。
