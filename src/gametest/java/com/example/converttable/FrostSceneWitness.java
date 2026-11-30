package com.example.converttable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;

/** Other stations and the soil change after the second player starts watching the chunk. */
final class FrostSceneWitness {
    private static final BlockPos GOLD = new BlockPos(37, 100, 38);
    private static final BlockPos SOUL = GOLD.east(2);
    private static final BlockPos CRYSTAL = GOLD.east(4);
    private static final BlockPos PEDESTAL = CRYSTAL.east();
    private static final BlockPos SOIL = new BlockPos(37, 100, 41);
    private static volatile boolean bloomSeen;

    private FrostSceneWitness() {}

    static void build(ServerLevel level) {
        level.setBlockAndUpdate(GOLD, ConversionTables.BLACK_GOLD.defaultBlockState());
        var gold = (ConversionTableBlockEntity) level.getBlockEntity(GOLD);
        gold.setItem(0, new ItemStack(Items.OAK_PLANKS, 6));
        gold.setItem(1, new ItemStack(Items.GOLD_NUGGET, 3));
        level.setBlockAndUpdate(SOUL, ConversionTables.SCULK.defaultBlockState());
        var sculk = (ConversionTableBlockEntity) level.getBlockEntity(SOUL);
        sculk.deaths = 96;
        sculk.setItem(3, new ItemStack(Items.BONE_MEAL, 4));
        sculk.setChanged();

        var mother = CRYSTAL.north();
        level.setBlockAndUpdate(mother, Blocks.BUDDING_AMETHYST.defaultBlockState());
        level.setBlockAndUpdate(mother.above(), Blocks.SMALL_AMETHYST_BUD.defaultBlockState()
            .setValue(AmethystClusterBlock.FACING, Direction.UP));
        level.setBlockAndUpdate(CRYSTAL, GrowthBlocks.CRYSTAL.defaultBlockState());
        level.setBlockAndUpdate(PEDESTAL, GrowthBlocks.CATALYST.defaultBlockState());
        var pedestal = (CatalystPedestalBlockEntity) level.getBlockEntity(PEDESTAL);
        pedestal.setItem(0, new ItemStack(Items.OAK_SAPLING));
        pedestal.setItem(CatalystPedestalBlockEntity.SOURCE_SLOT, new ItemStack(Items.OAK_LOG));
        WorldTuning.apply(pedestal, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.OAK_LOG));
        pedestal.setChanged();

        level.setBlockAndUpdate(SOIL.east(), Blocks.LANTERN.defaultBlockState());
        level.setBlockAndUpdate(SOIL.north(), Blocks.PACKED_ICE.defaultBlockState());
        level.setBlockAndUpdate(SOIL, SnowEcology.HABITAT.defaultBlockState());
        var habitat = (FrostHabitatBlockEntity) level.getBlockEntity(SOIL);
        for (int i = 0; i < 3; i++) habitat.pulse(level);
        if (habitat.stage() != FrostHabitatBlockEntity.AWAKE)
            throw new AssertionError("Witness garden did not awaken");
    }

    static void observeParticle(ClientboundLevelParticlesPacket packet) {
        if (packet.particle().getType() == PixelParticles.LEAF && packet.count() == 5
                && Math.abs(packet.x() - (SOIL.getX() + .5)) < .001
                && Math.abs(packet.y() - (SOIL.getY() + 1.19)) < .001
                && Math.abs(packet.z() - (SOIL.getZ() + .5)) < .001)
            bloomSeen = true;
    }

    static boolean visible(Level level) {
        return bloomSeen && level.getBlockEntity(GOLD) instanceof ConversionTableBlockEntity gold
            && gold.getItem(0).is(Items.OAK_PLANKS) && gold.getItem(0).getCount() == 6 && gold.getItem(1).getCount() == 3
            && level.getBlockEntity(SOUL) instanceof ConversionTableBlockEntity sculk
            && sculk.getItem(3).is(Items.BONE_MEAL) && sculk.worldView().souls() == 96
            && level.getBlockEntity(CRYSTAL) instanceof CrystalTableBlockEntity crystal
            && crystal.worldView().available() > 0 && crystal.worldView().inputs() == 1
            && level.getBlockEntity(PEDESTAL) instanceof CatalystPedestalBlockEntity pedestal
            && pedestal.getItem(0).is(Items.OAK_SAPLING) && pedestal.getItem(10).is(Items.OAK_LOG)
            && pedestal.worldView().target().getPath().equals("oak_log")
            && level.getBlockEntity(SOIL) instanceof FrostHabitatBlockEntity habitat
            && habitat.stage() == FrostHabitatBlockEntity.AWAKE && habitat.warm() && habitat.wet() && habitat.openSky();
    }
}
