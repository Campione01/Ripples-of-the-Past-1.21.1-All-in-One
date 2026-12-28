package rotp.addons.anubis.client.fx;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The {@link Mood} of every sword somebody holds near this player. Render thread only. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
public final class Moods {
    private static final int FORGOTTEN_AFTER_TICKS = 60;

    /** By identity: a player who comes back out of another world is another being with the same number. */
    private static final Map<LivingEntity, Mood> ALL = new IdentityHashMap<>();

    private Moods() {}

    /** @param body whoever has the blade in hand, a holder or their Stand */
    public static Mood of(LivingEntity body) {
        Mood mood = ALL.computeIfAbsent(holderOf(body), Mood::new);
        mood.use();
        return mood;
    }

    /** The same, but null when nothing has happened to a sword of theirs for a while: for whoever asks about everybody. */
    @Nullable
    public static Mood known(LivingEntity body) {
        return ALL.isEmpty() ? null : ALL.get(holderOf(body));
    }

    public static LivingEntity holderOf(LivingEntity body) {
        LivingEntity user = body instanceof StandEntity stand ? stand.getUser() : null;
        return user == null ? body : user;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ALL.clear();
            MoveWatch.clear();
        } else if (!mc.isPaused()) {
            MoveWatch.tick(mc.level);
            for (Mood mood : List.copyOf(ALL.values())) {
                LivingEntity holder = mood.holder();
                if (holder.isRemoved() || holder.level() != mc.level || mood.isForgotten(FORGOTTEN_AFTER_TICKS)) {
                    ALL.remove(holder);
                } else if (!FxTime.standsStillFor(holder)) {
                    mood.tick();
                }
            }
        }
    }
}
