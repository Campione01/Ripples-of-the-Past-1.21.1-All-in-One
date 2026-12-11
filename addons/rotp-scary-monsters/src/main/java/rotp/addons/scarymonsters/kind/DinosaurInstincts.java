package rotp.addons.scarymonsters.kind;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import rotp.addons.scarymonsters.ScaryBosses;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.Instinct;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Whether a dinosaur's kind instinct (owner: 「保留物種本能」) makes another creature its prey. */
public final class DinosaurInstincts {
    private DinosaurInstincts() {}

    public static boolean isPrey(ScaryDinosaurEntity hunter, LivingEntity target) {
        if (!(hunter.level() instanceof ServerLevel) || target == hunter || !target.isAlive()) return false;
        Instinct instinct = hunter.getKind().instinct();
        if (!instinct.active()) return false;
        if (target instanceof ScaryDinosaurEntity || target instanceof StandEntity || target instanceof ArmorStand) {
            return false;
        }
        if (ScaryBosses.isBoss(target) || DinosaurRelations.isFriend(hunter, target)) return false;
        boolean player = target instanceof Player;
        if (player && (target.isSpectator() || ((Player) target).isCreative()
                || target.level().getDifficulty() == Difficulty.PEACEFUL)) {
            return false;
        }
        ScaryDinosaurType size = player ? ScaryDinosaurType.MEDIUM : DinosaurSources.size(target);
        return DinosaurKindRules.huntsSize(instinct, hunter.getDinosaurType(), size, isAggressive(target))
                && DinosaurKindRules.huntsCategory(instinct, player, target instanceof Enemy,
                        DinosaurSources.body(target) == Body.AQUATIC);
    }

    /** A creature that fights: a monster, a neutral mob, a player, or anything with an attack. */
    public static boolean isAggressive(LivingEntity target) {
        return target instanceof Enemy || target instanceof NeutralMob || target instanceof Player
                || target.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
                && target.getAttributeValue(Attributes.ATTACK_DAMAGE) > 0.0D;
    }
}
