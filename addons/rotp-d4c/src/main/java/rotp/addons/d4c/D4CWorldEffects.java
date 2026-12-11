package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import rotp.addons.d4c.travel.D4CPullTravel;
import rotp.core.api.stand.WorldEffects;

final class D4CWorldEffects {
    private static final Map<ServerPlayer, LoveTrain> LOVE_TRAINS = new WeakHashMap<>();

    private D4CWorldEffects() {}

    static void register() {
        WorldEffects.register(D4CAddon.MOD_ID, D4CWorldEffects::list);
    }

    private static List<WorldEffects.Effect> list(ServerLevel level) {
        List<WorldEffects.Effect> effects = new ArrayList<>();
        for (ServerPlayer owner : level.players()) {
            MobEffectInstance active = owner.getEffect(D4CAddon.LOVE_TRAIN);
            if (!owner.isAlive() || active == null || (!active.isInfiniteDuration() && active.getDuration() <= 0)) {
                LOVE_TRAINS.remove(owner);
                continue;
            }
            LoveTrain occurrence = LOVE_TRAINS.compute(owner, (player, previous) ->
                    previous != null && previous.effect() == active ? previous : new LoveTrain(UUID.randomUUID(), active));
            effects.add(new WorldEffects.Effect("love_train/" + occurrence.id(), owner, WorldEffects.Type.OTHER,
                    Component.translatable("rotp_d4c.ability.love_train"),
                    active.isInfiniteDuration() ? null : new WorldEffects.Magnitude(active.getDuration(), "ticks"),
                    null, by -> D4CPhase2BService.deactivateLoveTrain(owner), null));
        }
        D4CPullTravel.appendEffects(level, effects);
        return effects;
    }

    private record LoveTrain(UUID id, MobEffectInstance effect) {}
}
