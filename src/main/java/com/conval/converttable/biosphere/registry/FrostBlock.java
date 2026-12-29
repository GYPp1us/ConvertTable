package com.conval.converttable.biosphere.registry;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Only published model states live here. Downstream game logic decides when they change. */
public class FrostBlock extends Block {
    public enum CorePhase implements StringRepresentable { IDLE, EXPANDING, STABLE, WITHERING;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    public enum Climate implements StringRepresentable { COLD, TEMPERATE, HOT;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    public enum Brake implements StringRepresentable { OFF, SLOW, FROZEN;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    public enum Harvest implements StringRepresentable { IDLE, WORKING, PAUSED;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    public static final BooleanProperty READY = BooleanProperty.create("ready"), ACTIVE = BooleanProperty.create("active");
    public static final EnumProperty<CorePhase> CORE_PHASE = EnumProperty.create("phase", CorePhase.class);
    public static final EnumProperty<Climate> CLIMATE = EnumProperty.create("climate", Climate.class);
    public static final EnumProperty<Brake> BRAKE = EnumProperty.create("phase", Brake.class);
    public static final EnumProperty<Harvest> HARVEST = EnumProperty.create("phase", Harvest.class);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape GUIDE_NS = box(2,0,1,14,2,15), GUIDE_EW = box(1,0,2,15,2,14);
    private static final VoxelShape LOW = box(1,0,1,15,3,15), WARD = box(1,0,1,15,16,15);
    private static final VoxelShape ALTAR = box(0,0,0,16,14,16);
    private final KeyCatalog key;

    protected FrostBlock(KeyCatalog key, Properties properties) { super(properties); this.key = key; }
    public final KeyCatalog catalogKey() { return key; }
    @Override public MutableComponent getName() { return key.title(); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (key) {
            case ARCANUM_VALAMA -> state.getValue(FACING).getAxis() == Direction.Axis.X ? GUIDE_EW : GUIDE_NS;
            case LIMEN_BUVEGA -> ALTAR;
            case LUX_LIOSA, RECESSUS_FLOTA -> LOW;
            case VALLUM_HERMA -> WARD;
            default -> super.getShape(state, level, pos, context);
        };
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        return state.hasProperty(FACING) ? state.setValue(FACING, context.getHorizontalDirection().getOpposite()) : state;
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.hasProperty(FACING) ? state.setValue(FACING, rotation.rotate(state.getValue(FACING))) : state;
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.hasProperty(FACING) ? state.setValue(FACING, mirror.mirror(state.getValue(FACING))) : state;
    }
    public static class Altar extends FrostBlock {
        protected Altar(Properties p) { super(KeyCatalog.LIMEN_BUVEGA,p); registerDefaultState(defaultBlockState().setValue(READY,false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(READY); }
    }
    public static class Core extends FrostBlock {
        protected Core(Properties p) { super(KeyCatalog.ORIGO_BJORDA,p); registerDefaultState(defaultBlockState().setValue(CORE_PHASE,CorePhase.IDLE).setValue(CLIMATE,Climate.TEMPERATE)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(CORE_PHASE,CLIMATE); }
    }
    public static class Toggle extends FrostBlock {
        protected Toggle(KeyCatalog key, Properties p) { super(key,p); registerDefaultState(defaultBlockState().setValue(ACTIVE,false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(ACTIVE); }
    }
    public static class BrakeStone extends FrostBlock {
        protected BrakeStone(Properties p) { super(KeyCatalog.RECESSUS_FLOTA,p); registerDefaultState(defaultBlockState().setValue(BRAKE,Brake.OFF)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(BRAKE); }
    }
    public static class Harvester extends FrostBlock {
        protected Harvester(Properties p) { super(KeyCatalog.VENATUS_VIDIMA,p); registerDefaultState(defaultBlockState().setValue(HARVEST,Harvest.IDLE).setValue(FACING,Direction.NORTH)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(HARVEST,FACING); }
    }
    public static class Guide extends FrostBlock {
        protected Guide(Properties p) { super(KeyCatalog.ARCANUM_VALAMA,p); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING); }
    }
}
