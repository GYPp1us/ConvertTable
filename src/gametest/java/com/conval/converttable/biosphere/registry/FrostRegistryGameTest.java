package com.conval.converttable.biosphere.registry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Runs against the loaded mod on a real Fabric server, including vanilla matching and loot dispatch. */
public class FrostRegistryGameTest {
    private static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    @GameTest
    public void presentationsAndHandles(GameTestHelper h) {
        var level = h.getLevel();
        var obtainable = new HashSet<Item>();
        for (var key : KeyCatalog.values()) {
            var stack = key.displayStack();
            check(stack.get(DataComponents.ITEM_NAME).getStyle().getFont().equals(KeyCatalog.RUNES), "title font " + key);
            check(stack.getHoverName().getString().matches("[A-Za-z]+(?: [A-Za-z]+)*"), "Latin title " + key);
            var lines = stack.get(DataComponents.LORE).lines();
            check(lines.size() == 3 && lines.get(1).getString().isEmpty(), "three-part lore " + key);
            check(KeyCatalog.TOOLTIP_STYLE.equals(stack.get(DataComponents.TOOLTIP_STYLE)), "skin " + key);
            check(stack.getTooltipLines(Item.TooltipContext.of(level),null,TooltipFlag.NORMAL).size() == 4, "legacy tooltip doubled " + key);
            com.example.converttable.ConvertTable.LOGGER.info("SNOWLINE_ITEM {} | {} | {} | {} | {} | {}",
                key.id(), stack.getHoverName().getString(), ((net.minecraft.network.chat.FontDescription.Resource)
                    stack.getHoverName().getStyle().getFont()).id(), stack.get(DataComponents.TOOLTIP_STYLE),
                stack.getTooltipLines(Item.TooltipContext.of(level),null,TooltipFlag.NORMAL).size(),
                BuiltInRegistries.ITEM.getKey(stack.getItem()));
            check(BuiltInRegistries.ITEM.get(key.id()).isPresent() == key.hasItem(), "wrong item registration " + key);
            if (key.hasItem()) {
                obtainable.add(stack.getItem());
                if (key.kind() == KeyCatalog.Kind.PLACEABLE) {
                    check(stack.getItem() instanceof BlockItem bi && bi.getBlock() == BuiltInRegistries.BLOCK.getValue(key.id()),"unbound BlockItem " + key);
                }
            } else {
                check(stack.is(Items.PAPER) && key.id().equals(stack.get(DataComponents.ITEM_MODEL)), "ghost model " + key);
            }
            if (key.kind() == KeyCatalog.Kind.PLACEABLE || key.kind() == KeyCatalog.Kind.WORLD_ONLY)
                check(BuiltInRegistries.BLOCK.getValue(key.id()).getName().getStyle().getFont().equals(KeyCatalog.RUNES), "block name " + key);
        }
        FrostRegistry.TAB.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        var inTab = new HashSet<Item>();
        FrostRegistry.TAB.getDisplayItems().forEach(stack -> inTab.add(stack.getItem()));
        check(obtainable.size() == 12 && FrostRegistry.TAB.getDisplayItems().size() == 12 && inTab.equals(obtainable), "creative tab mints world-only item");
        var spirit = FrostRegistry.SPIRIT.create(level, EntitySpawnReason.COMMAND);
        check(spirit != null && spirit.getPickResult().isEmpty() && spirit.getName().getStyle().getFont().equals(KeyCatalog.RUNES), "spirit name or pickup");
        check(BuiltInRegistries.ITEM.get(Identifier.parse("convert_table:the_unwrought_facet")).isEmpty(),"duplicate legacy ID");
        check(BuiltInRegistries.ITEM.getOrThrow(FrostRegistry.SLATES).size() == 4, "not the four original slates");
        for (var e : FrostRegistry.PARTICLES.entrySet()) check(e.getValue() == BuiltInRegistries.PARTICLE_TYPE.getValue(Identifier.parse("convert_table:"+e.getKey())), "particle " + e.getKey());
        for (var event : List.of(FrostRegistry.ALTAR_CHIME,FrostRegistry.SPIRIT_CHIME,FrostRegistry.CORE_SETTLE))
            check(BuiltInRegistries.SOUND_EVENT.getValue(event.location()) == event, "sound " + event.location());
        var renamed = KeyCatalog.QUAESTIO_KYTIAI.displayStack();
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Birch"));
        check("Birch".equals(renamed.getHoverName().getString()),"custom name hidden");
        h.succeed();
    }

