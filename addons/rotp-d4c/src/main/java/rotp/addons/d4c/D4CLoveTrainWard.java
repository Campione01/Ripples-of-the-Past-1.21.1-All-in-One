package rotp.addons.d4c;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * The Love Train turns away whatever a foreign power would put on its holder or take hold of, not only hits and
 * harmful effects, and somebody near by has the misfortune. What crosses the Love Train crosses here too
 * (Mode.RETURN asks HitAnswerExemptions).
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
final class D4CLoveTrainWard implements PowerEffectImmunity.Provider {
    private static final ResourceLocation ID = D4CAddon.id("love_train_ward");
    private static final int PRIORITY = 70;
    /** A harm that keeps coming within this time is one misfortune, however long it goes on. */
    private static final int SAME_HARM_TICKS = 10;
    private static final Set<Kind> TURNED_AWAY =
            EnumSet.of(Kind.CONTROL, Kind.STATE, Kind.TRANSFORM, Kind.INVENTORY);
    private static final Map<Entity, Long> LAST_TURNED_AWAY = new WeakHashMap<>();

    private D4CLoveTrainWard() {}

    static void register() {
        PowerEffectImmunity.register(ID, PRIORITY, new D4CLoveTrainWard());
    }

    @SubscribeEvent
    public static void mark(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity living && !living.level().isClientSide()) {
            if (living.hasEffect(D4CAddon.LOVE_TRAIN)) {
                PowerEffectImmunity.protect(ID, living);
            }
            else if (PowerEffectImmunity.isProtected(living)) {
                PowerEffectImmunity.unprotect(ID, living);
            }
        }
    }

    @Override
    public Mode mode() {
        return Mode.RETURN;
    }

    @Override
    public boolean protects(Entity entity) {
        return entity instanceof LivingEntity living && living.hasEffect(D4CAddon.LOVE_TRAIN);
    }

    @Override
    public Verdict test(Query query) {
        return query.intent() == Intent.HARMFUL && !query.consented() && TURNED_AWAY.contains(query.kind())
                && !isNamelessEffect(query) ? Verdict.RETURNED : Verdict.PASS;
    }

    // The core asks so for a status effect of which it knows nobody: D4CGameEvents decides on those, and Spin with it.
    private static boolean isNamelessEffect(Query query) {
        return query.sourceUser() == null && query.sourceId() == null && query.direct() == null;
    }

    @Override
    public Verdict commit(Query query) {
        Verdict verdict = test(query);
        if (verdict != Verdict.PASS && query.target() instanceof LivingEntity target
                && target.level() instanceof ServerLevel level) {
            long now = level.getGameTime();
            Long last = LAST_TURNED_AWAY.put(target, now);
            if (query.sourceUser() != null && (last == null || now < last || now - last > SAME_HARM_TICKS)) {
                D4CCorpseService.redirectMisfortune(level, target, target);
            }
        }
        return verdict;
    }
}
