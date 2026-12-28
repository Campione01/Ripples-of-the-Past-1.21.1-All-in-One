package rotp.addons.twoh;

import static rotp.core.api.entity.LivingRevivalKind.LETHAL_DAMAGE_RESCUE;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.net.AuraArmorPayload;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

final class TwohAuraArmor {
    private static final Map<LivingEntity, Long> LAST_FX = new WeakHashMap<>();

    private TwohAuraArmor() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, TwohAuraArmor::protect);
    }

    static void protect(LivingIncomingDamageEvent event) {
        if (LivingRevivalBlockers.isBlocked(event.getEntity(), LETHAL_DAMAGE_RESCUE)) {
            return;
        }
        if (TwohInviolability.protect(event)) {
            return;
        }
        var target = event.getEntity();
        var source = event.getSource();
        if (!(target.level() instanceof ServerLevel level) || source instanceof StandLinkDamageSource
                || source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL)
                // SunWeakness applies the burn only if its environmental UV damage lands.
                || source.is(ModDamageTypes.ULTRAVIOLET) && source.getDirectEntity() == null
                || TwohCommandDamage.during()
                || source.is(TwohSoulEnergy.OVERWRITE_DAMAGE) || source.is(TwohSoulEnergy.ERASE_DAMAGE)
                || source.is(rotp.addons.twoh.overwrite.ValueOverwrites.HARM_DAMAGE)
                || !TwohConfig.enabled() || event.getAmount() <= 0) {
            return;
        }
        LivingEntity user = target instanceof StandEntity entity ? entity.getUser() : target;
        if (user == null || !TheWorldOverHeavenAddon.isTwoh(user)) {
            return;
        }
        StandPower power = StandPower.get(user);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        if (stand == null || !stand.isAlive() || target != user && stand != target) {
            return;
        }
        if (user instanceof net.minecraft.server.level.ServerPlayer player
                && (BlackHoleAbility.charging(player) || TwohOverwriteCharges.changingWorld(player))) {
            return;
        }
        var action = stand.getCurStandAction();
        if (action != null && action.ability instanceof rotp.core.powersystem.ability.Ability current) {
            String ability = current.getAbilityId().nameInMoveset();
            if (ability.equals("over_heaven") || ability.equals("lightning_strike")) {
                return;
            }
        }

        float amount = event.getAmount();
        boolean block = event.getOriginalAmount() < TwohConfig.value(TwohConfig.AURA_ARMOR_BLOCK_THRESHOLD)
                && (RealmHomeField.auraBlocksStandDamage(user) || !isStandDamage(source))
                && !DefencePiercing.piercesGuard(source) && !DefencePiercing.piercesInvulnerability(source);
        if (block) {
            event.setCanceled(true);
        }
        else if (!DefencePiercing.piercesMitigation(source)) {
            event.setAmount(amount * (1.0F - (float) RealmHomeField.auraReduction(user)));
            amount -= event.getAmount();
        }
        else {
            return;
        }
        if (amount <= 0.0F) {
            return;
        }
        long now = level.getGameTime();
        long last = LAST_FX.getOrDefault(user, Long.MIN_VALUE + 5);
        if (now >= last + 5) {
            LAST_FX.put(user, now);
            var hitPosition = source.getSourcePosition();
            var direction = hitPosition != null ? hitPosition.subtract(target.getBoundingBox().getCenter()) : null;
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, new AuraArmorPayload(target.getId(), block, amount,
                    direction == null || direction.lengthSqr() < 1.0E-8 ? null : direction.normalize()));
        }
        if (amount >= 6.0F) {
            TwohVoice.trigger(user, TwohVoice.Trigger.AURA_ARMOR);
        }
    }

    private static boolean isStandDamage(DamageSource source) {
        return source.is(ModDamageTypes.STAND_ATTACK) || source.is(ModDamageTypes.STAND_PROJECTILE)
                || source.is(ModDamageTypes.STAND_PROJECTILE_FIRE) || source.is(ModDamageTypes.STAND_EXPLOSION)
                || source.is(ModDamageTypes.STAND_EXPLOSION_FIRE) || originatesFromStand(source.getDirectEntity())
                || originatesFromStand(source.getEntity());
    }

    private static boolean originatesFromStand(Entity entity) {
        for (int depth = 0; entity != null && depth < 8; depth++) {
            if (entity instanceof StandEntity) {
                return true;
            }
            entity = entity instanceof TraceableEntity traceable ? traceable.getOwner() : null;
        }
        return false;
    }
}
