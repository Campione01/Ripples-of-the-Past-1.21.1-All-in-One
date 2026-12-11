package rotp.addons.twoh;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohTrueDamage {
    private TwohTrueDamage() {}

    @Nullable
    public static DamageSource forDirectAttack(Entity victim, DamageSource source) {
        if (!(victim.level() instanceof ServerLevel level)) {
            return source;
        }
        LivingEntity owner = ownerOf(source);
        if (owner == null || !TwohArmament.active(owner)) {
            return source;
        }
        if (victim.isInvulnerable() || victim instanceof LivingEntity living && !TwohArmament.mayHit(owner, living)) {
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
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive()
                || target.isInvulnerable() || target.isSpectator()) {
            return false;
        }
        LivingEntity recipient = target instanceof StandEntity stand && stand.getUser() != null
                ? stand.getUser() : target;
        if (recipient.getUUID().equals(ownerId) || recipient.isInvulnerable() || recipient.isSpectator()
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
            event.setAmount(hit.amountOr(event.getOriginalAmount()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void resolvePreAbsorption(LivingDamageEvent.Pre event) {
        if (event.getSource() instanceof TrueSource hit) {
            event.setNewDamage(hit.mayHit(event.getEntity()) ? hit.amountOr(event.getOriginalDamage()) : 0);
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

    private static final class TrueSource extends DamageSource {
        private final ServerLevel level;
        private final UUID ownerId;
        private final String ownerName;
        @Nullable private final LivingEntity owner;
        @Nullable private final DamageSource original;
        private final float pulseAmount;

        TrueSource(ServerLevel level, @Nullable Entity direct, @Nullable Entity cause, LivingEntity owner,
                @Nullable DamageSource original) {
            this(level, TwohArmament.HEAVEN_TRUE, direct, cause, owner, owner.getUUID(), owner.getScoreboardName(), original, Float.NaN);
        }

        TrueSource(ServerLevel level, ResourceKey<DamageType> type, @Nullable Entity direct, @Nullable Entity cause,
                @Nullable LivingEntity owner, UUID ownerId, String ownerName, @Nullable DamageSource original, float pulseAmount) {
            super(DamageUtil.type(level, type), direct, cause, original == null ? null : original.sourcePositionRaw());
            this.level = level;
            this.owner = owner;
            this.ownerId = ownerId;
            this.ownerName = ownerName;
            this.original = original;
            this.pulseAmount = pulseAmount;
        }

        float amountOr(float originalAmount) {
            return Float.isNaN(pulseAmount) ? originalAmount : pulseAmount;
        }

        boolean mayHit(LivingEntity target) {
            return target.level() == level && permitsVictim(target, ownerId, owner, ownerName);
        }
    }
}