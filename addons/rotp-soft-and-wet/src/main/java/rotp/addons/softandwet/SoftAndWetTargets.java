package rotp.addons.softandwet;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.common.Tags;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class SoftAndWetTargets {
    private SoftAndWetTargets() {}

    public static boolean mayAffect(LivingEntity user, Entity target, Kind kind) {
        if (target == user || !target.isAlive()) {
            return false;
        }
        if (target == user.getVehicle() || user.hasPassenger(target)
                || target instanceof StandEntity stand && stand.getUser() == user) {
            return false;
        }
        Entity affected = target instanceof StandEntity stand && stand.getUser() != null
                ? stand.getUser() : target;
        if (affected instanceof Player player) {
            if (player.isCreative() || player.isSpectator() || kind.plunder && !SoftAndWetConfig.plunderOnPlayers()) {
                return false;
            }
            Team team = user.getTeam();
            if (team != null && team == player.getTeam() && !team.isAllowFriendlyFire()) {
                return false;
            }
        }
        // TODO(core C6): Consult the Stand ability exemption registry when available.
        return !kind.bossImmune || !isBoss(affected);
    }

    // TODO(re-pin): BossLikeEntities.is
    private static boolean isBoss(Entity target) {
        EntityType<?> type = target.getType();
        return type.is(Tags.EntityTypes.BOSSES) || type == EntityType.ENDER_DRAGON || type == EntityType.WITHER
                || type == EntityType.WARDEN || type == EntityType.ELDER_GUARDIAN;
    }

    public enum Kind {
        SIGHT(true, true), FRICTION(true, true), SOUND(true, false), ITEMS(true, true),
        MOISTURE(true, false), OXYGEN(true, true), HEAT(true, true), GAS(true, true),
        ENCASE(false, true), DAMAGE(false, false);

        private final boolean plunder;
        private final boolean bossImmune;

        Kind(boolean plunder, boolean bossImmune) {
            this.plunder = plunder;
            this.bossImmune = bossImmune;
        }
    }
}
