package com.conval.converttable.biosphere.arrays;

import com.example.converttable.ConvertTable;
import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public final class HarvestScreen extends AbstractContainerScreen<HarvestMenu> {
  private static final Identifier FRAME =
      ConvertTable.id("textures/gui/frost/venatus_vidima_gui.png");
  private static final FontDescription.Resource SMALL =
      new FontDescription.Resource(ConvertTable.id("snowline_10"));
  private static final int LIGHT = 0xfff5efe0, DARK = 0xff263034;

  HarvestScreen(HarvestMenu m, Inventory inv, Component title) {
    super(m, inv, title, 176, 158);
  }

  static Component tr(String key, Object... args) {
    return Component.translatable("arrays.convert_table." + key, args);
  }

  static Component small(Component c) {
    return c.copy().withStyle(s -> s.withFont(SMALL));
  }

  public void extractRenderState(GuiGraphicsExtractor g) {
    g.fill(0, 0, width, height, 0x86000000);
    g.blit(GuiPipeline.TEXTURED, FRAME, leftPos, topPos, 0, 0, 176, 158, 176, 158);
    super.extractRenderState(g);
  }

  protected void extractLabels(GuiGraphicsExtractor g) {
    int x = g.mouseX() - leftPos, y = g.mouseY() - topPos;
    var root = menu.home();
    var pos = root == null ? tr("not_linked") : tr("linked");
    g.text(font, small(tr("title")), 9, 5, LIGHT, false);
    g.text(font, small(tr("sample")), 34, 15, LIGHT, false);
    g.text(font, small(tr("output")), 78, 15, LIGHT, false);
    g.text(font, small(tr("rate")), 38, 26, LIGHT, false);
    g.text(font, small(pos), 37, 38, LIGHT, false);
    g.text(font, small(menu.status().label()), 9, 51, LIGHT, false);
    g.text(font, small(playerInventoryTitle), 9, 65, DARK, false);
    if (x >= 35 && x < 109 && y >= 24 && y < 36)
      g.setTooltipForNextFrame(
          font,
          menu.price() > 0 ? tr("rate_cost", menu.price()) : tr("rate_help"),
          g.mouseX(),
          g.mouseY());
    if (x >= 36 && x < 109 && y >= 37 && y < 48 && root != null)
      g.setTooltipForNextFrame(
          font, tr("root_xyz", root.getX(), root.getY(), root.getZ()), g.mouseX(), g.mouseY());
    if (x >= 8 && x < 109 && y >= 49 && y < 63)
      g.setTooltipForNextFrame(
          font,
          tr("help." + menu.status().name().toLowerCase(Locale.ROOT)),
          g.mouseX(),
          g.mouseY());
    if (x >= 13 && x < 31 && y >= 24 && y < 42 && !menu.getSlot(0).hasItem())
      g.setTooltipForNextFrame(font, tr("sample_help"), g.mouseX(), g.mouseY());
  }
}
