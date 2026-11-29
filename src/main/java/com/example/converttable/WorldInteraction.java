package com.example.converttable;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;

/** The five stations share one set of physical controls, including the short pedestal. */
public final class WorldInteraction {
    public enum Zone { INPUT, AUX, OUTPUT, RETURN, CENTER }
    private WorldInteraction() {}

    public static void initialize() {
        WorldTuning.initialize();
        // Vanilla skips block use while sneaking with an item; the callback also handles whole stacks.
        UseBlockCallback.EVENT.register(WorldInteraction::use);
    }

    public static Zone zone(BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        double x = hit.getLocation().x - pos.getX();
        double z = hit.getLocation().z - pos.getZ();
        if (Math.abs(x - .5) <= .15 && Math.abs(z - .5) <= .15) return Zone.CENTER;
        if (z < .5) return x < .5 ? Zone.INPUT : Zone.AUX;
        return x < .5 ? Zone.OUTPUT : Zone.RETURN;
    }

    public static Direction face(BlockEntity station, BlockHitResult hit) {
        double top = station instanceof CatalystPedestalBlockEntity ? .5 : 1;
        return hit.getLocation().y - hit.getBlockPos().getY() > top + .01 ? Direction.UP : hit.getDirection();
    }

    public static boolean isStaff(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ConvertTable.id("snow_rite_staff"));
    }

    static boolean allowed(Player player, Level level, BlockEntity entity) {
        return !player.isSpectator() && player.mayBuild() && player.isWithinBlockInteractionRange(entity.getBlockPos(), 0)
            && level.mayInteract(player, entity.getBlockPos())
            && (!(entity instanceof BaseContainerBlockEntity container) || container.canOpen(player));
    }

    public static InteractionResult use(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        BlockEntity station = level.getBlockEntity(hit.getBlockPos());
        if (!(station instanceof WorldView.Source)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        boolean emptyMain = hand == InteractionHand.MAIN_HAND && held.isEmpty();
        if (held.is(ConnectionRod.ITEM) || emptyMain && player.getOffhandItem().is(ConnectionRod.ITEM))
            return InteractionResult.PASS;
        boolean tuning = isStaff(held) || emptyMain && isStaff(player.getOffhandItem());
        // Leave the centre clear for attaching a top hopper. The four sockets still take whole block stacks.
        if (player.isShiftKeyDown() && held.getItem() instanceof BlockItem &&
                (face(station, hit) != Direction.UP || zone(hit) == Zone.CENTER))
            return InteractionResult.PASS;
        if (station instanceof CrystalTableBlockEntity && !held.isEmpty() && !tuning) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer server) || !allowed(player, level, station)) return InteractionResult.FAIL;
        if (tuning) tool(server, station, hit);
        else if (station instanceof CrystalTableBlockEntity) WorldTuning.trace(server, station);
        else {
            Zone region = zone(hit);
            if (region == Zone.CENTER) center(server, station, held);
            else transfer(server, hand, station, region);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    private static void tool(ServerPlayer player, BlockEntity station, BlockHitResult hit) {
        Direction face = face(station, hit);
        boolean sneak = player.isShiftKeyDown();
        if (station instanceof CrystalTableBlockEntity || sneak && face != Direction.UP &&
                (station instanceof CatalystPedestalBlockEntity ||
                    station instanceof ConversionTableBlockEntity table && table.variantIndex() == 2)) {
            WorldTuning.trace(player, station);
        } else if (face == Direction.UP && !sneak && !(station instanceof ConversionTableBlockEntity t && t.variantIndex() == 0)) {
            WorldTuning.open(player, station);
        } else if (station instanceof ConversionTableBlockEntity table) {
            if (face == Direction.WEST && (table.variantIndex() != 0 || table.links.hasInputs())) {
                table.cancelProcessing();
                table.inputMode = (table.inputMode + 1) % (table.variantIndex() == 0 ? 2 : 3);
                table.filterSource = null;
            } else if (face == Direction.EAST && table.variantIndex() > 0) {
                table.cancelProcessing();
                table.matchMode = 1 - table.matchMode;
                table.filterSource = null;
            } else table.setRunning(!table.running, player);
            table.setChanged();
        } else if (station instanceof CatalystPedestalBlockEntity pedestal) pedestal.toggleRunning(player);
    }

    private static void center(ServerPlayer player, BlockEntity station, ItemStack held) {
        if (!held.isEmpty()) {
            if (!WorldTuning.apply(station, BuiltInRegistries.ITEM.getKey(held.getItem())))
                hint(player, "invalid_sample");
        } else if (station instanceof CatalystPedestalBlockEntity pedestal) pedestal.toggleRunning(player);
        else if (station instanceof ConversionTableBlockEntity table) {
            if (player.isShiftKeyDown()) table.setRunning(!table.running, player);
            else table.convert(false, player);
        }
    }

    private static void transfer(ServerPlayer player, InteractionHand hand, BlockEntity station, Zone zone) {
        Container inventory = (Container) station;
        ItemStack held = player.getItemInHand(hand);
        boolean pedestal = station instanceof CatalystPedestalBlockEntity;
        int slot = switch (zone) {
            case INPUT -> 0;
            case AUX -> pedestal ? CatalystPedestalBlockEntity.SOURCE_SLOT
                : ((ConversionTableBlockEntity) station).variantIndex() == 2 ? 3 : 1;
            case OUTPUT, RETURN -> pedestal ? firstOutput(inventory) :
                zone == Zone.RETURN && ((ConversionTableBlockEntity) station).variantIndex() == 2 ? 4 : 2;
            default -> throw new IllegalArgumentException("No inventory at the tuning point");
        };
        if (slot < 0) return;
        ItemStack existing = inventory.getItem(slot);
        if (held.isEmpty()) {
            if (!existing.isEmpty()) {
                int count = player.isShiftKeyDown() ? existing.getCount() : 1;
                player.setItemInHand(hand, inventory.removeItem(slot, count));
                inventory.setChanged();
            }
            return;
        }
        if (!inventory.canPlaceItem(slot, held) || !existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, held)) {
            hint(player, "wrong_socket");
            return;
        }
        int capacity = pedestal ? 1 : Math.min(inventory.getMaxStackSize(), held.getMaxStackSize());
        int count = Math.min(capacity - existing.getCount(), player.isShiftKeyDown() ? held.getCount() : 1);
        if (count <= 0) return;
        inventory.setItem(slot, held.copyWithCount(existing.getCount() + count));
        if (!player.isCreative()) held.shrink(count);
        inventory.setChanged();
    }

    private static int firstOutput(Container inventory) {
        for (int i = CatalystPedestalBlockEntity.OUTPUT_FIRST; i <= CatalystPedestalBlockEntity.OUTPUT_LAST; i++)
            if (!inventory.getItem(i).isEmpty()) return i;
        return -1;
    }

    static void hint(ServerPlayer player, String name) {
        player.sendSystemMessage(Component.translatable("world.convert_table." + name), true);
    }
}
