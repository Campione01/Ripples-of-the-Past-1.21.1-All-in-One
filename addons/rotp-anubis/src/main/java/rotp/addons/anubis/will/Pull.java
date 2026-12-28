package rotp.addons.anubis.will;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.Aim;
import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.Lease;
import rotp.core.api.control.PlayerSteering.Wish;

/**
 * Bends the eyes and steps of a holder a little toward whom the sword wants. It has their body only as long as there is
 * somebody, so that it stands in no other mind's way, and it moves nobody who stands still. One for each grip.
 */
final class Pull {
    /** Of the holder's own look and walk, at the most. */
    private static final float MOST_SHARE = 0.35F;
    private static final float LEAST_LOOK_SHARE = 0.15F;
    private static final float LEAST_WALK_SHARE = 0.2F;
    private static final float TURNS_DEGREES_PER_TICK = 4;
    private static final float STOPS_AT_BLOCKS = 2;
    /** Where on a being it looks. */
    static final float CHEST = 0.75F;
    private static final int ASKS_AGAIN_AFTER_TICKS = 20;
    private static final Claim CLAIM = Claim.bending(AnubisAddon.id("pull"), null, MOST_SHARE, true);

    @Nullable
    private Lease lease;
    private int asksAgainTicks;

    /** @param strength 0 to 1, how firmly between the least and the most it pulls */
    void toward(ServerPlayer body, LivingEntity prey, float strength) {
        if (lease != null && (lease.isOver() || lease.body() != body)) {
            letGo();
            asksAgainTicks = ASKS_AGAIN_AFTER_TICKS;
        }
        if (lease == null && --asksAgainTicks <= 0) {
            // Refused, for example, because another power has their body: then it waits for its turn.
            lease = PlayerSteering.take(body, CLAIM).lease();
            asksAgainTicks = ASKS_AGAIN_AFTER_TICKS;
        }
        if (lease != null) {
            lease.steer(new Wish(Aim.at(body, prey, CHEST), TURNS_DEGREES_PER_TICK, Mth.lerp(strength, LEAST_LOOK_SHARE, MOST_SHARE), 1, 0,
                    Mth.lerp(strength, LEAST_WALK_SHARE, MOST_SHARE), STOPS_AT_BLOCKS, false, false, false));
        }
    }

    /** Nothing when it does not pull. */
    void letGo() {
        if (lease != null) {
            lease.end();
            lease = null;
        }
    }
}
