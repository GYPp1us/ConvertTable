<div align="center">
  <img src="assets/readme/banner.png" alt="The five ConvertTable blocks" width="100%">
</div>

<h1 align="center">ConvertTable</h1>

<p align="center"><a href="README.md">中文</a> · <b>English</b></p>

Convert building materials on a work surface, grow blocks with an amethyst vein, or tend a frost garden that shelters wildlife.

A six-armed ice crystal unfolds above the soil during a snow rite. On the End table, a striped amber latch closes across the southwest outlet when it jams. Clear the obstruction and the latch retracts. Violet chips travel toward the arriving product. [Watch the snow rite](assets/readme/frost-rite-motion.webp) · [Watch a delivery](outputs/pixel-art-review/station-delivery.webp) · [See the visual review and captures](outputs/pixel-art-review/README.md)

Version **v0.4.1** supports **Minecraft Java 26.3 / Fabric**. All five workstations can be crafted at a crafting table or found in the **Functional Blocks** creative tab.

## Install

Put `convert-table-0.4.1.jar` in `mods` with [Fabric API](https://modrinth.com/mod/fabric-api). Tagged builds are available from [Releases](https://github.com/GYPp1us/ConvertTable/releases). For a development branch, download the mod artifact from its [Build workflow](https://github.com/GYPp1us/ConvertTable/actions/workflows/build.yml). Use Fabric Loader 0.19.5 or newer and Java 25. Multiplayer checks that both sides have the same mod version before the client enters the world. Remove the old JAR when updating. The `-sources` download contains the source code.

## Choose a block

| Black Gold Conversion Table | End Conversion Table | Sculk Conversion Table |
| :---: | :---: | :---: |
| ![Black Gold Conversion Table](assets/readme/black_gold.gif) | ![End Conversion Table](assets/readme/end.gif) | ![Sculk Conversion Table](assets/readme/sculk.gif) |
| Spend gold nuggets for a random different material in the same group | Spend chorus fruit charge to choose the output | Ordinary batches spend 3 available souls; advanced recipes use their listed soul cost |

| Budding Crystal Table | Catalyst Pedestal |
| :---: | :---: |
| ![Budding Crystal Table](assets/readme/crystal_table.png) | ![Catalyst Pedestal](assets/readme/catalyst_pedestal.png) |
| Export growth factors from connected amethyst buds | Insert a catalyst and one target item as an original sample; keep both while producing |

## Using the work surface

Stand south of a station and look north. The far-left corner is northwest. The sockets stay aligned to the world even when the block faces another direction. Aim at a socket to see its purpose, the resource balance, costs or production rate at the edge of your view.

The workshop runs along the north wall of the demonstration camp. Amethyst connects the crystal table and catalyst pedestal on the left. The black gold, end and sculk tables stand in that order against the wall. [See all five stations at work](assets/readme/frost-workshop.webp)

| Position | Black gold | End | Sculk | Catalyst pedestal |
| --- | --- | --- | --- | --- |
| Northwest | Material | Material, matching sample or shulker box | Material, matching sample or shulker box | One catalyst |
| Northeast | Gold nuggets | Chorus fruit | Consumable advanced reagent | One original sample |
| Southwest | Output | Output | Output | Buffered output |
| Southeast | Output | Output | Empty buckets and other remainders | Buffered output |
| Centre, empty hand | Start a batch | Start a batch | Start a batch, including manual shaping | Start or pause growth |

**Move items.** Use an item on a corner to deposit one. Use an empty hand there to take one. Crouch for a whole stack, subject to the socket's capacity. Each of the pedestal's samples takes one item. Crouch-use a conversion table's centre with an empty hand to toggle continuous operation. To attach a hopper, crouch-place it on the top centre or a side face.

**Set a target.** Touch the centre with a sample of the desired output while standing. You keep the sample. Alternatively, use the **Jitiya i · Snow Rite Staff** on the top face of an end table, sculk table or pedestal. Aim at a floating product. A gold frame marks the focused sector and shows its name beneath it. Larger catalogues divide into ranges sorted in your current language. Use the framed sector to narrow the choices or select a product. Crouch-use to go up a level or close the outermost ring. Lower the staff or walk away to exit. A pedestal also needs one physical original sample in its northeast socket.

**Adjust a station.** Use the staff on the west side of a conversion table to change input mode. Use the east side of an end or sculk table to change exact/group matching. A black gold table with a linked input can switch between its socket and the linked container. Use the staff on the north or south face, or crouch-use the top, to toggle continuous work or pedestal growth. Touch a crystal table with the staff or an empty hand to trace nearby vein connections. Crouch-use the staff on a sculk table's side to see collection surfaces, or on a pedestal's side to trace its vein.

## Black gold: random conversion

1. Use the material on the northwest socket and gold nuggets on the northeast socket. Crouch to deposit a stack.
2. Use the centre with an empty hand. After four seconds, collect the result from the southwest socket.
3. Crouch-use the centre with an empty hand to run continuously while material and nuggets last.

Black gold has no target selector. Oak planks, for example, become a random different kind of plank from their group. A Connection Rod can also set linked input and output containers. Ordinary black gold conversions are **1:1**, and never select the input itself.

The default cost is **1 gold nugget per batch**. Recipes set the batch limit; partial batches still pay once. Materials and costs are charged when the result is delivered. If output is blocked at completion, the table stays at completed progress until space is available, then delivers the result.

## End: choose the output

1. Put the material in the northwest socket and chorus fruit in the northeast.
2. Touch the centre with the desired output, or use the staff on top and aim at a candidate in the ring.
3. Use the centre with an empty hand for one batch, or crouch-use it to run continuously.

End supports all ordinary black gold groups and additional groups. Ordinary conversions remain **1:1**. By default, each chorus fruit supplies **16 phase charge**, and each batch costs **1 charge**. Costs are paid only when a conversion succeeds. On the sculk table, these ordinary groups cost **3 available souls per batch**.

### Link containers and process shulker boxes

End and sculk offer three input modes:

| Mode | How to use it | Where the output goes |
| :--- | :--- | :--- |
| **Device slots** | Insert material and select a target | The table's output slot, or a linked output container |
| **Connected containers** | Link input and output containers with a Connection Rod, then select a target | Takes material from input containers and sends products to output containers |
| **Shulker contents** | Put one shulker box in the input slot and select a target | Replaces contents inside the box; retrieve it manually |

Containers are not scanned automatically. With a Connection Rod, pair a conversion table and container for the input role with left-clicks, or the output role with right-clicks; click order does not matter. Input links glow green and output links amber. Each endpoint must be within **16 blocks** by combined distance along the three axes; each table supports up to **8 input and output links combined**. A container cannot have both roles. The clicked face controls sided-container access; a double chest counts as one.

Repeat a link to remove it. Sneak-click the table with the rod to clear that role; clearing all input links returns the table to device-slot mode. Craft the rod shapelessly from one stick. Catalyst pedestals support output links only.

- **Exact matching**: connected containers use the input item as a sample without consuming it. Shulker contents lock onto the first successfully converted material. Reselect the target or change the input or matching mode to reset the lock.
- **Group matching**: process every material that has a recipe for the selected target.

Shulker boxes retain their names and untouched contents. Boxes inside boxes are not opened recursively. An inaccessible input container blocks transfers. Ordinary batches can shrink to fit remaining output space. Conversion operations take a fixed **4 seconds** on Black Gold, **2 seconds** on End, and **1 second** on Sculk. The lit work surface and crosshair readout show progress. If output is blocked when work completes, progress stays complete until space is available and the result can be delivered.

## Sculk: collect available souls for conversions

Each ordinary batch costs **3 available souls** and no phase. Advanced recipes spend the soul amount listed for that recipe. Insert the required main material and any specified **catalyst material**, select the output, and convert. Catalyst materials are consumed. Empty buckets and other remainders go to the **remainder slot**. Some recipes need no catalyst or remainder; recipes with an outcome pool choose one listed result at equal odds.

Advanced conversions spend the **available souls** shown by the table, without phase charge or player experience. **Manual only** recipes require material in the northwest socket and an empty-hand click on the centre. They cannot run continuously or process container contents. On upgraded worlds, old phase fuel in the sculk table's fuel slot drops to the ground.

### Life shaping and seed draws

Fishing and the frost garden both provide four shaping materials. Their names stay in English, with one line of Chinese lore. Place the material in the sculk table's input slot, add the listed plant, food or mineral reagent, select a spawn egg, and convert manually. Both materials are consumed. Shaping cannot run continuously and does not require obtaining the target creature's own drops first.

| Fishing material | Main use | Lore |
| :--- | :--- | :--- |
| Boughbound Reverie | Land, flying and natural life; ancient seed draws | 枝节蔓生叶繁茂，百兽长栖息 |
| Stillwater Palimpsest | Aquatic life | 雪泥洗濯发与肤，明镜无风波 |
| Unbroken Cognizance | Villagers and wandering traders | 一日发蒙生灵智，代代相连结 |
| The Unwrought Facet | Spectral, undead and constructed life | 泥土血肉皆不容，百相映其中 |

Shaping covers current vanilla friendly creatures. Find exact materials, amounts and soul fees in JEI, REI or the workbook.

A standard crop draw spends **16 wheat seeds + 4 bone meal + 24 available souls** for one equally likely wheat seed, pumpkin seed, melon seed, beetroot seed, carrot or potato. Auto is supported. An ancient crop draw spends **32 wheat seeds + 1 Boughbound Reverie + 96 available souls** for one equally likely torchflower seed or pitcher pod; it is manual only.

The four shaping materials share the normal fish category of fishing catches. Amethyst shards can also be caught as treasure, yielding 1–3 shards and requiring vanilla open-water conditions. Other mods or server changes may alter fishing results.

### Collect available souls

Connect the table to the death area using sculk blocks or connected sculk veins. Mobs must die while standing on an **unobstructed sculk block top connected to the table**.

- An eligible mob's death adds souls based on its normal XP reward: **1 XP = 32 available souls**, up to **4096** stored per table. Player kills are not required by default. Mobs that do not drop XP, including baby animals that do not drop XP, add **0 souls**.
- Players, armor stands, and deaths in midair do not charge the table. The death area must be inside its sculk network, up to **16 blocks away** by combined axis distance. Networks contain up to **1024 sculk positions** and only count loaded areas.
- XP orbs, loot drops, and vanilla sculk-catalyst behavior are left alone. If a server is configured to require player kills, only player-caused eligible deaths count.
- When several tables share a network, each death belongs only to the nearest table by connected path.
- Disconnecting the ground, saving, or unloading chunks preserves stored souls. Breaking a table drops its inventory but does not transfer its available souls into the dropped block.

Crouch-use the staff on a side of the sculk table to outline its actual collection surfaces. You can distinguish connected surfaces at different heights.

## Crystal table and catalyst pedestal: continuous production

### 1. Build the network

Connect **budding amethyst** to the crystal table with **amethyst blocks**, touching face to face. Leave room for buds to grow on the budding amethyst. The buds export growth factors for the whole network.

There is no fixed distance, node-count or budding-amethyst limit. Only loaded areas participate. Multiple crystal tables may share a network and its bud-generated factors; extra tables do not create extra output. Unloaded sections resume participating when loaded again.

### 2. Attach the pedestal and insert a catalyst and original sample

Attach a **catalyst pedestal** to a crystal table, an amethyst block or budding amethyst. For oak logs, put an oak sapling in the northwest socket. Touch the centre with an oak log to set the target, then put that log in the northeast socket as the original sample. Use the centre with an empty hand to start or pause growth. You can also set both samples first and choose the matching target with the staff.

For example, an **oak sapling** can catalyze oak logs, oak saplings, or oak leaves; mangrove uses a propagule. Nether stems and plants use their matching fungi, and bamboo uses bamboo as its catalyst. Growth targets include basic logs, saplings, leaves, soil and stone, common flowers, and plants; stripped logs, planks, sandstone, glass, and other processed forms are excluded. Saplings, fungi, and magical catalysts such as amethyst shards, echo shards, hearts of the sea, and ender pearls are reusable, and no tools are required.

The catalyst and original sample are **never consumed** and must remain in their slots. Renamed, enchanted or customized items cannot serve as either. Eligible running pedestals share factors as evenly as possible; paused or full pedestals do not take a share. Aim at the pedestal to see current output rate and next-item progress, including slow fractional growth. Pausing keeps partial progress; replacing the catalyst, sample or target clears it. Completed output stays.

### 3. Collect output

Items enter the pedestal’s **nine output slots** and move to containers linked with the Connection Rod. Use the southwest or southeast socket with an empty hand to collect buffered output. Crouch to take a stack. Aim at the pedestal for its output-link count and running state. A full chest leaves its output in the pedestal.

### 4. Increase production

- Each immature bud has an extraction limit of **1/1000 growth factor per second**.
- Each **calcite block** beside budding amethyst adds **1/1000 factor per second** to that mother's immature buds' extraction limits without changing their contents. Against a connected amethyst conductor, it affects the whole vein.
- Each **smooth basalt block** adds **1/1000** to each immature bud's contents without raising its extraction limit. Beside budding amethyst it affects that mother; beside a connected amethyst conductor it affects the whole vein. Both bonuses stack by distinct block; each block counts once.
- Mature clusters export no growth factors. In a usable network with at least one valid running pedestal, mature clusters are reseeded into small buds.

Extraction slows natural bud growth to a minimum of 15% of vanilla speed. Higher bud contents can offset the slowdown.

Holding a pedestal, calcite, or smooth basalt while aiming at a usable network position displays a placement hint beside the crosshair.

Small, medium, large buds and mature clusters naturally contain **16/1000, 8/1000, 4/1000 and 1/1000** growth factors. Contents describe the factors held in a bud; the extraction limit describes how much the vein can draw each second. Immature buds allow **1/1000 factor/s**; mature clusters allow 0.

There is no fixed total production-rate limit. Expand with more active budding amethyst and buds. Aim at the crystal table for the number of mother rocks and pedestals, available supply and actual uptake. Touch it to trace nearby conductors and buds at their actual positions.

## Hopper automation

| Block | Insert | Extract |
| :--- | :--- | :--- |
| Conversion table | Material from above; fuel or sculk catalyst materials from the sides | Output and remainders from below |
| Catalyst pedestal | One valid catalyst and one original sample from above | Output from the sides or below; linked output containers receive production |

Turn **Auto** on for conversion tables or use a pedestal's centre with an empty hand to start growth. With Auto on, a table starts each eligible job automatically when its input and costs are ready, including material in linked input containers. Missing resources pause work. If output is blocked, the job still progresses to completion and waits there until delivery is possible; materials and costs are charged on delivery. Ordinary batches can shrink to fit free output space. The sculk table's side accepts catalyst materials only, so supply only what the recipe needs.

## Growing a frost habitat

![A mature refuge at dusk, with aurora over the berry bush and spruce and a rabbit beside the three stored crystals](assets/readme/frost-refuge.webp)

The included demonstration world, **冻土蕴灵 · 雪径营地**, opens at the trailhead **(40, 145, 45)**. Take the staff and bilingual field notes from the nearby chest and follow the steps down to **(32, 140, 32)**. Aim at the soil or its snow cover to read the stage, fertility, crystal stock and growing conditions in the upper-left corner. [See the observation HUD](assets/readme/frost-observation.webp) · [Watch three seconds in the refuge at dusk](assets/readme/frost-refuge-motion.webp)

Bring a staff, sweet berries and a spruce sapling. A torch, lantern or lit campfire brings Liosha’s warmth to the soil. Water or ice supplies Vatenna’s meltwater. Rabbits, foxes and goats can shelter here. Leave the core open to the sky and provide at least two patches of earth or gravel two to three blocks north, south, east or west of it. Leave a three-block-wide, four-block-high space for the crown.

| Stage | What to do | What changes |
| --- | --- | --- |
| Molina · Scree | Touch gravel covered with a snow layer using the staff. Within three blocks horizontally and one vertically, provide a torch, lantern, fire or lit campfire together with water or ice | After about 15 seconds, the soil awakens. Aim at it to check warmth, moisture and sky access |
| Biyoda · Living earth | Use sweet berries on the core | A real berry cutting takes root on a nearby patch of podzol. The underbrush matures after about 20 seconds |
| Luenna · Underbrush | Use a spruce sapling on the core. Keep the shrub and room for the crown | After about 30 seconds the spruce develops a trunk, stepped boughs and a snowy top |
| Arbera · Frostwood | Keep the grove and microclimate intact. Bring a rabbit, fox or goat within six blocks of the core | After about 15 seconds it becomes a refuge. The grove draws nearby wandering animals and restores one health point to injured visitors every five seconds |
| Dierqin · Refuge | Keep animals, living plants and the microclimate together. Touch the core with an empty hand or a crystal to collect one | One Terroir Crystal condenses every 30 seconds, up to three. Each condensation can also seed one small bud on a nearby free or water-filled budding-amethyst face. Connect the mother rock to a vein to use that growth |
| Andasa · Scar | Each harvest spends 28 fertility. At 20 or below the soil scars, loses its remaining crystals and sets the berry bush back to a young shoot | Both repairs need warmth, water or ice, and open sky. Rest for 90 seconds to restore fertility to 48. To restore it to 68 immediately, crouch-use the scar with the staff in your main hand and one snowball in your off hand |

A healthy mature refuge shelters its visiting rabbits. A fox's bite misses while both animals are within six blocks of the core. Hunting resumes if either animal leaves, the microclimate fails or the soil scars. Player attacks and other damage follow the usual rules.

Conditions are sampled every five seconds. Insufficient conditions pause the current season. A loaded plot resumes where it left off. After harvest, only time with a suitable climate counts toward recovery. Once a minute has accumulated, the soil regains one fertility for each additional five seconds of suitable climate, up to 100. Surviving vegetation supports succession after repair. Losing the shrub or spruce returns the community to its earlier stage. Replant to restore it. Dismantling the core releases its ripe crystals and gravel. Crystal nourishment reaches the same area as the microclimate and seeds one face per condensation.

**Life-shaping materials.** Combine four Terroir Crystals with a spruce sapling for Boughbound Reverie, kelp for Stillwater Palimpsest, a book for Unbroken Cognizance, or an amethyst shard for The Unwrought Facet. Each shapeless recipe gives one material. Bring the usual souls and reagent to the sculk table. The advancement tree records founding, awakening, underbrush, frostwood, refuge, harvest, scarring and restoration.

## Crafting

Each recipe produces **1 item**. `·` means an empty slot.

| Block | Pattern | Ingredients |
| :--- | :--- | :--- |
| Black Gold Conversion Table | `GTG`<br>`BAB`<br>`BCB` | G Gold ingot · T Snout armor trim smithing template · B Polished blackstone · A Amethyst shard · C Chiseled polished blackstone |
| End Conversion Table | `PHP`<br>`OAO`<br>`PEP` | P Purpur block · H Dragon head · O Obsidian · A Amethyst shard · E End stone |
| Sculk Conversion Table | `DKD`<br>`SCS`<br>`DED` | D Polished deepslate · K Sculk shrieker · S Sculk · C Sculk catalyst · E Echo shard |
| Budding Crystal Table | `CAC`<br>`BXB`<br>`CSC` | C Calcite · A Amethyst block · B Budding amethyst · X End crystal · S Smooth basalt |
| Catalyst Pedestal | `···`<br>`CAC`<br>`SSS` | C Calcite · A Amethyst block · S Smooth basalt |
| Connection Rod | Shapeless | Stick × 1 |
| Jitiya i · Snow Rite Staff | Shapeless | One stick, one snowball and one amethyst shard |
| Four shaping materials | Shapeless | Four Terroir Crystals and one spruce sapling, kelp, book or amethyst shard |

**Collecting budding amethyst:** mine it with a **Silk Touch** pickaxe to obtain the block. Explosions still destroy it.

## Recipes and troubleshooting

The complete default [recipe workbook](outputs/01a0f354-50a1-7850-9a3e-c4f75b90728b/ConvertTable配方.xlsx) contains **107 ordinary groups, 118 advanced sculk recipes, 105 growth recipes using 19 catalysts**, and eleven crafting recipes. Its overview also lists fishing materials. Vanilla item names are in Chinese.

Some Farmer's Delight conversion groups and the seed-draw advanced recipe require Farmer's Delight to be installed. The workbook still lists these optional-mod recipes.

Install **JEI or REI** for 26.3 to browse recipes and uses. By default, press **R** for sources and **U** for uses. Both viewers cover conversion, catalyst growth, the ecological source of Terroir Crystals, and crafting. Multiplayer conversion and growth catalogues follow the server.

**New recipes are missing after an update:** keep only the same new mod version enabled on both sides. Unchanged 0.1.1 (formerly 1.5.2) 0.2.0, 0.3.0 and 0.3.1 defaults are backed up and updated automatically; customized recipes are preserved, so the administrator must add new recipes and restart. Multiplayer growth recipes follow the server catalogue. In JEI, press **U** over a catalyst, original sample or workstation, or **R** over an output.

**Conversion does nothing:** read the crosshair readout and check the target, material, fuel, catalyst material, available souls, and space in output and remainder slots. Use device slots for manual-only recipes.

**No growth output:** check that Growth is enabled, both catalyst and original sample match the selected target, and connected budding amethyst has buds in loaded chunks. For slow growth, watch the next-item progress. Clear full output slots or linked containers. Upgrading preserves an existing sample, valid target and running state. If an older pedestal lacks a sample or its target is no longer valid, insert the sample, tune the target and start growth.

The advancement page guides conversion and amethyst discovery. The three conversion achievements are visible; the crystal achievement follows the amethyst guide and is revealed by successful proliferation. Craft completion earns an achievement without waiting for container delivery.
