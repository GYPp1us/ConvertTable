package com.conval.converttable.biosphere.guide;

import com.conval.converttable.biosphere.registry.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class GuideContent implements FrostContent {
    @Override public void contribute(Factories f) {
        f.block(KeyCatalog.ARCANUM_VALAMA,TableBook::new);
        f.blockItem(KeyCatalog.ARCANUM_VALAMA,HandBook::new);
        f.tool(KeyCatalog.INTUITUS_OGUNA,SpyglassItem::new);
    }
    static InteractionResult open(Level world,Player reader) {
        if(reader==null)return InteractionResult.PASS;
        if(reader instanceof ServerPlayer sp) {
            if(!ServerPlayNetworking.canSend(sp,GuidePacket.TYPE))return InteractionResult.FAIL;
            ServerPlayNetworking.send(sp,GuidePacket.forReader(sp));
            FieldLessons.award(sp,"read");
        }
        return InteractionResult.SUCCESS;
    }
    public static final class HandBook extends BlockItem {
        HandBook(FrostBlock b,Item.Properties properties){super(b,properties);}
        @Override public InteractionResult use(Level w,Player p,InteractionHand h){return open(w,p);}
        @Override public InteractionResult useOn(UseOnContext c){
            return c.isSecondaryUseActive()?super.useOn(c):open(c.getLevel(),c.getPlayer());
        }
    }
    public static final class TableBook extends FrostBlock.Guide {
        TableBook(Properties p){super(p);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos at,Player p,BlockHitResult h){return open(w,p);}
        @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos at,Player p,InteractionHand hand,BlockHitResult h){
            return open(w,p);
        }
    }
}
