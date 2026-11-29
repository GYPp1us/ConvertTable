package com.example.converttable;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Read-only projection shared by chunk observers. Neither player inventories nor reserved inputs travel in it. */
public record WorldView(boolean running, boolean processing, int status, int phase, int souls, int cost,
        long progress, long maximum, long rate, long available, int inputs, int outputs,
        int inputMode, int matchMode, Identifier target, int boundInputs, int boundOutputs) {
    private static final Identifier AIR = Identifier.withDefaultNamespace("air");
    private static final WorldView EMPTY = new WorldView(false, false, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, AIR, 0, 0);
    public interface Source { WorldView worldView(); }

    static final class Tracker {
        private final BlockEntity entity;
        private WorldView view = EMPTY;
        private NonNullList<ItemStack> previousIcons = NonNullList.create();
        private long sampledAt = Long.MIN_VALUE;
        Tracker(BlockEntity entity) { this.entity = entity; }
        WorldView current() { return view; }

        void tick(int interval) {
            var level = entity.getLevel();
            if (level == null || level.isClientSide()) return;
            long now = level.getGameTime();
            if (now == sampledAt || Math.floorMod(now + entity.getBlockPos().asLong(), interval) != 0) return;
            sampledAt = now;
            WorldView next = capture(entity);
            if (next.equals(view) && !iconsChanged()) return;
            view = next;
            previousIcons = icons();
            level.sendBlockUpdated(entity.getBlockPos(), entity.getBlockState(), entity.getBlockState(), Block.UPDATE_CLIENTS);
        }

        CompoundTag tag(HolderLookup.Provider provider) {
            var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, provider);
            out.putBoolean("WorldProjection", true);
            capture(entity).write(out);
            ContainerHelper.saveAllItems(out, icons());
            return out.buildResult();
        }

        boolean read(ValueInput input, NonNullList<ItemStack> slots) {
            if (!input.getBooleanOr("WorldProjection", false)) return false;
            view = WorldView.read(input);
            if (slots != null) {
                slots.clear();
                ContainerHelper.loadAllItems(input, slots);
            }
            return true;
        }

        // Keep model and colour overrides. Nested containers, books, maps and custom NBT stay server-side.
        private static final List<DataComponentType<?>> MODEL_COMPONENTS = List.of(
            DataComponents.ITEM_MODEL, DataComponents.CUSTOM_MODEL_DATA, DataComponents.DYED_COLOR,
            DataComponents.POTION_CONTENTS, DataComponents.ENCHANTMENT_GLINT_OVERRIDE, DataComponents.DAMAGE,
            DataComponents.TRIM, DataComponents.CUSTOM_NAME, DataComponents.ENCHANTMENTS,
            DataComponents.STORED_ENCHANTMENTS, DataComponents.BASE_COLOR, DataComponents.BANNER_PATTERNS,
            DataComponents.FIREWORK_EXPLOSION, DataComponents.BLOCK_STATE);

        private boolean iconsChanged() {
            if (!(entity instanceof Container container)) return false;
            if (previousIcons.size() != container.getContainerSize()) return true;
            for (int i = 0; i < previousIcons.size(); i++) {
                ItemStack before = previousIcons.get(i), now = container.getItem(i);
                if (before.getItem() != now.getItem() || before.getCount() != now.getCount()) return true;
                if (now.isEmpty()) continue;
                for (var component : MODEL_COMPONENTS)
                    if (!Objects.equals(before.get(component), now.get(component))) return true;
            }
            return false;
        }

        private NonNullList<ItemStack> icons() {
            if (!(entity instanceof Container container)) return NonNullList.create();
            var icons = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);
            for (int i = 0; i < icons.size(); i++) {
                ItemStack stack = container.getItem(i);
                if (stack.isEmpty()) continue;
                ItemStack icon = new ItemStack(stack.getItem(), stack.getCount());
                for (var component : MODEL_COMPONENTS) icon.copyFrom(component, stack);
                icons.set(i, icon);
            }
            return icons;
        }
    }

    static WorldView capture(BlockEntity entity) {
        if (entity instanceof ConversionTableBlockEntity table) {
            int cost = switch (table.variantIndex()) {
                case 0 -> RecipeConfig.setting("piglin", "cost_n");
                case 1 -> RecipeConfig.setting("end", "charge_per_batch");
                default -> table.soulCost();
            };
            return new WorldView(table.running, table.processing(), table.status, table.phase, table.deaths, cost,
                table.progressTicks(), table.totalTicks(), 0, 0, table.inputLinks().size(), table.outputLinks().size(),
                table.inputMode, table.matchMode, table.target, table.links.boundCount(true), table.links.boundCount(false));
        }
        if (entity instanceof CatalystPedestalBlockEntity table) {
            var recipe = table.selectedRecipe();
            return new WorldView(table.running(), table.processing(), table.status(), 0, 0, table.cost(),
                table.progressUnits(), table.progressMaximum(), table.lastSpent(), table.lastAvailable(), 0,
                table.outputContainers().size(), 0, 0, recipe == null ? AIR : BuiltInRegistries.ITEM.getKey(recipe.output()),
                0, table.links.boundCount(false));
        }
        if (entity instanceof CrystalTableBlockEntity table && table.getLevel() != null) {
            var network = table.snapshot();
            long spent = table.lastSpent();
            return new WorldView(spent > 0, spent > 0, 0, 0, 0, 0, spent > 0 ? table.progressTicks() : 0, 20,
                spent, network.available(), network.mothers(), network.pedestals().size(), 0, 0, AIR, 0, 0);
        }
        return EMPTY;
    }

    private void write(ValueOutput out) {
        out.putBoolean("Running", running);
        out.putBoolean("Processing", processing);
        out.putInt("Status", status);
        out.putInt("Phase", phase);
        out.putInt("Souls", souls);
        out.putInt("Cost", cost);
        out.putLong("Progress", progress);
        out.putLong("Maximum", maximum);
        out.putLong("Rate", rate);
        out.putLong("Available", available);
        out.putInt("Inputs", inputs);
        out.putInt("Outputs", outputs);
        out.putInt("InputMode", inputMode);
        out.putInt("MatchMode", matchMode);
        out.putString("Target", target.toString());
        out.putInt("BoundInputs", boundInputs);
        out.putInt("BoundOutputs", boundOutputs);
    }

    private static WorldView read(ValueInput in) {
        var target = Identifier.tryParse(in.getStringOr("Target", "minecraft:air"));
        return new WorldView(in.getBooleanOr("Running", false), in.getBooleanOr("Processing", false),
            in.getIntOr("Status", 0), in.getIntOr("Phase", 0), in.getIntOr("Souls", 0), in.getIntOr("Cost", 0),
            in.getLongOr("Progress", 0), in.getLongOr("Maximum", 0), in.getLongOr("Rate", 0), in.getLongOr("Available", 0),
            in.getIntOr("Inputs", 0), in.getIntOr("Outputs", 0), in.getIntOr("InputMode", 0), in.getIntOr("MatchMode", 0),
            target == null ? AIR : target, in.getIntOr("BoundInputs", 0), in.getIntOr("BoundOutputs", 0));
    }
}
