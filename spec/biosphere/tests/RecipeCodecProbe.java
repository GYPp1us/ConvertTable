import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;

/** Runs against the official release's codec, matching and assembly, not an imitation of shaped crafting. */
public final class RecipeCodecProbe {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var lookup=net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        for (var pending:BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup)) pending.apply();
        var ctx=RegistryOps.create(JsonOps.INSTANCE,lookup);
        int outputs=0,positives=0,negatives=0;
        for(var element:JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray()) {
            var def=element.getAsJsonObject();
            ShapedRecipe recipe=(ShapedRecipe)Recipe.DIRECT_CODEC.parse(ctx,def).getOrThrow();
            var pattern=def.getAsJsonArray("pattern");var map=def.getAsJsonObject("key");
            int width=pattern.get(0).getAsString().length(),height=pattern.size();
            var expected=Identifier.parse(def.getAsJsonObject("result").get("id").getAsString());
            for(int ox=0;ox<=3-width;ox++) for(int oy=0;oy<=3-height;oy++) for(int mirror=0;mirror<2;mirror++) {
                List<ItemStack> items=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
                int first=-1;
                for(int y=0;y<height;y++)for(int x=0;x<width;x++) {
                    char k=pattern.get(y).getAsString().charAt(mirror==0?x:width-1-x);
                    if(k==' ')continue;
                    var id=Identifier.parse(map.get(""+k).getAsString());
                    items.set((oy+y)*3+ox+x,new ItemStack(BuiltInRegistries.ITEM.get(id).orElseThrow()));
                    if(first<0) first=(oy+y)*3+ox+x;
                }
                var input=CraftingInput.of(3,3,items);
                if(!recipe.matches(input,null))throw new AssertionError("positive failed "+expected);
                var result=recipe.assemble(input);
                if(result.getCount()!=1 || !BuiltInRegistries.ITEM.getKey(result.getItem()).equals(expected))
                    throw new AssertionError("assembly differs "+expected);
                positives++;
                for (boolean wrong:new boolean[]{false,true}) {
                    var faulty=new ArrayList<>(items);
                    faulty.set(first,wrong?new ItemStack(BuiltInRegistries.ITEM.get(Identifier.parse("minecraft:nether_star")).orElseThrow()):ItemStack.EMPTY);
                    if(recipe.matches(CraftingInput.of(3,3,faulty),null))throw new AssertionError("false match "+expected);
                    negatives++;
                }
            }
            outputs++;
        }
        System.out.printf("FREEZE_RECIPE_CODEC %d %d %d%n",outputs,positives,negatives);
    }
}
