package rotp.addons.twoh.overwrite.conversion.relations;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.IronGolem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpecies;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.impl.powers.zombie.ZombieData;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.powersystem.playerpower.PlayerPower;

@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphRelations {
    private static final int RETALIATION_TICKS = 200;
    private static final Map<Mob, Retaliation> RETALIATION = new WeakHashMap<>();
    private static boolean anyoneTransformed;

    enum Relation { NEUTRAL, ALLY, HOSTILE, FLEE }

    private MorphRelations() {}

    /** Whether a player wears a form this tick. Server side; asked by every goal and creature before it looks for a player. */
    public static boolean anyoneTransformed() {
        return anyoneTransformed;
    }

    @SubscribeEvent
    public static void beforeServerTick(ServerTickEvent.Pre event) {
        anyoneTransformed = someoneWearsAForm(event.getServer());
    }

    private static boolean someoneWearsAForm(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            for (ServerPlayer player : level.players()) {
                if (PlayerForms.form(player).filter(form -> ConversionMorphs.SOURCE.equals(form.source())).isPresent()) {
                    return true;
                }
            }
        }
        return false;
    }

    static Relation relation(Mob observer, ServerPlayer player) {
        if (!player.isAlive() || player.level() != observer.level()) {
            return Relation.NEUTRAL;
        }
        var morph = MorphSpecies.active(player).orElse(null);
        var type = observer.getType();
        if (morph != null) {
            var rules = morph.profile().relations();
            if (morph.type() == type || rules.allied(type)) {
                return Relation.ALLY;
            }
            if (rules.fleeing(type)) {
                return Relation.FLEE;
            }
        }
        if (type.is(EntityTypeTags.UNDEAD) && PlayerPower.getPowerData(player, ModPlayerPowers.ZOMBIE)
                .map(ZombieData::isDisguiseEnabled).orElse(false)) {
            return Relation.ALLY;
        }
        if (morph != null && morph.profile().relations().hostile(type)
                && (!(observer instanceof IronGolem) || !CoreWeaknesses.isRemoved(player, CoreWeaknesses.IRON_GOLEM_AGGRO))) {
            return Relation.HOSTILE;
        }
        return Relation.NEUTRAL;
    }

    static boolean blocksAttack(Mob mob, ServerPlayer player) {
        var relation = relation(mob, player);
        if (relation == Relation.FLEE) {
            return true;
        }
        if (relation != Relation.ALLY || mob.getLastHurtByMob() == player) {
            return false;
        }
        var retaliation = RETALIATION.get(mob);
        return retaliation == null || mob.tickCount - retaliation.until() >= 0
                || !retaliation.attacker().equals(player.getUUID());
    }

    @Nullable
    static ServerPlayer nearby(Mob mob, Relation wanted, double range) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return null;
        }
        var filters = (wanted == Relation.HOSTILE ? TargetingConditions.forCombat() : TargetingConditions.forNonCombat())
                .range(range).selector(candidate -> candidate instanceof ServerPlayer player && !player.isCreative()
                        && !player.isSpectator() && relation(mob, player) == wanted);
        return (ServerPlayer) level.getNearestPlayer(filters, mob, mob.getX(), mob.getEyeY(), mob.getZ());
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof Mob mob
                && !MorphBrainRelations.handles(mob)) {
            MorphRelationGoals.install(mob);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTargetChange(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel
                && event.getNewAboutToBeSetTarget() instanceof ServerPlayer player && blocksAttack(mob, player)) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel
                && SinnerVessels.responsiblePlayer(event.getSource()) instanceof ServerPlayer player
                && relation(mob, player) == Relation.ALLY) {
            RETALIATION.put(mob, new Retaliation(player.getUUID(), mob.tickCount + RETALIATION_TICKS));
        }
    }

    @SubscribeEvent
    public static void beforeMobTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel) {
            if (mob.getTarget() instanceof ServerPlayer player && blocksAttack(mob, player)) {
                mob.setTarget(null);
            }
            if (MorphBrainRelations.handles(mob)) {
                MorphBrainRelations.tick(mob);
            }
        }
    }

    private record Retaliation(UUID attacker, int until) {}
}

