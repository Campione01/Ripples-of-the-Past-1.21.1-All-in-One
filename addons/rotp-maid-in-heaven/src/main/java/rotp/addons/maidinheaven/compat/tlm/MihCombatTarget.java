package rotp.addons.maidinheaven.compat.tlm;

import java.util.UUID;

import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.api.task.IAttackTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.ops.MihShowHold;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.powersystem.standpower.entity.StandEntity;

final class MihCombatTarget {
    private static final ResourceLocation POLICY = MaidInHeavenAddon.id("stand_fight");
    private static final int RETALIATION_TICKS = 200;

    private MihCombatTarget() {}

    static void register(IEventBus game) {
        game.addListener(MihCombatTarget::onJoin);
        game.addListener(MihCombatTarget::onDamaged);
        // MobStandAI#think answers HELD for her while MiH shows something with her Stand
        StandSummonCommandBlockers.register(MaidInHeavenAddon.id("show"),
                (user, power, summoning) -> summoning && MihShowHold.holds(user));
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof EntityMaid maid && !event.getLevel().isClientSide()) {
            updateUse(maid);
            MobStandAI.setCombat(maid, POLICY, MobStandAI.Combat.STAND_ONLY);
            MobStandAI.setTargetOverride(maid, POLICY, mob -> target((EntityMaid) mob, null, 0));
        }
    }

    static void updateUse(Mob maid) {
        if (maid instanceof EntityMaid && !maid.level().isClientSide()) {
            MobStandAI.setUse(maid, POLICY, DiscBackpack.fight(maid) ? MobStandAI.Use.ALLOW
                    : MihShowHold.holds(maid) ? MobStandAI.Use.PASS : MobStandAI.Use.DENY);
        }
    }

    private static void onDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof EntityMaid maid) || !(maid.level() instanceof ServerLevel level)
                || event.getNewDamage() <= 0) {
            return;
        }
        Entity source = event.getSource().getEntity();
        if (source instanceof StandEntity stand) {
            source = stand.getUser();
        }
        // a blow of her owner's or a friend's leaves her fight as it was
        if (source instanceof LivingEntity attacker && attacker != maid && valid(maid, attacker)) {
            UUID attackerId = attacker.getUUID();
            long expiresAt = level.getGameTime() + RETALIATION_TICKS;
            MobStandAI.setTargetOverride(maid, POLICY, mob -> target((EntityMaid) mob, attackerId, expiresAt));
        }
    }

    @Nullable
    private static LivingEntity target(EntityMaid maid, @Nullable UUID attackerId, long expiresAt) {
        if (MihShowHold.holds(maid)) {
            // a show is no fight: her Whitesnake turns to whom it is shown to, not to who hit her
            return null;
        }
        LivingEntity brainTarget = maid.getTarget();
        if (maid.getTask() instanceof IAttackTask && valid(maid, brainTarget)) {
            return brainTarget;
        }
        if (attackerId != null && maid.level() instanceof ServerLevel level && level.getGameTime() < expiresAt
                && level.getEntity(attackerId) instanceof LivingEntity attacker && valid(maid, attacker)) {
            return attacker;
        }
        // An idle job can retain ATTACK_TARGET for the maid's own AI.
        return null;
    }

    // UF4-CG-D07: never her owner or a friend of his, whoever hit her, nor a creature of a player her owner may not
    // harm (with PvP off, unless it hurt her side lately: CreatureBonds#isProtectedCreature); a player only while he is
    // hostile (he fought her, her owner or a friend lately, or is her owner's fight)
    private static boolean valid(EntityMaid maid, @Nullable LivingEntity target) {
        if (target == null || target == maid || !target.isAlive() || target.isRemoved() || target.level() != maid.level()) {
            return false;
        }
        LivingEntity being = target instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : target;
        Relation relation = CreatureBonds.relation(maid, being);
        return !relation.isFriendly() && (!(being instanceof Player) || relation == Relation.HOSTILE)
                && !CreatureBonds.isProtectedCreature(maid, being);
    }
}
