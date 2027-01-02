package rotp.addons.twentiethcenturyboy;

import java.util.EnumSet;
import java.util.Set;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;

/**
 * Nothing a foreign power would put on or do to the body gets through the suit while it defends, as no harmful effect
 * does. What the suit lets through as a hit (HitAnswerExemptions, asked for Mode.RETURN) it lets through here.
 */
@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID)
final class StasisWard implements PowerEffectImmunity.Provider {
    private static final ResourceLocation ID = TwentiethCenturyBoyAddon.id("stasis_ward");
    private static final int PRIORITY = 80;
    private static final Set<Kind> SHUT_OUT = EnumSet.of(Kind.CONTROL, Kind.STATE, Kind.TRANSFORM, Kind.INVENTORY);

    static void register() {
        PowerEffectImmunity.register(ID, PRIORITY, new StasisWard());
    }

    @SubscribeEvent
    public static void mark(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity user && !user.level().isClientSide()) {
            if (TwentiethCenturyBoyAddon.defending(user)) {
                PowerEffectImmunity.protect(ID, user);
            } else if (PowerEffectImmunity.isProtected(user)) {
                PowerEffectImmunity.unprotect(ID, user);
            }
        }
    }

    @Override
    public Mode mode() {
        return Mode.RETURN;
    }

    @Override
    public boolean protects(Entity entity) {
        return entity instanceof LivingEntity user && TwentiethCenturyBoyAddon.defending(user);
    }

    @Override
    public Verdict test(Query query) {
        return query.intent() == Intent.HARMFUL && !query.consented() && SHUT_OUT.contains(query.kind())
                && !isNamelessEffect(query) && !carriesRotation(query) ? Verdict.VOID : Verdict.PASS;
    }

    // The core asks so for a status effect of which it knows nobody: Stasis#effect decides on those.
    private static boolean isNamelessEffect(Query query) {
        return query.sourceUser() == null && query.sourceId() == null && query.direct() == null;
    }

    // The infinite rotation gets on the suit and waits there (Stasis#effect).
    private static boolean carriesRotation(Query query) {
        return EnergyRedirection.infiniteNail(query.direct()) || query.kind() == Kind.STATE && query.sourceId() != null
                && query.sourceId().getNamespace().equals(Stasis.ROTATION.location().getNamespace());
    }

    @Override
    public Verdict commit(Query query) {
        return test(query);
    }
}
