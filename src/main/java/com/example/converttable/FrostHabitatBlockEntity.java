package com.example.converttable;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Five-second phenology pulses stop entirely on chunk unload. No wall-clock catch-up. */
public final class FrostHabitatBlockEntity extends BlockEntity {
    static final int BARREN = 0, AWAKE = 1, SHRUB = 2, GROVE = 3, REFUGE = 4, SCAR = 5;
    private static final String[] MILESTONES = {"foundation", "awaken", "shrub", "grove", "refuge", "scar", "restore"};
    private static final int[] COLORS = {0xB7C9D0, 0x8DE2CE, 0xB0E58A, 0x7CE6CB, 0xBBD9FF, 0xAE7186};
    private static final int[] PULSES = {3, 4, 6, 3, 6, 18};
    private int progress, fertility = 80, stock, quiet;
    private boolean warm, wet, sky, wildlife;
    private BlockPos bush, tree;
    private UUID founder;
    private int pendingMilestones;
    private long riteStartedAt = -1;
    private float riteYaw;

    public FrostHabitatBlockEntity(BlockPos pos, BlockState state) { super(SnowEcology.HABITAT_ENTITY, pos, state); }
    public int stage() { return getBlockState().getValue(FrostHabitatBlock.STAGE); }
    public int progress() { return progress; }
    public int requiredProgress() { return PULSES[stage()]; }
    public int fertility() { return fertility; }
    public int condensates() { return stock; }
    public boolean warm() { return warm; }
    public boolean wet() { return wet; }
    public boolean openSky() { return sky; }
    public boolean wildlife() { return wildlife; }
    public BlockPos bushPosition() { return bush; }
    public BlockPos treePosition() { return tree; }
    public long riteStartedAt() { return riteStartedAt; }
    public float riteYaw() { return riteYaw; }

    void founded(ServerLevel level, ServerPlayer player) {
        founder = player.getUUID();
        milestone(level, BARREN);
        refreshClimate(level);
        changed(level);
        showStatus(player, level);
        flourish(level, true);
    }

    private void milestone(ServerLevel level, int index) {
        pendingMilestones |= 1 << index;
        deliverCredit(level);
    }

    private void deliverCredit(ServerLevel level) {
        if (pendingMilestones == 0 || founder == null) return;
        var player = level.getServer().getPlayerList().getPlayer(founder);
        if (player == null) return;
        for (int i = 0; i < MILESTONES.length; i++)
            if ((pendingMilestones & 1 << i) != 0) SnowEcology.award(player, MILESTONES[i]);
        pendingMilestones = 0;
        setChanged();
    }

    static void tick(Level level, BlockPos pos, BlockState state, FrostHabitatBlockEntity habitat) {
        if (level instanceof ServerLevel server && Math.floorMod(level.getGameTime(), 100) ==
                Math.floorMod(pos.hashCode(), 100)) habitat.pulse(server);
    }

    private void refreshClimate(ServerLevel level) {
        var climate = FrostGarden.climate(level, worldPosition);
        warm = climate.warm();
        wet = climate.wet();
        sky = climate.sky();
    }

    void pulse(ServerLevel level) {
        deliverCredit(level);
        boolean previousWarm = warm, previousWet = wet, previousSky = sky, previousWildlife = wildlife;
        refreshClimate(level);
        boolean suitable = warm && wet && sky;
        boolean rooted = FrostGarden.bush(level, bush);
        boolean wooded = FrostGarden.grove(level, tree);
        // A cut plant sends the garden back to its previous community. An unloaded neighbour is not a cut plant.
        if (stage() >= SHRUB && stage() <= REFUGE && bush != null && level.hasChunkAt(bush) && !rooted) {
            retreat(level, AWAKE);
        } else if (stage() >= GROVE && stage() <= REFUGE && tree != null && level.hasChunkAt(tree) && !wooded) {
            retreat(level, SHRUB);
        }
        wildlife = suitable && wooded && rooted && stage() >= GROVE && stage() != SCAR
            && FrostGarden.wildlife(level, worldPosition);
        boolean mutated = previousWarm != warm || previousWet != wet || previousSky != sky || previousWildlife != wildlife;
        if (suitable) {
            if (quiet < 12) { quiet++; mutated = true; }
            else if (stage() != SCAR && fertility < 100) { fertility++; mutated = true; }
            boolean growing = switch (stage()) {
                case BARREN, SCAR -> true;
                case AWAKE -> rooted;
                case SHRUB -> rooted && (wooded || FrostGarden.sapling(level, tree));
                case GROVE -> wildlife;
                case REFUGE -> wildlife && stock < 3;
                default -> false;
            };
            if (growing) {
                progress = Math.min(progress + 1, requiredProgress());
                mutated = true;
                if (progress >= requiredProgress()) finishSeason(level, wooded);
            }
        }
        if (mutated) changed(level);
        if (stage() != BARREN || (warm && wet)) flourish(level, false);
    }

