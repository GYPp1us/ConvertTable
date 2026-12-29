package com.conval.converttable.biosphere.escort;

import com.conval.converttable.biosphere.altar.AltarAccess;
import com.conval.converttable.biosphere.registry.FrostRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;

import java.util.Locale;
import java.util.Set;

public final class SnowWand extends Item {
    public SnowWand(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext c) {
        if (c.getLevel().isClientSide()) return InteractionResult.SUCCESS;
        if (!(c.getPlayer() instanceof ServerPlayer p)) return InteractionResult.FAIL;
        return apply(p, c.getHand(), c.getClickedPos(), c.getClickedFace());
    }

    public static InteractionResult apply(
            ServerPlayer p, InteractionHand hand, BlockPos ground, Direction face) {
        ServerLevel l = p.level();
        if (!p.getItemInHand(hand).is(FrostRegistry.WAND) || !AltarAccess.mayAct(p, l, ground))
            return note(p, "denied");
        var book = EscortLedger.of(l);
        var bond = book.active(p.getUUID());
        var spirit =
                bond != null
                                && l.getEntity(bond.spirit()) instanceof EscortSpirit s
                                && p.getUUID().equals(s.owner())
                        ? s
                        : null;
        boolean core = l.getBlockState(ground).is(FrostRegistry.CORE);
        var requests = RetirementRequests.of(l);
        var pendingRetire = requests.requests.get(p.getUUID());
        // A restart may occur after the engine removed the block but before our acknowledgement.
        // A second click on the exposed ground replays the original retirement rather than
        // stranding the actor.
        boolean finishing =
                pendingRetire != null
                        && (pendingRetire.root().equals(ground)
                                || pendingRetire.root().equals(ground.above()));
        if ((core || finishing) && p.isShiftKeyDown()) {
            var target = finishing ? pendingRetire.root() : ground;
            if (!AltarAccess.mayAct(p, l, target)) return note(p, "denied");
            var request = requests.acquire(p.getUUID(), target);
            if (request == null) return note(p, "waiting_io");
            String result = CorePort.remove(p, request.operation(), target);
            if (!result.equals("WAITING_IO")) requests.finish(p.getUUID());
            if (result.equals("OK")) {
                sound(l, target);
                return note(p, "retired");
            }
            return report(p, result);
        }
        boolean resume = core && spirit != null && ground.equals(spirit.pendingRoot());
        if (core && !resume) return note(p, "crouch");
        if (face != Direction.UP) return note(p, "ground");
        if (bond == null) return note(p, "no_escort");
        if (spirit == null || !p.closerThan(spirit, 12)) {
            var q = bond.last();
            p.sendOverlayMessage(
                    AltarAccess.text("return_to", q.getX(), q.getY(), q.getZ(), bond.dimension()));
            return InteractionResult.FAIL;
        }
        var root = resume ? ground : ground.above();
        boolean replay = root.equals(spirit.pendingRoot());
        if (!AltarAccess.mayAct(p, l, root)) return note(p, "denied");
        if (!replay
                && (!l.getBlockState(ground).isFaceSturdy(l, ground, Direction.UP)
                        || !l.isEmptyBlock(root)
                        || !l.getFluidState(root).isEmpty()
                        || !l.getEntitiesOfClass(LivingEntity.class, new AABB(root)).isEmpty()))
            return note(p, "unsuitable_site");
        var op = spirit.attempt(root);
        if (op == null) return note(p, "waiting_io");
        var result = CorePort.seed(p, op, spirit.getUUID(), root);
        if (result.equals("OK")) {
            book.settle(l, spirit);
            sound(l, root);
            return note(p, "planted");
        }
        if (!result.equals("WAITING_IO")) spirit.endAttempt();
        return report(p, result);
    }

    private static final Set<String> DECLINES =
            Set.of(
                    "UNAVAILABLE",
                    "WAITING_IO",
                    "DENIED",
                    "BAD_INPUT",
                    "UNLOADED",
                    "UNSUITABLE_SITE",
                    "STALE",
                    "CONFLICT",
                    "CORRUPT",
                    "OVER_CAP",
                    "OUTPUT_FULL",
                    "UNSEALED");

    private static InteractionResult report(ServerPlayer p, String code) {
        if (!DECLINES.contains(code))
            throw new IllegalStateException("Unexpected core lifecycle receipt: " + code);
        return note(p, code.toLowerCase(Locale.ROOT));
    }

    private static InteractionResult note(ServerPlayer p, String key) {
        p.sendOverlayMessage(AltarAccess.text(key));
        return InteractionResult.SUCCESS;
    }

    private static void sound(ServerLevel l, BlockPos p) {
        l.playSound(null, p, FrostRegistry.CORE_SETTLE, SoundSource.BLOCKS, .55F, 1F);
        l.sendParticles(
                FrostRegistry.PARTICLES.get("rite_flake"),
                p.getX() + .5,
                p.getY() + .85,
                p.getZ() + .5,
                6,
                .19,
                .12,
                .19,
                .012);
    }
}
