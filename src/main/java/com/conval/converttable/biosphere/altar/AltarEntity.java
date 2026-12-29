package com.conval.converttable.biosphere.altar;

import com.conval.converttable.biosphere.escort.*;
import com.conval.converttable.biosphere.registry.*;

import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One three-slot inventory. Preview does not roll, reserve a spirit, draw water or emit an item.
 */
public final class AltarEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    private NonNullList<ItemStack> items = NonNullList.withSize(3, ItemStack.EMPTY);
    private final ItemStack[] observed = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    private boolean primed, spoiled, spent;
    private int mask, ticks;
    private final Map<UUID, RitualReceipt> receipts = new LinkedHashMap<>();

    public record Reply(String status, RitualReceipt receipt) {}

    private long revision, salt = UUID.randomUUID().getMostSignificantBits();
    private Summit.View view = new Summit.View(Summit.State.UNLOADED, 0);
    private long nextCheck;

    public AltarEntity(BlockPos p, BlockState s) {
        super(AltarBindings.ENTITY, p, s);
    }

    public boolean primed() {
        return primed;
    }

    public boolean spoiled() {
        return spoiled;
    }

    public int chargedMask() {
        return mask;
    }

    public int chargingTicks() {
        return ticks;
    }

    public Summit.View environment() {
        return view;
    }

    public boolean spent() {
        return spent;
    }

    private void sync() {
        setChanged();
        if (level instanceof ServerLevel l)
            l.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    private void remember() {
        for (int i = 0; i < 3; i++) observed[i] = items.get(i).copy();
    }

    private boolean noticeChanges() {
        for (int i = 0; i < 3; i++)
            if (!ItemStack.matches(observed[i], getItem(i))) {
                revision++;
                spent = false;
                remember();
                return true;
            }
        return false;
    }

    private void observe() {
        if (noticeChanges()) sync();
    }

    public long inputRevision() {
        observe();
        return revision;
    }

    public void rearm() {
        observe();
        if (spent && preview() != null) {
            revision++;
            spent = false;
            sync();
        }
    }

    static int slate(ItemStack s) {
        if (s.isEmpty()) return -1;
        for (int i = 0; i < 4; i++)
            if (ItemStack.isSameItemSameComponents(s, Rite.SLATES.get(i).displayStack())) return i;
        return -2;
    }

    static String center(ItemStack s) {
        if (s.isEmpty()) return "";
        var id = BuiltInRegistries.ITEM.getKey(s.getItem());
        return id.getNamespace().equals("minecraft")
                        && ItemStack.isSameItemSameComponents(s, new ItemStack(s.getItem()))
                ? id.getPath()
                : "!";
    }

    public Rite preview() {
        return Rite.match(
                slate(getItem(0)), slate(getItem(2)), center(getItem(1)), getItem(1).getCount());
    }

    public Summit.View refresh(ServerLevel l) {
        var updated = Summit.read(l, worldPosition, this);
        if (updated.state() == Summit.State.SPOILED && !spoiled) {
            spoiled = true;
            setChanged();
        }
        view = updated;
        var s = getBlockState();
        if (s.hasProperty(FrostBlock.READY) && s.getValue(FrostBlock.READY) != view.ready())
            l.setBlock(worldPosition, s.setValue(FrostBlock.READY, view.ready()), 3);
        nextCheck = l.getGameTime() + 20;
        return view;
    }

    void lostPad(int i) {
        if (primed && (mask & (1 << i)) != 0) {
            spoiled = true;
            setChanged();
            nextCheck = 0;
        }
    }

    public void tick(ServerLevel l) {
        observe();
        if (primed && !spoiled && Summit.regionLoaded(l, worldPosition)) {
            int substrates =
                    mask != 255 || l.getGameTime() >= nextCheck
                            ? Summit.padMask(l, worldPosition, false)
                            : 255;
            if ((mask & ~substrates) != 0) {
                spoiled = true;
                nextCheck = 0;
                setChanged();
            }
            if (!spoiled && mask != 255) {
                // Check all eight exposed sites every charging tick. No loading or offline
                // catch-up.
                boolean ok =
                        substrates == 255
                                && l.dimension() == net.minecraft.world.level.Level.OVERWORLD
                                && Summit.open(l, worldPosition.above())
                                && Summit.padMask(l, worldPosition, true) == 255;
                if (ok) {
                    ticks++;
                    setChanged();
                    if (ticks == 200) {
                        int i = Integer.numberOfTrailingZeros((~mask) & 255);
                        mask |= 1 << i;
                        ticks = 0;
                        nextCheck = 0;
                        sparkPad(l, i, 3);
                    }
                } else if (view.state() == Summit.State.CHARGING) nextCheck = 0;
            }
            if (!spoiled && mask != 0 && (l.getGameTime() + worldPosition.asLong()) % 35 == 0) {
                int i = (int) Math.floorMod(l.getGameTime() / 35, 8L);
                if ((mask & (1 << i)) != 0) sparkPad(l, i, 1);
            }
        }
        if (l.getGameTime() >= nextCheck) refresh(l);
    }

    private void sparkPad(ServerLevel l, int i, int n) {
        var q = Summit.pad(worldPosition, i);
        l.sendParticles(
                FrostRegistry.PARTICLES.get("rite_flake"),
                q.getX() + .5,
                q.getY() + 1.055,
                q.getZ() + .5,
                n,
                .13,
                .015,
                .13,
                .003);
    }

    public boolean water(ServerPlayer p, InteractionHand hand) {
        var l = p.level();
        if (level != l
                || !AltarAccess.mayAct(p, l, worldPosition)
                || !p.getItemInHand(hand).is(Items.WATER_BUCKET)) return false;
        var v = refresh(l);
        boolean reset =
                spoiled
                        && v.state() == Summit.State.SPOILED
                        && Summit.padMask(l, worldPosition, true) == 255;
        if (!isEmpty() || !(v.state() == Summit.State.OFFER_WATER || reset)) {
            p.sendOverlayMessage(
                    !isEmpty() ? AltarAccess.text("empty_first") : AltarAccess.summit(v));
            return false;
        }
        primed = true;
        spoiled = false;
        mask = ticks = 0;
        p.setItemInHand(
                hand,
                ItemUtils.createFilledResult(
                        p.getItemInHand(hand), p, new ItemStack(Items.BUCKET)));
        setChanged();
        refresh(l);
        p.sendOverlayMessage(AltarAccess.summit(view));
        return true;
    }

    public boolean evoke(ServerPlayer p, InteractionHand hand, long expected) {
        var actor = p.getUUID();
        UUID op =
                UUID.nameUUIDFromBytes(
                        ByteBuffer.allocate(32)
                                .putLong(salt)
                                .putLong(expected)
                                .putLong(actor.getMostSignificantBits())
                                .putLong(actor.getLeastSignificantBits())
                                .array());
        var old = receipts.get(op);
        var reply =
                submit(p, hand, op, expected, old == null ? preview() : Rite.valueOf(old.rite()));
        if (old != null && reply.receipt() != null)
            p.sendOverlayMessage(AltarAccess.text("already"));
        return old == null && reply.receipt() != null;
    }

    /**
     * Exact-token replay returns the original receipt; a different payload using that token
     * conflicts.
     */
    public Reply submit(
            ServerPlayer p, InteractionHand hand, UUID operation, long expected, Rite requested) {
        var l = p.level();
        if (level != l
                || !AltarAccess.mayAct(p, l, worldPosition)
                || !p.getItemInHand(hand).is(FrostRegistry.WAND)) return reject(p, "denied");
        if (operation == null) return reject(p, "bad_input");
        var prior = receipts.get(operation);
        if (prior != null)
            return prior.actor().equals(p.getUUID())
                            && prior.inputRevision() == expected
                            && requested != null
                            && prior.rite().equals(requested.name())
                    ? new Reply("ok", prior)
                    : reject(p, "conflict");
        if (expected != inputRevision()) return reject(p, "stale");
        var v = refresh(l);
        if (!v.ready()) {
            p.sendOverlayMessage(AltarAccess.summit(v));
            return new Reply("unsuitable_site", null);
        }
        if (spent) return reject(p, "already");
        var r = preview();
        if (r == null || requested != r) return reject(p, "no_match");
        if (!l.areEntitiesActuallyLoadedAndTicking(
                new net.minecraft.world.level.ChunkPos(
                        worldPosition.getX() >> 4, worldPosition.getZ() >> 4)))
            return reject(p, "unloaded");
        KeyCatalog realProduct;
        UUID realEntity;
        Vec3 drop = Vec3.atBottomCenterOf(worldPosition.above()).add(0, .08, 0);
        if (!l.noCollision(AABB.ofSize(drop.add(0, .25, 0), .47, .51, .47)))
            return reject(p, "clear_top");
        if (r == Rite.SPIRIT) {
            var book = EscortLedger.of(l);
            if (book.active(p.getUUID()) != null) return reject(p, "one_escort");
            var candidate = FrostRegistry.SPIRIT.create(l, EntitySpawnReason.TRIGGERED);
            if (!(candidate instanceof EscortSpirit spirit))
                throw new IllegalStateException("Snow altar spirit factory was not bound");
            spirit.bind(p.getUUID());
            spirit.snapTo(drop);
            if (!book.spawn(l, spirit, p.getUUID())) return reject(p, "clear_top");
            realProduct = KeyCatalog.ADVENTUS_FAEDA;
            realEntity = spirit.getUUID();
        } else {
            var product =
                    r == Rite.RECAST
                            ? Rite.SLATES.get(
                                    Rite.other(
                                            slate(getItem(0)),
                                            RandomSource.create(
                                                            salt ^ (revision * 0x9E3779B97F4A7C15L))
                                                    .nextInt(3)))
                            : r.product;
            var out = new ItemEntity(l, drop.x, drop.y, drop.z, product.displayStack(), 0, .08, 0);
            out.setTarget(p.getUUID());
            out.setPickUpDelay(6);
            if (!l.addFreshEntity(out)) return reject(p, "clear_top");
            realProduct = product;
            realEntity = out.getUUID();
        }
        for (int i = 0; i < 3; i++)
            if (!getItem(i).isEmpty()) getItem(i).shrink(i == 1 ? r.amount : 1);
        var receipt =
                new RitualReceipt(
                        operation,
                        p.getUUID(),
                        expected,
                        r.name(),
                        realProduct.id().toString(),
                        realEntity);
        receipts.put(operation, receipt);
        spent = true;
        remember();
        sync();
        l.sendParticles(
                FrostRegistry.PARTICLES.get("rite_flake"),
                drop.x,
                drop.y + .13,
                drop.z,
                8,
                .24,
                .11,
                .24,
                .018);
        l.playSound(
                null,
                worldPosition,
                r == Rite.SPIRIT ? FrostRegistry.SPIRIT_CHIME : FrostRegistry.ALTAR_CHIME,
                SoundSource.BLOCKS,
                .6F,
                1F);
        p.sendOverlayMessage(AltarAccess.text(r == Rite.SPIRIT ? "evoked" : "delivered"));
        return new Reply("ok", receipt);
    }

    private static Reply reject(ServerPlayer p, String key) {
        p.sendOverlayMessage(AltarAccess.text(key));
        return new Reply(key, null);
    }

    @Override
    public int getContainerSize() {
        return 3;
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> v) {
        items = v;
    }

    @Override
    public boolean canPlaceItem(int i, ItemStack stack) {
        if (i != 1) return slate(stack) >= 0;
        String mat = center(stack);
        for (var r : Rite.values())
            if (!r.material.isEmpty() && r.material.equals(mat)) return true;
        return false;
    }

    // No side automation may swap an offering as its owner confirms the rite.
    @Override
    public int[] getSlotsForFace(Direction face) {
        return new int[0];
    }

    @Override
    public boolean canPlaceItemThroughFace(int i, ItemStack stack, Direction face) {
        return false;
    }

    @Override
    public boolean canTakeItemThroughFace(int i, ItemStack stack, Direction face) {
        return false;
    }

    @Override
    protected Component getDefaultName() {
        return KeyCatalog.LIMEN_BUVEGA.title();
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inv) {
        return new AltarMenu(id, inv, this);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        noticeChanges();
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
        out.putBoolean("Water", primed);
        out.putBoolean("Broken", spoiled);
        out.putInt("Frost", mask);
        out.putInt("LoadedTicks", ticks);
        out.putLong("InputRevision", revision);
        out.putLong("DrawSalt", salt);
        out.putBoolean("Delivered", spent);
        if (!receipts.isEmpty()) {
            out.putInt("ReceiptCount", receipts.size());
            out.store(
                    "RitualReceipts", RitualReceipt.CODEC.listOf(), List.copyOf(receipts.values()));
        }
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items = NonNullList.withSize(3, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, items);
        remember();
        primed = in.getBooleanOr("Water", false);
        spoiled = in.getBooleanOr("Broken", false);
        mask = in.getIntOr("Frost", 0);
        ticks = in.getIntOr("LoadedTicks", 0);
        if ((mask & ~255) != 0
                || (mask & (mask + 1)) != 0
                || ticks < 0
                || ticks >= 200
                || (!primed && (mask != 0 || ticks != 0)))
            throw new IllegalArgumentException("Invalid bound frost in saved snow altar");
        revision = in.getLongOr("InputRevision", 0);
        salt = in.getLongOr("DrawSalt", salt);
        spent = in.getBooleanOr("Delivered", false);
        nextCheck = 0;
        receipts.clear();
        for (var r : in.read("RitualReceipts", RitualReceipt.CODEC.listOf()).orElse(List.of())) {
            if (receipts.putIfAbsent(r.operation(), r) != null)
                throw new IllegalArgumentException("Duplicated operation in saved altar");
        }
        if (in.getIntOr("ReceiptCount", receipts.size()) != receipts.size())
            throw new IllegalArgumentException("Incomplete saved ritual receipts");
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registry) {
        // A tracker only needs the three real stacks. Never transmit random seeds or years of
        // receipts.
        try (var problems =
                new net.minecraft.util.ProblemReporter.ScopedCollector(
                        problemPath(), com.example.converttable.ConvertTable.LOGGER)) {
            var out = TagValueOutput.createWithContext(problems, registry);
            ContainerHelper.saveAllItems(out, items);
            return out.buildResult();
        }
    }
}
