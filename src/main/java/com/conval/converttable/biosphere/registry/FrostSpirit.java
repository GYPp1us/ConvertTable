package com.conval.converttable.biosphere.registry;

import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Non-pickable visual entity. Ownership, escort and planting belong to the altar module. */
public class FrostSpirit extends Entity implements ItemSupplier {
    private final ItemStack appearance = KeyCatalog.ADVENTUS_FAEDA.displayStack();
    public FrostSpirit(EntityType<? extends FrostSpirit> type, Level level) { super(type, level); }
    @Override protected Component getTypeName() { return KeyCatalog.ADVENTUS_FAEDA.title(); }
    @Override public ItemStack getItem() { return appearance; }
    @Override public ItemStack getPickResult() { return ItemStack.EMPTY; }
    @Override public boolean hurtServer(ServerLevel level, DamageSource cause, float amount) { return false; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data) { }
    @Override protected void readAdditionalSaveData(ValueInput input) { }
    @Override protected void addAdditionalSaveData(ValueOutput output) { }
}
