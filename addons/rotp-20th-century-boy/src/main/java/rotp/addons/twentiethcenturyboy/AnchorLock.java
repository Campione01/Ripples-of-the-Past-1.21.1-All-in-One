package rotp.addons.twentiethcenturyboy;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;

/** Let a hostile Stand ask about a pull before it commits a displacement. */
final class AnchorLock implements PowerEffectImmunity.Provider {
    static final ResourceLocation ID = TwentiethCenturyBoyAddon.id("anchor_lock");

    @Override
    public Mode mode() {
        return Mode.VOID;
    }

    @Override
    public boolean protects(Entity entity) {
        return entity instanceof LivingEntity user && TwentiethCenturyBoyAddon.anchored(user);
    }

    @Override
    public Verdict test(Query query) {
        return query.kind() == Kind.DISPLACEMENT && query.intent() == Intent.HARMFUL && !query.consented()
                ? Verdict.VOID : Verdict.PASS;
    }

    @Override
    public Verdict commit(Query query) {
        return test(query);
    }
}
