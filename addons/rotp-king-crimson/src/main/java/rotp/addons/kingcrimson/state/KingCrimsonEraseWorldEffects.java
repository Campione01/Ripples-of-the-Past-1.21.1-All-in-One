package rotp.addons.kingcrimson.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipSlowdown;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Bounds;
import rotp.core.api.stand.WorldEffects.Effect;
import rotp.core.api.stand.WorldEffects.Magnitude;
import rotp.core.api.stand.WorldEffects.Type;

/** Publishes the native player segments and creature erases on the server thread. */
public final class KingCrimsonEraseWorldEffects {
    private KingCrimsonEraseWorldEffects() {}

    public static void register() {
        WorldEffects.register(KingCrimsonAddon.MOD_ID, KingCrimsonEraseWorldEffects::list);
    }

    private static List<Effect> list(ServerLevel level) {
        List<Effect> effects = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            KingCrimsonTemporalState state = activePlayerErase(level, player);
            if (state != null) {
                UUID id = state.worldEffectId();
                effects.add(entry("player:" + id, player, remainingTicks(level, state),
                        by -> cancelPlayerErase(level, player, id, by),
                        (by, ticks) -> alterPlayerErase(level, player, id, by, ticks)));
            }
        }
        KingCrimsonCreatureErase.listWorldEffects(level, effects);
        EpitaphClipSlowdown.listWorldEffects(level, effects);
        return effects;
    }

    static Effect entry(String id, LivingEntity owner, int remaining, Predicate<LivingEntity> cancel,
            BiPredicate<LivingEntity, Double> alter) {
        return new Effect(id, owner, Type.TIME_ERASE, Component.translatable("effect.rotp_kingcrimson.time_erase"),
                new Magnitude(remaining, "ticks"), new Bounds(0, remaining), cancel, alter);
    }

    private static @Nullable KingCrimsonTemporalState activePlayerErase(ServerLevel level, ServerPlayer player) {
        KingCrimsonTemporalState state = player.getExistingData(KingCrimsonAddon.TEMPORAL_STATE).orElse(null);
        if (state == null || state.worldEffectId() == null || player.level() != level || !player.isAlive()) {
            return null;
        }
        return KingCrimsonAddon.isKingCrimsonUser(player) && state.isLive() && level.dimension().location().equals(state.startLevel())
                && state.isErasing(level.getGameTime()) && remainingTicks(level, state) > 0 ? state : null;
    }

    private static boolean cancelPlayerErase(ServerLevel level, ServerPlayer player, UUID id, LivingEntity by) {
        KingCrimsonTemporalState state = activePlayerErase(level, player);
        if (by.level() != level || state == null || !id.equals(state.worldEffectId())) {
            return false;
        }
        KingCrimsonTemporalStateService.throwOut(player, false);
        return true;
    }

    private static boolean alterPlayerErase(ServerLevel level, ServerPlayer player, UUID id, LivingEntity by, double ticks) {
        KingCrimsonTemporalState state = activePlayerErase(level, player);
        if (by.level() != level || state == null || !id.equals(state.worldEffectId())
                || !canShorten(ticks, remainingTicks(level, state))) {
            return false;
        }
        KingCrimsonTemporalStateService.shortenErase(player, state, (int) ticks);
        return true;
    }

    private static int remainingTicks(ServerLevel level, KingCrimsonTemporalState state) {
        return state.eraseLengthTicks() - state.elapsedWorldTicks(level.getGameTime());
    }

    static boolean canShorten(double ticks, int remaining) {
        return ticks == Math.rint(ticks) && ticks >= 0 && ticks <= remaining;
    }
}
