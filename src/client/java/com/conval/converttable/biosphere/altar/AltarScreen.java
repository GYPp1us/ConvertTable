package com.conval.converttable.biosphere.altar;

import com.example.converttable.ConvertTable;

import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;
import java.util.Locale;

/** Uses the approved native bitmap and its exact input, preview, type and inventory anchors. */
public final class AltarScreen extends AbstractContainerScreen<AltarMenu> {
    private static final Identifier
            FRAME = ConvertTable.id("textures/gui/frost/limen_buvega_gui.png"),
            BADGES = ConvertTable.id("textures/gui/frost/frost_controls.png");
    private static final FontDescription.Resource SMALL =
            new FontDescription.Resource(ConvertTable.id("snowline_10"));
    private Button next;

    public AltarScreen(AltarMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 166);
    }

    @Override
    protected void init() {
        super.init();
        next =
                addRenderableWidget(
                        Button.builder(
                                        AltarAccess.text("next"),
                                        b -> {
                                            if (minecraft.gameMode != null)
                                                minecraft.gameMode.handleInventoryButtonClick(
                                                        menu.containerId, 0);
                                        })
                                .bounds(leftPos + 45, topPos + 43, 86, 12)
                                .build());
        next.setTooltip(Tooltip.create(AltarAccess.text("next_help")));
        update();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        update();
    }

    private void update() {
        next.active = menu.canRearm();
        next.setVisible(next.active);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0x86000000);
        g.blit(GuiPipeline.TEXTURED, FRAME, leftPos, topPos, 0, 0, 176, 166, 176, 166);
        super.extractRenderState(g);
    }

    private static Component small(Component c) {
        return c.copy().withStyle(s -> s.withFont(SMALL));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g) {
        int mx = g.mouseX(), my = g.mouseY(), x = mx - leftPos, y = my - topPos;
        g.text(font, title, 10, 7, 0xfff5efe0, false);
        g.text(font, small(playerInventoryTitle), 9, 73, 0xff263034, false);
        var v = menu.environment();
        g.blit(GuiPipeline.TEXTURED, BADGES, 9, 58, v.ready() ? 63 : 75, 16, 10, 10, 256, 128);
        g.text(font, small(AltarAccess.summit(v)), 23, 58, 0xfff5efe0, false);
        var r = menu.preview();
        if (r != null) {
            // Do not preview the private random result before the recast.
            if (r == Rite.RECAST) g.centeredText(font, "?", 156, 58, 0xfff5efe0);
            else g.item(r.product.displayStack(), 148, 55);
        }
        if (x >= 8 && x < 146 && y >= 54 && y < 71)
            g.setComponentTooltipForNextFrame(
                    font,
                    List.of(
                            AltarAccess.summit(v),
                            AltarAccess.text("help." + v.state().name().toLowerCase(Locale.ROOT))),
                    mx,
                    my);
        if (x >= 147 && x < 166 && y >= 54 && y < 72)
            g.setTooltipForNextFrame(
                    font,
                    r == null
                            ? AltarAccess.text("no_match")
                            : r == Rite.RECAST
                                    ? AltarAccess.text("recast_preview")
                                    : r.product.title(),
                    mx,
                    my);
        if (y >= 22
                && y <= 45
                && ((x >= 24 && x < 42) || (x >= 79 && x < 97) || (x >= 130 && x < 148))) {
            int i = x < 42 ? 0 : x < 97 ? 1 : 2;
            if (menu.getSlot(i).getItem().isEmpty())
                g.setTooltipForNextFrame(
                        font, AltarAccess.text(i == 1 ? "offering_hint" : "slate_hint"), mx, my);
        }
    }
}
