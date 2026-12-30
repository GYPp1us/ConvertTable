/**
 * Native climate desk and observation-only armillary poses.
 *
 * <p>The engine is the exclusive owner of the world's inventory, biome transition, resources, three
 * wavefronts, and mutation journal. A menu takes its current climate catalogue from the actual
 * server when opened and keeps a read-only display projection alongside normal vanilla inventory
 * synchronization. Requests target the currently open window and a specific revision.
 *
 * <p>World rendering uses tracking-scoped logical appearances, independently of whether a menu is
 * open. Changing an appearance never changes a physical block: doing so would mark adjacent
 * enrolled player beds as externally disturbed.
 */
package com.conval.converttable.biosphere.core;
