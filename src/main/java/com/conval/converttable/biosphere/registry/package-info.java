/**
 * The common names and registered handles for the snowline modules.
 * Use {@link com.conval.converttable.biosphere.registry.KeyCatalog} for read-only guide entries.
 * Display stacks for a spirit, ash or core are only icons; do not hand them to a player.
 * For interaction or block-entity support, declare a common {@code convert_table:frost_content}
 * Fabric entrypoint implementing {@link com.conval.converttable.biosphere.registry.FrostContent}.
 * Its contributor supplies a factory, e.g. {@code f.block(KeyCatalog.LIMEN_BUVEGA, AltarBlock::new)}.
 * Derive an altar block from {@code FrostBlock.Altar} to retain its READY state; likewise use
 * the Core, Toggle, BrakeStone, Harvester and Guide shapes when adding their respective features.
 * Pass through the supplied block/item properties. Do not access {@code FrostRegistry} during
 * contribution: typed handles are published only after all contributions have been collected.
 * A module owns its separate block-entity type, menu or interaction without registering the
 * existing block/item ID twice. There is intentionally no block item for the core or the ash.
 */
package com.conval.converttable.biosphere.registry;
