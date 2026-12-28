package rotp.addons.anubis.memory;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Reaction;
import rotp.addons.anubis.api.Reaction.Answer;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ledger.AttackSignature;

/** Every blow against whoever has the blade comes by here. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class MemoryEvents {
    /** So near their Stand wards its user off as well. */
    private static final double A_STAND_WARDS_WITHIN_BLOCKS = 3;
    private static final float PUSH_OF_A_WEAKENED_BLOW_SHARE = 0.5F;

    private MemoryEvents() {}

    /** After the core has settled whom a blow hits, a user or their Stand, and before shields and armour. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void answer(LivingIncomingDamageEvent event) {
        LivingEntity struck = event.getEntity();
        Wielder wielder = struck.level().isClientSide() ? null : Wielders.of(struck);
        if (wielder == null || wielder.body() != struck
                && struck.distanceToSqr(wielder.body()) > A_STAND_WARDS_WITHIN_BLOCKS * A_STAND_WARDS_WITHIN_BLOCKS) {
            return;
        }
        SpiritMemory memory = MemorySetup.memory();
        AttackSignature signature = memory.sign(event.getSource());
        if (signature == null) {
            return;
        }
        Reaction reaction = memory.meet(wielder, struck, signature, event.getSource(), event.getAmount());
        if (reaction.answer() == Answer.NONE) {
            return;
        }
        event.setAmount(reaction.damageLeft());
        if (reaction.damageLeft() <= 0) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void softenPush(LivingKnockBackEvent event) {
        LivingEntity pushed = event.getEntity();
        Wielder wielder = pushed.level().isClientSide() ? null : Wielders.of(pushed);
        if (wielder != null && Encounters.of(wielder.grip()).hasJustWeakened(pushed, pushed.level().getServer().getTickCount())) {
            event.setStrength(event.getStrength() * PUSH_OF_A_WEAKENED_BLOW_SHARE);
        }
    }
}
