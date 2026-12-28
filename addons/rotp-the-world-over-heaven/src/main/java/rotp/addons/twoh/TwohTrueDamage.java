package rotp.addons.twoh;

import java.util.UUID;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import rotp.addons.twoh.overwrite.CorpseMiracles;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.entity.TargetContacts;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohTrueDamage {
    private TwohTrueDamage() {}

    @Nullable
    static LivingEntity owner(DamageSource source) {
        return source instanceof TrueSource hit ? hit.owner : null;
    }

    public static boolean directHit(Entity victim, DamageSource source, float amount, Operation<Boolean> original) {
        DamageSource routed = forDirectAttack(victim, source);
        if (routed == null) {
            return false;
        }
        // A linked Stand transfers execution to its user. A part forwards the hit itself and may refuse it.
        Entity target = routed.is(TwohExecution.DAMAGE) && victim instanceof StandEntity
                ? TwohExecution.recipient(victim) : victim;
        // Player.attack can have already passed the core wrapper with a vanilla source.
        // Dispatch the converted melee here. Stand hits and knives settle inside DamageUtil.
        if (routed != source && source.is(DamageTypes.PLAYER_ATTACK)) {
            return LimitBreakingHits.hurt(target, routed, amount, () -> original.call(target, routed, amount));
        }
        return original.call(target, routed, amount);
    }

    /** Keep ordinary projectiles on their native damage type. A converted knife is already a TrueSource. */
    public static boolean projectileHit(LivingEntity victim, DamageSource source, float amount, Operation<Boolean> original) {
        if (source.getDirectEntity() instanceof Projectile projectile && !(source instanceof TrueSource)
                && amount > 0 && source.is(DamageTypeTags.IS_PROJECTILE) && !source.is(DamageTypeTags.IS_EXPLOSION)
                && source.getEntity() instanceof ServerPlayer user && projectile.getOwner() == user) {
            DamageSource routed = forSkillHit(victim, source);
            if (routed != source) {
                LivingEntity target = skillTarget(victim, routed);
                return target == victim
                        ? LimitBreakingHits.hurt(target, routed, amount, () -> original.call(routed, amount))
                        : LimitBreakingHits.hurt(target, routed, amount);
            }
        }
        return original.call(source, amount);
    }

    static boolean skillHit(LivingEntity victim, DamageSource source, float amount) {
        DamageSource routed = forSkillHit(victim, source);
        return LimitBreakingHits.hurt(skillTarget(victim, routed), routed, amount);
    }

    static LivingEntity skillTarget(LivingEntity victim, DamageSource routed) {
        return routed.is(TwohExecution.DAMAGE) && TwohExecution.recipient(victim) instanceof LivingEntity body
                ? body : victim;
    }

    static DamageSource forSkillHit(LivingEntity victim, DamageSource source) {
        return source.getEntity() instanceof ServerPlayer user && TwohArmament.active(user)
                ? executeIfReady(victim, source, user) : source;
    }

    static boolean mayHitWithBolt(LivingEntity owner, LivingEntity target) {
        return TwohArmament.mayHit(owner, target) || owner instanceof ServerPlayer user && TwohArmament.active(user)
                && canExecute(user, target);
    }

    private static boolean canExecute(ServerPlayer user, LivingEntity target) {
        return TwohExecution.readyFor(user, target)
                && permitsVictim(target, user.getUUID(), user, user.getScoreboardName(), true)
                && CorpseMiracles.partCount(target) == 0;
    }

    private static DamageSource executeIfReady(Entity victim, DamageSource source, ServerPlayer user) {
        if (victim.isAlive() && !victim.isSpectator() && TwohExecution.recipient(victim) instanceof LivingEntity target
                && canExecute(user, target)) {
            // Preserve the attacking body and the core's hit metadata. The user gets native kill credit.
            float lethal = target.getMaxHealth() + target.getAbsorptionAmount();
            return DamageSourceModified.copyModifications(source, new TrueSource(user.serverLevel(), TwohExecution.DAMAGE,
                    source.getDirectEntity(), user, user, user.getUUID(), user.getScoreboardName(), source, lethal));
        }
        return source;
    }

    @Nullable
    public static DamageSource forDirectAttack(Entity victim, DamageSource source) {
        if (!(victim.level() instanceof ServerLevel level)) {
            return source;
        }
        LivingEntity owner = ownerOf(source);
        if (owner == null || !TwohArmament.active(owner)) {
            return source;
        }
        if (owner instanceof ServerPlayer user) {
            DamageSource routed = executeIfReady(victim, source, user);
            if (routed != source) {
                return routed;
            }
        }
        Entity body = TargetContacts.owner(victim);
        if (victim.isInvulnerable() || body.isInvulnerable()
                || body instanceof LivingEntity living && !TwohArmament.mayHit(owner, living)) {
            return null;
        }
        return DamageSourceModified.copyModifications(source,
                new TrueSource(level, source.getDirectEntity(), source.getEntity(), owner, source));
    }

    @Nullable
    private static LivingEntity ownerOf(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (source.is(ModDamageTypes.STAND_ATTACK) && direct instanceof StandEntity stand
                && TwohAttacks.activeStand(stand.getUser(), stand)) {
            return stand.getUser();
        }
        if (source.getEntity() instanceof ServerPlayer owner
                && (source.is(DamageTypes.PLAYER_ATTACK) && direct == owner
                        || source.is(DamageTypes.ARROW) && direct instanceof KnifeEntity)) {
            return owner;
        }
        return null;
    }

    static DamageSource lightning(ServerLevel level, Entity bolt, LivingEntity owner) {
        return new TrueSource(level, bolt, owner, owner, null);
    }

    static DamageSource erosion(ServerLevel level, UUID ownerId, String ownerName, @Nullable LivingEntity owner,
            float amount) {
        return new TrueSource(level, TwohErosion.EROSION_DAMAGE, null, null, owner, ownerId, ownerName, null, amount);
    }

    public static boolean isErosionPulse(DamageSource source) {
        return source instanceof TrueSource && source.is(TwohErosion.EROSION_DAMAGE);
    }

    static boolean permitsVictim(LivingEntity target, UUID ownerId, @Nullable LivingEntity owner, String ownerName) {
        return permitsVictim(target, ownerId, owner, ownerName, false);
    }

    private static boolean permitsVictim(LivingEntity target, UUID ownerId, @Nullable LivingEntity owner,
            String ownerName, boolean execution) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive()
                || !execution && target.isInvulnerable() || target.isSpectator()) {
            return false;
        }
        LivingEntity recipient = target instanceof StandEntity stand && stand.getUser() != null
                ? stand.getUser() : target;
        if (recipient.getUUID().equals(ownerId) || !execution && recipient.isInvulnerable() || recipient.isSpectator()
                || allied(level, owner, ownerName, recipient) || CreatureBonds.isBondedTo(recipient, ownerId)
                || recipient instanceof OwnableEntity ownable && ownerId.equals(ownable.getOwnerUUID())) {
            return false;
        }
        if (recipient instanceof Player player) {
            return !player.isCreative() && level.getServer().isPvpAllowed()
                    && (!(owner instanceof Player attacker) || attacker.canHarmPlayer(player));
        }
        return true;
    }

    private static boolean allied(ServerLevel level, @Nullable LivingEntity owner, String ownerName,
            LivingEntity recipient) {
        if (owner != null) {
            return owner.isAlliedTo(recipient) || recipient.isAlliedTo(owner);
        }
        var team = level.getScoreboard().getPlayersTeam(ownerName);
        return team != null && team.isAlliedTo(recipient.getTeam());
    }

    public static boolean originatesAs(DamageSource source, ResourceKey<DamageType> type) {
        return source.is(type) || source instanceof TrueSource trueSource && trueSource.original != null
                && trueSource.original.is(type);
    }

    static boolean landed(LivingDamageEvent.Post event) {
        return event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void resolveInvulnerability(EntityInvulnerabilityCheckEvent event) {
        if (event.getSource() instanceof TrueSource hit && event.getEntity() instanceof LivingEntity target) {
            event.setInvulnerable(!hit.mayHit(target));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void resolveIncoming(LivingIncomingDamageEvent event) {
        if (!(event.getSource() instanceof TrueSource hit)) {
            return;
        }
        boolean blocked = !hit.mayHit(event.getEntity());
        event.setCanceled(blocked);
        if (!blocked) {
            event.setAmount(hit.landing(event.getEntity(), event.getOriginalAmount()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void resolvePreAbsorption(LivingDamageEvent.Pre event) {
        if (event.getSource() instanceof TrueSource hit) {
            event.setNewDamage(hit.mayHit(event.getEntity()) ? hit.landing(event.getEntity(), event.getOriginalDamage()) : 0);
        }
    }

    @SubscribeEvent
    public static void syncLanding(LivingDamageEvent.Post event) {
        if (!(event.getSource() instanceof TrueSource hit) || !landed(event)) {
            return;
        }
        if (hit.is(TwohErosion.EROSION_DAMAGE)) {
            TwohErosion.creditNative(event.getEntity(), hit.ownerId, hit.owner);
        } else if (hit.owner instanceof ServerPlayer owner) {
            TwohArmament.trueHitFx(owner, event.getEntity());
        }
    }

    private static final class TrueSource extends DamageSource implements LimitBreakingHits.Attribution {
        private final ServerLevel level;
        private final UUID ownerId;
        private final String ownerName;
        @Nullable private final LivingEntity owner;
        @Nullable private final DamageSource original;
        private final float fixedAmount;

        TrueSource(ServerLevel level, @Nullable Entity direct, @Nullable Entity cause, LivingEntity owner,
                @Nullable DamageSource original) {
            this(level, TwohArmament.HEAVEN_TRUE, direct, cause, owner, owner.getUUID(), owner.getScoreboardName(), original, Float.NaN);
        }

        TrueSource(ServerLevel level, ResourceKey<DamageType> type, @Nullable Entity direct, @Nullable Entity cause,
                @Nullable LivingEntity owner, UUID ownerId, String ownerName, @Nullable DamageSource original, float fixedAmount) {
            super(DamageUtil.type(level, type), direct, cause, original == null ? null : original.sourcePositionRaw());
            this.level = level;
            this.owner = owner;
            this.ownerId = ownerId;
            this.ownerName = ownerName;
            this.original = original;
            this.fixedAmount = fixedAmount;
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return super.is(tag) || tag == DamageTypeTags.ALWAYS_HURTS_ENDER_DRAGONS
                    && original != null && original.is(ModDamageTypes.STAND_ATTACK) && original.is(tag);
        }

        @Override public UUID attackerId() { return ownerId; }
        @Override public String attackerName() { return ownerName; }
        @Override @Nullable public LivingEntity attacker() { return owner; }
        @Override public float intended(float supplied) { return amountOr(supplied); }

        float amountOr(float originalAmount) {
            return Float.isNaN(fixedAmount) ? originalAmount : fixedAmount;
        }

        float landing(LivingEntity target, float originalAmount) {
            // A phase floor also applies to an execution or an erosion pulse with a fixed amount.
            return LimitBreakingHits.landing(target, this, amountOr(originalAmount));
        }

        boolean mayHit(LivingEntity target) {
            return target.level() == level && permitsVictim(target, ownerId, owner, ownerName, is(TwohExecution.DAMAGE));
        }
    }
}
