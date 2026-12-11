package bons.furious.mixin.scguns;

import bons.furious.patch.scguns.DodgeSleep;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.ribs.scguns.entity.monster.AdjudicatorEntity;

/**
 * scguns_adjudicator_dodge_no_sleep (Scorched Guns 0.5.5, GNU GPLv3 as its mods.toml states; this injection carries none of
 * its code; both sides, logical server only).
 *
 * AdjudicatorEntity.performDodgeLeap hands a task to MinecraftServer.execute: Thread.sleep(400), then setDodging(false) when
 * the entity is still alive. performDodgeLeap runs on the server thread (from the entity's tick or its hurt), and execute runs
 * a task given on the server thread at once, so every dodge stops the whole server for 400 ms inside the tick. While the
 * server thread waits nothing else can change the entity, so isAlive() and the rest of the task give the same result with or
 * without the wait. The redirect keeps Thread.sleep's contract (a negative time throws, a pending interrupt throws
 * InterruptedException and is cleared) and leaves out only the wait (DodgeSleep.skip).
 */
@Mixin(value = AdjudicatorEntity.class, remap = false)
public abstract class AdjudicatorDodgeSleepMixin {
    @Redirect(method = "lambda$performDodgeLeap$0()V", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V"))
    private void bons$dodgeWait(long millis) throws InterruptedException {
        DodgeSleep.skip(millis);
    }
}
