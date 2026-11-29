package com.example.converttable;

import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
            mc.options.renderDistance().set(5);
            mc.options.simulationDistance().set(5);
            mc.options.framerateLimit().set(30);
            mc.options.fov().set(61);
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
        });
        try (var world = context.worldBuilder().create()) {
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
            picture(context, "gallery-01-frost-cirque");
            // Set the clock shortly before sunset; low light remains on the leaves, snow, stones and tools.
            server.runCommand("time set 12110");
            server.runCommand("tp @a 32.35 141.15 35.85 facing 32.58 141.5 32.30");
            context.waitTicks(16);
            world.getConnection().waitForChunksRender();
            picture(context, "gallery-02-sanctuary-at-dusk");
            server.runCommand("tp @a 32.35 141.15 35.85 facing 33.05 141.5 31.85");
            context.waitTicks(8);
            captureDuskMotion(context);
            server.runCommand("time set 13400");
            server.runCommand("tp @a 38.20 141.20 31.45 facing 35.7 142.05 28.40");
            context.waitFor(mc -> mc.level.getBlockEntity(PEDESTAL) instanceof WorldView.Source source
                && source.worldView().running() && source.worldView().available() > 0, 220);
            context.waitTicks(10);
            world.getConnection().waitForChunksRender();
            picture(context, "gallery-03-working-crystal-vein");
            server.runCommand("time set 23200");
            server.runCommand("tp @a 41.25 141.4 27.65 facing 38.8 141.9 23.2");
            context.waitTicks(16);
            world.getConnection().waitForChunksRender();
            picture(context, "gallery-04-ritual-terrace");
            server.runCommand("time set 11500");
            server.runCommand("tp @a 32.5 141.1 35.4 facing 32.5 140.5 32.5");
            context.runOnClient(mc -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
            server.runCommand("item replace entity @a weapon.mainhand with convert_table:snow_rite_staff");
            context.getInput().lookAt(ORIGIN);
            context.waitTicks(10);
            picture(context, "gallery-05-observe-living-earth");
            server.runCommand("time set 2200");
            server.runCommand("tp @a 40.45 145 45.4 facing 30.5 143.3 25.8");
            server.runOnServer(game -> game.saveEverything(true, true, false));
            ConvertTable.LOGGER.info("FROST_GALLERY_SAVE {}", world.getWorldSave().getSaveDirectory().toAbsolutePath());
        }
        ConvertTable.LOGGER.info("FROST_GALLERY_PASS: six cultivated specimens and five scenic photographs");
    }

    private static void picture(ClientGameTestContext context, String name) {
        context.takeScreenshot(TestScreenshotOptions.of(name).withSize(1440, 900));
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
        // A low belvedere and a descending footpath put every camera on supporting blocks.
        for (int i = 0; i < 4; i++) for (int x = 7; x <= 9; x++)
            for (int y = 0; y <= 4-i; y++) set(at(x,y,13-i), (i+x)%3==0 ? Blocks.MOSSY_COBBLESTONE : Blocks.ANDESITE);
        set(at(8,4,13), Blocks.POLISHED_ANDESITE);
        keeper.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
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
        set(pos.offset(-2,1,2),desired==4 ? Blocks.CAMPFIRE : Blocks.LANTERN);
        advance(habitat,1);
        if(desired>=2) { interact(pos,new ItemStack(Items.SWEET_BERRIES)); advance(habitat,2); }
        if(desired>=3) { interact(pos,new ItemStack(Items.SPRUCE_SAPLING)); advance(habitat,3); }
        if(desired<4) return;
        var rabbit=EntityTypes.RABBIT.spawn(level,pos.south().above(),EntitySpawnReason.COMMAND);
        if(rabbit==null) throw new AssertionError("Missing refuge visitor");
        rabbit.setPersistenceRequired();
        advance(habitat,4);
        while(habitat.condensates()<3) {
            for(int i=0; i<6; i++) habitat.pulse(level);
            if(!habitat.wildlife()) throw new AssertionError("Refuge lost its habitat conditions");
        }
        if(desired==5) {
            for(int i=0; i<3 && habitat.stage()==4; i++) interact(pos,ItemStack.EMPTY);
            if(habitat.stage()!=5) throw new AssertionError("Expected a scar after heavy harvest");
        } else {
            var fox=EntityTypes.FOX.spawn(level,pos.west(3).above(),EntitySpawnReason.COMMAND);
            if(fox!=null) fox.setPersistenceRequired();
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
            else table.deaths=4096;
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

    private void set(BlockPos pos,Block block) { set(pos,block.defaultBlockState()); }
    private void set(BlockPos pos,BlockState state) { level.setBlock(pos,state,GENERATE); }
}
