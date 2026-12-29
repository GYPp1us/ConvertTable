package com.conval.converttable.biosphere.altar;

import com.example.converttable.ConvertTable;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.data.AtlasIds;

/** A present PNG is not enough: the real item renderer must receive the stitched spirit sprite. */
public final class SpiritAtlasGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        context.runOnClient(
                minecraft -> {
                    var key = ConvertTable.id("entity/adventus_faeda");
                    var atlas = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.ITEMS);
                    var sprite = atlas.getSprite(key);
                    if (sprite == atlas.missingSprite()
                            || !sprite.contents().name().equals(key)
                            || sprite.contents().width() != 16
                            || sprite.contents().height() != 16) {
                        throw new AssertionError("Spirit renderer did not receive its 16x16 sprite: " + key);
                    }
                });
    }
}
