package rotp.addons.scarymonsters.command;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.addons.scarymonsters.ScaryBosses;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.DinosaurKind.Rarity;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.object.ExplosivePower;
import rotp.addons.scarymonsters.object.ObjectRules;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.stand.StandBlockBreaking;

public final class SelfDestructOrder implements OrderBehaviour {
    private static final int MAX_RUN_TICKS = 400;
    private static final double STRIKE_RANGE = 1.5D;
    private static final String RUN_TICKS = "RunTicks";
    private static final String TOO_STRONG = "jojo_ripples.order.refused.self_destruct_too_strong";
    static final String NO_TARGET = "jojo_ripples.order.refused.self_destruct_no_target";

    public static boolean supports(ScaryDinosaurEntity dinosaur) {
        return dinosaur.isAlive() && !dinosaur.isPlayerControlled()
                && dinosaur.sourceClasses().contains(SourceClass.EXPLOSIVE);
    }

    public static boolean mayTarget(ServerPlayer issuer, LivingEntity target) {
        return targetRefusal(issuer, target) == null;
    }

    @Nullable
    private static String targetRefusal(ServerPlayer issuer, LivingEntity target) {
        if (!target.isAlive() || target.isSpectator()) return NO_TARGET;
        if (ScaryBosses.isBoss(target)
                || target instanceof ScaryDinosaurEntity dinosaur && dinosaur.getKind().profile().rarity() == Rarity.RARE) {
            return TOO_STRONG;
        }
        ItemStack pick = target.getPickResult();
        if (pick != null && !pick.isEmpty() && ObjectRules.rare(pick)) return TOO_STRONG;
        if (target == issuer || issuer.isAlliedTo(target)
                || target instanceof Player player && !issuer.canHarmPlayer(player)) {
            return CreatureOrders.REFUSED_FRIENDLY_TARGET;
        }
        return null;
    }

    @Override
    @Nullable
    public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
        if (!(creature instanceof ScaryDinosaurEntity dinosaur) || !supports(dinosaur)) {
            return CreatureOrders.REFUSED_NOT_FOR_KIND;
        }
        if (!(param.resolveEntity(issuer.serverLevel()) instanceof LivingEntity target) || target == creature) {
            return NO_TARGET;
        }
        String refusal = targetRefusal(issuer, target);
        if (refusal != null) return refusal;
        return CreatureBonds.relation(dinosaur, target).isFriendly() ? CreatureOrders.REFUSED_FRIENDLY_TARGET : null;
    }

    @Override
    public void start(OrderContext order, boolean resumed) {
        if (!resumed) order.data().putInt(RUN_TICKS, MAX_RUN_TICKS);
        if (order.paramEntity() instanceof LivingEntity target) {
            order.request(MoveDirective.follow(target, 1.3D, 1.0D, 1.25D));
        }
    }

    @Override
    public OrderEndReason tick(OrderContext order) {
        if (!(order.creature() instanceof ScaryDinosaurEntity dinosaur) || !supports(dinosaur)) return OrderEndReason.CANCELLED;
        if (!(order.paramEntity() instanceof LivingEntity target) || !target.isAlive()
                || target.isRemoved() || target.isSpectator()) return OrderEndReason.TARGET_LOST;
        ServerPlayer issuer = order.issuerPlayer();
        if (CreatureBonds.relation(dinosaur, target).isFriendly() || ScaryBosses.isBoss(target)
                || issuer != null && !mayTarget(issuer, target)) return OrderEndReason.TARGET_FRIENDLY;
        int remaining = order.data().getInt(RUN_TICKS) - 1;
        if (remaining > 0 && dinosaur.distanceToSqr(target) > STRIKE_RANGE * STRIKE_RANGE) {
            order.data().putInt(RUN_TICKS, remaining);
            return null;
        }
        var level = (ServerLevel) dinosaur.level();
        float power = ExplosivePower.of(dinosaur, level);
        Level.ExplosionInteraction interaction = ScaryMonstersConfig.SELF_DESTRUCT_BREAKS_BLOCKS.get()
                ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE;
        StandBlockBreaking.blast(issuer, () -> level.explode(
                dinosaur, dinosaur.getX(), dinosaur.getY(), dinosaur.getZ(), power, interaction));
        dinosaur.discardConsumedSource();
        return OrderEndReason.COMPLETED;
    }
}
