import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import com.mojang.serialization.Lifecycle;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.worldgen.features.OreFeatures;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.feature.Feature;

import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;

/** Standalone Linux probe. No mod, server save, networking or live level. */
public class VanillaProbe {
    static final long SEED = 20261228L;
    static final int FLOOR = 0, HEIGHT = 32;
    static final LevelHeightAccessor BOX = LevelHeightAccessor.create(FLOOR, HEIGHT);
    static final Comparator<BlockPos> ORDER = Comparator.<BlockPos>comparingInt(BlockPos::getX)
        .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY);

    static class Scratch implements InvocationHandler {
        final Map<ChunkPos, ProtoChunk> chunks = new HashMap<>();
        final BlockPos forbid;
        int worldSetterCalls, permissionChecks;
        Scratch(PalettedContainerFactory palettes, BlockPos forbid) {
            this.forbid=forbid;
            for(int cx=-2; cx<2; cx++) for(int cz=-2; cz<2; cz++) {
                var pos = new ChunkPos(cx,cz);
                var chunk = new ProtoChunk(pos, UpgradeData.EMPTY, BOX, palettes, null);
                chunks.put(pos, chunk);
                for(var section: chunk.getSections())
                    for(int x=0;x<16;x++) for(int z=0;z<16;z++) for(int y=0;y<16;y++)
                        section.setBlockState(x,y,z,Blocks.STONE.defaultBlockState(),false);
            }
        }
        public Object invoke(Object self, Method m, Object[] a) throws Throwable {
            return switch(m.getName()) {
                case "getMinY" -> BOX.getMinY(); case "getMaxY" -> BOX.getMaxY();
                case "getHeight" -> BOX.getHeight(); case "getSectionsCount" -> BOX.getSectionsCount();
                case "getSectionIndex" -> BOX.getSectionIndex((int)a[0]);
                case "getChunk" -> Objects.requireNonNull(chunks.get(new ChunkPos((int)a[0],(int)a[1])),"proposal left scratch window");
                case "anyHeightMatches" -> true; // homogeneous stone through the test window
                case "ensureCanWrite" -> { permissionChecks++; yield !a[0].equals(forbid); }
                case "setBlock","setBlockState" -> {worldSetterCalls++;throw new AssertionError("unexpected generic level write");}
                default -> throw new UnsupportedOperationException(m.toString());
            };
        }
        SortedSet<BlockPos> run(Feature ore, NoiseBasedChunkGenerator generator) {
            var world = (WorldGenLevel)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{WorldGenLevel.class},this);
            if(!ore.place(world,generator,RandomSource.create(SEED),new BlockPos(-1,16,-1)))
                throw new AssertionError("no vein");
            var found = new TreeSet<BlockPos>(ORDER);
            for(int x=-32;x<32;x++) for(int z=-32;z<32;z++) for(int y=0;y<32;y++) {
                BlockPos p=new BlockPos(x,y,z);
                if(chunks.get(new ChunkPos(x>>4,z>>4)).getBlockState(p).is(Blocks.IRON_ORE)) found.add(p);
            }
            return found;
        }
    }

    static String defaultIron(HolderLookup.Provider look, NoiseBasedChunkGenerator generator, PalettedContainerFactory palettes, Path out) throws Exception {
        Map<TagKey<Block>,List<Holder<Block>>> host=new HashMap<>();
        for (String key:List.of("stone_ore_replaceables","deepslate_ore_replaceables")) {
            List<Holder<Block>> members=new ArrayList<>();
            try (var in=Objects.requireNonNull(VanillaProbe.class.getResourceAsStream("/data/minecraft/tags/block/"+key+".json"));
                 var reader=new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8)) {
                for(var value:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("values"))
                    members.add(BuiltInRegistries.BLOCK.get(Identifier.parse(value.getAsString())).orElseThrow());
            }
            host.put(TagKey.create(Registries.BLOCK,Identifier.withDefaultNamespace(key)),members);
        }
        // Fixture has only regular stone; bind the release's two ore host tags, not a live world's data packs.
        BuiltInRegistries.BLOCK.prepareTagReload(new TagLoader.LoadResult<>(Registries.BLOCK,host)).apply();
        var ore=look.lookupOrThrow(Registries.FEATURE).getOrThrow(OreFeatures.ORE_IRON).value();
        var result=new Scratch(palettes,null).run(ore,generator);
        try(var f=Files.newBufferedWriter(out.resolve("iron-default.csv"))) {
            f.write("x,y,z\n");
            for(var p:result) f.write(p.getX()+","+p.getY()+","+p.getZ()+"\n");
        }
        return "registered_iron_size9_blocks="+result.size()+"\n";
    }

    public static void main(String[] args) throws Exception {
        Path out=Path.of(args[0]); Files.createDirectories(out);
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        String version=SharedConstants.getCurrentVersion().id();
        if(!version.equals("26.4.1")) throw new IllegalStateException("wrong release: "+version);
        var look=VanillaRegistries.createWorldLookup();
        var biome=look.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var settings=look.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var generator=new NoiseBasedChunkGenerator(new FixedBiomeSource(biome),settings);
        var height = LevelHeightAccessor.create(-64,384);
        for (int pass=0;pass<2;pass++) {
            long seed=pass==0?SEED:881903L;
            int dx=pass==0?0:-247, dz=pass==0?0:1109;
            var rng=RandomState.createForGenerator(look.lookupOrThrow(Registries.NOISE),seed,generator,height);
            try(var f=Files.newBufferedWriter(out.resolve(pass==0?"columns.csv":"columns-holdout.csv"))) {
                f.write("x,z,vanilla_solid_top_y\n");
                for(int x=-32;x<=32;x+=4) for(int z=-32;z<=32;z+=4) {
                    var column=generator.getBaseColumn(dx+x,dz+z,height,rng);
                    int y=height.getMaxY(); while(y>height.getMinY() && !column.isSolid(y)) y--;
                    f.write(x+","+z+","+y+"\n");
                }
            }
        }
        var biomes=new MappedRegistry<Biome>(Registries.BIOME,Lifecycle.stable());
        biomes.register(Biomes.PLAINS,biome.value(),RegistrationInfo.BUILT_IN);
        var palettes=PalettedContainerFactory.create(biomes.freeze());
        // Actual 26.4.1 ore implementation, explicit test preset; not the full biome decoration pass.
        var ore = new OreFeature(new BlockMatchTest(Blocks.STONE),Blocks.IRON_ORE.defaultBlockState(),40);
        var first = new Scratch(palettes,null); var proposed=first.run(ore,generator);
        var sentinel=proposed.stream().filter(p->proposed.contains(p.above()) && proposed.contains(p.below())).findFirst().orElseThrow();
        var second = new Scratch(palettes,sentinel); var guarded=second.run(ore,generator);
        var chunkCount=proposed.stream().map(p->new ChunkPos(p.getX()>>4,p.getZ()>>4)).distinct().count();
        if(chunkCount<2 || !guarded.contains(sentinel) || first.worldSetterCalls!=0) throw new AssertionError("negative control not reproduced");
        try(var f=Files.newBufferedWriter(out.resolve("ore.csv"))) {
            f.write("x,y,z,protected_interior\n");
            for(var p:proposed) f.write(p.getX()+","+p.getY()+","+p.getZ()+","+(p.equals(sentinel)?1:0)+"\n");
        }
        String receipt="release="+version+"\nseed="+SEED+"\ncolumns=289\nholdout_columns=289\nholdout_seed=881903\nholdout_origin_x=-247\nholdout_origin_z=1109\nraw_ore="+proposed.size()+"\nchunks="+chunkCount+"\n"+
            "generic_level_writes="+first.worldSetterCalls+"\npermission_checks="+second.permissionChecks+"\ninterior_veto_ignored="+guarded.contains(sentinel)+"\n";
        receipt += OakProbe.test(look,generator,out);
        receipt += defaultIron(look,generator,palettes,out);
        Files.writeString(out.resolve("vanilla.txt"),receipt); System.out.print(receipt);
    }
}
