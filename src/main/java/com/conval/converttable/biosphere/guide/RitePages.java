package com.conval.converttable.biosphere.guide;
import com.conval.converttable.biosphere.altar.Rite;
import com.conval.converttable.biosphere.registry.KeyCatalog;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import static com.conval.converttable.biosphere.registry.KeyCatalog.*;
/** Derive concrete, non-ambiguous altar examples from its actual matcher; never cross-product two animated slots. */
public record RitePages(Rite rule,int left,int right) {
    public static final List<KeyCatalog> SLATES=List.of(BOUGHBOUND_REVERIE,STILLWATER_PALIMPSEST,UNBROKEN_COGNIZANCE,UNWROUGHT_FACET);
    public static List<RitePages> all(){var result=new ArrayList<RitePages>();for(var r:Rite.values())for(int l=0;l<4;l++)for(int other=-1;other<4;other++){
        if(other>=0&&other<l)continue;
        if(Rite.match(l,other,r.material,r.amount)==r)result.add(new RitePages(r,l,other));}
        return List.copyOf(result);}
    public Identifier id(){return ConvertTable.id("snow_altar/"+rule.name().toLowerCase(Locale.ROOT)+"/"+left+"_"+(right+1));}
    public Component name(){return Component.translatable("snowrite.convert_table.rule."+rule.name().toLowerCase(Locale.ROOT));}
    public Component note(){return Component.translatable("snowrite.convert_table."+(rule==Rite.SPIRIT?"spirit":rule==Rite.RECAST?"recast":"rite"));}
    public ItemStack leftStack(){return SLATES.get(left).displayStack();}
    public ItemStack rightStack(){return right<0?ItemStack.EMPTY:SLATES.get(right).displayStack();}
    public ItemStack middle(){return rule.amount==0?ItemStack.EMPTY:new ItemStack(BuiltInRegistries.ITEM.get(Identifier.withDefaultNamespace(rule.material)).orElseThrow(),rule.amount);}
    public List<ItemStack> outcomes(){
        if(rule==Rite.SPIRIT)return List.of(); // Entity result: decorative illustration is not a craftable item.
        if(rule==Rite.RECAST)return SLATES.stream().filter(s->s!=SLATES.get(left)).map(KeyCatalog::displayStack).toList();
        return List.of(rule.product.displayStack());
    }
}
