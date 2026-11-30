package com.example.converttable;

import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A walkable hand-built cirque in a fresh test save. Specimens grow through the ordinary habitat mechanics. */
final class FrostGalleryGameTest {
    private static final BlockPos ORIGIN = new BlockPos(32, 140, 32);
    // clockwise along the path: scree, earth, shrub, grove, refuge and scar.
    private static final List<BlockPos> BEDS = List.of(
        at(-12, 0, 0), at(-7, 0, 9), at(-9, 0, -11), at(7, 0, -14), ORIGIN, at(12, 0, 7));
    private static final BlockPos SOURCE = at(3, 1, -4);
    private static final BlockPos PEDESTAL = SOURCE.east();
    private static final int GENERATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final ServerLevel level;
    private final ServerPlayer keeper;
    private final Random random = new Random(0x4f72615L);

    private FrostGalleryGameTest(MinecraftServer server) {
        level = server.overworld();
        keeper = server.getPlayerList().getPlayers().getFirst();
    }

    static void run(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            mc.getWindow().setWindowed(1440, 900);
            mc.options.vignette().set(false);
            mc.options.bobView().set(false);
            mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
            mc.options.guiScale().set(2);
            mc.options.renderDistance().set(5);
            mc.options.simulationDistance().set(5);
            mc.options.framerateLimit().set(30);
            mc.options.fov().set(61);
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
        });
        try (var world = context.worldBuilder().adjustSettings(settings -> settings.setName("冻土蕴灵 · 雪径营地")).create()) {
            var server = world.getServer();
            server.runCommand("gamemode creative @a");
            server.runCommand("weather clear");
            server.runCommand("time set 1600");
            server.runCommand("tp @a 32.5 146 33.5");
            server.runCommand("fillbiome 12 132 12 52 147 52 minecraft:snowy_taiga");
            // Build the landscape before the observer arrives so chunk tracking sends complete sections.
            server.runOnServer(game -> new FrostGalleryGameTest(game).build());
            server.runCommand("tp @a 40.45 145 45.4 facing 30.5 143.3 25.8");
            context.waitTicks(30);
            world.getConnection().waitForChunksRender();
            if (Boolean.getBoolean("convert_table.shaderProfile")) {
                boolean active = context.computeOnClient(mc -> {
                    try {
                        var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                        Object iris = api.getMethod("getInstance").invoke(null);
                        return (boolean)api.getMethod("isShaderPackInUse").invoke(iris);
                    } catch (ReflectiveOperationException exception) {
                        throw new AssertionError("Iris shader API is unavailable", exception);
                    }
                });
                if (!active) throw new AssertionError("The requested gallery shader pack is inactive");
                ConvertTable.LOGGER.info("FROST_SHADER_PROFILE_PASS: Iris confirms an active shader pack in the rendered gallery");
            }
            picture(context, "gallery-01-frost-cirque");
            // Set the clock shortly before sunset; low light remains on the leaves, snow, stones and tools.
            server.runCommand("time set 12110");
            lookFrom(server, 27.5, 142, 36.5, 32.65, 142.10, 31.75);
            context.waitTicks(16);
            world.getConnection().waitForChunksRender();
            picture(context, "gallery-02-sanctuary-at-dusk");
            captureDuskMotion(context);
            lookFrom(server, 26.5, 141.5, 29.5, 32.65, 142.00, 31.75);
            context.waitTicks(12);
            picture(context, "gallery-alt-sanctuary-from-bridge");
            server.runCommand("time set 13400");
            lookFrom(server, 36.85, 141.7, 31.55, 35.8, 141.6, 28.45);
            context.waitFor(mc -> mc.level.getBlockEntity(PEDESTAL) instanceof WorldView.Source source
                && source.worldView().running() && source.worldView().available() > 0, 220);
            context.waitTicks(10);
            world.getConnection().waitForChunksRender();
            picture(context, "gallery-03-working-crystal-vein");
            server.runCommand("time set 23200");
            lookFrom(server, 42.5, 142, 31.5, 38.0, 141.85, 24.5);
            context.waitTicks(16);
            world.getConnection().waitForChunksRender();
            picture(context, "gallery-04-ritual-terrace");
            PixelGalleryStudy.capture(context, server, at(6,1,-8));
            server.runCommand("time set 11500");
            lookFrom(server, 31.5, 141, 35.5, 32.5, 140.99, 32.5);
            context.runOnClient(mc -> {
                if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
                mc.gui.toastManager().clear();
            });
            server.runCommand("item replace entity @a weapon.mainhand with convert_table:snow_rite_staff");
            context.waitFor(mc -> !mc.gui.hud.isHidden() && mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && (hit.getBlockPos().equals(ORIGIN) || hit.getBlockPos().equals(ORIGIN.above())
                    && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.SNOW))
                && mc.player.getMainHandItem().is(SnowEcology.STAFF), 120);
            picture(context, "gallery-05-observe-living-earth");
            ConvertTable.LOGGER.info("FROST_GALLERY_OBSERVATION_PASS: visible HUD, staff in hand and real crosshair on refuge soil");
            context.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
            server.runCommand("tp @e[type=minecraft:rabbit,x=32,y=140,z=32,distance=..5,sort=nearest,limit=1] 31.2 141 31.6");
            lookFrom(server, 31.5, 141, 35.5, 32.5, 140.99, 32.5);
            context.waitTicks(5);
            picture(context, "pixel-study-04-refuge-soil");
            server.runCommand("tp @a 40.45 145 45.4 150 3");
            context.runOnClient(mc -> {
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                mc.options.fov().set(43);
            });
            try {
                context.waitTicks(5);
                picture(context, "pixel-study-05-held-staff");
                photographOppositeHand(context, server);
            } finally {
                context.runOnClient(mc -> {
                    mc.setCameraEntity(mc.player);
                    mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                    mc.options.fov().set(61);
                });
            }
            FrostGalleryRitePhoto.capture(context, server, BEDS.get(5));
            server.runCommand("time set 2200");
            server.runCommand("clear @a");
            server.runCommand("gamemode survival @a");
            server.runCommand("tp @a 40.45 145 45.4 facing 30.5 143.3 25.8");
            server.runOnServer(game -> {
                game.setDefaultGameType(net.minecraft.world.level.GameType.SURVIVAL);
                game.setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData.of(
                    game.overworld().dimension(), at(8, 5, 13), 154F, 6F));
                game.overworld().getGameRules().set(net.minecraft.world.level.gamerules.GameRules.RESPAWN_RADIUS, 0, game);
                checkCamp(game.overworld());
                game.saveEverything(true, true, false);
            });
            ConvertTable.LOGGER.info("FROST_GALLERY_SAVE {}", world.getWorldSave().getSaveDirectory().toAbsolutePath());
        }
        ConvertTable.LOGGER.info("FROST_GALLERY_PASS: six cultivated specimens and five scenic photographs");
    }

    private static void picture(ClientGameTestContext context, String name) {
        context.takeScreenshot(TestScreenshotOptions.of(name).withSize(1440, 900));
    }

    private static void photographOppositeHand(ClientGameTestContext context, TestServerContext server) {
        server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
        server.runCommand("item replace entity @a weapon.offhand with convert_table:snow_rite_staff");
        context.waitFor(mc -> mc.player.getOffhandItem().is(SnowEcology.STAFF) && mc.player.getMainHandItem().isEmpty(), 80);
        context.runOnClient(mc -> {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            mc.options.fov().set(61);
            if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
        });
        lookFrom(server, 31.5, 141, 35.5, 32.5, 140.99, 32.5);
        context.waitTicks(12);
        picture(context, "pixel-study-06-offhand-staff");
        context.runOnClient(mc -> {
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            mc.options.fov().set(40);
        });
        server.runCommand("tp @a 40.45 145 45.4 150 3");
        int cameraId = server.computeOnServer(game -> {
            var level = game.overworld();
            var camera = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
            if (camera == null) throw new AssertionError("Cannot create profile camera");
            camera.setNoGravity(true);
            camera.setInvisible(true);
            camera.snapTo(37.2, 146.35 - camera.getEyeHeight(), 44.1, -68.2F, 6.0F);
            level.addFreshEntity(camera);
            return camera.getId();
        });
        try {
            context.waitFor(mc -> mc.level.getEntity(cameraId) != null, 80);
            context.runOnClient(mc -> mc.setCameraEntity(mc.level.getEntity(cameraId)));
            context.waitTicks(6);
            picture(context, "pixel-study-07-offhand-profile");
        } finally {
            context.runOnClient(mc -> mc.setCameraEntity(mc.player));
            server.runOnServer(game -> {
                var camera = game.overworld().getEntity(cameraId);
                if (camera != null) camera.discard();
            });
        }
        ConvertTable.LOGGER.info("PIXEL_STAFF_HANDS_PASS: photographed equipped staff in both hands and the offhand grip from an oblique world camera");
    }

    static void lookFrom(TestServerContext server, double x, double y, double z,
            double tx, double ty, double tz) {
        double yaw = Math.toDegrees(Math.atan2(x - tx, tz - z));
        double pitch = Math.toDegrees(Math.atan2(y + 1.62 - ty, Math.hypot(tx - x, tz - z)));
        server.runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.2f %.2f", x, y, z, yaw, pitch));
    }

    /** Record ordinary rendered frames with their world ticks so playback keeps the actual cadence. */
    private static void captureDuskMotion(ClientGameTestContext context) {
        long start = context.computeOnClient(mc -> mc.level.getGameTime());
        for (int frame = 0; frame < 36; frame++) {
            long tick = context.computeOnClient(mc -> mc.level.getGameTime()) - start;
            if (tick > 64 && frame >= 3) break;
            String name = "gallery-motion-" + String.format(java.util.Locale.ROOT, "%03d", frame);
            context.takeScreenshot(TestScreenshotOptions.of(name).withSize(960, 600));
            ConvertTable.LOGGER.info("FROST_GALLERY_FRAME {} {}", name, tick);
            context.waitTicks(2);
        }
    }

    private static BlockPos at(int x, int y, int z) { return ORIGIN.offset(x, y, z); }
    private static boolean nearBed(int x, int z, int radius) {
        for (var bed : BEDS) {
            int dx = ORIGIN.getX() + x - bed.getX(), dz = ORIGIN.getZ() + z - bed.getZ();
            if (Math.abs(dx) <= radius && Math.abs(dz) <= radius) return true;
        }
        return false;
    }

    private static double stream(int z) { return -5.3 + 1.9 * Math.sin(.18 * z) + .85 * Math.cos(z * .31); }
    private static double summit(int x, int z, int cx, int cz, double height, double width) {
        return Math.max(0, height - Math.hypot((x-cx) / width, z-cz) * 1.28);
    }

    private static int altitude(int x, int z) {
        if (nearBed(x, z, 3) || x >= -1 && x <= 12 && z >= -10 && z <= 1) return 0;
        double wave = Math.sin(x * .74 + z * .3) + .7 * Math.cos(z * .95) + .6 * Math.sin(.46 * x - .65 * z);
        double ridge = Math.max(Math.max(summit(x,z,-24,-25,25,1.1), summit(x,z,-6,-35,28,.9)),
            Math.max(summit(x,z,15,-29,21,1), summit(x,z,32,-15,23,.85)));
        double side = Math.max(summit(x,z,-25,4,12,1.2), summit(x,z,22,14,9,.9));
        int h = (int)Math.floor(Math.max(side, ridge) + (ridge > 1 || side > 1 ? wave : .9 + wave*.4));
        if (z >= -19 && Math.abs(x-stream(z)) < 2.3) return -1;
        return h;
    }

    private void build() {
        for (int z = -43; z <= 23; z++) for (int x = -37; x <= 37; x++) landscapeColumn(x,z);
        for (int z = -32; z <= 17; z += 4) for (int x = -29; x <= 29; x += 4) {
            int px = x + random.nextInt(3), pz = z + random.nextInt(3);
            if (nearBed(px,pz,4) || px > -3 && px < 17 && pz > -13 && pz < 15) continue;
            int h = altitude(px,pz);
            if (h < 0 || h > 15 || random.nextDouble() > .57) continue;
            wildSpruce(at(px,h+1,pz), 5 + random.nextInt(5));
        }
        bridge(-5,-4);
        lodge();
        for (int i = 0; i < BEDS.size(); i++) plantSpecimen(BEDS.get(i),i);
        machines();
        // Real footings keep both side views available to walking visitors.
        set(at(-5,0,4), Blocks.MOSSY_COBBLESTONE);
        set(at(-5,1,4), Blocks.MOSSY_COBBLESTONE);
        set(at(10,1,-1), Blocks.POLISHED_ANDESITE);
        set(at(-1,0,3), Blocks.GRAVEL);
        level.removeBlock(at(-1,1,3), false);
        // A low belvedere and a descending footpath put every camera on supporting blocks.
        for (int i = 0; i < 4; i++) for (int x = 7; x <= 9; x++)
            for (int y = 0; y <= 4-i; y++) set(at(x,y,13-i), (i+x)%3==0 ? Blocks.MOSSY_COBBLESTONE : Blocks.ANDESITE);
        set(at(8,4,13), Blocks.POLISHED_ANDESITE);
        var chestPos = at(7, 4, 12);
        level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState().setValue(
            net.minecraft.world.level.block.ChestBlock.FACING, Direction.SOUTH));
        var supplies = (Container) level.getBlockEntity(chestPos);
        List<ItemStack> kit = List.of(new ItemStack(SnowEcology.STAFF), new ItemStack(ConnectionRod.ITEM),
            new ItemStack(Items.SNOWBALL, 8), new ItemStack(Items.GRAVEL, 4), new ItemStack(Items.SNOW, 4),
            new ItemStack(Items.SWEET_BERRIES, 4), new ItemStack(Items.SPRUCE_SAPLING, 4), new ItemStack(Items.TORCH, 4),
            new ItemStack(Items.PACKED_ICE, 2), new ItemStack(Items.OAK_PLANKS, 16), new ItemStack(Items.GOLD_NUGGET, 8),
            new ItemStack(Items.CHORUS_FRUIT, 4), new ItemStack(Items.SPRUCE_PLANKS), new ItemStack(Items.KELP),
            new ItemStack(Items.BOOK), new ItemStack(Items.AMETHYST_SHARD));
        for (int i=0; i<kit.size(); i++) supplies.setItem(i, kit.get(i));
        var journal = new ItemStack(Items.WRITTEN_BOOK);
        List<String> pages = List.of(
            "雪径路书\n\n沿石阶下山。中央兽域在 32, 140, 32。准星看地力，空手或持凝晶轻采。每采一枚扣 28 地力，20 以下（含）留下伤痕。",
            "霜土照料\n\n用杖点覆雪砂砾。露天摆火与水或冰，苏醒后给甜浆果和云杉苗，让兔、狐或山羊靠近。伤痕可休养，也可主手杖、副手雪球，潜行行祭。",
            "营地工坊\n\n晶脉在 35, 141, 28，转换台在北面。西北投料、东北放燃料或源本、南边取出。目标实物点中心，或以杖点顶面选目标。空手点中心开工。",
            "Field notes\n\nDescend the stone steps to the refuge at 32, 140, 32. Aim at the soil to check fertility. Each crystal harvest costs 28. A scar opens at 20 or less.",
            "Garden care\n\nTouch snow-covered gravel with the staff. Add warmth and water or ice, then berries, a spruce sapling and a cold-country animal. Rest scarred soil or crouch-use the staff with a snowball off hand.",
            "The workshop\n\nFind the vein at 35, 141, 28. Northwest takes material, northeast takes fuel or a sample. Collect on the south edge. Touch the centre with a product sample or use the staff on top. An empty-hand touch starts work.");
        journal.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("雪径路书 · Field Notes"),
            "冻土营地", 0, pages.stream().map(page -> Filterable.<Component>passThrough(Component.literal(page))).toList(), true));
        supplies.setItem(18, journal);
        supplies.setChanged();
        keeper.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static void checkCamp(ServerLevel level) {
        var spawn = at(8, 5, 13);
        if (!level.getRespawnData().pos().equals(spawn) || !level.getBlockState(spawn.below()).is(Blocks.POLISHED_ANDESITE)
                || !level.isEmptyBlock(spawn) || !level.isEmptyBlock(spawn.above()))
            throw new AssertionError("Camp spawn lacks safe footing and headroom");
        if (!(level.getBlockEntity(at(7, 4, 12)) instanceof Container camp)
                || !camp.getItem(0).is(SnowEcology.STAFF) || !camp.getItem(1).is(ConnectionRod.ITEM))
            throw new AssertionError("Missing the two field tools in the trailhead chest");
    }

    private void landscapeColumn(int x, int z) {
        int h = altitude(x,z);
        boolean frosty = random.nextDouble() < (h > 7 ? .78 : .52);
        boolean bed = nearBed(x,z,3);
        boolean river = !bed && z >= -19 && Math.abs(x-stream(z)) < 2.3;
        for (int y=-5; y<h; y++)
            set(at(x,y,z), y >= h-1 && h < 8 ? Blocks.DIRT : y%7 == 0 ? Blocks.TUFF : Blocks.STONE);
        var ground = at(x,h,z);
        if (river) {
            set(ground, random.nextInt(4)==0 ? Blocks.CLAY : Blocks.GRAVEL);
            set(ground.above(), Math.abs(x-stream(z)) > 1.4 && random.nextBoolean() ? Blocks.ICE : Blocks.WATER);
        } else if (h > 7) {
            set(ground, frosty ? Blocks.SNOW_BLOCK : random.nextBoolean() ? Blocks.ANDESITE : Blocks.STONE);
        } else {
            int noise = random.nextInt(11);
            Block soil = bed ? Blocks.GRAVEL : noise < 3 ? Blocks.PODZOL : noise < 6 ? Blocks.MOSS_BLOCK
                : noise < 8 ? Blocks.GRAVEL : Blocks.GRASS_BLOCK;
            set(ground,soil);
            if (frosty) set(ground.above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,1 + random.nextInt(2)));
            else if (!bed && noise == 5) set(ground.above(), Blocks.FERN);
            else if (!bed && noise == 2 && Math.abs(x-stream(z)) < 4) set(ground.above(), Blocks.MOSSY_COBBLESTONE_SLAB);
        }
    }

    private void wildSpruce(BlockPos base, int height) {
        for (int y=0; y<height; y++) set(base.above(y), Blocks.SPRUCE_LOG);
        var needles = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
        for (int y=2; y<=height; y++) {
            int radius = y==height ? 0 : (height-y+1)/3 + (y%2);
            for (int x=-radius; x<=radius; x++) for (int z=-radius; z<=radius; z++) {
                if (x==0 && z==0 && y<height || Math.abs(x)+Math.abs(z)>radius+1) continue;
                BlockPos leaf = base.offset(x,y,z);
                set(leaf,needles);
                if (y==height || radius>=2 && Math.abs(x)+Math.abs(z)>=radius && random.nextDouble()<.42)
                    set(leaf.above(),Blocks.SNOW);
            }
        }
    }

    private void bridge(int bx, int bz) {
        for (int x=-3; x<=3; x++) for (int z=-1; z<=1; z++) {
            var p = at(bx+x,1,bz+z);
            set(p, Blocks.SPRUCE_SLAB);
            if (Math.abs(x)==2 && Math.abs(z)==1) {
                set(p.below(),Blocks.STRIPPED_SPRUCE_LOG);
                set(p,Blocks.STRIPPED_SPRUCE_LOG);
                set(p.above(),Blocks.SPRUCE_FENCE);
                set(p.above(2),Blocks.LANTERN);
            }
        }
    }

    private void lodge() {
        // The partial stone arch frames the west slope; exposed timbers cast a serrated silhouette.
        for(int x : new int[]{-3,2}) {
            for(int y=1; y<=4; y++) set(at(x,y,-9),y==1 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS);
            set(at(x,5,-9),Blocks.SPRUCE_LOG);
        }
        for(int x=-2; x<=1; x++) set(at(x,5,-9),Blocks.DARK_OAK_SLAB);
        var lamp=at(-1,4,-9);
        set(lamp,Blocks.IRON_CHAIN);
        set(lamp.below(),Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true));
        for(int x : new int[]{2,10}) {
            for(int y=1; y<=3; y++) set(at(x,y,-10),Blocks.STRIPPED_SPRUCE_LOG);
            set(at(x,4,-10),Blocks.SPRUCE_SLAB);
        }
        for(int x=3; x<10; x++) {
            set(at(x,4,-10),Blocks.DARK_OAK_SLAB);
            if(x%3==0) set(at(x,3,-10),Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true));
        }
    }

    private void plantSpecimen(BlockPos pos, int desired) {
        set(pos,Blocks.GRAVEL);
        set(pos.above(),Blocks.SNOW);
        // Give each planting two clear beds; existing paths, buildings and other habitats are never replaced.
        for(Direction dir : Direction.Plane.HORIZONTAL) {
            var bed=pos.relative(dir,2);
            set(bed,Blocks.PODZOL);
            level.removeBlock(bed.above(),false);
        }
        keeper.snapTo(pos.getX()+.5,pos.getY()+1,pos.getZ()+1.5);
        interact(pos,new ItemStack(SnowEcology.STAFF));
        var habitat = (FrostHabitatBlockEntity)level.getBlockEntity(pos);
        if(habitat==null) throw new AssertionError("Staff did not found " + pos);
        if(desired==0) return;
        set(pos.offset(-2,0,1),Blocks.WATER);
        if (desired==4) set(pos.offset(2,1,3), Blocks.CAMPFIRE);
        else set(pos.offset(-2,1,2), Blocks.LANTERN);
        advance(habitat,1);
        if(desired>=2) { interact(pos,new ItemStack(Items.SWEET_BERRIES)); advance(habitat,2); }
        if(desired>=3) { interact(pos,new ItemStack(Items.SPRUCE_SAPLING)); advance(habitat,3); }
        if(desired<4) return;
        // The scar's fox and the healthy garden's rabbit inhabit different basins.
        var visitor = desired == 4 ? EntityTypes.RABBIT.spawn(level,pos.south().above(),EntitySpawnReason.COMMAND)
            : EntityTypes.FOX.spawn(level,pos.east().above(),EntitySpawnReason.COMMAND);
        if(visitor==null) throw new AssertionError("Missing refuge visitor");
        visitor.setPersistenceRequired();
        advance(habitat,4);
        while(habitat.condensates()<3) {
            for(int i=0; i<6; i++) habitat.pulse(level);
            if(!habitat.wildlife()) throw new AssertionError("Refuge lost its habitat conditions");
        }
        if(desired==5) {
            for(int i=0; i<3 && habitat.stage()==4; i++) interact(pos,ItemStack.EMPTY);
            if(habitat.stage()!=5) throw new AssertionError("Expected a scar after heavy harvest");
            var goat=EntityTypes.GOAT.spawn(level,pos.south().above(),EntitySpawnReason.COMMAND);
            if(goat!=null) goat.setPersistenceRequired();
        }
    }

    private void advance(FrostHabitatBlockEntity plot,int goal) {
        for(int i=0; i<12 && plot.stage()!=goal; i++) plot.pulse(level);
        if(plot.stage()!=goal) throw new AssertionError("Garden did not reach " + goal + " at " + plot.getBlockPos());
    }

    private void interact(BlockPos pos,ItemStack held) {
        keeper.setItemInHand(InteractionHand.MAIN_HAND,held);
        SnowEcology.interact(keeper,level,InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
    }

    private void machines() {
        for(int i=0;i<3;i++) {
            var block = List.of(ConversionTables.BLACK_GOLD, ConversionTables.END, ConversionTables.SCULK).get(i);
            BlockPos station = at(3+i*3,1,-8);
            set(station.below(),Blocks.POLISHED_DEEPSLATE);
            level.setBlockAndUpdate(station,block.defaultBlockState());
            var table=(ConversionTableBlockEntity)level.getBlockEntity(station);
            var supply=station.below(2);
            var output=station.below().east();
            level.setBlockAndUpdate(supply,Blocks.BARREL.defaultBlockState());
            level.setBlockAndUpdate(output,Blocks.BARREL.defaultBlockState());
            var bin=(Container)level.getBlockEntity(supply);
            for(int slot=0;slot<bin.getContainerSize();slot++) bin.setItem(slot,new ItemStack(Items.OAK_PLANKS,64));
            table.links.toggle(level,station,supply,Direction.UP,true);
            table.links.toggle(level,station,output,Direction.UP,false);
            table.inputMode=1;
            table.setItem(0,new ItemStack(Items.OAK_PLANKS));
            if(i<2) table.setItem(1,new ItemStack(i==0 ? Items.GOLD_NUGGET : Items.CHORUS_FRUIT,64));
            else chargeSoulBed(station, table);
            if(i>0) table.target=BuiltInRegistries.ITEM.getKey(i==1 ? Items.BIRCH_PLANKS : Items.SPRUCE_PLANKS);
            table.setRunning(true,keeper);
        }
        level.setBlockAndUpdate(SOURCE,GrowthBlocks.CRYSTAL.defaultBlockState());
        level.setBlockAndUpdate(PEDESTAL,GrowthBlocks.CATALYST.defaultBlockState());
        for(int i=0;i<4;i++) {
            var conductor=SOURCE.west(i+1);
            var mother=conductor.north();
            level.setBlockAndUpdate(conductor,Blocks.AMETHYST_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(mother,Blocks.BUDDING_AMETHYST.defaultBlockState());
            level.setBlockAndUpdate(mother.above(),Blocks.MEDIUM_AMETHYST_BUD.defaultBlockState()
                .setValue(AmethystClusterBlock.FACING,Direction.UP));
            level.setBlockAndUpdate(conductor.below(),Blocks.CALCITE.defaultBlockState());
            level.setBlockAndUpdate(mother.below(),Blocks.SMOOTH_BASALT.defaultBlockState());
        }
        var pedestal=(CatalystPedestalBlockEntity)level.getBlockEntity(PEDESTAL);
        pedestal.setItem(0,new ItemStack(Items.SPRUCE_SAPLING));
        pedestal.setItem(CatalystPedestalBlockEntity.SOURCE_SLOT,new ItemStack(Items.SPRUCE_LOG));
        WorldTuning.apply(pedestal,BuiltInRegistries.ITEM.getKey(Items.SPRUCE_LOG));
        pedestal.toggleRunning(keeper);
        if(!pedestal.running()) throw new AssertionError("Gallery pedestal failed to start");
    }

    private void chargeSoulBed(BlockPos station, ConversionTableBlockEntity table) {
        var ground = station.below().south(2);
        for (int i = 0; i <= 2; i++) set(station.below().south(i), Blocks.SCULK);
        level.removeBlock(ground.above(), false);
        for (int i = 0; i < 3; i++) {
            var mob = EntityTypes.ZOMBIE.spawn(level, ground.above(), EntitySpawnReason.COMMAND);
            if (mob == null) throw new AssertionError("Could not spawn a visitor to the gallery soul bed");
            mob.setBaby(false);
            mob.snapTo(Vec3.atBottomCenterOf(ground.above()));
            mob.hurtServer(level, level.damageSources().playerAttack(keeper), 1000);
        }
        if (table.deaths <= 0) throw new AssertionError("The gallery's physical soul bed failed to charge its table");
        var surface = new net.minecraft.world.phys.AABB(ground).inflate(3);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, surface)
            .forEach(net.minecraft.world.entity.Entity::discard);
        level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, surface)
            .forEach(net.minecraft.world.entity.Entity::discard);
    }

    private void set(BlockPos pos,Block block) { set(pos,block.defaultBlockState()); }
    private void set(BlockPos pos,BlockState state) { level.setBlock(pos,state,GENERATE); }
}
