package rotp.addons.twoh;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.api.soul.SoulAscensionQuery;
import rotp.core.api.soul.SoulAscensionSuppressionProviders;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

/**
 * The World Over Heaven takes the souls it kills: no soul ascends from a death by its Stand, its user or their shots, or
 * from a death that gives the soul to the victim's eroder. Its own annihilation is all that shows. Deaths by its own
 * damage types are in the core's soul suppression tag (this add-on's
 * data/jojo_ripples/tags/damage_type/suppresses_soul_ascension.json), and a sinner whose soul a DIO diary harvests is
 * taken by the core's vessel rule. While the add-on is switched off it takes no soul by its kills.
 */
final class TwohSoulPlunder {
    static final ResourceLocation OWNER = TheWorldOverHeavenAddon.id("soul_plunder");

    private TwohSoulPlunder() {}

    static void register() {
        SoulAscensionSuppressionProviders.register(OWNER, TwohSoulPlunder::plunders);
    }

    static boolean plunders(SoulAscensionQuery query) {
        LivingEntity victim = query.victim();
        if (!TwohConfig.enabled()) {
            return false;
        }
        if (TwohErosion.plundersSoul(victim)) {
            return true;
        }
        DamageSource source = query.source();
        if (source == null) {
            return false;
        }
        DamageSource actual = source instanceof StandLinkDamageSource link ? link.actualSource : source;
        if (TwohTrueDamage.isErosionPulse(actual)) {
            return true;
        }
        LivingEntity killer = killer(actual);
        return killer != null && killer != victim;
    }

    // TwohAnnihilation's attacker, and the player TwohSoulEnergy credits
    @Nullable
    private static LivingEntity killer(DamageSource source) {
        LivingEntity attacker = TwohAnnihilation.attacker(source);
        if (attacker != null) {
            return attacker;
        }
        Player responsible = SinnerVessels.responsiblePlayer(source);
        return responsible != null && TheWorldOverHeavenAddon.isTwoh(responsible) ? responsible : null;
    }
}