    @GameTest
    public void realDropsAndSeals(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2,2,2));
        var pick = new ItemStack(Items.DIAMOND_PICKAXE);
        var silk = pick.copy();
        silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH),1);
        for (var block : List.of(FrostRegistry.CORE,FrostRegistry.ASH)) {
            level.setBlockAndUpdate(pos,block.defaultBlockState());
            var state = level.getBlockState(pos);
            for (var tool : List.of(ItemStack.EMPTY,pick,silk))
                check(Block.getDrops(state,level,pos,null,null,tool).isEmpty(),"collectible " + block + " with " + tool);
            check(block.asItem() == Items.AIR, "world-only block mints an item");
            var tableKey = ResourceKey.create(Registries.LOOT_TABLE,BuiltInRegistries.BLOCK.getKey(block).withPrefix("blocks/"));
            var lookup = level.getServer().reloadableRegistries().lookup().lookupOrThrow(Registries.LOOT_TABLE);
            check(lookup.get(tableKey).isPresent(),"explicit loot table missing " + tableKey);
        }
        check(FrostRegistry.CORE.defaultBlockState().getDestroySpeed(level,pos) > Blocks.OBSIDIAN.defaultBlockState().getDestroySpeed(level,pos) / 3F,"accidental dismantle hardness");
        check(Block.getDrops(Blocks.GLASS.defaultBlockState(),level,pos,null,null,pick).isEmpty(),"plain glass control");
        check(Block.getDrops(Blocks.GLASS.defaultBlockState(),level,pos,null,null,silk).stream().anyMatch(i -> i.is(Items.GLASS)),"silk control");
        check(Block.getDrops(FrostRegistry.ALTAR.defaultBlockState(),level,pos,null,null,pick).stream().anyMatch(i -> i.is(FrostRegistry.ALTAR.asItem())),"collectible altar control");
        var members = BuiltInRegistries.BLOCK.getOrThrow(FrostRegistry.SEALS);
        check(members.size() >= 74,"missing base walls");
        for (var holder : members) { level.setBlockAndUpdate(pos,holder.value().defaultBlockState());check(level.getBlockState(pos).is(FrostRegistry.SEALS),"wall readback " + holder); }
        for (var block : List.of(Blocks.STONE,Blocks.DIAMOND_ORE,BuiltInRegistries.BLOCK.get(Identifier.parse("minecraft:white_concrete_powder")).orElseThrow().value(),Blocks.CHEST))
            check(!block.defaultBlockState().is(FrostRegistry.SEALS),"unexpected wall " + block);
        String testSeal = System.getProperty("convert_table.testExtraSeal");
        if (testSeal != null) check(BuiltInRegistries.BLOCK.get(Identifier.parse(testSeal)).orElseThrow().value()
            .defaultBlockState().is(FrostRegistry.SEALS),"external datapack wall did not load " + testSeal);
        com.example.converttable.ConvertTable.LOGGER.info("SNOWLINE_SEALS {} / 4 nonwalls; 6 empty drop rolls and 3 controls",members.size());
        h.succeed();
    }

    @GameTest
    public void threeEntranceRecipes(GameTestHelper h) {
        int count = 0;
        count += craft(h.getLevel(),KeyCatalog.ARCANUM_VALAMA,List.of("WS","ST"),Map.of('W',BuiltInRegistries.ITEM.get(Identifier.parse("minecraft:white_wool")).orElseThrow().value(),'S',Items.STRING,'T',Items.STICK));
        count += craft(h.getLevel(),KeyCatalog.LIMEN_BUVEGA,List.of("I I","CCC","C C"),Map.of('I',Items.IRON_INGOT,'C',Items.COBBLESTONE));
        count += craft(h.getLevel(),KeyCatalog.QUAESTIO_KYTIAI,List.of(" IS"," T ","T  "),Map.of('I',Items.IRON_INGOT,'T',Items.STICK,'S',Items.STRING));
        check(count == 12,"offset/reflection sweep");
        h.succeed();
    }
    private int craft(ServerLevel level, KeyCatalog output, List<String> pattern, Map<Character,Item> key) {
        var manager=level.getServer().getRecipeManager();
        var id=ResourceKey.create(Registries.RECIPE,output.id());
        int width=pattern.getFirst().length(), height=pattern.size(), cases=0;
        for (int dx=0;dx<=3-width;dx++) for (int dy=0;dy<=3-height;dy++) for (int flip=0;flip<2;flip++) {
            List<ItemStack> grid=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
            int first=-1;
            for(int y=0;y<height;y++) for(int x=0;x<width;x++) {
                char symbol=pattern.get(y).charAt(flip==0?x:width-1-x);
                if(symbol!=' ') {
                    int slot=(dy+y)*3+dx+x; grid.set(slot,new ItemStack(key.get(symbol)));
                    if(first<0) first=slot;
                }
            }
            var input=CraftingInput.of(3,3,grid);
            var holder=manager.getRecipeFor(RecipeType.CRAFTING,input,level).orElseThrow();
            check(holder.id().equals(id),"wrong recipe " + output);
            var result=holder.value().assemble(input);
            check(result.getCount()==1 && result.is(output.displayStack().getItem()),"wrong output " + output);
            for (var control : List.of(ItemStack.EMPTY,new ItemStack(Items.NETHER_STAR))) {
                var bad=new ArrayList<>(grid);bad.set(first,control);
                check(!holder.value().matches(CraftingInput.of(3,3,bad),level),"wrong ingredient accepted " + output);
            }
            cases++;
        }
        return cases;
    }
}
