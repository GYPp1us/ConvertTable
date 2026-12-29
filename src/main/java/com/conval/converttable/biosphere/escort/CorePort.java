package com.conval.converttable.biosphere.escort;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.UUID;

/**
 * Typed ABI negotiated with the engine. The optional feature owns all core, inventory and
 * retirement writes.
 */
final class CorePort {
    private record Link(MethodHandle seed, MethodHandle remove) {}

    private static final Link LINK = resolve();

    private static Link resolve() {
        try {
            var type = Class.forName("com.conval.converttable.biosphere.engine.BiosphereApi");
            var methods = MethodHandles.publicLookup();
            return new Link(
                    methods.findStatic(
                            type,
                            "seed",
                            MethodType.methodType(
                                    String.class,
                                    ServerPlayer.class,
                                    UUID.class,
                                    UUID.class,
                                    BlockPos.class)),
                    methods.findStatic(
                            type,
                            "dismantle",
                            MethodType.methodType(
                                    String.class, ServerPlayer.class, UUID.class, BlockPos.class)));
        } catch (ClassNotFoundException absent) {
            return null;
        } catch (ReflectiveOperationException incompatible) {
            throw new IllegalStateException("Incompatible BiosphereApi lifecycle", incompatible);
        }
    }

    static String seed(ServerPlayer player, UUID op, UUID escort, BlockPos p) {
        if (LINK == null) return "UNAVAILABLE";
        try {
            return (String) LINK.seed.invokeExact(player, op, escort, p);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("BiosphereApi.seed failed", e);
        }
    }

    static String remove(ServerPlayer player, UUID op, BlockPos p) {
        if (LINK == null) return "UNAVAILABLE";
        try {
            return (String) LINK.remove.invokeExact(player, op, p);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("BiosphereApi.dismantle failed", e);
        }
    }

    private CorePort() {}
}
