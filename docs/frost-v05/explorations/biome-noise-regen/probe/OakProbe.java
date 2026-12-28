import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;

final class OakProbe implements InvocationHandler {
    final Map<BlockPos,BlockState> changes = new TreeMap<>(VanillaProbe.ORDER);
    final RandomSource rng = RandomSource.create(7140);
    int scheduled, writes;
    BlockState state(BlockPos p) {
        return changes.getOrDefault(p, p.getY()<16? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState());
    }
    @SuppressWarnings("unchecked")
    public Object invoke(Object self, Method m, Object[] a) throws Throwable {
        return switch(m.getName()) {
            case "getMinY" -> 0; case "getMaxY" -> 63; case "getHeight" -> 64;
            case "getRandom" -> rng;
            case "getBlockState" -> state((BlockPos)a[0]);
            case "getFluidState" -> state((BlockPos)a[0]).getFluidState();
            case "isEmptyBlock" -> state((BlockPos)a[0]).isAir();
            case "isStateAtPosition" -> ((Predicate<BlockState>)a[1]).test(state((BlockPos)a[0]));
            case "isFluidAtPosition" -> ((Predicate<Object>)a[1]).test(state((BlockPos)a[0]).getFluidState());
            case "setBlock" -> {
                var pos=((BlockPos)a[0]).immutable();
                if(Math.abs(pos.getX())>12 || Math.abs(pos.getZ())>12 || pos.getY()<8 || pos.getY()>40)
                    throw new AssertionError("scratch bound exceeded");
                writes++; changes.put(pos,(BlockState)a[1]); yield true;
            }
            case "scheduleTick" -> {scheduled++;yield null;}
            default -> throw new UnsupportedOperationException(m.toString());
        };
    }
    static String test(HolderLookup.Provider registries,ChunkGenerator gen,Path out) throws Exception {
        var oak=registries.lookupOrThrow(Registries.FEATURE).getOrThrow(TreeFeatures.OAK).value();
        var journal=new OakProbe();
        var world=(WorldGenLevel)Proxy.newProxyInstance(OakProbe.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},journal);
        if(!oak.place(world,gen,RandomSource.create(87),new BlockPos(0,16,0)))throw new AssertionError("oak did not materialize");
        long trunk=journal.changes.values().stream().filter(s->s.is(Blocks.OAK_LOG)).count();
        long leaves=journal.changes.values().stream().filter(s->s.is(Blocks.OAK_LEAVES)).count();
        if(trunk==0 || leaves==0)throw new AssertionError("no identifiable complete oak");
        try(var f=Files.newBufferedWriter(out.resolve("oak.csv"))) {
            f.write("x,y,z,block\n");
            for(var entry:journal.changes.entrySet()) {
                var p=entry.getKey(); var state=entry.getValue();
                f.write(p.getX()+","+p.getY()+","+p.getZ()+","+BuiltInRegistries.BLOCK.getKey(state.getBlock())+"\n");
            }
        }
        return "oak_logs="+trunk+"\noak_leaves="+leaves+"\noak_write_calls="+journal.writes+"\noak_scheduled_ticks="+journal.scheduled+"\n";
    }
}
