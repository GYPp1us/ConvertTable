package com.example.converttable;

import java.lang.ref.WeakReference;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Only the server constructs the ring and validates a selected product against current inputs. */
public final class WorldTuning {
    private static final int TRACE_LIMIT = 4096;
    private static final int RING_LIFETIME = 20 * 90;
    private record Session(WeakReference<BlockEntity> station, Set<Identifier> offered, long expires) {}
    private static final WeakHashMap<ServerPlayer, Session> SESSIONS = new WeakHashMap<>();
    private WorldTuning() {}

    public record Open(BlockPos pos, List<Identifier> targets) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(ConvertTable.id("open_world_ring"));
        static final StreamCodec<io.netty.buffer.ByteBuf, Open> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, Open::pos, Identifier.STREAM_CODEC.apply(ByteBufCodecs.list(32768)), Open::targets, Open::new);
        @Override public Type<Open> type() { return TYPE; }
    }
    public record Select(BlockPos pos, Identifier target) implements CustomPacketPayload {
        public static final Type<Select> TYPE = new Type<>(ConvertTable.id("tune_world_ring"));
        static final StreamCodec<io.netty.buffer.ByteBuf, Select> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, Select::pos, Identifier.STREAM_CODEC, Select::target, Select::new);
        @Override public Type<Select> type() { return TYPE; }
    }
    public record Trace(BlockPos pos, List<BlockPos> nodes) implements CustomPacketPayload {
        public static final Type<Trace> TYPE = new Type<>(ConvertTable.id("trace_station"));
        static final StreamCodec<io.netty.buffer.ByteBuf, Trace> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, Trace::pos, BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(TRACE_LIMIT)), Trace::nodes, Trace::new);
        @Override public Type<Trace> type() { return TYPE; }
    }

    static void initialize() {
        PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Trace.TYPE, Trace.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Select.TYPE, Select.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Select.TYPE, (request, context) -> select(context.player(), request));
    }

    static List<Identifier> targets(BlockEntity station) {
        Set<Item> items = new LinkedHashSet<>();
        if (station instanceof CatalystPedestalBlockEntity pedestal) {
            for (var recipe : pedestal.recipes()) items.add(recipe.output());
        } else if (station instanceof ConversionTableBlockEntity table && table.variantIndex() > 0) {
            ItemStack input = table.getItem(0);
            Set<Item> inputs = new LinkedHashSet<>();
            if ((table.inputMode == 0 || table.inputMode == 1 && table.matchMode == 0) && !input.isEmpty())
                inputs.add(input.getItem());
            if (table.inputMode == 2) {
                var contents = input.get(DataComponents.CONTAINER);
                if (contents != null) contents.nonEmptyItemCopyStream().forEach(stack -> inputs.add(stack.getItem()));
                // A new target releases the old exact-match lock. Offer every current box input before that reset.
            }
            var catalog = RecipeConfig.server();
            for (var group : catalog.groups()) {
                if (group.tier() > table.variantIndex()) continue;
                if (inputs.isEmpty()) { items.addAll(group.items()); continue; }
                var members = group.items().stream().filter(inputs::contains).toList();
                if (members.size() > 1) items.addAll(group.items());
                else if (!members.isEmpty()) for (Item item : group.items()) if (item != members.getFirst()) items.add(item);
            }
            if (table.variantIndex() == 2) {
                for (var recipe : catalog.advanced()) {
                    if (!inputs.isEmpty() && !inputs.contains(recipe.input().getItem())) continue;
                    if (!recipe.auto() && (table.inputMode != 0 || table.running)) continue;
                    for (ItemStack output : recipe.outputs()) items.add(output.getItem());
                }
            }
        }
        return items.stream().map(BuiltInRegistries.ITEM::getKey).toList();
    }

    static void open(ServerPlayer player, BlockEntity station) {
        List<Identifier> choices = targets(station);
        SESSIONS.remove(player);
        if (choices.isEmpty()) {
            WorldInteraction.hint(player, "no_targets");
            return;
        }
        SESSIONS.put(player, new Session(new WeakReference<>(station), Set.copyOf(choices),
            player.level().getGameTime() + RING_LIFETIME));
        ServerPlayNetworking.send(player, new Open(station.getBlockPos(), choices));
    }

    static boolean select(ServerPlayer player, Select request) {
        Session session = SESSIONS.remove(player);
        if (session == null || player.level().getGameTime() > session.expires() || !session.offered().contains(request.target()))
            return false;
        if (!WorldInteraction.isStaff(player.getMainHandItem()) && !WorldInteraction.isStaff(player.getOffhandItem())) return false;
        if (!player.level().hasChunkAt(request.pos())) return false;
        BlockEntity entity = player.level().getBlockEntity(request.pos());
        if (entity == null || entity != session.station().get() || !WorldInteraction.allowed(player, player.level(), entity))
            return false;
        if (apply(entity, request.target())) return true;
        WorldInteraction.hint(player, "invalid_sample");
        return false;
    }

    static boolean apply(BlockEntity station, Identifier target) {
        if (!targets(station).contains(target)) return false;
        if (station instanceof ConversionTableBlockEntity table) {
            if (!target.equals(table.target) || table.filterSource != null) {
                table.cancelProcessing();
                table.target = target;
                table.filterSource = null;
                table.setChanged();
            }
            return true;
        }
        if (station instanceof CatalystPedestalBlockEntity pedestal) {
            List<GrowthRecipes.Recipe> recipes = pedestal.recipes();
            for (int i = 0; i < recipes.size(); i++)
                if (BuiltInRegistries.ITEM.getKey(recipes.get(i).output()).equals(target)) return pedestal.selectRecipe(i);
        }
        return false;
    }

    static void trace(ServerPlayer player, BlockEntity station) {
        Set<BlockPos> visible = new LinkedHashSet<>();
        BlockPos origin = station.getBlockPos();
        visible.add(origin);
        if (station instanceof ConversionTableBlockEntity table && table.variantIndex() == 2) {
            for (BlockPos surface : table.rangeSnapshot().surfaces().keySet()) {
                if (visible.size() == TRACE_LIMIT) break;
                addLoadedPoint(player, origin, visible, surface);
            }
        } else {
            CrystalTableBlockEntity crystal = station instanceof CatalystPedestalBlockEntity p ? p.crystal()
                : station instanceof CrystalTableBlockEntity c ? c : null;
            if (crystal != null) {
                var network = crystal.snapshot();
                // Bound the visual overlay around the observer. Network discovery and production stay unlimited.
                for (BlockPos p : network.nodes()) {
                    if (visible.size() == TRACE_LIMIT) break;
                    addLoadedPoint(player, origin, visible, p);
                }
                for (var bud : network.buds()) {
                    if (visible.size() == TRACE_LIMIT) break;
                    addLoadedPoint(player, origin, visible, bud.pos());
                }
                for (BlockPos p : network.pedestals()) {
                    if (visible.size() == TRACE_LIMIT) break;
                    addLoadedPoint(player, origin, visible, p);
                }
            }
        }
        ServerPlayNetworking.send(player, new Trace(origin, List.copyOf(visible)));
    }

    private static void addLoadedPoint(ServerPlayer observer, BlockPos origin, Set<BlockPos> points, BlockPos candidate) {
        if (candidate.closerThan(origin, 32) && observer.level().hasChunkAt(candidate)) points.add(candidate);
    }
}
