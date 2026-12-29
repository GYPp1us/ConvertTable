package com.conval.converttable.biosphere.altar;

import static com.conval.converttable.biosphere.registry.KeyCatalog.*;

import com.conval.converttable.biosphere.registry.KeyCatalog;

import java.util.List;

/**
 * Frozen three-slot table. One rule must match; an ambiguous table is an error, not a priority
 * list.
 */
public enum Rite {
    SPIRIT(ADVENTUS_FAEDA, Slates.DIFFERENT, "", 0),
    RECAST(null, Slates.EQUAL, "amethyst_block", 1),
    OBSERVE(INTUITUS_OGUNA, Slates.ONE, "spyglass", 1),
    HASTEN(LUX_LIOSA, Slates.ONE, "gold_block", 1),
    SLOW(RECESSUS_FLOTA, Slates.ONE, "clock", 1),
    WARD(VALLUM_HERMA, Slates.DIFFERENT, "iron_block", 2),
    HARVEST(VENATUS_VIDIMA, Slates.WOOD_ROCK, "diamond_block", 4);

    static final List<KeyCatalog> SLATES =
            List.of(
                    BOUGHBOUND_REVERIE,
                    STILLWATER_PALIMPSEST,
                    UNBROKEN_COGNIZANCE,
                    UNWROUGHT_FACET);

    enum Slates {
        ONE,
        EQUAL,
        DIFFERENT,
        WOOD_ROCK
    }

    public final KeyCatalog product;
    final Slates shape;
    public final String material;
    public final int amount;

    Rite(KeyCatalog product, Slates shape, String material, int amount) {
        this.product = product;
        this.shape = shape;
        this.material = material;
        this.amount = amount;
    }

    public static Rite match(int l, int r, String center, int n) {
        if (l < -1 || l > 3 || r < -1 || r > 3 || n < 0 || (n == 0) != center.isEmpty())
            return null;
        Rite found = null;
        for (var rule : values()) {
            if (!rule.material.equals(center) || n < rule.amount) continue;
            if (!switch (rule.shape) {
                case ONE -> (l == -1) != (r == -1);
                case EQUAL -> l >= 0 && l == r;
                case DIFFERENT -> l >= 0 && r >= 0 && l != r;
                case WOOD_ROCK -> l == 0 && r == 3 || l == 3 && r == 0;
            }) continue;
            if (found != null)
                throw new IllegalStateException(
                        "Ambiguous snow altar recipe: " + found + " and " + rule);
            found = rule;
        }
        return found;
    }

    static int other(int input, int roll) {
        if (input < 0 || input > 3 || roll < 0 || roll >= 3)
            throw new IllegalArgumentException("Invalid slate or draw");
        return roll >= input ? roll + 1 : roll;
    }
}
