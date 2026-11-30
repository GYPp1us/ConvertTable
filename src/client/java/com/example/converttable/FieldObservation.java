package com.example.converttable;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Contextual observations use the same server projection as the physical item displays. */
public final class FieldObservation {
    private static final String[] PEDESTAL = {"idle","copying","no_catalyst","no_crystal","network_changed","full",
        "no_buds","invalid_catalyst","choose_target","waiting_factors","no_source"};
    private static Component tr(String key,Object... args) {return Component.translatable("world.convert_table."+key,args);}
    static void initialize() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,ConvertTable.id("field_observation"),
            (g,delta)->draw(g));
    }
    private static void draw(GuiGraphicsExtractor g) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.gui.screen()!=null || mc.gui.hud.isHidden()) return;
        List<Component> lines=new ArrayList<>();
        int tint=0xff8be0cf;
        double fraction=0;
        if(TuningOrbit.active()) {
            var node=TuningOrbit.focused();
            lines.add(node==null?tr("orbit"):node.label());
            lines.add(tr(node==null?"orbit_aim":node.targets().size()>1?"orbit_expand":"orbit_lock"));
            lines.add(tr("orbit_back"));
        } else {
            if(!(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) return;
            var be=mc.level.getBlockEntity(hit.getBlockPos());
            if (be == null && mc.level.getBlockState(hit.getBlockPos()).is(net.minecraft.world.level.block.Blocks.SNOW)
                    && mc.level.getBlockEntity(hit.getBlockPos().below()) instanceof FrostHabitatBlockEntity covered)
                be = covered;
            if(be instanceof FrostHabitatBlockEntity h) {
                lines.add(Component.translatable("ecology.convert_table.stage."+h.stage()));
                lines.add(tr("soil",h.fertility(),h.condensates()));
                lines.add(tr("climate",sign(h.warm()),sign(h.wet()),sign(h.openSky()),sign(h.wildlife())));
                lines.add(h.nextStep());
                fraction=(double)h.progress()/h.requiredProgress();
                if(h.stage()==5)tint=0xffd48a92;
            } else if(be instanceof WorldView.Source source) {
                WorldView v=source.worldView();
                var block=be.getBlockState().getBlock();
                lines.add(block.getName());
                if(be instanceof ConversionTableBlockEntity t) {
                    int type=t.variantIndex();
                    tint=new int[]{0xfff2c173,0xffcdaeff,0xff8be0cf}[type];
                    int currency=switch(type){case 0->t.getItem(1).getCount();case 1->v.phase();default->v.souls();};
                    lines.add(tr("balance."+type,currency,v.cost()));
                    if(v.status()!=0 || TuningOrbit.holdingStaff(mc)) lines.add(Component.translatable("gui.convert_table.status."+v.status()));
                    if(type>0 && v.target()!=null && !v.target().getPath().equals("air") &&
                        (WorldInteraction.zone(hit)==WorldInteraction.Zone.CENTER || TuningOrbit.holdingStaff(mc)))
                        lines.add(tr("target",new ItemStack(BuiltInRegistries.ITEM.getValue(v.target())).getHoverName()));
                    if(TuningOrbit.holdingStaff(mc) || v.inputMode()!=0)
                        lines.add(tr("modes",Component.translatable("gui.convert_table.mode."+v.inputMode()),
                            Component.translatable("gui.convert_table.match."+v.matchMode())));
                } else {
                    tint=0xffc7b0ef;
                    lines.add(tr("rate",GrowthNumbers.rate(v.available()),GrowthNumbers.rate(v.rate())));
                    if(be instanceof CatalystPedestalBlockEntity) {
                        lines.add(tr("growth_cost",GrowthNumbers.factors(v.progress()),v.cost()));
                        lines.add(Component.translatable("gui.convert_table.growth."+PEDESTAL[Math.clamp(v.status(),0,10)]));
                    }
                }
                if(be instanceof CrystalTableBlockEntity) lines.add(tr("network",v.inputs(),v.outputs()));
                else if(v.boundInputs()!=v.inputs() || v.boundOutputs()!=v.outputs())
                    lines.add(tr("accessible",v.inputs(),v.boundInputs(),v.outputs(),v.boundOutputs(),tr(v.running()?"continuous":"manual")));
                else if(v.running() || v.inputs()>0 || v.outputs()>0 || TuningOrbit.holdingStaff(mc))
                    lines.add(tr("links",v.inputs(),v.outputs(),tr(v.running()?"continuous":"manual")));
                lines.add(action(mc,hit,be));
                fraction=v.maximum()>0?(double)v.progress()/v.maximum():0;
            } else return;
        }
        int width=Math.max(98,Math.min(208,g.guiWidth()/2-14));
        int x=8,y=12;
        int height=8;
        for(var line:lines) height+=mc.font.split(line,width-12).size()*10;
        g.fill(x,y,x+width,y+height,0xc315222c);
        g.fill(x,y,x+2,y+height,tint);
        g.fill(x+2,y+height-1,x+width,y+height,0xff364951);
        g.fill(x+2,y+height-1,x+2+(int)((width-2)*Math.clamp(fraction,0,1)),y+height,tint);
        int row=y+4;
        for(int i=0;i<lines.size();i++) {
            for(var split:mc.font.split(lines.get(i),width-12)) {
                g.text(mc.font,split,x+7,row,i==0?tint:i==lines.size()-1?0xffeed7a8:0xffdae3df,false);
                row+=10;
            }
        }
    }
    private static String sign(boolean value) {return value?"＋":"−";}
    private static Component action(Minecraft mc,BlockHitResult hit,BlockEntity be) {
        boolean pedestal=be instanceof CatalystPedestalBlockEntity;
        if(be instanceof CrystalTableBlockEntity) return tr("trace");
        var held = mc.player.getMainHandItem();
        if(WorldInteraction.isStaff(held) || held.isEmpty() && WorldInteraction.isStaff(mc.player.getOffhandItem())) {
            Direction face=WorldInteraction.face(be,hit);
            boolean trace=pedestal || be instanceof ConversionTableBlockEntity t && t.variantIndex()==2;
            if(trace && mc.player.isShiftKeyDown() && face!=Direction.UP) return tr("trace");
            if(!pedestal && face==Direction.WEST && (be instanceof ConversionTableBlockEntity t && t.variantIndex()>0 || ((WorldView.Source)be).worldView().inputs()>0)) return tr("set_input");
            if(be instanceof ConversionTableBlockEntity t && t.variantIndex()>0 && face==Direction.EAST) return tr("set_match");
            boolean ring=pedestal || ((ConversionTableBlockEntity)be).variantIndex()>0;
            return tr(ring && face==Direction.UP && !mc.player.isShiftKeyDown()?"open_ring":"toggle");
        }
        WorldInteraction.Zone zone=WorldInteraction.zone(hit);
        if(zone==WorldInteraction.Zone.CENTER) {
            if(!held.isEmpty() && be instanceof ConversionTableBlockEntity t && t.variantIndex()==0) return tr("random_center");
            if(!held.isEmpty()) return tr("sample");
            return tr(pedestal || mc.player.isShiftKeyDown()?"toggle":"start");
        }
        boolean sculk=be instanceof ConversionTableBlockEntity t && t.variantIndex()==2;
        String slot=switch(zone) {case INPUT->pedestal?"catalyst":"input"; case AUX->pedestal?"source":sculk?"reagent":"fuel";
            case RETURN->sculk?"return":"output"; default->"output";};
        Container inv=(Container)be;
        int index=switch(zone){case INPUT->0;case AUX->pedestal?10:sculk?3:1;case RETURN->sculk?4:2;default->2;};
        if(pedestal && (zone==WorldInteraction.Zone.RETURN || zone==WorldInteraction.Zone.OUTPUT)){
            index=1; while(index<9 && inv.getItem(index).isEmpty()) index++;
        }
        ItemStack stack=inv.getItem(index);
        Component content=stack.isEmpty()?tr("empty"):tr("stack",stack.getHoverName(),stack.getCount());
        boolean output=zone==WorldInteraction.Zone.OUTPUT || zone==WorldInteraction.Zone.RETURN;
        String verb=held.isEmpty()?"take":output?"free_hand":"put";
        return tr("zone."+verb,tr("slot."+slot),content);
    }
}
