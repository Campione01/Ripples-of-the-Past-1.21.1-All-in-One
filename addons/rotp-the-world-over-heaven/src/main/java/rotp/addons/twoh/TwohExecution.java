package rotp.addons.twoh;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.entity.PartEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.IsEntityBoss;

/** A direct Armament hit can become one lethal hit. */
public final class TwohExecution {
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(
            Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("execute"));

    private TwohExecution() {}

    /** A linked Stand and a multipart hit box share their owner's life. Apply the lethal source to that life once. */
    static Entity recipient(Entity hit) {
        Entity body = hit instanceof PartEntity<?> part ? part.getParent() : hit;
        if (body instanceof StandEntity stand && stand.healthLinkedWithUser && stand.getUser() != null) {
            return stand.getUser();
        }
        return body;
    }

    static boolean readyFor(ServerPlayer user, LivingEntity target) {
        if (user.level() != target.level() || !target.isAlive()) {
            return false;
        }
        // Health is a float. Round the threshold once to that precision to keep an exact 8% out.
        float threshold = (float) (target.getMaxHealth() * TwohConfig.value(TwohConfig.EXECUTE_THRESHOLD_PERCENT) / 100.0);
        return target.getHealth() < threshold
                && (!(target instanceof Player) || TwohConfig.value(TwohConfig.EXECUTE_PLAYERS))
                && (TwohConfig.value(TwohConfig.EXECUTE_BOSSES) || !boss(target));
    }

    private static boolean boss(LivingEntity target) {
        return target.getType().is(Tags.EntityTypes.BOSSES) || target instanceof Mob mob && IsEntityBoss.check(mob);
    }
}