    private void finishSeason(ServerLevel level, boolean wooded) {
        switch (stage()) {
            case BARREN -> advance(level, AWAKE);
            case AWAKE -> {
                level.setBlockAndUpdate(bush, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3));
                advance(level, SHRUB);
            }
            case SHRUB -> {
                if (wooded || FrostGarden.growTree(level, tree)) advance(level, GROVE);
            }
            case GROVE -> advance(level, REFUGE);
            case REFUGE -> {
                stock++;
                progress = 0;
                var bud = FrostGarden.nourish(level, worldPosition);
                if (bud != null) veinTrail(level, bud);
                flourish(level, true);
            }
            case SCAR -> restore(level, false);
            default -> throw new IllegalStateException("Unknown frost habitat stage");
        }
    }

    private void advance(ServerLevel level, int next) {
        progress = 0;
        var nextState = getBlockState().setValue(FrostHabitatBlock.STAGE, next);
        level.setBlockAndUpdate(worldPosition, nextState);
        milestone(level, next);
        flourish(level, true);
    }

    private void restore(ServerLevel level, boolean rite) {
        fertility = rite ? 68 : 48;
        quiet = 0;
        advance(level, AWAKE);
        milestone(level, 6);
    }

    private void retreat(ServerLevel level, int survivingStage) {
        fertility = Math.min(100, fertility + stock);
        stock = 0;
        advance(level, survivingStage);
        changed(level);
    }

    void tend(ServerLevel level, ServerPlayer player, InteractionHand hand) {
        var held = player.getItemInHand(hand);
        if (held.is(SnowEcology.STAFF) && stage() == SCAR && player.isShiftKeyDown()) {
            var offering = player.getOffhandItem();
            refreshClimate(level);
            if (hand != InteractionHand.MAIN_HAND || !offering.is(Items.SNOWBALL) || !warm || !wet || !sky) {
                SnowEcology.message(player, "rite_help");
                return;
            }
            offering.consume(1, player);
            restore(level, true);
            snowRite(level, player);
            SnowEcology.award(player, "restore");
            SnowEcology.message(player, "rite_done");
        } else if (held.is(Items.SWEET_BERRIES) || held.is(Items.SPRUCE_SAPLING)) {
            boolean shrub = held.is(Items.SWEET_BERRIES);
            if (stage() < (shrub ? AWAKE : SHRUB) || stage() == SCAR) { showStatus(player, level); return; }
            var existing = shrub ? bush : tree;
            if (existing != null && (!level.hasChunkAt(existing) || (shrub ? FrostGarden.bush(level, existing)
                    : FrostGarden.grove(level, existing) || FrostGarden.sapling(level, existing)))) {
                showStatus(player, level);
                return;
            }
            var planted = FrostGarden.plant(level, worldPosition, player, shrub, shrub ? tree : bush);
            if (planted == null) { SnowEcology.message(player, "need_room"); return; }
            if (shrub) bush = planted;
            else tree = planted;
            held.consume(1, player);
            level.sendParticles(PixelParticles.LEAF, planted.getX()+.5, planted.getY()+.22, planted.getZ()+.5,
                5, .18, .11, .18, .012);
            SnowEcology.message(player, shrub ? "planted_bush" : "planted_tree");
        } else if ((held.isEmpty() || held.is(SnowEcology.TERROIR_CRYSTAL)) && stage() == REFUGE && stock > 0) {
            stock--;
            fertility = Math.max(0, fertility - 28);
            quiet = 0;
            var harvest = new ItemStack(SnowEcology.TERROIR_CRYSTAL);
            if (!player.getInventory().add(harvest)) player.drop(harvest, false, net.minecraft.util.Prediction.SERVER_ONLY);
            SnowEcology.award(player, "harvest");
            level.sendParticles(PixelParticles.FROST, worldPosition.getX()+.5, worldPosition.getY()+1.4,
                worldPosition.getZ()+.5, 4, .2,.08,.2,.014);
            level.playSound(null, worldPosition, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, .7F, 1.4F);
            if (fertility <= 20) {
                // Unripe condensates return to the soil; no duplicate harvest on restoration.
                stock = 0;
                if (FrostGarden.bush(level, bush))
                    level.setBlockAndUpdate(bush, Blocks.SWEET_BERRY_BUSH.defaultBlockState());
                advance(level, SCAR);
                SnowEcology.award(player, "scar");
                SnowEcology.message(player, "scarred");
            } else SnowEcology.message(player, "harvested", fertility, stock);
        } else {
            showStatus(player, level);
            return;
        }
        changed(level);
    }

    public Component nextStep() {
        String key;
        if (!warm || !wet || !sky) key = "climate";
        else if (stage() == SCAR) key = "rite_help";
        else if (stage() >= AWAKE && (bush == null || !rootObserved(bush, Blocks.SWEET_BERRY_BUSH))) key = "need_bush";
        else if (stage() >= SHRUB && (tree == null || !(rootObserved(tree, Blocks.SPRUCE_SAPLING)
                || rootObserved(tree, Blocks.SPRUCE_LOG)))) key = "need_tree";
        else if (stage() == SHRUB && progress >= requiredProgress()) key = "need_room";
        else if (stage() >= GROVE && !wildlife) key = "need_wildlife";
        else if (stage() == REFUGE && stock > 0) key = "can_harvest";
        else key = "rest";
        return Component.translatable("ecology.convert_table." + key);
    }

    private boolean rootObserved(BlockPos pos, Block block) {
        return level != null && level.hasChunkAt(pos) && level.getBlockState(pos).is(block);
    }

    private void showStatus(ServerPlayer player, ServerLevel level) {
        deliverCredit(level);
        SnowEcology.message(player, "status", Component.translatable("ecology.convert_table.stage." + stage()),
            fertility, stock, nextStep());
    }

    private void changed(ServerLevel level) {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Lichen motes, seed plumes and animal tracks use the same phase and positions for all witnesses. */
    private void flourish(ServerLevel level, boolean bloom) {
        var pos = Vec3.atCenterOf(worldPosition);
        if (!level.hasNearbyAlivePlayer(pos.x, pos.y, pos.z, 40)) return;
        int stage = stage();
        int points = bloom ? 9 : 3;
        double phase = Math.floorMod(level.getGameTime() + worldPosition.hashCode(), 360) * Math.PI / 180;
        var color = new DustParticleOptions(COLORS[stage], bloom ? 1.15F : .65F);
        for (int i = 0; i < points; i++) {
            double angle = phase + i * Math.PI * 2 / points;
            double radius = bloom ? .9 + .27 * Math.cos(4 * angle) : .65;
            double y = pos.y + .6 + .12 * Math.sin(2 * angle) + (stage == GROVE || stage == REFUGE ? i * .035 : 0);
            level.sendParticles(color, pos.x + radius * Math.cos(angle), y, pos.z + radius * Math.sin(angle), 1,
                .025, .04, .025, 0);
        }
        var fleck = switch (stage) {
            case AWAKE, SHRUB, GROVE -> PixelParticles.LEAF;
            case REFUGE -> PixelParticles.FROST;
            case SCAR -> ParticleTypes.ASH;
            default -> PixelParticles.FROST;
        };
        var shoot=bush==null || stage<SHRUB || stage==SCAR ? pos.add(0,.55,0) : Vec3.atCenterOf(bush);
        level.sendParticles(fleck, shoot.x, shoot.y+.14, shoot.z, bloom ? 5 : 1, .29, .13, .29, .012);
        if (stage==REFUGE && tree!=null) {
            var leaf=Vec3.atCenterOf(tree.above(2));
            level.sendParticles(PixelParticles.FROST, leaf.x-.38, leaf.y, leaf.z+.38, bloom?4:2, .27,.21,.27,.009);
        }
        if (bloom) level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .55F,
            stage == SCAR ? .55F : .85F + stage * .12F);
    }

    private void veinTrail(ServerLevel level, BlockPos bud) {
        var start = Vec3.atCenterOf(worldPosition.above());
        var end = Vec3.atCenterOf(bud);
        for (int i = 0; i <= 8; i++) {
            double t = i / 8D;
            var v = start.lerp(end, t);
            level.sendParticles(PixelParticles.FROST, v.x, v.y + .6 * Math.sin(Math.PI * t), v.z, 1, .012, .012, .012, 0);
        }
    }

    /** Two intertwined snow ribbons rise from the soil only when a paid rite actually succeeds. */
    private void snowRite(ServerLevel level, ServerPlayer gardener) {
        var center = Vec3.atCenterOf(worldPosition).add(0, .56, 0);
        riteStartedAt=level.getGameTime();
        riteYaw=(float)Math.toDegrees(Math.atan2(gardener.getX()-center.x,gardener.getZ()-center.z));
        changed(level);
        for (int arm=0; arm<6; arm++) {
            double angle=arm*Math.PI/3;
            for (int step=0; step<3; step++) {
                double radius=.28+step*.25;
                double x=Math.cos(angle)*radius, z=Math.sin(angle)*radius;
                level.sendParticles(step==0?PixelParticles.LEAF:PixelParticles.RITE,
                    center.x+x,center.y+.08+step*.07,center.z+z,1,.015,.015,.015,.004);
            }
        }
        for (int step=0;step<8;step++) {
            double a=step*Math.PI*.37;
            level.sendParticles(PixelParticles.FROST,center.x+.32*Math.cos(a),center.y+.17+step*.16,
                center.z+.32*Math.sin(a),1,.012,.012,.012,.007);
        }
        level.sendParticles(PixelParticles.RITE, center.x, worldPosition.getY()+1.58, center.z, 1, 0, 0, 0, 0);
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, .7F, 1.28F);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("Progress", progress);
        output.putInt("Fertility", fertility);
        output.putInt("Condensates", stock);
        output.putInt("Quiet", quiet);
        output.putBoolean("Warm", warm);
        output.putBoolean("Wet", wet);
        output.putBoolean("Sky", sky);
        output.putBoolean("Wildlife", wildlife);
        if (bush != null) output.putLong("Bush", bush.asLong());
        if (tree != null) output.putLong("Tree", tree.asLong());
        if (founder != null) output.putString("Founder", founder.toString());
        output.putInt("Pending", pendingMilestones);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        fertility = Math.clamp(input.getIntOr("Fertility", 80), 0, 100);
        progress = Math.clamp(input.getIntOr("Progress", 0), 0, requiredProgress());
        stock = Math.clamp(input.getIntOr("Condensates", 0), 0, 3);
        quiet = Math.clamp(input.getIntOr("Quiet", 0), 0, 12);
        warm = input.getBooleanOr("Warm", false);
        wet = input.getBooleanOr("Wet", false);
        sky = input.getBooleanOr("Sky", false);
        wildlife = input.getBooleanOr("Wildlife", false);
        riteStartedAt=input.getLongOr("RiteStartedAt",-1);
        riteYaw=input.getFloatOr("RiteYaw",0);
        bush = readPlant(input, "Bush");
        tree = readPlant(input, "Tree");
        try { founder = UUID.fromString(input.getStringOr("Founder", "")); }
        catch (IllegalArgumentException ignored) { founder = null; }
        pendingMilestones = input.getIntOr("Pending", 0);
    }

    private BlockPos readPlant(ValueInput input, String key) {
        return input.getLong(key).map(BlockPos::of).filter(p -> p.getY() == worldPosition.getY()+1
            && p.distManhattan(worldPosition.above()) <= 3).orElse(null);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registry) {
        var tag = saveWithoutMetadata(registry);
        tag.remove("Founder");
        tag.remove("Pending");
        if (riteStartedAt>=0 && level!=null && level.getGameTime()-riteStartedAt<45) {
            tag.putLong("RiteStartedAt",riteStartedAt);
            tag.putFloat("RiteYaw",riteYaw);
        }
        return tag;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState oldState) {
        super.preRemoveSideEffects(pos, oldState);
        if (level instanceof ServerLevel && stock > 0) {
            int ripe = stock;
            stock = 0;
            Block.popResource(level, pos, new ItemStack(SnowEcology.TERROIR_CRYSTAL, ripe));
        }
    }
}
