package com.example.converttable;

import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

/** The staff opens a living plot on an existing snowy gravel bank. */
public final class SnowEcology {
    public static final Item STAFF = item("snow_rite_staff", 1);
    public static final Item TERROIR_CRYSTAL = item("terroir_crystal", 64);
    private static final ResourceKey<Block> HABITAT_KEY = ResourceKey.create(Registries.BLOCK, ConvertTable.id("frost_habitat"));
    public static final FrostHabitatBlock HABITAT = Registry.register(BuiltInRegistries.BLOCK, HABITAT_KEY,
        new FrostHabitatBlock(BlockBehaviour.Properties.of().setId(HABITAT_KEY).strength(0.9F)
            .sound(SoundType.ROOTED_DIRT).pushReaction(PushReaction.IMMOVEABLE)));
    public static final BlockEntityType<FrostHabitatBlockEntity> HABITAT_ENTITY = Registry.register(
        BuiltInRegistries.BLOCK_ENTITY_TYPE, ConvertTable.id("frost_habitat"),
        new BlockEntityType<>(FrostHabitatBlockEntity::new, Set.of(HABITAT)));

    private SnowEcology() {}

    private static Item item(String path, int limit) {
        var key = ResourceKey.create(Registries.ITEM, ConvertTable.id(path));
        var props = ModItemPresentation.apply(new Item.Properties().setId(key).stacksTo(limit), path, "item.convert_table." + path);
        props.component(DataComponents.LORE, new ItemLore(List.of(
            Component.translatable("tooltip.convert_table." + path),
            Component.translatable("tooltip.convert_table." + path + ".use"))));
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(props));
    }

    static void initialize() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> entries.accept(STAFF));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(entries -> entries.accept(TERROIR_CRYSTAL));
        UseBlockCallback.EVENT.register(SnowEcology::interact);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(FrostGarden::allowDamage);
    }

    public static InteractionResult interact(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        var stack = player.getItemInHand(hand);
        if (level.getBlockState(pos).is(Blocks.SNOW)) pos = pos.below();
        boolean found = stack.is(STAFF) && level.getBlockState(pos).is(Blocks.GRAVEL)
            && level.getBlockState(pos.above()).is(Blocks.SNOW);
        if (!found && !level.getBlockState(pos).is(HABITAT)) return InteractionResult.PASS;
        if (!found && !stack.is(STAFF) && !stack.isEmpty() && !stack.is(TERROIR_CRYSTAL) && !stack.is(Items.SWEET_BERRIES)
                && !stack.is(Items.SPRUCE_SAPLING)) return InteractionResult.PASS;
        if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer visitor)) return InteractionResult.SUCCESS;
        if (found) {
            if (!server.mayInteract(player, pos.above())) return InteractionResult.FAIL;
            server.setBlockAndUpdate(pos, HABITAT.defaultBlockState());
            server.removeBlock(pos.above(), false);
            if (server.getBlockEntity(pos) instanceof FrostHabitatBlockEntity habitat) habitat.founded(server, visitor);
        } else if (server.getBlockEntity(pos) instanceof FrostHabitatBlockEntity habitat) {
            habitat.tend(server, visitor, hand);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    static void award(ServerPlayer player, String step) {
        var advancement = player.level().getServer().getAdvancements().get(ConvertTable.id("ecology/" + step));
        if (advancement != null) player.getAdvancements().award(advancement, "observed");
    }

    static void message(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.translatable("ecology.convert_table." + key, args), true);
    }
}
