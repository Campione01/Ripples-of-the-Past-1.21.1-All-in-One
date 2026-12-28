package rotp.addons.anubis.memory;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.Tags;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.strike.Stroke;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The blade has met a blow in full: whoever struck it with their own hands stands open for a moment. */
final class Openings {
    private static final int LASTS_TICKS = 30;
    /** They can do nothing at all meanwhile, so for a player it is short. */
    private static final int LASTS_FOR_A_PLAYER_TICKS = 10;
    /** From farther away it was not their hands. */
    private static final double WITHIN_BLOCKS = 6;
    private static final ResourceLocation PARRY = Stroke.move("parry");

    private Openings() {}

    static void make(Wielder wielder, LivingEntity dealer, DamageSource source) {
        if (source.getDirectEntity() instanceof LivingEntity striker && striker.isAlive()
                && (striker == dealer || striker instanceof StandEntity stand && stand.getUser() == dealer)
                && striker.getBoundingBox().distanceToSqr(wielder.body().getEyePosition()) <= WITHIN_BLOCKS * WITHIN_BLOCKS) {
            // Their own move is running: what happens to them now is the work of this blade and not of theirs.
            PowerAbilityScope.run(wielder.holder(), PowerClass.STAND, PARRY, () -> stagger(striker));
        }
    }

    private static void stagger(LivingEntity striker) {
        if (striker.getType().is(Tags.EntityTypes.BOSSES)) {
            return;
        }
        if (striker instanceof StandEntity stand) {
            LivingComponentAction.getComponent(stand).setAction(null, SyncType.TRACKING_AND_SELF);
        }
        striker.addEffect(new MobEffectInstance(ModStatusEffects.STUN, striker instanceof Player ? LASTS_FOR_A_PLAYER_TICKS : LASTS_TICKS));
        if (striker instanceof Player player) {
            player.resetAttackStrengthTicker();
        }
    }
}
