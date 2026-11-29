package com.example.converttable.gametest.mixin;

import java.util.concurrent.Phaser;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import net.fabricmc.fabric.impl.client.gametest.threading.ThreadingImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Fabric Client GameTest 6.0.7 publishes its test thread before it joins the tick phaser.
 * A busy render thread can consume the first phase and park before the new thread registers.
 * Wait for the real registration before allowing that first tick to run. */
@Mixin(value = ThreadingImpl.class, remap = false)
abstract class TestThreadRegistrationMixin {
    @Shadow @Final private static Phaser PHASER;

    @Redirect(method = "runTestThread", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;start()V"))
    private static void awaitTestRegistration(Thread thread) {
        int previous = PHASER.getRegisteredParties();
        thread.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (PHASER.getRegisteredParties() == previous) {
            if (!thread.isAlive() || System.nanoTime() - deadline >= 0)
                throw new IllegalStateException("Fabric's test thread did not register with the tick phaser");
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
    }
}
