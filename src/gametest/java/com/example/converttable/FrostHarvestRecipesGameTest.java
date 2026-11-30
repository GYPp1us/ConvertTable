package com.example.converttable;

import java.util.ArrayList;
import java.util.Collections;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;

/** Follow actual harvested stacks through vanilla crafting and the timed, soul-consuming manual shaping path. */
final class FrostHarvestRecipesGameTest {
    private FrostHarvestRecipesGameTest() {}

    static void run(ServerLevel level, ServerPlayer player, FrostHabitatBlockEntity plot) {
        Item[] additions = {Items.SPRUCE_SAPLING, Items.KELP, Items.BOOK, Items.AMETHYST_SHARD};
        Item[] relics = {CraftMaterials.BOUGHBOUND_REVERIE, CraftMaterials.STILLWATER_PALIMPSEST,
            CraftMaterials.UNBROKEN_COGNIZANCE, CraftMaterials.UNWROUGHT_FACET};
        var recipes = level.getServer().getRecipeManager();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        for (int family = 0; family < additions.length; family++) {
            var slots = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
            slots.set(family, new ItemStack(additions[family]));
            for (int i = 0; i < 4; i++) {
                int cell = (family + 2 + i * 2) % 9;
                slots.set(cell, collect(level, player, plot));
                if (i == 2) check(recipes.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, slots), level).isEmpty(),
                    "three crystals matched family " + family);
            }
            var input = CraftingInput.of(3, 3, slots);
            var matched = recipes.getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
            ItemStack relic = matched.value().assemble(input);
            check(relic.is(relics[family]) && relic.getCount() == 1, "wrong output from " + matched.id());
            check(RecipeConfig.server().advanced().stream().anyMatch(r -> r.input().is(relic.getItem())
                && r.output().getItem() instanceof SpawnEggItem), "relic has no shaping path: " + relic);
            if (family == 0) shape(level, player, plot, relic);
        }
        check(plot.stage() == 4 && plot.condensates() == 3 && plot.wildlife(), "saved demo plot is not a stocked refuge");
        ConvertTable.LOGGER.info("FROST_HARVEST_RECIPES_PASS: 16 harvested crystals, 4 crafting matches, 4 underpaid grids rejected, 4 shaping inputs, 1 timed spawn egg");
    }

    private static ItemStack collect(ServerLevel level, ServerPlayer player, FrostHabitatBlockEntity plot) {
        var inventory = player.getInventory();
        int before = inventory.countItem(SnowEcology.TERROIR_CRYSTAL);
        plot.tend(level, player, InteractionHand.MAIN_HAND);
        check(inventory.countItem(SnowEcology.TERROIR_CRYSTAL) == before + 1, "no new crystal in the player's inventory");
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!inventory.getItem(slot).is(SnowEcology.TERROIR_CRYSTAL)) continue;
            ItemStack harvested = inventory.removeItem(slot, 1);
            // A sustainable interval pays back all 28 fertility before the next harvest.
            for (int pulse = 0; pulse < 42; pulse++) plot.pulse(level);
            return harvested;
        }
        throw new AssertionError("Could not retrieve harvested crystal");
    }

    private static void shape(ServerLevel level, ServerPlayer player, FrostHabitatBlockEntity plot, ItemStack relic) {
        var plan = RecipeConfig.server().advanced().stream().filter(r -> !r.auto() && r.input().is(relic.getItem())
            && r.input().getCount() == 1 && r.output().getItem() instanceof SpawnEggItem).findFirst().orElseThrow();
        var spot = plot.getBlockPos().south(5).above();
        level.setBlockAndUpdate(spot, ConversionTables.SCULK.defaultBlockState());
        var table = (ConversionTableBlockEntity) level.getBlockEntity(spot);
        table.setItem(0, relic);
        table.setItem(3, plan.catalyst().copy());
        table.deaths = plan.deaths();
        check(WorldTuning.apply(table, BuiltInRegistries.ITEM.getKey(plan.output().getItem())), "egg target calibration failed");
        check(table.convert(false, player), "crafted relic refused by manual sculk conversion");
        for (int tick = 0; tick < 20; tick++)
            ConversionTableBlockEntity.tick(level, spot, table.getBlockState(), table);
        check(table.getItem(2).is(plan.output().getItem()) && table.getItem(2).getCount() == plan.output().getCount()
            && table.getItem(0).isEmpty() && table.getItem(3).isEmpty() && table.deaths == 0,
            "shaping did not deliver the egg at its real soul and reagent cost");
        table.clearContent();
        level.setBlockAndUpdate(spot, Blocks.AIR.defaultBlockState());
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError("Frost recipe chain: " + detail);
    }
}
