package com.conval.converttable.biosphere.altar;

import static net.minecraft.world.InteractionHand.*;

import com.conval.converttable.biosphere.escort.*;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;

import java.util.List;

public final class AltarGameTest {
    static void check(boolean v, String why) {
        if (!v) throw new AssertionError(why);
    }

    static void log(String key, Object... data) {
        ConvertTable.LOGGER.info("ALT {} {}", key, java.util.Arrays.toString(data));
    }

    static BlockPos at(GameTestHelper h, int y) {
        var q = h.absolutePos(new BlockPos(3, 1, 3));
        return new BlockPos(q.getX(), y, q.getZ());
    }

    static AltarEntity altar(ServerLevel l, BlockPos p) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) l.getChunkAt(p.offset(x, 0, z));
        l.setBlockAndUpdate(p, FrostRegistry.ALTAR.defaultBlockState());
        return (AltarEntity) l.getBlockEntity(p);
    }

    static ServerPlayer player(GameTestHelper h, BlockPos p) {
        var actor = h.makeMockServerPlayerInLevel();
        actor.setGameMode(GameType.SURVIVAL);
        actor.snapTo(Vec3.atBottomCenterOf(p).add(0, .1, 2.05));
        actor.setItemInHand(MAIN_HAND, KeyCatalog.QUAESTIO_KYTIAI.displayStack());
        return actor;
    }

    static void apron(ServerLevel l, BlockPos p, boolean replace) {
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++)
                l.setBlockAndUpdate(p.offset(x, -1, z), Blocks.SNOW_BLOCK.defaultBlockState());
        if (replace) l.setBlockAndUpdate(p.offset(3, -1, 0), Blocks.ICE.defaultBlockState());
    }

    static void offer(AltarEntity a, int left, int right, Item center, int count) {
        a.setItem(0, left < 0 ? ItemStack.EMPTY : Rite.SLATES.get(left).displayStack());
        a.setItem(2, right < 0 ? ItemStack.EMPTY : Rite.SLATES.get(right).displayStack());
        a.setItem(1, count == 0 ? ItemStack.EMPTY : new ItemStack(center, count));
    }

    static void click(ServerLevel l, ServerPlayer who, InteractionHand hand, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        l.getBlockState(pos).useItemOn(who.getItemInHand(hand), l, who, hand, hit);
    }

    @GameTest(skyAccess = true)
    public void snowGeometryOriginalBiomeAndRealMenu(GameTestHelper h) {
        var l = h.getLevel();
        var p = at(h, 132);
        var a = altar(l, p);
        var who = player(h, p);
        check(!Summit.cold(l, p), "default test generator must be warm desert");
        var low = at(h, Summit.minimum(l.getMinY(), l.getMaxY() + 1, l.getSeaLevel()) - 1);
        var lower =
                altar(l, low); // separate heights, then clear this higher fixture for the low path
        for (int y = low.getY() + 1; y <= l.getMaxY(); y++)
            l.removeBlock(new BlockPos(low.getX(), y, low.getZ()), false);
        check(
                lower.refresh(l).state() == Summit.State.BELOW,
                "local altitude: " + lower.environment() + " sea " + l.getSeaLevel());
        a = altar(l, p);
        apron(l, p, false);
        check(
                a.refresh(l).state() == Summit.State.SNOW_SHORT && a.environment().detail() == 1,
                "24 exposed (centre does not count)");
        l.setBlockAndUpdate(p.offset(3, -1, 0), Blocks.PACKED_ICE.defaultBlockState());
        check(a.refresh(l).state() == Summit.State.SNOW, "twenty-fifth column");
        check(l.getBlockState(p).getValue(FrostBlock.READY), "native ready-state change");
        l.setBlockAndUpdate(p.above(3), Blocks.GLASS.defaultBlockState());
        check(a.refresh(l).state() == Summit.State.ROOF, "glass roofing is not open sky");
        l.removeBlock(p.above(3), false);
        a.refresh(l);
        who.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        click(l, who, MAIN_HAND, p);
        check(
                who.containerMenu instanceof AltarMenu,
                "ordinary empty-hand opens actual three-slot screen handler");
        var menu = (AltarMenu) who.containerMenu;
        check(
                menu.slots.size() == 39
                        && menu.getSlot(0).x == 25
                        && menu.getSlot(1).x == 80
                        && menu.getSlot(2).x == 131,
                "actual slot order and 36-player inventory");
        check(
                menu.getSlot(0).mayPlace(Rite.SLATES.get(2).displayStack())
                        && !menu.getSlot(1).mayPlace(new ItemStack(Items.HOPPER)),
                "slot filtering");
        log(
                "snow-geometry",
                l.getUncachedBiome(p.getX(), p.getY(), p.getZ()).getRegisteredName(),
                24,
                25,
                menu.slots.size());
        who.closeContainer();
        h.succeed();
    }

    @GameTest(skyAccess = true)
    public void finalBiomeRepaintCannotCounterfeitNaturalSnow(GameTestHelper h) {
        var l = h.getLevel();
        var p = h.absolutePos(new BlockPos(1, 1, 1));
        check(!Summit.cold(l, p), "natural test fixture is desert");
        h.setBiome(Biomes.SNOWY_PLAINS);
        check(l.getBiome(p).is(Biomes.SNOWY_PLAINS), "actual final biome changed");
        check(!Summit.cold(l, p), "painted final biome must not become natural snow");
        log(
                "biome-source",
                l.getUncachedBiome(p.getX(), p.getY(), p.getZ()).getRegisteredName(),
                l.getBiome(p).getRegisteredName());
        h.succeed();
    }

    @GameTest(skyAccess = true)
    public void componentAwareRitesAndReplays(GameTestHelper h) {
        var l = h.getLevel();
        var p = at(h, 144);
        var a = altar(l, p);
        apron(l, p, true);
        var who = player(h, p);
        var rights =
                List.of(Rite.OBSERVE, Rite.HASTEN, Rite.SLOW, Rite.WARD, Rite.HARVEST, Rite.RECAST);
        int successes = 0;
        for (var r : rights) {
            int left = r == Rite.HARVEST ? 3 : r == Rite.RECAST ? 1 : r == Rite.WARD ? 3 : -1,
                    right = r == Rite.RECAST ? 1 : 0;
            var material =
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                            net.minecraft.resources.Identifier.withDefaultNamespace(r.material));
            int supplied = Math.min(r.amount + 1, new ItemStack(material).getMaxStackSize());
            offer(a, left, right, material, supplied);
            long rev = a.inputRevision();
            check(a.preview() == r, "preview " + r);
            if (r == Rite.WARD) {
                var incompatible = a.getItem(1).copy();
                incompatible.set(DataComponents.CUSTOM_NAME, Component.literal("Keepsake"));
                a.setItem(1, incompatible);
                check(
                        !a.evoke(who, MAIN_HAND, rev) && a.getItem(1).getCount() == 3,
                        "stale response cannot consume named substitute");
                check(a.preview() == null, "incompatible components");
                offer(a, left, right, material, r.amount + 1);
                rev = a.inputRevision();
            }
            click(l, who, MAIN_HAND, p);
            var drops = l.getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(1.6));
            check(drops.size() == 1, "one physical result " + r + ": " + drops.size());
            var output = drops.getFirst().getItem();
            if (r == Rite.RECAST)
                check(
                        AltarEntity.slate(output) >= 0 && AltarEntity.slate(output) != 1,
                        "other real slate");
            else
                check(
                        ItemStack.isSameItemSameComponents(output, r.product.displayStack()),
                        "actual result " + r);
            check(
                    a.getItem(1).getCount() == supplied - r.amount
                            && a.getItem(0).isEmpty()
                            && a.getItem(2).isEmpty(),
                    "exact costs " + r);
            check(
                    !a.evoke(who, MAIN_HAND, rev) && drops.getFirst().getItem().getCount() == 1,
                    "duplicate " + r);
            drops.getFirst().discard();
            successes++;
        }
        offer(a, 0, 3, Items.DIAMOND_BLOCK, 3);
        click(l, who, MAIN_HAND, p);
        check(
                a.getItem(1).getCount() == 3 && a.getItem(0).getCount() == 1,
                "three diamond blocks cannot buy the endgame altar");
        who.snapTo(Vec3.atCenterOf(p).add(18, 0, 0));
        offer(a, 3, 0, Items.DIAMOND_BLOCK, 4);
        check(!a.evoke(who, MAIN_HAND, a.inputRevision()), "distance");
        check(a.getItem(1).getCount() == 4, "denial untouched");
        log("physical-outputs", successes, "exact counts, replay, name, distance, price controls");
        h.succeed();
    }

    @GameTest(skyAccess = true)
    public void repeatedTokenReturnsTheOriginalPhysicalReceipt(GameTestHelper h) {
        var l = h.getLevel();
        var p = at(h, 139);
        var a = altar(l, p);
        apron(l, p, true);
        var who = player(h, p);
        offer(a, 1, 1, Items.AMETHYST_BLOCK, 1);
        a.getItem(0).grow(1);
        a.getItem(2).grow(1);
        a.getItem(1).grow(1);
        var expected = a.inputRevision();
        var op = java.util.UUID.randomUUID();
        var first = a.submit(who, MAIN_HAND, op, expected, Rite.RECAST);
        check(first.receipt() != null, "accepted, committed original result");
        var id = first.receipt().entity();
        var real = (ItemEntity) l.getEntity(id);
        check(
                real != null
                        && first.receipt()
                                .product()
                                .equals(
                                        net.minecraft.core.registries.BuiltInRegistries.ITEM
                                                .getKey(real.getItem().getItem())
                                                .toString()),
                "receipt matches actual minted stack");
        check(
                a.canPlaceItem(0, a.getItem(0)) && a.preview() == Rite.RECAST && a.spent(),
                "leftovers do not silently rearm");
        var snap = a.saveWithFullMetadata(l.registryAccess());
        check(
                !a.getUpdateTag(l.registryAccess()).contains("RitualReceipts")
                        && !a.getUpdateTag(l.registryAccess()).contains("DrawSalt"),
                "private history not synchronized to display");
        a.loadWithComponents(
                TagValueInput.create(ProblemReporter.DISCARDING, l.registryAccess(), snap));
        check(
                first.equals(a.submit(who, MAIN_HAND, op, expected, Rite.RECAST)),
                "exact success receipt after reload");
        check(
                a.submit(who, MAIN_HAND, op, expected, Rite.HASTEN).status().equals("conflict"),
                "same operation different payload");
        check(
                a.getItem(1).getCount() == 1
                        && l.getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(1.4)).size()
                                == 1,
                "replay was free and produced no second item");
        var menu = new AltarMenu(3, who.getInventory(), a);
        check(menu.canRearm() && menu.clickMenuButton(who, 0), "intentional second batch");
        check(
                a.inputRevision() != expected
                        && a.submit(
                                        who,
                                        MAIN_HAND,
                                        java.util.UUID.randomUUID(),
                                        expected,
                                        Rite.RECAST)
                                .status()
                                .equals("stale"),
                "original revision cannot buy new batch");
        check(
                a.submit(
                                                who,
                                                MAIN_HAND,
                                                java.util.UUID.randomUUID(),
                                                a.inputRevision(),
                                                Rite.RECAST)
                                        .receipt()
                                != null
                        && a.isEmpty(),
                "second deliberate batch");
        log(
                "durable-receipt",
                op,
                id,
                first.receipt().product(),
                "exact replay + conflict + stale + explicit next batch");
        h.succeed();
    }

    @GameTest(skyAccess = true, maxTicks = 2000)
    public void waterRingLoadsPausesAndFinishes(GameTestHelper h) {
        var l = h.getLevel();
        var p = at(h, 154);
        var a = altar(l, p);
        var who = player(h, p);
        for (int i = 0; i < 8; i++)
            l.setBlockAndUpdate(Summit.pad(p, i), Blocks.DIORITE.defaultBlockState());
        var pad = Summit.pad(p, 0);
        who.setItemInHand(MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        click(l, who, MAIN_HAND, p);
        check(
                who.getMainHandItem().is(Items.BUCKET) && a.primed(),
                "one water bucket returned empty");
        who.setItemInHand(MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        click(l, who, MAIN_HAND, p);
        check(
                who.getMainHandItem().is(Items.WATER_BUCKET) && a.chargedMask() == 0,
                "water replay and only previews");
        h.runAfterDelay(
                240,
                () -> {
                    check(
                            a.chargedMask() == 1,
                            "first pad due at 200 loaded ticks: " + a.chargedMask());
                    l.setBlockAndUpdate(Summit.pad(p, 7).above(), Blocks.GLASS.defaultBlockState());
                    int ticks = a.chargingTicks();
                    h.runAfterDelay(
                            25,
                            () -> {
                                check(
                                        a.chargingTicks() == ticks && a.chargedMask() == 1,
                                        "roof paused exact credit");
                                l.removeBlock(Summit.pad(p, 7).above(), false);
                            });
                });
        h.runAfterDelay(
                1700,
                () -> {
                    check(
                            a.chargedMask() == 255 && a.refresh(l).state() == Summit.State.BOUND,
                            "all eight actual BE tick pads");
                    offer(a, -1, 0, Items.CLOCK, 1);
                    who.setItemInHand(MAIN_HAND, KeyCatalog.QUAESTIO_KYTIAI.displayStack());
                    who.snapTo(Vec3.atBottomCenterOf(p).add(0, 0, 2.05));
                    click(l, who, MAIN_HAND, p);
                    check(a.isEmpty(), "actual bound-summit rite");
                    l.removeBlock(pad, false);
                    l.setBlockAndUpdate(pad, Blocks.DIORITE.defaultBlockState());
                    check(
                            a.refresh(l).state() == Summit.State.SPOILED,
                            "consumed pad cannot be replaced for free");
                    who.setItemInHand(MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
                    check(
                            a.water(who, MAIN_HAND) && a.chargedMask() == 0,
                            "fresh bucket restarts once");
                    log(
                            "water-cold-start",
                            8,
                            200,
                            1700,
                            "pause, no re-charge, dismantled-pad spoil and new payment");
                    h.succeed();
                });
    }

    @GameTest(skyAccess = true)
    public void spiritOwnershipHoverReloadAndNoUnboundCore(GameTestHelper h) {
        var l = h.getLevel();
        var p = at(h, 165);
        var a = altar(l, p);
        apron(l, p, true);
        var who = player(h, p);
        var stranger = player(h, p);
        who.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        who.setItemInHand(OFF_HAND, KeyCatalog.QUAESTIO_KYTIAI.displayStack());
        offer(a, 0, 3, Items.AIR, 0);
        click(l, who, OFF_HAND, p);
        var book = EscortLedger.of(l);
        var b = book.active(who.getUUID());
        check(b != null && a.isEmpty(), "registered owner and paid once");
        var s = (EscortSpirit) l.getEntity(b.spirit());
        check(s != null && s.owner().equals(who.getUUID()), "real bound entity");
        offer(a, 1, 2, Items.AIR, 0);
        click(l, who, OFF_HAND, p);
        check(
                !a.getItem(0).isEmpty() && !a.getItem(2).isEmpty(),
                "second spirit refused without charging");
        who.snapTo(Vec3.atBottomCenterOf(p).add(7, 1, 0));
        double before = s.distanceToSqr(who);
        for (int i = 0; i < 22; i++) s.tick();
        check(s.following() && s.distanceToSqr(who) < before * .7, "follow actual offhand owner");
        who.setItemInHand(OFF_HAND, ItemStack.EMPTY);
        var halt = s.position();
        for (int i = 0; i < 95; i++) s.tick();
        check(
                !s.following() && s.position().distanceTo(halt) < .07,
                "hover despite stranger holding wand");
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, l.registryAccess());
        check(s.save(out), "entity serializes");
        var tag = out.buildResult();
        s.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        check(book.active(who.getUUID()).spirit().equals(b.spirit()), "unload leaves global bond");
        var revived = (EscortSpirit) FrostRegistry.SPIRIT.create(l, EntitySpawnReason.LOAD);
        revived.load(TagValueInput.create(ProblemReporter.DISCARDING, l.registryAccess(), tag));
        check(l.addFreshEntity(revived), "reload registers original UUID");
        who.setItemInHand(MAIN_HAND, KeyCatalog.QUAESTIO_KYTIAI.displayStack());
        revived.tick();
        check(
                revived.getUUID().equals(b.spirit())
                        && revived.owner().equals(who.getUUID())
                        && revived.following(),
                "saved original owner and main hand resume");
        var ground = p.offset(5, 0, 0);
        l.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
        who.snapTo(Vec3.atBottomCenterOf(ground).add(0, 1, 2));
        stranger.snapTo(who.position());
        SnowWand.apply(stranger, MAIN_HAND, ground, Direction.UP);
        check(l.isEmptyBlock(ground.above()), "no stolen spirit");
        l.setBlockAndUpdate(ground.above(), Blocks.GLASS.defaultBlockState());
        SnowWand.apply(who, MAIN_HAND, ground, Direction.UP);
        check(
                l.getBlockState(ground.above()).is(Blocks.GLASS) && revived.isAlive(),
                "blocked planting preserved spirit");
        log(
                "escort-save-load",
                b.spirit(),
                revived.owner(),
                Math.round(1000 * halt.distanceTo(revived.position())),
                "two hands, no stranger claim");
        h.succeed();
    }
}
