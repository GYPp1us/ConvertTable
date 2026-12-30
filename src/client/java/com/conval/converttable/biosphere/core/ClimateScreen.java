package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.BiosphereApi;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public final class ClimateScreen extends AbstractContainerScreen<ClimateMenu> {
  public static final Identifier FRAME = ConvertTable.id("textures/gui/frost/origo_bjorda_gui.png");
  private static final Identifier ATLAS = ConvertTable.id("textures/gui/frost/frost_controls.png");
  private static final FontDescription.Resource SMALL =
      new FontDescription.Resource(ConvertTable.id("snowline_10"));
  private static final int INK = 0xfff5efe0,
      AQUA = 0xffa7e3d4,
      HINT = 0xffc3cfd2,
      WARN = 0xffffce93;
  private final List<Key> climate = new ArrayList<>(),
      beds = new ArrayList<>(),
      detail = new ArrayList<>();
  private int ox = 0, oy = 0, oz = -2, role = 0;
  private boolean building, confirm, measuring;
  private Key apply;

  private static Component t(String k, Object... args) {
    return ClimateDesk.text(k, args);
  }

  private static Component small(Component c) {
    return c.copy().withStyle(s -> s.withFont(SMALL));
  }

  private static Component part(String key, String id) {
    String fallback = id.isBlank() ? "…" : id.replace('_', ' ');
    return Component.translatableWithFallback(
        "climate.convert_table." + key + "." + id.toLowerCase(Locale.ROOT), fallback);
  }

  private static Component biome(String id) {
    var v = Identifier.tryParse(id);
    return v == null || id.isEmpty()
        ? t("waiting")
        : Component.translatableWithFallback(
            "biome." + v.getNamespace() + "." + v.getPath(), v.getPath().replace('_', ' '));
  }

  private static Component item(String id) {
    var v = Identifier.tryParse(id);
    return v == null
        ? Component.empty()
        : BuiltInRegistries.ITEM
            .get(v)
            .map(h -> h.value().getDefaultInstance().getHoverName())
            .orElse(Component.literal(id));
  }

  public ClimateScreen(ClimateMenu menu, Inventory inv, Component title) {
    super(menu, inv, title, 196, 192);
  }

  @Override
  protected void init() {
    super.init();
    climate.clear();
    beds.clear();
    detail.clear();
    for (int a = 0; a < 2; a++)
      for (int dir : List.of(-1, 1)) {
        final boolean terrain = a == 0;
        final int d = dir;
        key(
            climate,
            d < 0 ? 9 : 70,
            29 + 27 * a,
            12,
            12,
            d,
            t(
                terrain
                    ? (d < 0 ? "terrain_prev" : "terrain_next")
                    : (d < 0 ? "climate_prev" : "climate_next")),
            () -> {
              String pool = menu.opening.book().step(menu.view().pool(), terrain, d);
              if (!pool.equals(menu.view().pool()))
                send(ClimateWire.Action.SET_POOL, pool, menu.opening.pos());
            });
      }
    key(climate, 9, 80, 73, 13, 0, t("bed_mode"), () -> mode(true));
    for (int a = 0; a < 4; a++)
      for (int dir : List.of(-1, 1)) {
        final int axis = a, d = dir;
        key(
            beds,
            d < 0 ? 9 : 70,
            17 + 14 * a,
            12,
            12,
            d,
            t(
                "adjust",
                axis == 3 ? t("use") : Component.literal("XYZ".substring(axis, axis + 1)),
                d < 0 ? "−" : "+"),
            () -> {
              confirm = false;
              switch (axis) {
                case 0 -> ox = Math.clamp(ox + d, -4, 4);
                case 1 -> oy = Math.clamp(oy + d, -3, 3);
                case 2 -> oz = Math.clamp(oz + d, -4, 4);
                case 3 -> role = Math.floorMod(role + d, BiosphereApi.Role.values().length);
              }
              refresh();
            });
      }
    apply =
        key(
            beds,
            8,
            80,
            44,
            13,
            0,
            t("preview"),
            () -> {
              if (!confirm) {
                confirm = true;
                refresh();
                return;
              }
              send(ClimateWire.Action.ENROLL, BiosphereApi.Role.values()[role].name(), bed());
              confirm = false;
              refresh();
            });
    key(beds, 54, 80, 29, 13, 0, t("back"), () -> mode(false));
    key(
        detail,
        9,
        80,
        73,
        13,
        0,
        t("back"),
        () -> {
          measuring = false;
          mode(false);
        });
    key(
        new ArrayList<>(),
        86,
        85,
        45,
        11,
        2,
        t("read_rings"),
        () -> {
          measuring = !measuring;
          building = false;
          confirm = false;
          setFocused(null);
          refresh();
        });
    refresh();
  }

  private void send(ClimateWire.Action action, String value, BlockPos p) {
    ClientPlayNetworking.send(menu.request(action, value, p));
  }

  private BlockPos bed() {
    return menu.opening.pos().offset(ox, oy, oz);
  }

  private void mode(boolean value) {
    building = value;
    confirm = false;
    measuring = false;
    setFocused(null);
    refresh();
  }

  private Key key(
      List<Key> set, int x, int y, int w, int h, int dir, Component label, Runnable fn) {
    Key result = addRenderableWidget(new Key(leftPos + x, topPos + y, w, h, dir, label, fn));
    result.setTooltip(Tooltip.create(label));
    set.add(result);
    return result;
  }

  private final class Key extends Button {
    final int dir;

    Key(int x, int y, int w, int h, int dir, Component label, Runnable action) {
      super(x, y, w, h, label, b -> action.run(), DEFAULT_NARRATION);
      this.dir = dir;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g) {
      if (dir == 2) {
        var v = menu.view();
        var text = v.revision() < 0 ? t("waiting") : t("rings_button");
        if (isFocused() || isHovered())
          g.outline(getX(), getY(), getWidth(), getHeight(), 0xff9eb6ac);
        drawFit(g, text, getX() + 1, getY() + 1, getWidth() - 2, AQUA, false);
        return;
      }
      if (dir != 0) {
        int sx, sy;
        if (dir < 0) {
          sx = !active ? 125 : isFocused() ? 94 : isHovered() ? 32 : 1;
          sy = 1;
        } else {
          sx = !active ? 32 : isFocused() ? 1 : isHovered() ? 187 : 156;
          sy = !active || isFocused() ? 16 : 1;
        }
        g.blit(GuiPipeline.TEXTURED, ATLAS, getX(), getY(), sx, sy, 12, 12, 256, 128);
        return;
      }
      int fill = !active ? 0xff343e3f : isFocused() || isHovered() ? 0xff435d59 : 0xff35494a;
      g.fill(getX(), getY(), getRight(), getBottom(), fill);
      g.outline(getX(), getY(), getWidth(), getHeight(), isFocused() ? 0xfff3daaa : 0xff698782);
      var label = small(getMessage());
      drawFit(g, label, getX() + 2, getY() + 2, getWidth() - 4, active ? INK : HINT, true);
    }
  }

  @Override
  protected void containerTick() {
    super.containerTick();
    refresh();
  }

  private void refresh() {
    for (int i = 0; i < climate.size(); i++) {
      var k = climate.get(i);
      k.setVisible(!building && !measuring);
      k.active = i == 4 || menu.view().writable();
    }
    for (var k : beds) {
      k.setVisible(building);
      k.active = true;
    }
    for (var k : detail) {
      k.setVisible(measuring);
      k.active = true;
    }
    if (apply != null) {
      apply.active = menu.view().writable() && ClimateMenu.validBed(menu.opening.pos(), bed());
      apply.setMessage(t(confirm ? "confirm" : "preview"));
      var p = bed();
      apply.setTooltip(
          Tooltip.create(
              t(
                  "bed_preview",
                  p.getX(),
                  p.getY(),
                  p.getZ(),
                  part("role", BiosphereApi.Role.values()[role].name()))));
    }
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor g) {
    g.fill(0, 0, width, height, 0x86000000);
    g.blit(GuiPipeline.TEXTURED, FRAME, leftPos, topPos, 0, 0, 196, 192, 196, 192);
    super.extractRenderState(g);
  }

  private void sprite(GuiGraphicsExtractor g, int x, int y, int sx, int sy, int w, int h) {
    g.blit(GuiPipeline.TEXTURED, ATLAS, x, y, sx, sy, w, h, 256, 128);
  }

  private void drawFit(
      GuiGraphicsExtractor g, Component text, int x, int y, int w, int color, boolean center) {
    var full = small(text);
    int fw = font.width(full);
    if (fw <= w) {
      g.text(font, full, center ? x + (w - fw) / 2 : x, y, color, false);
      return;
    }
    String s = full.getString();
    Component clipped = small(Component.literal("…"));
    for (int end = s.length(); end > 0; ) {
      end = s.offsetByCodePoints(end, -1);
      var attempt = small(Component.literal(s.substring(0, end) + "…"));
      if (font.width(attempt) <= w) {
        clipped = attempt;
        break;
      }
    }
    g.text(font, clipped, x, y, color, false);
  }

  private void label(GuiGraphicsExtractor g, Component c, int x, int y, int w, int col) {
    drawFit(g, c, x, y, w, col, false);
    if (font.width(small(c)) > w && over(g, x, y, w, 10)) tip(g, List.of(c));
  }

  private boolean over(GuiGraphicsExtractor g, int x, int y, int w, int h) {
    int mx = g.mouseX() - leftPos, my = g.mouseY() - topPos;
    return mx >= x && mx < x + w && my >= y && my < y + h;
  }

  private void tip(GuiGraphicsExtractor g, List<Component> lines) {
    g.setComponentTooltipForNextFrame(font, lines, g.mouseX(), g.mouseY());
  }

  private static String distance(int cost) {
    long n = Math.max(0, cost);
    return n % 10 == 0 ? Long.toString(n / 10) : (n / 10) + "." + (n % 10);
  }

  /**
   * Keep the number visible. Prose can wrap into its tooltip; a measurement cannot be ellipsized.
   */
  private void ring(GuiGraphicsExtractor g, String lane, int y, int units) {
    var value = small(Component.literal(distance(units)));
    int w = font.width(value);
    label(g, t("lane_" + lane), 10, y, Math.max(1, 70 - w - 4), HINT);
    g.text(font, value, 81 - w, y, INK, false);
    if (over(g, 9, y, 73, 10)) tip(g, List.of(t(lane, distance(units))));
  }

  @Override
  protected void extractLabels(GuiGraphicsExtractor g) {
    var v = menu.view();
    var active = menu.opening.book().pool(v.pool());
    int mx = g.mouseX() - leftPos, my = g.mouseY() - topPos;
    g.text(font, title, 10, 5, INK, false);
    if (!v.writable() || !v.feedback().isEmpty()) {
      String msg =
          v.revision() < 0
              ? "unready"
              : !v.writable() ? "readonly" : v.feedback().toLowerCase(Locale.ROOT);
      label(
          g,
          Component.translatableWithFallback(
              "climate.convert_table.note." + msg, t("not_changed").getString()),
          86,
          5,
          103,
          msg.endsWith("_ok") ? AQUA : WARN);
    }
    if (measuring) {
      label(g, t("ring_units"), 10, 19, 72, AQUA);
      ring(g, "outer", 33, v.outer());
      ring(g, "middle", 47, v.middle());
      ring(g, "inner", 61, v.inner());
    } else if (!building) {
      label(g, t("terrain"), 10, 19, 70, HINT);
      label(g, t("climate"), 10, 46, 70, HINT);
      label(g, active == null ? t("waiting") : part("land", active.terrain()), 23, 31, 45, INK);
      label(g, active == null ? t("waiting") : part("pool", active.id()), 23, 58, 45, INK);
    } else {
      var p = bed();
      int[] coords = {p.getX(), p.getY(), p.getZ()};
      for (int i = 0; i < 3; i++)
        label(
            g,
            Component.literal("XYZ".substring(i, i + 1) + " " + coords[i]),
            23,
            19 + 14 * i,
            45,
            INK);
      label(g, part("role", BiosphereApi.Role.values()[role].name()), 23, 61, 45, AQUA);
    }
    label(g, t("key"), 89, 19, 40, HINT);
    label(g, t("life"), 135, 19, 50, HINT);
    boolean locked = !v.key().isEmpty();
    boolean waiting = v.revision() < 0;
    sprite(g, 89, 57, locked ? 87 : 99, 16, 10, 10);
    label(g, t(locked ? "locked" : "natural"), 101, 57, 29, locked ? AQUA : INK);
    label(g, biome(v.biome()), 89, 76, 75, INK);
    label(g, t("slate"), 164, 76, 28, HINT);
    String phase = v.phase().toLowerCase(Locale.ROOT);
    int level =
        phase.equals("healthy")
            ? 3
            : phase.equals("strained") ? 2 : phase.equals("dormant") ? 1 : 0;
    sprite(g, 135, 30, level == 1 ? 183 : level == 2 ? 171 : level == 3 ? 159 : 195, 16, 10, 10);
    label(g, part("phase", phase), 147, 30, 40, level == 1 || level == 2 ? WARN : INK);
    // Three labelled condition bands, not a fabricated health percentage.
    for (int i = 0; i < 3; i++)
      g.fill(
          136 + i * 14,
          44,
          148 + i * 14,
          48,
          i < level ? (level < 3 ? 0xffd2a16b : 0xff7bbaaa) : 0xff485254);
    if ("CLOSED".equals(v.seal())) sprite(g, 133, 53, 196, 31, 32, 22);
    else if ("OPEN".equals(v.seal())) sprite(g, 133, 53, 1, 55, 32, 22);
    else {
      g.outline(135, 55, 26, 16, 0xff77898b);
      g.text(font, small(Component.literal("…")), 144, 57, HINT, false);
    }
    int[] icons = {231, 1, 21, 41}, off = {241, 11, 31, 51};
    for (int i = 0; i < 4; i++)
      sprite(
          g,
          132 + i * 13,
          87,
          (v.stones() & (1 << i)) != 0 ? icons[i] : off[i],
          i == 0 ? 16 : 31,
          8,
          7);
    // Outside, soil and roots: always show real committed distances, with titled hover detail.
    label(g, playerInventoryTitle, 18, 98, 160, 0xff263034);
    if (over(g, 88, 18, 43, 54) && !getMenu().getSlot(0).hasItem() && active != null) {
      List<Component> l = new ArrayList<>();
      l.add(t("key_hint"));
      for (var m : active.members()) l.add(t("key_row", item(m.item()), biome(m.biome())));
      tip(g, l);
    }
    if (over(g, 87, 74, 79, 11))
      tip(g, List.of(t(locked ? "locked_target" : "natural_target", biome(v.biome()))));
    if (over(g, 133, 52, 33, 23) || over(g, 86, 86, 44, 9))
      tip(
          g,
          List.of(
              t("outer", distance(v.outer())),
              t("middle", distance(v.middle())),
              t("inner", distance(v.inner())),
              part("seal", v.seal())));
    if (over(g, 134, 18, 53, 32))
      tip(g, List.of(part("phase", phase), part("care", phase), part("seal", v.seal())));
    if (over(g, 168, 53, 20, 31) && !getMenu().getSlot(1).hasItem())
      tip(g, List.of(t("output_hint")));
    if (my >= 85 && my < 96 && mx >= 132 && mx <= 184) {
      int i = Math.min(3, (mx - 132) / 13);
      tip(
          g,
          List.of(
              t("stone" + i),
              t(
                  (v.stones() & (1 << i)) == 0
                      ? "inactive"
                      : (i == 1 && (v.stones() & 16) != 0) ? "frozen" : "active")));
    }
  }
}
