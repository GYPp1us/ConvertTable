package com.example.converttable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;

/** A full succession, both restoration paths and physical growth-budget integration in a real loaded world. */
final class FrostEcologyGameTest {
    static final BlockPos PLOT = new BlockPos(25, 120, 25);
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private FrostEcologyGameTest() {}

    static void run(MinecraftServer server) {
        var level = server.overworld();
        var player = server.getPlayerList().getPlayers().getFirst();
        var oldMode = player.gameMode();
        var main = player.getMainHandItem().copy();
        var off = player.getOffhandItem().copy();
        try {
            player.setGameMode(GameType.SURVIVAL);
            prepareGround(level);
            click(level, player, PLOT.above(), new ItemStack(SnowEcology.STAFF));
            var plot = (FrostHabitatBlockEntity) level.getBlockEntity(PLOT);
            check(plot != null && plot.stage() == 0, "covered gravel was not founded");
            check(done(player, "foundation"), "foundation advancement");
            pulse(level, plot, 4);
            check(plot.progress() == 0 && !plot.warm() && !plot.wet(), "barren soil advanced without a climate");
            level.setBlockAndUpdate(PLOT.offset(-2, 1, -2), Blocks.CAMPFIRE.defaultBlockState());
            pulse(level, plot, 4);
            check(plot.warm() && !plot.wet() && plot.progress() == 0, "heat alone awakened the soil");
            level.setBlockAndUpdate(PLOT.offset(2, 0, 2), Blocks.PACKED_ICE.defaultBlockState());
            level.setBlockAndUpdate(PLOT.above(2), Blocks.STONE.defaultBlockState());
            pulse(level, plot, 4);
            check(plot.wet() && !plot.openSky() && plot.progress() == 0, "indoors awakened the soil");
            level.removeBlock(PLOT.above(2), false);
            level.setBlockAndUpdate(PLOT.above(), Blocks.SNOW.defaultBlockState());
            pulse(level, plot, 3);
            check(plot.openSky() && plot.stage() == 1 && done(player, "awaken"), "snow-covered living earth succession");
            click(level, player, PLOT, new ItemStack(Items.SPRUCE_SAPLING));
            check(player.getMainHandItem().is(Items.SPRUCE_SAPLING), "premature sapling consumed");
            click(level, player, PLOT.above(), new ItemStack(Items.SWEET_BERRIES));
            check(player.getMainHandItem().isEmpty(), "berry cutting not spent");
            level.removeBlock(PLOT.above(), false);
            pulse(level, plot, 4);
            check(plot.stage() == 2 && done(player, "shrub"), "berry succession");
            click(level, player, PLOT, new ItemStack(Items.SPRUCE_SAPLING));
            check(player.getMainHandItem().isEmpty(), "sapling not spent");
            pulse(level, plot, 6);
            check(plot.stage() == 3 && done(player, "grove"), "spruce succession");
            pulse(level, plot, 3);
            check(plot.progress() == 0 && !plot.wildlife(), "refuge opened without wildlife");
            var rabbit = EntityTypes.RABBIT.spawn(level, PLOT.west().above(), EntitySpawnReason.COMMAND);
            check(rabbit != null, "could not place the refuge visitor");
            rabbit.setHealth(rabbit.getMaxHealth() - 2);
            rabbit.setNoAi(true);
            rabbit.setPersistenceRequired();
            pulse(level, plot, 3);
            check(plot.stage() == 4 && plot.wildlife() && done(player, "refuge"), "wildlife succession");
            check(rabbit.getHealth() == rabbit.getMaxHealth(), "refuge did not heal its visitor");
            checkFoxBite(level, player, true);

            var mother = PLOT.offset(-2, 0, 2);
            var sourcePos = mother.west();
            level.removeBlock(mother.above(), false);
            level.setBlockAndUpdate(mother, Blocks.BUDDING_AMETHYST.defaultBlockState());
            level.setBlockAndUpdate(sourcePos, GrowthBlocks.CRYSTAL.defaultBlockState());
            var source = (CrystalTableBlockEntity) level.getBlockEntity(sourcePos);
            check(source.snapshot().available() == 0, "empty mother supplied growth");
            pulse(level, plot, 2);
            level.removeBlock(PLOT.offset(2, 0, 2), false);
            pulse(level, plot, 6);
            check(!plot.wet() && plot.progress() == 2 && plot.condensates() == 0, "a dry habitat kept condensing");
            level.setBlockAndUpdate(PLOT.offset(2, 0, 2), Blocks.PACKED_ICE.defaultBlockState());
            // Water restores the climate and the same in-progress harvest advances one pulse.
            pulse(level, plot, 1);
            var data = plot.saveWithFullMetadata(server.registryAccess());
            level.removeBlockEntity(PLOT);
            plot = (FrostHabitatBlockEntity) BlockEntity.loadStatic(PLOT, level.getBlockState(PLOT), data, server.registryAccess());
            check(plot != null && plot.progress() == 3 && plot.stage() == 4 && plot.warm() && plot.wildlife(),
                "habitat lost its in-progress season on reload");
            level.setBlockEntity(plot);
            pulse(level, plot, 15);
            check(plot.condensates() == 3 && source.snapshot().available() > 0, "condensation did not nourish a real crystal network");
            pulse(level, plot, 6);
            check(plot.condensates() == 3, "unbounded crystal stock");

            var update = plot.getUpdateTag(server.registryAccess());
            check(!update.contains("Founder") && update.getIntOr("Condensates", -1) == 3, "public update tag");
            player.setItemInHand(MAIN, ItemStack.EMPTY);
            int harvestBefore = player.getInventory().countItem(SnowEcology.TERROIR_CRYSTAL);
            for (int i = 0; i < 3; i++) click(level, player, PLOT, player.getMainHandItem());
            check(plot.stage() == 5 && plot.fertility() <= 20 && plot.condensates() == 0, "overharvest did not scar soil");
            checkFoxBite(level, player, false);
            check(player.getInventory().countItem(SnowEcology.TERROIR_CRYSTAL) == harvestBefore + 3, "harvest count was not conserved");
            check(done(player, "harvest") && done(player, "scar"), "harvest/scar guidance");
            pulse(level, plot, 17);
            check(plot.stage() == 5 && plot.progress() == 17, "premature natural recovery");
            pulse(level, plot, 1);
            check(plot.stage() == 1 && plot.fertility() == 48 && done(player, "restore"), "rest recovery");
            pulse(level, plot, 4 + 6 + 3 + 18);
            check(plot.stage() == 4 && plot.condensates() == 3, "surviving trees did not permit regrowth");
            for (int i = 0; i < 3 && plot.stage() == 4; i++) click(level, player, PLOT, ItemStack.EMPTY);
            check(plot.stage() == 5, "second overharvest did not leave a scar");
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            click(level, player, PLOT, new ItemStack(SnowEcology.STAFF));
            check(plot.stage() == 5, "free ritual without snow");
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SNOWBALL));
            click(level, player, PLOT, new ItemStack(SnowEcology.STAFF));
            check(plot.stage() == 1 && plot.fertility() == 68 && player.getOffhandItem().isEmpty(), "snow rite cost or restoration");
            player.setShiftKeyDown(false);
            pulse(level, plot, 4 + 6 + 3 + 18);
            check(plot.stage() == 4 && plot.condensates() == 3, "post-rite sanctuary");
            var livingBush = BlockPos.of(plot.saveWithFullMetadata(server.registryAccess()).getLongOr("Bush", 0));
            level.removeBlock(livingBush, false);
            pulse(level, plot, 1);
            check(plot.stage() == 1 && plot.condensates() == 0, "removing a real plant did not interrupt the community");
            click(level, player, PLOT, new ItemStack(Items.SWEET_BERRIES));
            pulse(level, plot, 4 + 6 + 3 + 18);
            check(plot.stage() == 4 && plot.condensates() == 3, "replacement cutting did not restore the garden");
            FrostHarvestRecipesGameTest.run(level, player, plot);
            ConvertTable.LOGGER.info("FROST_ECOLOGY_PASS: 6 phases; physical shrub, spruce and healed rabbit; 3 crystals; growth network {} microfactors/s; rest 18 pulses; paid snow rite; saved progress; eight advancements", source.snapshot().available());
        } finally {
            player.setShiftKeyDown(false);
            player.setItemInHand(MAIN, main);
            player.setItemInHand(InteractionHand.OFF_HAND, off);
            player.setGameMode(oldMode);
        }
    }

    private static void prepareGround(ServerLevel level) {
        for (int x = -6; x <= 6; x++) for (int z = -5; z <= 5; z++) {
            int radius = x*x + z*z;
            if (radius > 34) continue;
            var soil = PLOT.offset(x, 0, z);
            for (int y = 1; y <= 5; y++) level.removeBlock(soil.above(y), false);
            level.setBlockAndUpdate(soil.below(2), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(soil.below(), Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(soil, (radius < 15 ? Blocks.GRAVEL : Blocks.PODZOL).defaultBlockState());
            if (radius >= 5 && (x*z & 1) == 0) level.setBlockAndUpdate(soil.above(), Blocks.SNOW.defaultBlockState());
        }
        level.setBlockAndUpdate(PLOT.above(), Blocks.SNOW.defaultBlockState());
    }

    private static void checkFoxBite(ServerLevel level, ServerPlayer player, boolean sheltered) {
        var rabbit = EntityTypes.RABBIT.spawn(level, PLOT.south().above(), EntitySpawnReason.COMMAND);
        var fox = EntityTypes.FOX.spawn(level, PLOT.south(2).above(), EntitySpawnReason.COMMAND);
        check(rabbit != null && fox != null, "failed to spawn the predator and its visitor");
        try {
            float baseline = rabbit.getHealth();
            fox.setItemInHand(MAIN, ItemStack.EMPTY);
            boolean hit = fox.doHurtTarget(level, rabbit);
            check(hit != sheltered && (sheltered ? rabbit.getHealth() == baseline : rabbit.getHealth() < baseline),
                "fox bite did not follow the health of the refuge");
            if (sheltered) {
                rabbit.snapTo(Vec3.atBottomCenterOf(PLOT.east(8).above()));
                fox.snapTo(Vec3.atBottomCenterOf(PLOT.east(7).above()));
                check(fox.doHurtTarget(level, rabbit) && rabbit.getHealth() < baseline,
                    "refuge protected a rabbit outside six blocks");
                var other = EntityTypes.RABBIT.spawn(level, PLOT.south().above(), EntitySpawnReason.COMMAND);
                check(other != null, "could not place the visitor for the player attack");
                try {
                    check(other.hurtServer(level, level.damageSources().playerAttack(player), 1F)
                        && other.getHealth() < other.getMaxHealth(), "refuge interfered with a player's attack");
                } finally {
                    other.discard();
                }
            } else {
                ConvertTable.LOGGER.info("FROST_WILDLIFE_SHELTER_PASS: actual fox bite blocked inside a mature refuge, allowed outside and on scarred soil; player damage retained");
            }
        } finally {
            rabbit.discard();
            fox.discard();
        }
    }

    private static void click(ServerLevel level, ServerPlayer player, BlockPos pos, ItemStack stack) {
        player.setItemInHand(MAIN, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        check(SnowEcology.interact(player, level, MAIN, hit).consumesAction(), "unhandled interaction at " + pos);
    }

    private static void pulse(ServerLevel level, FrostHabitatBlockEntity plot, int count) {
        for (int i = 0; i < count; i++) plot.pulse(level);
    }

    private static boolean done(ServerPlayer player, String step) {
        var advancement = player.level().getServer().getAdvancements().get(ConvertTable.id("ecology/" + step));
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError("Frost ecology: " + message);
    }
}
