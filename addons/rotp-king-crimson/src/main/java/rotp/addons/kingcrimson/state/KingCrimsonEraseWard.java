package rotp.addons.kingcrimson.state;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * No foreign power gets hold of whoever erases time, or of that user's Stand, while the erase runs
 * ({@link KingCrimsonEraseReach}); whoever acts freely in it does. The bodies a creature's erase keeps are left out:
 * their own erase moves them.
 */
@EventBusSubscriber(modid = KingCrimsonAddon.MOD_ID)
public final class KingCrimsonEraseWard implements PowerEffectImmunity.Provider {
    private static final ResourceLocation ID = KingCrimsonAddon.id("time_erase_ward");
    private static final int PRIORITY = 90;

    private KingCrimsonEraseWard() {}

    public static void register() {
        PowerEffectImmunity.register(ID, PRIORITY, new KingCrimsonEraseWard());
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Pre event) {
        if (!event.getEntity().level().isClientSide()) {
            mark(event.getEntity());
        }
    }

    /** Also asked as an erase begins, so that nothing gets in before the next tick. Server side. */
    static void mark(Entity entity) {
        if (isErased(entity)) {
            PowerEffectImmunity.protect(ID, entity);
        }
        else if (PowerEffectImmunity.isProtected(entity)) {
            PowerEffectImmunity.unprotect(ID, entity);
        }
    }

    private static boolean isErased(Entity entity) {
        return (entity instanceof Player || entity instanceof StandEntity) && KingCrimsonEraseReach.isOutOfReach(entity);
    }

    @Override
    public Mode mode() {
        return Mode.VOID;
    }

    @Override
    public boolean protects(Entity entity) {
        return isErased(entity);
    }

    @Override
    public Verdict test(Query query) {
        return query.intent() == Intent.HARMFUL && !query.consented() && query.kind() != Kind.RESTORE
                && !KingCrimsonEraseReach.actsFreely(query.sourceUser(), query.target())
                && !KingCrimsonEraseReach.actsFreely(query.direct(), query.target())
                ? Verdict.VOID : Verdict.PASS;
    }

    @Override
    public Verdict commit(Query query) {
        return test(query);
    }
}
