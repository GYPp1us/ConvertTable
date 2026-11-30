package com.example.converttable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;

final class FieldViewersGameTest {
    private static Map<String, Item> crafts() {
        return Map.of("snow_rite_staff", SnowEcology.STAFF, "frost_boughbound_reverie", CraftMaterials.BOUGHBOUND_REVERIE,
            "frost_stillwater_palimpsest", CraftMaterials.STILLWATER_PALIMPSEST, "frost_unbroken_cognizance", CraftMaterials.UNBROKEN_COGNIZANCE,
            "frost_unwrought_facet", CraftMaterials.UNWROUGHT_FACET);
    }
    private static void check(boolean value, String error) { if (!value) throw new AssertionError(error); }
    static void run(ClientGameTestContext context) {
        if (FabricLoader.getInstance().isModLoaded("jei")) Jei.checkGuide(context);
        if (FabricLoader.getInstance().isModLoaded("roughlyenoughitems")) Rei.checkPages(context);
    }

    private static final class Jei {
        static void checkGuide(ClientGameTestContext context) {
            context.runOnClient(mc -> {
                var runtime = com.example.converttable.compat.ConversionJeiPlugin.activeRuntime();
                var manager = runtime.getRecipeManager();
                var type = com.example.converttable.compat.ConversionJeiPlugin.HABITAT_TYPE;
                var guide = FieldRecipe.habitat();
                check(manager.getRecipeCategory(type) != null, "JEI habitat category missing");
                var factory = runtime.getJeiHelpers().getFocusFactory();
                var stackType = mezz.jei.api.constants.VanillaTypes.ITEM_STACK;
                var output = factory.createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, stackType, guide.output());
                check(manager.createRecipeLookup(type).limitFocus(List.of(output)).get().count() == 1,
                    "JEI R did not find the natural source of the crystal");
                for (var stack : guide.inputs().stream().flatMap(List::stream).toList()) {
                    var focus = factory.createFocus(mezz.jei.api.recipe.RecipeIngredientRole.INPUT, stackType, stack);
                    check(manager.createRecipeLookup(type).limitFocus(List.of(focus)).get().count() == 1,
                        "JEI U did not find habitat input " + stack);
                }
                var staff = factory.createFocus(mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION,
                    stackType, new ItemStack(SnowEcology.STAFF));
                check(manager.createRecipeLookup(type).limitFocus(List.of(staff)).get().count() == 1, "JEI staff U missing");
                for (var craft : crafts().entrySet()) {
                    var focus = factory.createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, stackType, new ItemStack(craft.getValue()));
                    check(manager.createRecipeLookup(mezz.jei.api.constants.RecipeTypes.CRAFTING).limitFocus(List.of(focus))
                        .get().anyMatch(holder -> holder.id().identifier().equals(ConvertTable.id(craft.getKey()))),
                        "JEI missing crafting recipe " + craft.getKey());
                }
                check(28 + 9 * guide.wrappedNotes(202).size() <= 137, "JEI habitat text extends below its page");
                runtime.getRecipesGui().showTypes(List.of(type));
            });
            context.waitTicks(10);
            context.runOnClient(mc -> { mc.gui.hud.getChat().clearMessages(false); mc.gui.toastManager().clear(); });
            context.waitTicks(2);
            context.takeScreenshot(TestScreenshotOptions.of("jei-habitat-source"));
            context.runOnClient(mc -> mc.gui.screen().onClose());
            ConvertTable.LOGGER.info("FROST_JEI_GUIDE_PASS");
        }
    }

    private static final class Rei {
        static void checkPages(ClientGameTestContext context) {
            context.runOnClient(mc -> {
                var growth = com.example.converttable.compat.FieldReiCategory.GROWTH;
                var habitat = com.example.converttable.compat.FieldReiCategory.HABITAT;
                var registry = me.shedaniel.rei.api.client.registry.display.DisplayRegistry.getInstance();
                for (var category : List.of(growth, habitat)) {
                    check(registry.getCategoryDisplayGenerators(category.getCategoryIdentifier()).contains(category),
                        "REI missing field category generator " + category.getCategoryIdentifier());
                }
                var guide = FieldRecipe.habitat();
                check(habitat.getRecipeFor(me.shedaniel.rei.api.common.util.EntryStacks.of(guide.output())).orElseThrow().size() == 1,
                    "REI crystal R missing");
                for (var item : guide.inputs().stream().flatMap(List::stream).toList())
                    check(habitat.getUsageFor(me.shedaniel.rei.api.common.util.EntryStacks.of(item)).orElseThrow().size() == 1,
                        "REI missing habitat usage " + item);
                check(habitat.getUsageFor(me.shedaniel.rei.api.common.util.EntryStacks.of(SnowEcology.STAFF)).orElseThrow().size() == 1,
                    "REI staff U missing");
                var all = GrowthViewerRecipe.all();
                for (var recipe : all) {
                    var outputs = growth.getRecipeFor(me.shedaniel.rei.api.common.util.EntryStacks.of(recipe.output())).orElseThrow();
                    check(outputs.stream().anyMatch(page -> page.field.id().equals(recipe.identifier())), "Missing growth output");
                    for (var input : List.of(recipe.catalyst(),recipe.source())) {
                        var pages = growth.getUsageFor(me.shedaniel.rei.api.common.util.EntryStacks.of(input)).orElseThrow();
                        Set<?> expected = all.stream().filter(row -> row.catalyst().is(input.getItem()) || row.source().is(input.getItem()))
                            .map(GrowthViewerRecipe::identifier).collect(Collectors.toSet());
                        check(pages.stream().map(page -> page.field.id()).collect(Collectors.toSet()).equals(expected), "Bad growth U index");
                    }
                }
                for (var station : List.of(GrowthBlocks.CRYSTAL, GrowthBlocks.CATALYST))
                    check(growth.getUsageFor(me.shedaniel.rei.api.common.util.EntryStacks.of(station)).orElseThrow().size() == all.size(),
                        "Missing REI growth workstation");
                var workbench = registry.get(me.shedaniel.rei.plugin.common.BuiltinPlugin.CRAFTING);
                for (var craft : crafts().entrySet()) {
                    check(workbench.stream().anyMatch(recipe -> recipe.getOutputEntries().stream().flatMap(List::stream)
                        .anyMatch(slot -> slot.getValue() instanceof ItemStack item && item.is(craft.getValue()))),
                        "REI missing crafting output " + craft.getValue());
                }
                check(me.shedaniel.rei.api.client.view.ViewSearchBuilder.builder().addCategory(habitat.getCategoryIdentifier())
                    .setPreferredOpenedCategory(habitat.getCategoryIdentifier()).open(), "REI did not open the habitat page");
            });
            context.waitTicks(10);
            context.runOnClient(mc -> { mc.gui.hud.getChat().clearMessages(false); mc.gui.toastManager().clear(); });
            context.waitTicks(2);
            context.takeScreenshot(TestScreenshotOptions.of("rei-habitat-source"));
            context.runOnClient(mc -> mc.gui.screen().onClose());
            ConvertTable.LOGGER.info("FROST_REI_GUIDE_PASS: crystal and workstation queries, all growth input/output indices");
        }
    }
}
