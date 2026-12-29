package com.conval.converttable.biosphere.escort;

import com.conval.converttable.biosphere.registry.FrostRegistry;
import com.conval.converttable.biosphere.registry.FrostSpirit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Keeps its binding and resting height on disk. Normal collision/motion; no teleport or follow
 * timeout.
 */
public final class EscortSpirit extends FrostSpirit {
    private UUID owner, pending;
    private BlockPos target;
    private double restY = Double.NaN;
    private int detourTicks;
    private Vec3 detour = Vec3.ZERO;
    private boolean following;

    public EscortSpirit(EntityType<? extends FrostSpirit> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 3);
    }

    public UUID owner() {
        return owner;
    }

    public boolean following() {
        return following;
    }

    public void bind(UUID actor) {
        if (owner != null) throw new IllegalStateException("Escort is already owned");
        owner = java.util.Objects.requireNonNull(actor);
    }

    public UUID attempt(BlockPos p) {
        // A spinning or reloaded WAITING_IO is the same request, not permission for a second root.
        if (target != null && !target.equals(p)) return null;
        if (pending == null) {
            pending = UUID.randomUUID();
            target = p.immutable();
        }
        return pending;
    }

    public void endAttempt() {
        pending = null;
        target = null;
    }

    public BlockPos pendingRoot() {
        return target;
    }

    public static boolean hasWand(Player p) {
        return p.getMainHandItem().is(FrostRegistry.WAND)
                || p.getOffhandItem().is(FrostRegistry.WAND);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel l)) {
            getInterpolation().interpolate();
            return;
        }
        if (owner == null) return; // command-summoned display has no claim on a player.
        if (!EscortLedger.of(l).observe(l, this, owner)) {
            discard();
            return;
        }
        var p = l.getPlayerByUUID(owner);
        if (p == null || !p.isAlive() || p.isSpectator() || !hasWand(p)) {
            if (!Double.isFinite(restY) || following) restY = getY();
            following = false;
            detourTicks = 0;
            setDeltaMovement(Vec3.ZERO);
            move(
                    MoverType.SELF,
                    new Vec3(
                            0,
                            Math.clamp(
                                    restY
                                            + .027 * Math.sin((tickCount + (getId() & 15)) * .075)
                                            - getY(),
                                    -.025,
                                    .025),
                            0));
            return;
        }
        following = true;
        restY = Double.NaN;
        double angle = Math.toRadians(p.getYRot() + 36);
        var goal =
                p.position()
                        .add(
                                Math.sin(angle) * 1.05,
                                1.12 + .06 * Math.sin(tickCount * .08),
                                -Math.cos(angle) * 1.05);
        Vec3 delta = goal.subtract(position());
        double distance = delta.length();
        Vec3 wish =
                distance < .08 ? Vec3.ZERO : delta.scale(Math.min(.43, .14 * distance) / distance);
        if (detourTicks > 0) {
            wish = detour;
            detourTicks--;
        } else if (wish.lengthSqr() > .0001 && !clear(l, wish.normalize().scale(.72))) {
            // Stay on one side long enough to round a wall edge instead of flipping each tick.
            var side = new Vec3(-wish.z, 0, wish.x).normalize();
            if ((getUUID().hashCode() & 1) != 0) side = side.scale(-1);
            for (var v :
                    new Vec3[] {
                        new Vec3(0, .26, 0), side.scale(.25), side.scale(-.25), new Vec3(0, -.22, 0)
                    })
                if (clear(l, v.normalize().scale(.72))) {
                    wish = v;
                    detour = v;
                    detourTicks = 6;
                    break;
                }
        }
        Vec3 velocity = getDeltaMovement().scale(.72).add(wish.scale(.28));
        if (!clear(l, velocity)) velocity = Vec3.ZERO;
        setDeltaMovement(velocity);
        move(MoverType.SELF, velocity);
        if (velocity.lengthSqr() > .012 && tickCount % 12 == 0)
            l.sendParticles(
                    FrostRegistry.PARTICLES.get("silver_trail"),
                    getX(),
                    getY() + .12,
                    getZ(),
                    1,
                    .04,
                    .02,
                    .04,
                    .006);
    }

    private boolean clear(ServerLevel l, Vec3 step) {
        var box = getBoundingBox().move(step);
        return l.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.minZ))
                && l.hasChunkAt(BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && l.getWorldBorder().isWithinBounds(box)
                && l.noCollision(this, box);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        if (owner != null) {
            out.putBoolean("HasGuide", true);
            out.store("Guide", UUIDUtil.CODEC, owner);
        }
        if (Double.isFinite(restY)) out.putDouble("RestY", restY);
        if (pending != null) {
            out.store("Plant", UUIDUtil.CODEC, pending);
            out.store("Root", BlockPos.CODEC, target);
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        owner = in.read("Guide", UUIDUtil.CODEC).orElse(null);
        restY = in.getDoubleOr("RestY", Double.NaN);
        if (owner == null && in.getBooleanOr("HasGuide", false))
            throw new IllegalArgumentException("Saved spirit has a damaged owner binding");
        pending = in.read("Plant", UUIDUtil.CODEC).orElse(null);
        target = in.read("Root", BlockPos.CODEC).orElse(null);
        if ((pending == null) != (target == null))
            throw new IllegalStateException("Incomplete saved escort planting operation");
    }
}
