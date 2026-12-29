package com.conval.converttable.biosphere.registry;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Fast contract checks for the packaged resources, in addition to the live Fabric GameTests. */
final class FrostRegistryTest {
    private static JsonObject resource(String path) throws IOException {
        var bytes=FrostRegistryTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(bytes, "Missing runtime resource " + path);
        try (var in=new InputStreamReader(bytes, StandardCharsets.UTF_8)) { return JsonParser.parseReader(in).getAsJsonObject(); }
    }

    @Test void eachEntryHasUniqueRunesAndThreeReadableLines() throws Exception {
        var zh=resource("assets/convert_table/lang/zh_cn.json");
        var en=resource("assets/convert_table/lang/en_us.json");
        Set<String> titles=new HashSet<>(), images=new HashSet<>(), verses=new HashSet<>();
        assertEquals(15,KeyCatalog.values().length);
        for (var k : KeyCatalog.values()) {
            var title=k.title();
            String id=k.id().getPath();
            assertTrue(title.getString().matches("[A-Za-z]+(?: [A-Za-z]+)*"), id);
            assertTrue(titles.add(title.getString()), id);
            assertEquals(new FontDescription.Resource(Identifier.parse("minecraft:alt")),title.getStyle().getFont(),id);
            String namePrefix = switch(k.kind()) { case SLATE, TOOL -> "item"; case SPIRIT -> "entity"; default -> "block"; };
            String nameKey=namePrefix+".convert_table."+id;
            assertEquals(title.getString(),zh.get(nameKey).getAsString(),id);
            assertEquals(title.getString(),en.get(nameKey).getAsString(),id);
            var lines=k.lore().lines();
            assertEquals(3,lines.size(),id);
            assertTrue(lines.get(1).getString().isEmpty(),id);
            assertEquals(FontDescription.DEFAULT,lines.getFirst().getStyle().getFont(),id);
            assertEquals(FontDescription.DEFAULT,lines.getLast().getStyle().getFont(),id);
            String verse=((TranslatableContents)lines.getFirst().getContents()).getKey();
            String usage=((TranslatableContents)lines.getLast().getContents()).getKey();
            var parts=zh.get(verse).getAsString().split(" · ",-1);
            assertEquals(2,parts.length,id); assertTrue(images.add(parts[0]),id); assertTrue(verses.add(parts[1]),id);
            assertFalse(parts[0].matches(".*(刻片|镜|碑|坛|台|核|杖|卷|座|石|灰)$"),id);
            assertEquals(zh.get(verse),en.get(verse),"Both locales preserve the original line");
            for(var lang : List.of(zh,en)) assertFalse(lang.get(usage).getAsString().isBlank(),id);
            assertFalse(zh.get(usage).getAsString().matches(".*(MSPT|HUD|BFS|缓存|枚举|API|快照|状态机|tick|队列).*"),id);
            assertTrue(KeyCatalog.find(k.id()).orElseThrow()==k);
        }
        assertTrue(zh.get("tooltip.convert_table.quaestio_kytiai.use").getAsString().contains("不返还核心"));
        assertTrue(en.get("tooltip.convert_table.quaestio_kytiai.use").getAsString().contains("not returned"));
        assertTrue(KeyCatalog.find(Identifier.parse("other:limen_buvega")).isEmpty());
        assertTrue(KeyCatalog.find(Identifier.parse("convert_table:the_unwrought_facet")).isEmpty());
    }

    @Test void worldOnlyEntriesCannotProduceAMovableItem() throws Exception {
        var zh=resource("assets/convert_table/lang/zh_cn.json");
        for (var key : List.of(KeyCatalog.ORIGO_BJORDA,KeyCatalog.LITURA_ANDASA)) {
            var id=key.id().getPath();
            assertFalse(key.hasItem()); assertTrue(zh.get("tooltip.convert_table."+id+".use").getAsString().contains("不可采集"));
            var loot=resource("data/convert_table/loot_table/blocks/"+id+".json");
            assertEquals("minecraft:block",loot.get("type").getAsString()); assertEquals(0,loot.getAsJsonArray("pools").size());
            assertNotNull(resource("assets/convert_table/items/"+id+".json").get("model"));
        }
        assertFalse(KeyCatalog.ADVENTUS_FAEDA.hasItem());
        assertEquals(12,java.util.Arrays.stream(KeyCatalog.values()).filter(KeyCatalog::hasItem).count());
    }

    @Test void contributorsCannotClaimAnExistingOwnerOrMintWorldOnlyItems() {
        var f = new FrostContent.Factories();
        f.tool(KeyCatalog.QUAESTIO_KYTIAI, net.minecraft.world.item.Item::new);
        assertThrows(IllegalStateException.class, () -> f.tool(KeyCatalog.QUAESTIO_KYTIAI, net.minecraft.world.item.Item::new));
        assertThrows(IllegalStateException.class, () -> f.tool(KeyCatalog.BOUGHBOUND_REVERIE, net.minecraft.world.item.Item::new));
        assertThrows(IllegalStateException.class, () -> f.blockItem(KeyCatalog.ORIGO_BJORDA, net.minecraft.world.item.BlockItem::new));
        f.spirit(FrostSpirit::new);
        assertThrows(IllegalStateException.class, () -> f.spirit(FrostSpirit::new));
    }

    @Test void entranceRecipesWallsAndTooltipSkinAreShipped() throws Exception {
        var tag=resource("data/convert_table/tags/block/biosphere_seals.json");
        assertFalse(tag.get("replace").getAsBoolean());
        Set<String> walls=new HashSet<>();tag.getAsJsonArray("values").forEach(x -> assertTrue(walls.add(x.getAsString())));
        assertEquals(74,walls.size()); assertTrue(walls.contains("minecraft:iron_block"));
        assertFalse(walls.contains("minecraft:white_concrete_powder")); assertFalse(walls.contains("minecraft:stone"));
        for (var entry : List.of(KeyCatalog.ARCANUM_VALAMA,KeyCatalog.LIMEN_BUVEGA,KeyCatalog.QUAESTIO_KYTIAI)) {
            var recipe=resource("data/convert_table/recipe/"+entry.id().getPath()+".json");
            assertEquals("minecraft:crafting_shaped",recipe.get("type").getAsString());
            assertEquals(entry.id().toString(),recipe.getAsJsonObject("result").get("id").getAsString());
            assertEquals(1,recipe.getAsJsonObject("result").get("count").getAsInt());
        }
        assertEquals(Identifier.parse("convert_table:frost_silver"),KeyCatalog.TOOLTIP_STYLE);
        for(var part : List.of("frame","background")) {
            String path="assets/convert_table/textures/gui/sprites/tooltip/frost_silver_"+part+".png";
            assertNotNull(getClass().getClassLoader().getResource(path));
            assertEquals("nine_slice",resource(path+".mcmeta").getAsJsonObject("gui").getAsJsonObject("scaling").get("type").getAsString());
        }
    }
}
