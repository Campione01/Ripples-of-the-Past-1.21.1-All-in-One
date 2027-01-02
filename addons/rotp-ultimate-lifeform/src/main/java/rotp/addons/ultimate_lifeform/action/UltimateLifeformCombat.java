package rotp.addons.ultimate_lifeform.action;

import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.entity.SteeredMotion;
import rotp.core.api.interplay.Elements;
import rotp.core.api.power.NativeGifts;
import net.minecraft.world.damagesource.DamageTypes;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandUserSize;
import rotp.core.api.time.TimeFlowMotion;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.client.sound.HamonSparksLoopSound;
import rotp.core.client.sound.sounds.EntityStoppableSoundInstance;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModParticles;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.mechanics.KnockbackCollisionImpact;
import rotp.core.network.s2c.TrHamonParticlesPacket;
import rotp.core.network.s2c.TrPillarmanParticlesPacket;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.functions.MathUtil;
import rotp.core.impl.powers.hamon.HamonWallClimbingHelper;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.api.entity.TargetContacts;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.impl.powers.pillarman.PillarmanDivineSandstormEntity;
import rotp.core.impl.powers.pillarman.PillarmanHornEntity;
import rotp.core.impl.powers.pillarman.abilities.PillarmanAbsorptionAbility;
import rotp.core.impl.powers.pillarman.abilities.PillarmanErraticBlazeKingAbility;
import rotp.core.impl.powers.vampirism.abilities.VampirismBloodDrainAbility;
import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.addons.ultimate_lifeform.client.UltimatePillarAuraClient;
import rotp.addons.ultimate_lifeform.effect.UltimateHamonSpreadEffect;
import rotp.addons.ultimate_lifeform.entity.UltimatePhantomEntity;
import rotp.addons.ultimate_lifeform.entity.UltimateProjectileEntity;
import rotp.addons.ultimate_lifeform.entity.UltimateScaleProjectileEntity;
import rotp.addons.ultimate_lifeform.entity.UltimateRabbitEntity;
import rotp.addons.ultimate_lifeform.network.UltimateSparkBurstPayload;
import rotp.addons.ultimate_lifeform.network.UltimateUserSoundPayload;
import rotp.addons.ultimate_lifeform.power.UltimateHamonForm;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class UltimateLifeformCombat {
    // 1.16 PillarmanAbsorption.getMaxRangeSqEntityTarget
    public static final double ABSORPTION_RANGE_SQ = 4.0D;
    public static final int SPLIT_SHOT_SCALES = 5;
    // A volley is paid as one shot. Each scale's share of an arrow's charge is
    // the least that leaves the living the 18 more it dealt in 1.16.
    public static final float SPLIT_SCALE_HAMON = 0.8F;
    // the Ultimate Hamon Overdrive on the undead, times what the Hamon bar holds
    private static final int OVERDRIVE_FULL_BAR_MULTIPLIER = 6;

    private UltimateLifeformCombat() {}

    // For flat skill damage only: the user's attack attribute already has the
    // body size in it.
    private static float strength(LivingEntity user) {
        return StandUserSize.power(user).statScale();
    }

    public static void perform(
            LivingEntity user,
            UltimateLifeformData data,
            UltimateLifeformSpec spec,
            int chargeTicks) {
        if (user.level().isClientSide()) {
            return;
        }
        UltimateLifeformAcceptance.recordExecution(user, spec);
        swingIfSwingHand(user, spec);
        switch (spec) {
            case STONE_FORM -> data.toggleStoneForm(user);
            case TENTACLES -> spawnTentacles(user);
            case HORN_ATTACK -> spawnHorn(user);
            case LIGHT_FLASH -> {
                applyFlash(user);
                lightFlashBurst(user, ModParticles.LIGHT_MODE_FLASH.get(),
                        1.0F + StandUserSize.power(user).rangeScale());
            }
            case LIGHT_FLASH_DECOY -> {
                user.addEffect(
                        new MobEffectInstance(
                                ModStatusEffects.FULL_INVISIBILITY,
                                100,
                                0,
                                false,
                                false,
                                false));
                lightFlashBurst(user, ParticleTypes.FLASH, 2.0F);
            }
            case SMALL_SANDSTORM ->
                    spawnSandstorm(
                            user, false, 1.5F, 6.0F, 40, 1.5F, 1.0F);
            case GIANT_CARTHWHEEL_PRISON ->
                    spawnGiantCarthwheelPrison(user);
            case SELF_DETONATION -> selfDetonate(user);
            case DIVINE_SANDSTORM,
                    ATMOSPHERIC_RIFT,
                    ULTIMATE_HAMON_OVERDRIVE,
                    HEAVY_PUNCH,
                    BLADE_SLASH,
                    ERRATIC_BLAZE_KING -> {
                // Their timed server actions execute from tickHeld.
            }
            /*
             * 1.16 UltimateLifeformFlightDash.perform ran on the user's
             * client: (the client's motion + look) * 0.9 and the wing flap
             * for the user. A player's motion is the client's, so the server
             * starts from the movement the client last reported and sends
             * the result to it.
             */
            case ULTIMATE_FLIGHT_DASH -> {
                Vec3 dash = TimeFlowMotion.knownMovementInVanillaUnits(user)
                        .add(user.getLookAngle())
                        .scale(0.9D);
                TimeFlowMotion.setImpulse(user, dash);
                user.hurtMarked = true;
                user.fallDistance = 0.0F;
                if (user instanceof Player player) {
                    playOwnSound(
                            player,
                            UltimateLifeformAddon.SOUNDS
                                    .get("ultimate_lifeform_wing_flap").get(),
                            player.getSoundSource(),
                            1.0F,
                            1.0F);
                }
            }
            case SCALE_SPLIT_SHOT -> {
                for (int index = 0; index < SPLIT_SHOT_SCALES; index++) {
                    spawnScaleProjectile(
                            user,
                            UltimateScaleProjectileEntity.DONOR_DAMAGE,
                            false,
                            (float) (2.0D
                                    + user.getDeltaMovement().length()),
                            8.0F,
                            SPLIT_SCALE_HAMON,
                            1.0F / SPLIT_SHOT_SCALES);
                }
            }
            case BUNNY_SUMMON -> summonRabbits(user, data);
            case PHANTOM_SUMMON -> summonPhantoms(user, data);
            // 1.16 ProtectionArmor / FireProtectionArmor.perform toggled by
            // whether it is on: after fire took it off, a press put it on
            // again
            case ARMOR_PROTECTION ->
                    data.setArmorType(
                            user,
                            data.isArmorOn(UltimateLifeformData.ArmorType.NORMAL)
                                    ? UltimateLifeformData
                                            .ArmorType.NONE
                                    : UltimateLifeformData
                                            .ArmorType.NORMAL);
            case ARMOR_FIRE_PROTECTION ->
                    data.setArmorType(
                            user,
                            data.isArmorOn(UltimateLifeformData.ArmorType.FIRE)
                                    ? UltimateLifeformData
                                            .ArmorType.NONE
                                    : UltimateLifeformData
                                            .ArmorType.FIRE);
            case OVERWHELMING_DESPAIR ->
                    applyOverwhelmingDespair(user);
            case NIGHT_VISION -> NativeGifts.setNightVisionOn(
                    user, !NativeGifts.isNightVisionOn(user));
            case ENDERMAN_TELEPORT -> teleport(user);
            case WALL_CLIMBING -> {
                // 1.16 perform: every press ends a glide; a press while
                // climbing moves to another wall and does nothing on the
                // same one
                if (user instanceof Player player) {
                    player.stopFallFlying();
                }
                // 1.16 UltimateLifeformWallClimb: the crosshair block
                ActionTarget target = crosshairTarget(user);
                if (target.getType() == TargetType.BLOCK) {
                    data.startWallClimbing(
                            user,
                            target.getBlockPos(),
                            target.getFace());
                }
            }
            default -> {
                // Continuous held abilities execute from tickHeld.
            }
        }
        playAbilitySound(user, spec);
        UltimateLifeformAcceptance.recordImmediateResult(user, spec);
        data.syncOnUpdate(user);
    }

    /**
     * The leap of the Blade Dash, on both sides as 1.16
     * UltimateLifeformBladeDash.perform: a player's own client leaps, and is
     * sent no motion, which would come cut by the ground.
     */
    public static void leapBladeDash(LivingEntity user) {
        if (user.level().isClientSide()
                && !user.isControlledByLocalInstance()) {
            return;
        }
        Vec3 leap = Vec3.directionFromRotation(
                        Mth.clamp(user.getXRot(), -45.0F, -18.0F),
                        user.getYRot())
                .scale((1.0D
                        + TimeFlowMotion.unscaledAttributeValue(
                                user, Attributes.MOVEMENT_SPEED)
                                * 20.0D)
                        * StandUserSize.power(user).reachScale());
        TimeFlowMotion.setImpulse(user, leap.multiply(1.0D, 0.05D, 1.0D));
        SteeredMotion.tellClients(user);
    }

    public static void tickHeld(
            LivingEntity user,
            UltimateLifeformData data,
            UltimateLifeformSpec spec,
            int ticksHeld) {
        if (user.level().isClientSide()) {
            return;
        }
        switch (spec) {
            case ENHANCED_SENSES -> {
                // Donor sensing is a client-only tinted glow channel.
            }
            case BLADE_DASH_ATTACK -> {
                if (ticksHeld == 1) {
                    leapBladeDash(user);
                    // 1.16 UltimateLifeformBladeDash.Instance tick 1
                    user.swing(InteractionHand.MAIN_HAND, true);
                    user.level().playSound(
                            null,
                            user,
                            ModSoundEvents.HAMON_SYO_SWING.get(),
                            user.getSoundSource(),
                            1.0F,
                            1.0F);
                }
                sweepBladeDash(user, data);
            }
            case DIVINE_SANDSTORM -> {
                if (ticksHeld % 2 == 0) {
                    spawnSandstorm(
                            user,
                            false,
                            1.5F,
                            2.0F,
                            10,
                            0.9F,
                            2.0F);
                }
            }
            case ATMOSPHERIC_RIFT -> {
                if (ticksHeld % 2 == 0) {
                    spawnSandstorm(
                            user,
                            true,
                            0.5F,
                            2.0F,
                            60,
                            1.75F,
                            1.0F);
                    // 1.16 core PillarmanAtmosphericRift.FINAL_MODE_SELF_DAMAGE:
                    // "generic" past armor ("... died")
                    if (!(user instanceof Player player)
                            || !player.getAbilities()
                                    .instabuild) {
                        Elements.hurtAs(user, DamageTypes.GENERIC, 1.0F, null, null);
                    }
                }
            }
            /*
             * 1.16 UltimateLifeformHamonUltimateOverdrive.Instance: ticks 1
             * and 3 (case 1 fell through into case 3) the swing sound and a
             * main hand swing; tick 5 whatever its 5-block look ray met first
             * (JojoModUtil.rayTrace: entities anywhere on the ray, else the
             * block), a living entity struck through punchPerform, a block
             * broken with the cube around it. Its client-side HAMON_SYO_PUNCH
             * at the struck entity passed a null player to ClientWorld
             * .playSound, which plays only for the client's own player, so
             * nobody heard it.
             */
            case ULTIMATE_HAMON_OVERDRIVE -> {
                if (ticksHeld == 1 || ticksHeld == 3) {
                    user.level().playSound(
                            null,
                            user,
                            ModSoundEvents.PILLAR_MAN_SWING.get(),
                            user.getSoundSource(),
                            1.0F,
                            1.25F);
                    user.swing(InteractionHand.MAIN_HAND, true);
                }
                if (ticksHeld == 5) {
                    ActionTarget aim = ultimateOverdriveTarget(user);
                    if (aim.getType() == TargetType.ENTITY
                            && aim.getMainEntity()
                                    instanceof LivingEntity target) {
                        UltimateHamonSpreadEffect.stackUltimateHamonBurn(
                                target, 4);
                        int modifier = JojoDefinitions
                                        .isUndeadOrVampiric(
                                                target)
                                ? Math.round(
                                        OVERDRIVE_FULL_BAR_MULTIPLIER
                                                * UltimateHamonForm
                                                        .energyShare(user))
                                : 1;
                        if (physical(
                                user,
                                aim.getEntity(),
                                100.0F * modifier)) {
                            user.level().playSound(
                                    null,
                                    target,
                                    ModSoundEvents.PILLAR_MAN_PUNCH.get(),
                                    target.getSoundSource(),
                                    1.2F,
                                    0.8F);
                            target.knockback(
                                    2.0D * strength(user),
                                    user.getX() - target.getX(),
                                    user.getZ() - target.getZ());
                            KnockbackCollisionImpact.getHandler(target)
                                    .onPunchSetKnockbackImpact(
                                            target.getDeltaMovement(), user);
                        }
                        // 1.16 drew 32 sparks on the client, following the
                        // struck entity (createUltimateHamonSparkParticles
                        // with the entity), on the user's client and on
                        // every client tracking the user, and let sparks
                        // fly from its body for 30 ticks
                        // (createParticlesEmitter)
                        UltimateSparkBurstPayload.sendToUserAndTrackers(
                                user,
                                target,
                                32,
                                30,
                                StandUserSize.power(user).fxScale());
                        // 1.16 emptied the charge only when a living
                        // entity was struck
                        UltimateHamonForm.spendAll(user);
                    }
                    else if (aim.getType() == TargetType.BLOCK) {
                        ultimateOverdriveBlocks(user, aim.getBlockPos());
                    }
                }
            }
            case HEAVY_PUNCH -> {
                if (ticksHeld == 3) {
                    user.swing(InteractionHand.MAIN_HAND, true);
                    user.level().playSound(
                            null,
                            user,
                            ModSoundEvents.PILLAR_MAN_SWING.get(),
                            user.getSoundSource(),
                            1.0F,
                            1.25F);
                }
                if (ticksHeld == 5) {
                    heavyPunch(user, data);
                }
            }
            // 1.16 UltimateLifeformBladeSlash.Instance ticks 6 and 8
            case BLADE_SLASH -> {
                if (ticksHeld == 6) {
                    user.swing(InteractionHand.MAIN_HAND, true);
                    user.level().playSound(
                            null,
                            user,
                            ModSoundEvents.HAMON_SYO_SWING.get(),
                            user.getSoundSource(),
                            1.0F,
                            1.25F);
                }
                if (ticksHeld == 8) {
                    bladeSlashHit(user, 6.0F, 0.75D);
                }
            }
            case ERRATIC_BLAZE_KING -> {
                if (ticksHeld == 10) {
                    spawnErraticBlazeKing(user);
                }
            }
            // 1.16 UltimateLifeformBladeBarrage.holdTick: the crosshair target
            // of the tick, a block by the dig rule or a living entity, 12
            // light sparks on a landed hit
            case BLADE_BARRAGE -> {
                ActionTarget target = crosshairTarget(user);
                if (target.getType() == TargetType.BLOCK) {
                    barrageBlock(user, target.getBlockPos(), true);
                }
                else if (target.getType() == TargetType.ENTITY
                        && target.getMainEntity()
                                instanceof LivingEntity living
                        && physicalThroughInvulnerability(
                                user, living, 6.0F)) {
                    sparkEffect(living, 12);
                }
                user.level().playSound(
                        null,
                        user.getX(),
                        user.getY(),
                        user.getZ(),
                        ModSoundEvents.SILVER_CHARIOT_BARRAGE_SWIPE.get(),
                        user.getSoundSource(),
                        0.5F,
                        1.0F);
            }
            /*
             * 1.16 UltimateLifeformBarrage.holdTick: the swing sound on the
             * user's client; at the crosshair a block broken by the dig rule
             * (its hit sound only then), or the player's own attack with the
             * target's hurt cooldown put back, then a 3 damage hit under
             * that cooldown. ultimate_hamon_punch was a server-side
             * playLocalSound (a no-op).
             */
            case ULTIMATE_BARRAGE -> {
                if (user instanceof Player player) {
                    playOwnSound(
                            player,
                            ModSoundEvents.STAND_PUNCH_BARRAGE_SWING.get(),
                            player.getSoundSource(),
                            1.0F,
                            1.0F);
                }
                ActionTarget target = barrageTarget(user);
                if (target.getType() == TargetType.BLOCK) {
                    barrageBlock(user, target.getBlockPos(), false);
                }
                // core pin 10: no Hamon in this barrage, so a conducted target beyond reach takes none of it
                else if (target.getType() == TargetType.ENTITY
                        && target.getEntity() != null
                        && HamonAbilityHelpers.reachesWithOwnBlow(user, target.getEntity())) {
                    Entity entity = target.getEntity();
                    if (user instanceof Player player) {
                        int invulnerableTime = entity.invulnerableTime;
                        player.attack(entity);
                        entity.invulnerableTime = invulnerableTime;
                    }
                    if (entity instanceof LivingEntity living) {
                        physical(user, living, 3.0F);
                    }
                }
            }
            // 1.16 UltimateLifeformScaleShot.holdTick: every fifth tick a
            // main hand swing, the shot sound for the user and a scale
            case SCALE_SHOT -> {
                if (ticksHeld % 5 == 0) {
                    user.swing(InteractionHand.MAIN_HAND, true);
                    playUserOnlySound(user, UltimateLifeformAddon.SOUNDS
                            .get("ultimate_lifeform_scale_shot").get());
                    spawnScaleProjectile(
                            user,
                            UltimateScaleProjectileEntity.DONOR_DAMAGE,
                            false,
                            (float) (2.0D
                                    + user.getDeltaMovement().length()),
                            4.0F,
                            1.0F,
                            1.0F);
                }
            }
            case ABSORPTION -> {
                // a held tick without a target in reach did not go off
                // (continueHold, requirementsFulfilled false)
                Entity crosshair = absorptionTarget(user, data);
                List<LivingEntity> targets = crosshair == null
                        ? List.of()
                        : data.isStoneForm()
                                ? enemies(user, 1.5D * StandUserSize
                                        .power(user).moveSizeScale())
                                : List.of((LivingEntity) crosshair);
                // 1.16 UltimateLifeformAbsorbtion.absorbEntity: a target not
                // dead or dying; one farther than 1.5 got its motion replaced
                // by a quarter of the way to the user
                for (LivingEntity target : targets) {
                    if (target == null || target.isDeadOrDying()) {
                        continue;
                    }
                    Vec3 pull = user.position()
                            .subtract(target.position())
                            .scale(0.25D);
                    if (PillarmanAbsorptionAbility.absorb(
                            user, target, 2.0F)) {
                        if (target.distanceToSqr(user) >= ActionTargetRange
                                .scaledRangeSq(user, 2.25D)) {
                            target.setDeltaMovement(pull);
                            target.hurtMarked = true;
                        }
                        // 1.16 UltimateLifeformAbsorbtion.absorbEntity:
                        // bloodDrainMultiplier (per difficulty) * 70
                        data.addEnergy(user, VampirismBloodDrainAbility
                                .bloodDrainMultiplier(user.level()) * 70.0F);
                    }
                }
            }
            case GUARDIAN_LASER -> {
                if (user.level() instanceof ServerLevel level) {
                    UltimateProjectileEntity endpoint =
                            data.getGuardianEndpoint(level);
                    if (endpoint == null || endpoint.isRemoved()) {
                        endpoint = spawnGuardianEndpoint(user, data);
                    }
                    if (endpoint != null) {
                        endpoint.refreshGuardian(user);
                    }
                }
            }
            case UNLIMITED_POWER ->
                    data.addEnergy(user, 120.0F);
            // 1.16 UltimateLifeformAbsoluteImmortality.onHoldTick: its own
            // step counter, not the Absorption the user has, restarting at
            // the first step after a healing tick
            case ABSOLUTE_IMMORTALITY -> {
                if (ticksHeld % 5 == 0) {
                    if (user.getHealth()
                            < user.getMaxHealth()) {
                        user.heal(4.0F);
                        data.resetImmortalityLevel();
                    }
                    else if (data.getImmortalityLevel() <= 4) {
                        user.removeEffect(MobEffects.ABSORPTION);
                        user.addEffect(new MobEffectInstance(
                                MobEffects.ABSORPTION,
                                2400,
                                data.raiseImmortalityLevel()));
                    }
                }
            }
            default -> {
                // Evasion and agility are enforced by incoming damage.
            }
        }
        if (ticksHeld % 5 == 0) {
            data.syncOnUpdate(user);
        }
        UltimateLifeformAcceptance.recordHeldResultIfDue(
                user, spec, ticksHeld);
    }

    public static void release(
            LivingEntity user,
            UltimateLifeformData data,
            UltimateLifeformSpec spec,
            int ticksHeld) {
        UltimateLifeformAcceptance.recordRelease(
                user, spec, ticksHeld);
        // Timed actions apply their effects while held, as in the legacy mod.
    }

    public static void started(
            LivingEntity user,
            UltimateLifeformData data,
            UltimateLifeformSpec spec) {
        UltimateLifeformAcceptance.recordExecution(user, spec);
        swingIfSwingHand(user, spec);
        if (spec == UltimateLifeformSpec.GUARDIAN_LASER) {
            spawnGuardianEndpoint(user, data);
        }
        playAbilitySound(user, spec);
        playOverdriveStrikeSound(user, spec);
        data.syncOnUpdate(user);
    }

    // 1.16 swingHand() actions swung the main arm when they went off (the
    // heavy punch's tick-3 swing starts it over, as 1.16's did)
    private static void swingIfSwingHand(
            LivingEntity user, UltimateLifeformSpec spec) {
        switch (spec) {
            case HEAVY_PUNCH,
                    SMALL_SANDSTORM,
                    ULTIMATE_HAMON_OVERDRIVE ->
                    user.swing(InteractionHand.MAIN_HAND, true);
            default -> {
            }
        }
    }

    // 1.16 UltimateLifeformHamonUltimateOverdrive.startedHolding: the
    // charge sound runs on the client only while the button charges.
    public static void playChargePhaseSound(
            EntityActionInstance action,
            LivingEntity user,
            UltimateLifeformSpec spec,
            ActionPhase phase) {
        if (spec != UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE
                || phase != ActionPhase.BUTTON_CHARGE
                || !user.level().isClientSide()) {
            return;
        }
        ClientsideSoundsHelper.playNonVanillaClassSound(
                new EntityStoppableSoundInstance(
                        UltimateLifeformAddon.SOUNDS.get("kars_hamon_overdrive_charge").get(),
                        SoundSource.VOICE, 1.0F, 1.0F, true, user, user.level().random.nextLong(),
                        () -> action.isOver() || action.getPhase() != ActionPhase.BUTTON_CHARGE));
    }

    // 1.16 KillerRabbitsSummon / PhantomSummon.startedHolding: on the
    // presser's own client user.playSound(SUMMON, 2.0, 1.0)
    public static void playSummonChargeSound(
            @Nullable LivingEntity user,
            UltimateLifeformSpec spec,
            ActionPhase phase) {
        if (!(user instanceof Player player)
                || user.level().isClientSide()
                || phase != ActionPhase.BUTTON_CHARGE
                || spec != UltimateLifeformSpec.BUNNY_SUMMON
                        && spec != UltimateLifeformSpec.PHANTOM_SUMMON) {
            return;
        }
        playOwnSound(
                player,
                UltimateLifeformAddon.SOUNDS
                        .get("ultimate_lifeform_summon").get(),
                player.getSoundSource(),
                2.0F,
                1.0F);
    }

    // 1.16 Unlimited Power / Absolute Immortality startedHolding: a client
    // loop that stops once the held action ends.
    public static void playHeldLoopSound(
            EntityActionInstance action,
            @Nullable LivingEntity user,
            UltimateLifeformSpec spec,
            ActionPhase phase) {
        // 1.16 UltimateLifeformAbsorbtion.onHoldTickClientEffect: the held
        // absorption loop (1.25, 0.8) while the hold has a target to drain
        if (spec == UltimateLifeformSpec.ABSORPTION
                && user != null
                && phase == ActionPhase.PERFORM
                && user.level().isClientSide()) {
            ClientsideSoundsHelper.playLoopingActionSound(
                    ModSoundEvents.PILLAR_MAN_ABSORPTION.get(),
                    user,
                    action,
                    ActionPhase.PERFORM,
                    1.25F,
                    0.8F,
                    0,
                    () -> absorptionSoundFactor(user));
            return;
        }
        // 1.16 UltimateLifeformGuardianLaser.startedHolding: on the user's own
        // client the vanilla SoundEvents.field_204323_b (the underwater
        // loop), 4.0 / 1.0, looping while held
        if (spec == UltimateLifeformSpec.GUARDIAN_LASER
                && user instanceof Player player
                && player.isLocalPlayer()
                && phase == ActionPhase.PERFORM) {
            ClientsideSoundsHelper.playLoopingActionSound(
                    SoundEvents.AMBIENT_UNDERWATER_LOOP,
                    user,
                    action,
                    ActionPhase.PERFORM,
                    4.0F,
                    1.0F);
            return;
        }
        // startedHolding ran on the holder's own client alone
        String sound = heldLoopSound(spec);
        if (sound == null
                || user == null
                || phase != ActionPhase.PERFORM
                || !user.level().isClientSide()
                || !(user instanceof Player holder && holder.isLocalPlayer())) {
            return;
        }
        ClientsideSoundsHelper.playLoopingActionSound(
                UltimateLifeformAddon.SOUNDS.get(sound).get(),
                user,
                action,
                ActionPhase.PERFORM,
                1.0F,
                1.0F);
    }

    static double absorptionSoundFactor(LivingEntity user) {
        UltimateLifeformData data = rotp.core.powersystem.playerpower
                .PlayerPower.getPowerData(user,
                        UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                .orElse(null);
        return data != null && absorptionTarget(user, data) != null
                ? 1.0D
                : 0.0D;
    }

    @Nullable
    static String heldLoopSound(UltimateLifeformSpec spec) {
        return switch (spec) {
            case UNLIMITED_POWER -> "stamina_regeneration";
            case ABSOLUTE_IMMORTALITY -> "regeneration";
            default -> null;
        };
    }

    // 1.16 overdrive Instance tick 1 (:151-153): the strike sound went to the
    // user's client and those tracking the user
    // (TrPlayerContinuousActionPacket). 1.16 played it on each client's own
    // player, at full volume wherever that stood; here the shout comes from the
    // user and fades with distance, the user hearing it as before
    private static void playOverdriveStrikeSound(
            LivingEntity user,
            UltimateLifeformSpec spec) {
        if (spec != UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE
                || !(user.level() instanceof ServerLevel level)) {
            return;
        }
        List<ServerPlayer> listeners = new ArrayList<>();
        if (user instanceof ServerPlayer self) {
            listeners.add(self);
        }
        ChunkMap.TrackedEntity tracked =
                level.getChunkSource().chunkMap.entityMap.get(user.getId());
        if (tracked != null) {
            tracked.seenBy.forEach(
                    connection -> listeners.add(connection.getPlayer()));
        }
        for (ServerPlayer listener : listeners) {
            listener.connection.send(new ClientboundSoundEntityPacket(
                    UltimateLifeformAddon.SOUNDS.get("kars_hamon_overdrive"),
                    SoundSource.VOICE,
                    user,
                    1.0F,
                    1.0F,
                    listener.getRandom().nextLong()));
        }
    }

    private static void spawnSandstorm(
            LivingEntity user,
            boolean atmospheric,
            float radius,
            float damage,
            int duration,
            float speed,
            float inaccuracy) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        StandUserSize.Snapshot size = StandUserSize.power(user);
        PillarmanDivineSandstormEntity wave =
                new PillarmanDivineSandstormEntity(
                                level, user, 0.0F)
                        .setAtmospheric(atmospheric)
                        .setRadius(radius * size.moveSizeScale())
                        .setDamage(damage * size.statScale())
                        .setDuration(duration);
        wave.shootFromRotation(user, speed, inaccuracy);
        level.addFreshEntity(wave);
        // 1.16 Small / Divine Sandstorm 0.2, Atmospheric Rift 0.1 with each wave
        level.playSound(
                null,
                user.getX(),
                user.getY(),
                user.getZ(),
                ModSoundEvents.MAGICIANS_RED_FIRE_BLAST.get(),
                SoundSource.AMBIENT,
                atmospheric ? 0.1F : 0.2F,
                1.0F);
    }

    private static void spawnTentacles(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        float[] rotations = xRotYRotOffsets(Math.PI * 2.0D, 10.0D);
        for (int index = 0; index < 8; index++) {
            boolean right = index < 4;
            int row = index % 4;
            double offsetX = (right ? -1.0D : 1.0D)
                    * (row == 0 || row == 3 ? 0.18D : 0.22D);
            double offsetY = -0.4D - row * 0.2D;
            UltimateProjectileEntity tentacle =
                    UltimateLifeformAddon.SQUID_TENTACLE.get()
                            .create(level);
            if (tentacle != null) {
                tentacle.initializeTentacle(
                        user,
                        right,
                        rotations[0],
                        rotations[1],
                        offsetX,
                        offsetY);
                level.addFreshEntity(tentacle);
            }
        }
    }

    private static void spawnHorn(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        PillarmanHornEntity horn = new PillarmanHornEntity(user, level);
        horn.setLifeSpan(40);
        level.addFreshEntity(horn);
    }

    private static void spawnErraticBlazeKing(LivingEntity user) {
        Level level = user.level();
        for (int index = 0; index < 5; index++) {
            float[] rotations = xRotYRotOffsets(
                    (double) index / 5.0D * Math.PI * 2.0D,
                    10.0D);
            PillarmanErraticBlazeKingAbility.addVeinProjectile(
                    level,
                    user,
                    rotations[0],
                    rotations[1],
                    -0.4D,
                    -0.45D,
                    1.0D);
            PillarmanErraticBlazeKingAbility.addVeinProjectile(
                    level,
                    user,
                    rotations[0],
                    rotations[1],
                    0.425D,
                    -0.575D,
                    1.0D);
        }
    }

    private static void spawnGiantCarthwheelPrison(
            LivingEntity user) {
        Level level = user.level();
        for (int index = 0; index < 8; index++) {
            float[] rotations = xRotYRotOffsets(
                    (double) index / 8.0D * Math.PI * 2.0D,
                    2.0D);
            for (float yRot : new float[] {
                    rotations[1],
                    rotations[1] + 180.0F,
                    rotations[1] + 90.0F,
                    rotations[1] - 90.0F
            }) {
                PillarmanErraticBlazeKingAbility.addVeinProjectile(
                        level,
                        user,
                        rotations[0],
                        yRot,
                        0.0D,
                        -0.5D,
                        0.0D);
            }
        }
        user.addEffect(new MobEffectInstance(
                MobEffects.FIRE_RESISTANCE,
                600,
                0,
                false,
                false,
                false));
    }

    private static float[] xRotYRotOffsets(
            double angleXYRad, double z) {
        double xSq = -Math.cos(angleXYRad);
        double ySq = Math.sin(angleXYRad);
        xSq *= xSq;
        ySq *= ySq;
        double zSq = z * z;
        double xRot = Math.acos(Math.sqrt(
                (ySq + zSq) / (xSq + ySq + zSq)));
        double yRot = Math.acos(Math.sqrt(
                (xSq + zSq) / (xSq + ySq + zSq)));
        if (angleXYRad > Math.PI) {
            yRot *= -1.0D;
        }
        if (angleXYRad > Math.PI / 2.0D
                && angleXYRad < Math.PI * 3.0D / 2.0D) {
            xRot *= -1.0D;
        }
        return new float[] {
                (float) Math.toDegrees(xRot),
                (float) Math.toDegrees(yRot)
        };
    }

    private static void selfDetonate(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        DamageSource source = DamageUtil.make(
                level,
                ModDamageTypes.PILLAR_MAN_SELF_DETONATION,
                user,
                user);
        CustomExplosion.explode(
                new UltimateSelfDetonation(level, user, source, 3.0F));
        if (!(user instanceof Player player)
                || !player.getAbilities().instabuild) {
            user.hurt(
                    level.damageSources().explosion(user, user),
                    40.0F);
            user.addEffect(new MobEffectInstance(
                    MobEffects.FIRE_RESISTANCE, 200, 0));
        }
    }

    private static void summonRabbits(
            LivingEntity user, UltimateLifeformData data) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        int spawned = 0;
        for (int index = 0; index < 5; index++) {
            UltimateRabbitEntity rabbit =
                    UltimateLifeformAddon.ULTIMATE_RABBIT.get()
                            .create(level);
            if (rabbit == null) {
                continue;
            }
            // 1.16 KillerRabbitsSummon.perform: a random spot in the
            // user's box
            rabbit.moveTo(
                    user.getRandomX(1.0D),
                    user.getRandomY(),
                    user.getRandomZ(1.0D),
                    user.getYRot(),
                    0.0F);
            rabbit.setSummonedBy(user, 600);
            if (level.addFreshEntity(rabbit)) {
                spawned++;
            }
        }
        // 1.16 added each new summon to the count
        data.setSummonedRabbits(
                data.getSummonedRabbitsCount() + spawned, 600);
    }

    private static void summonPhantoms(
            LivingEntity user, UltimateLifeformData data) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        int spawned = 0;
        for (int index = 0; index < 3; index++) {
            UltimatePhantomEntity phantom =
                    UltimateLifeformAddon.ULTIMATE_PHANTOM.get()
                            .create(level);
            if (phantom == null) {
                continue;
            }
            // 1.16 PhantomSummon.perform: a random spot in the user's box,
            // one block up
            phantom.moveTo(
                    user.getRandomX(1.0D),
                    user.getRandomY() + 1.0D,
                    user.getRandomZ(1.0D),
                    user.getYRot(),
                    0.0F);
            phantom.setSummonedBy(user, 600);
            if (level.addFreshEntity(phantom)) {
                spawned++;
            }
        }
        data.setSummonedPhantoms(
                data.getSummonedPhantomsCount() + spawned, 600);
    }

    private static void spawnScaleProjectile(
            LivingEntity user,
            float damage,
            boolean hamon,
            float speed,
            float inaccuracy,
            float hamonOfArrow,
            float hamonPriceOfArrow) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        UltimateScaleProjectileEntity projectile =
                UltimateLifeformAddon.SCALE_PROJECTILE.get().create(level);
        if (projectile == null) {
            return;
        }
        projectile.initialize(
                user,
                damage,
                hamon,
                speed,
                inaccuracy);
        projectile.setHamonCharge(hamonOfArrow, hamonPriceOfArrow);
        level.addFreshEntity(projectile);
    }

    @Nullable
    private static UltimateProjectileEntity spawnGuardianEndpoint(
            LivingEntity user, UltimateLifeformData data) {
        if (!(user.level() instanceof ServerLevel level)) {
            return null;
        }
        data.clearGuardianEndpoint(user);
        UltimateProjectileEntity endpoint =
                UltimateLifeformAddon.LASER_END.get().create(level);
        if (endpoint == null) {
            return null;
        }
        endpoint.initializeGuardian(user);
        if (!level.addFreshEntity(endpoint)) {
            return null;
        }
        data.setGuardianEndpoint(endpoint);
        return endpoint;
    }

    private static void applyFlash(LivingEntity user) {
        double innerRangeSq = ActionTargetRange.scaledLongRangeSq(user, 25.0D);
        for (LivingEntity target : user.level().getEntitiesOfClass(
                LivingEntity.class,
                user.getBoundingBox().inflate(
                        16.0D * StandUserSize.power(user).rangeScale()),
                target -> target != user
                        && target.isAlive()
                        && target.hasLineOfSight(user)
                        && !(target instanceof StandEntity stand
                                && stand.getUser() == user))) {
            int blindnessTicks = target.distanceToSqr(user) < innerRangeSq
                    ? 200
                    : 80;
            target.addEffect(new MobEffectInstance(
                    MobEffects.BLINDNESS,
                    blindnessTicks,
                    0,
                    true,
                    true,
                    false));
            if (!(target instanceof Player)
                    && !(target instanceof StandEntity)) {
                target.addEffect(new MobEffectInstance(
                        ModStatusEffects.STUN,
                        60,
                        0,
                        true,
                        true,
                        false));
            }
        }
    }

    /*
     * 1.16 PillarmanLightFlash / PillarmanLightFlashDecoy.perform:
     * AJA_STONE_BEAM (range 16: (16 + 16) / 16 = 2.0, 1.0) for everyone and
     * HamonUtil.createHamonSparkParticlesEmitter(user, 2, 0, particle), a
     * silent emitter on every client tracking the user.
     */
    private static void lightFlashBurst(
            LivingEntity user, ParticleOptions particle, float volume) {
        user.level().playSound(
                null,
                user,
                ModSoundEvents.AJA_STONE_BEAM.get(),
                user.getSoundSource(),
                volume,
                1.0F);
        TrHamonParticlesPacket emitter =
                TrHamonParticlesPacket.emitter(user, 2.0F, 0.0F, particle);
        if (emitter != null) {
            TrHamonParticlesPacket.send(user, emitter);
        }
    }

    /*
     * 1.16 UltimateLifeformOverwhelmingDespair.perform: in the 32-block cube
     * everyone but the user's own rabbits, phantoms, tamed animals and Stand
     * is debuffed (teammates too; passive mobs longer and stunned), the
     * user's own summons get Speed II, Strength and Resistance, and everyone
     * hears the awakening.
     */
    private static void applyOverwhelmingDespair(
            LivingEntity user) {
        Vec3 center = user.getBoundingBox().getCenter();
        for (LivingEntity target : user.level().getEntitiesOfClass(
                LivingEntity.class,
                new AABB(center, center).inflate(
                        32.0D * StandUserSize.power(user).rangeScale()),
                target -> target != user && target.isAlive())) {
            boolean ownedSummon = target instanceof UltimateRabbitEntity rabbit
                    && rabbit.getOwner() == user
                    || target instanceof UltimatePhantomEntity phantom
                            && phantom.getOwner() == user;
            if (ownedSummon) {
                target.addEffect(new MobEffectInstance(
                        MobEffects.MOVEMENT_SPEED, 300, 1));
                target.addEffect(new MobEffectInstance(
                        MobEffects.DAMAGE_BOOST, 300, 0));
                target.addEffect(new MobEffectInstance(
                        MobEffects.DAMAGE_RESISTANCE, 300, 0));
                continue;
            }
            if (target instanceof TamableAnimal tamable
                            && tamable.getOwner() == user
                    || target instanceof StandEntity stand
                            && stand.getUser() == user) {
                continue;
            }
            boolean passive = target instanceof AgeableMob
                    && !(target instanceof UltimateRabbitEntity);
            int duration = passive ? 600 : 200;
            target.addEffect(new MobEffectInstance(
                    MobEffects.MOVEMENT_SLOWDOWN, duration, 2));
            target.addEffect(new MobEffectInstance(
                    MobEffects.WEAKNESS, duration, 2));
            target.addEffect(new MobEffectInstance(
                    MobEffects.DIG_SLOWDOWN, duration, 2));
            if (passive) {
                target.addEffect(new MobEffectInstance(
                        ModStatusEffects.STUN, duration, 0));
            }
        }
        user.level().playSound(
                null,
                user,
                ModSoundEvents.PILLAR_MAN_AWAKENING.get(),
                user.getSoundSource(),
                3.0F,
                1.0F);
    }

    private static void teleport(LivingEntity user) {
        ActionTarget target = aimTarget(user);
        if (target.getType() == TargetType.EMPTY) {
            // 1.16 calcBlinkPos: JojoModUtil.rayTrace(user, 24, a living
            // entity but the user's own Stand): the first entity anywhere on
            // the ray, boxes not grown, else the block it met (OUTLINE)
            List<ActionTarget> hits = HitResultUtil.clipMultipleTargets(
                    user, 24.0D,
                    entity -> entity instanceof LivingEntity
                            && !(entity instanceof StandEntity stand
                                    && stand.getUser() == user),
                    0.0D, 0.0D);
            target = hits.isEmpty() ? ActionTarget.EMPTY : hits.get(0);
        }
        Vec3 destination;
        if (target.getType() == TargetType.ENTITY
                && target.getMainEntity() != null) {
            destination = target.getMainEntity().position();
        }
        else if (target.getType() == TargetType.BLOCK) {
            BlockPos blockPos = target.getBlockPos();
            BlockPos destinationBlock = user.level().isEmptyBlock(
                    blockPos.above())
                    ? blockPos.above()
                    : blockPos.relative(target.getFace());
            destination = Vec3.atBottomCenterOf(destinationBlock);
        }
        else {
            Vec3 rayEnd = user.getEyePosition()
                    .add(user.getLookAngle().scale(24.0D));
            BlockPos floorSearch = BlockPos.containing(rayEnd);
            int minimumY = user.level().getMinBuildHeight();
            while (floorSearch.getY() > minimumY
                    && user.level().isEmptyBlock(floorSearch.below())) {
                floorSearch = floorSearch.below();
            }
            destination = new Vec3(
                    rayEnd.x,
                    floorSearch.getY() > minimumY
                            ? floorSearch.getY()
                            : user.getY(),
                    rayEnd.z);
        }
        // 1.16 perform on the user's client: 32 portal particles where the
        // user stood, seen by the user only
        List<Vec3> portal = new java.util.ArrayList<>();
        for (int index = 0; index < 32; index++) {
            portal.add(new Vec3(
                    user.getRandomX(1.0D),
                    user.getRandomY(),
                    user.getRandomZ(1.0D)));
        }
        // and Player.playSound there, before the server moved the user: the
        // user hears the teleport from where it stood
        if (user instanceof Player player) {
            playOwnSound(player, SoundEvents.ENDERMAN_TELEPORT,
                    player.getSoundSource(), 2.0F, 1.0F);
        }
        user.teleportTo(
                destination.x,
                destination.y,
                destination.z);
        if (user instanceof ServerPlayer player) {
            for (Vec3 at : portal) {
                player.serverLevel().sendParticles(
                        player,
                        ParticleTypes.PORTAL,
                        true,
                        at.x,
                        at.y,
                        at.z,
                        0,
                        (user.getRandom().nextDouble() - 0.5D) * 2.0D,
                        -user.getRandom().nextDouble(),
                        (user.getRandom().nextDouble() - 0.5D) * 2.0D,
                        1.0D);
            }
        }
    }

    // 1.16 played these on the user's client at the client's own position; the server only tells that client to
    private static void playOwnSound(
            Player player,
            net.minecraft.sounds.SoundEvent sound,
            SoundSource source,
            float volume,
            float pitch) {
        if (player instanceof ServerPlayer serverPlayer) {
            UltimateUserSoundPayload.send(
                    serverPlayer, sound, source, volume, pitch);
        }
    }

    // 1.16 sounds played on the user's client alone
    private static void playUserOnlySound(
            LivingEntity user, net.minecraft.sounds.SoundEvent sound) {
        if (user instanceof Player player) {
            playOwnSound(player, sound, player.getSoundSource(), 1.0F, 1.0F);
        }
    }

    // 1.16 UltimateLifeformHeavyPunch.Instance tick 5: the mouse target of
    // that tick, a block or a living entity, nothing else
    private static void heavyPunch(
            LivingEntity user, UltimateLifeformData data) {
        ActionTarget target = crosshairTarget(user);
        if (target.getType() == TargetType.BLOCK) {
            BlockPos center = target.getBlockPos();
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        heavyPunchBlock(
                                user, center.offset(x, y, z));
                    }
                }
            }
            user.level().playSound(
                    null,
                    user,
                    ModSoundEvents.HEAVY_PUNCH.get(),
                    user.getSoundSource(),
                    1.5F,
                    1.2F);
        }
        else if (target.getType() == TargetType.ENTITY
                && target.getMainEntity() instanceof LivingEntity living
                && physical(user, living, 12.0F)) {
            user.level().playSound(
                    null,
                    living,
                    ModSoundEvents.PILLAR_MAN_PUNCH.get(),
                    living.getSoundSource(),
                    1.2F,
                    0.8F);
            living.knockback(
                    2.0D,
                    user.getX() - living.getX(),
                    user.getZ() - living.getZ());
            KnockbackCollisionImpact.getHandler(living)
                    .onPunchSetKnockbackImpact(
                            living.getDeltaMovement(), user);
        }
    }

    private static void heavyPunchBlock(
            LivingEntity user, BlockPos blockPos) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        BlockState state = level.getBlockState(blockPos);
        if (state.isAir()
                || !JojoModUtil.canEntityDestroy(
                        level, blockPos, state, user)) {
            return;
        }
        float digDuration = state.getDestroySpeed(level, blockPos);
        boolean dropBlock = JojoModUtil.dropBrokenBlock(user);
        if (user instanceof Player player) {
            float digSpeed = player.getDestroySpeed(state);
            if (digSpeed > 0.0F) {
                digDuration /= digSpeed / 2.0F;
            }
            if (player.getAbilities().instabuild) {
                digDuration = 0.0F;
                dropBlock = false;
            }
            else if (!player.hasCorrectToolForDrops(state)) {
                digDuration *= 1.0F / 3.0F;
            }
        }
        double breakThreshold = 2.5D * Math.sqrt(
                user.getAttributeValue(Attributes.ATTACK_DAMAGE));
        if (digDuration >= 0.0F && digDuration <= breakThreshold) {
            JojoModUtil.destroyBlock(
                    level, blockPos, dropBlock, user);
        }
        else {
            SoundType sound = state.getSoundType(
                    level, blockPos, user);
            level.playSound(
                    null,
                    blockPos,
                    sound.getHitSound(),
                    SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 8.0F,
                    sound.getPitch() * 0.5F);
        }
    }

    /*
     * 1.16 UltimateLifeformBladeBarrage / UltimateLifeformBarrage.holdTick on a
     * block: the dig time (hardness over the full dig speed, x3.33 without the
     * right tool, 0 in creative) within 2.5 * sqrt(attack damage) breaks it.
     * The Blade Barrage rang the block's hit sound when it held; the Ultimate
     * Barrage rang it only after a break.
     */
    private static void barrageBlock(
            LivingEntity user, BlockPos blockPos, boolean blade) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        BlockState state = level.getBlockState(blockPos);
        if (state.isAir()
                || !JojoModUtil.canEntityDestroy(
                        level, blockPos, state, user)) {
            return;
        }
        float digDuration = state.getDestroySpeed(level, blockPos);
        boolean dropBlock = JojoModUtil.dropBrokenBlock(user);
        if (user instanceof Player player) {
            float digSpeed = player.getDestroySpeed(state);
            if (digSpeed > 0.0F) {
                digDuration /= digSpeed;
            }
            if (player.getAbilities().instabuild) {
                digDuration = 0.0F;
                dropBlock = false;
            }
            else if (!player.hasCorrectToolForDrops(state)) {
                digDuration *= 10.0F / 3.0F;
            }
        }
        boolean breaks = digDuration >= 0.0F
                && digDuration <= 2.5D * Math.sqrt(
                        user.getAttributeValue(Attributes.ATTACK_DAMAGE));
        if (breaks) {
            if (blade) {
                JojoModUtil.destroyBlock(level, blockPos, dropBlock, user);
            }
            else {
                level.destroyBlock(blockPos, dropBlock);
            }
        }
        if (breaks != blade) {
            SoundType sound = state.getSoundType(level, blockPos, user);
            level.playSound(
                    null,
                    blockPos,
                    sound.getHitSound(),
                    SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 8.0F,
                    sound.getPitch() * 0.5F);
        }
    }

    private static void sweepBladeDash(
            LivingEntity user, UltimateLifeformData data) {
        AABB hitBox = sweptHitBox(user, 1.5F);
        for (var hit : TargetContacts.partContacts(user.level(), hitBox, user.position(),
                (contact, body) -> body instanceof LivingEntity living && living != user
                        && living.isAlive() && JojoModUtil.canHarm(user, living))) {
            LivingEntity target = (LivingEntity) hit.owner();
            if (!data.markActionHit(target)) {
                continue;
            }
            DamageSource source = physicalDamageSource(user);
            boolean hurt = LimitBreakingHits.hurt(hit.contact(),
                    source,
                    DamageUtil.addArmorPiercing(
                            10.0F * strength(user), 15.0F, target, source));
            // 1.16 UltimateLifeformBladeDash.Instance.playerTick: 60 light
            // sparks at each newly hit target
            if (hurt) {
                knockbackSideways(user, target, 0.75F);
                sparkEffect(target, 60);
            }
        }
    }

    private static AABB sweptHitBox(
            LivingEntity user, float widthMultiplier) {
        float angle = -user.getYRot() * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(
                Math.sin(angle), 0.0D, Math.cos(angle));
        Vec3 center = user.position().add(
                forward.scale(user.getBbWidth() * 0.75F));
        // The body's width and height bring the size along; only the fixed
        // margin needs it.
        return new AABB(center, center)
                .inflate(
                        user.getBbWidth() * widthMultiplier,
                        0.125D * StandUserSize.power(user).reachScale(),
                        user.getBbWidth() * widthMultiplier)
                .expandTowards(
                        0.0D, user.getBbHeight() / 2.0D, 0.0D);
    }

    private static void knockbackSideways(
            LivingEntity user, LivingEntity target, float knockback) {
        Vec3 toTarget = target.position().subtract(user.position());
        boolean left = Mth.wrapDegrees(
                user.yBodyRot - MathUtil.yRotDegFromVec(toTarget)) < 0.0F;
        float angle = (60.0F + user.getRandom().nextFloat() * 30.0F)
                * (left ? 1.0F : -1.0F);
        angle += (float) -Mth.atan2(toTarget.x, toTarget.z)
                * MathUtil.RAD_TO_DEG;
        target.knockback(
                knockback,
                Mth.sin(angle * Mth.DEG_TO_RAD),
                -Mth.cos(angle * Mth.DEG_TO_RAD));
    }

    // 1.16 UltimateLifeformBladeSlash.Instance.punchPerform: the living entity
    // under the crosshair on that tick, 9 light sparks, its heavy hit sound
    // and the impact
    private static boolean bladeSlashHit(
            LivingEntity user,
            float damage,
            double knockback) {
        if (!(crosshairTarget(user).getMainEntity()
                instanceof LivingEntity target)) {
            return false;
        }
        DamageSource source = physicalDamageSource(user);
        boolean hurt = LimitBreakingHits.hurt(target,
                source,
                DamageUtil.addArmorPiercing(
                        damage * strength(user), 15.0F, target, source));
        if (hurt) {
            sparkEffect(target, 9);
            user.level().playSound(
                    null,
                    target,
                    ModSoundEvents.THE_WORLD_PUNCH_HEAVY_ENTITY.get(),
                    target.getSoundSource(),
                    1.2F,
                    0.8F);
            target.knockback(
                    knockback,
                    user.getX() - target.getX(),
                    user.getZ() - target.getZ());
            KnockbackCollisionImpact.getHandler(target)
                    .onPunchSetKnockbackImpact(
                            target.getDeltaMovement(), user);
        }
        return hurt;
    }

    private static boolean physical(
            LivingEntity user,
            Entity target,
            float damage) {
        return LimitBreakingHits.hurt(target, physicalDamageSource(user),
                damage * strength(user));
    }

    private static boolean physicalThroughInvulnerability(
            LivingEntity user,
            LivingEntity target,
            float damage) {
        return DamageUtil.hurtThroughInvulTicks(
                target, physicalDamageSource(user), damage * strength(user));
    }

    // 1.16 PillarmanUtil.sparkEffect: the light-spark emitter of a hit, sent
    // from the server to everyone tracking the entity and to the entity
    private static void sparkEffect(Entity target, int quantity) {
        if (target.level() instanceof ServerLevel) {
            TrPillarmanParticlesPacket.send(target,
                    new TrPillarmanParticlesPacket(target.getId(), quantity));
        }
    }

    private static DamageSource physicalDamageSource(
            LivingEntity user) {
        return user instanceof Player player
                ? user.damageSources().playerAttack(player)
                : user.damageSources().mobAttack(user);
    }

    /*
     * 1.16 UltimateLifeformHamonUltimateOverdrive.Instance tick 5:
     * JojoModUtil.rayTrace(user, 5.0, entity -> true), the first entity
     * anywhere on the 5-block look ray, else the block it met (OUTLINE).
     */
    public static ActionTarget ultimateOverdriveTarget(LivingEntity user) {
        List<ActionTarget> hits = HitResultUtil.clipMultipleTargets(
                user, 5.0D * StandUserSize.power(user).reachScale(),
                entity -> true, 0.0D, 0.0D);
        return hits.isEmpty() ? ActionTarget.EMPTY : hits.get(0);
    }

    /*
     * 1.16 Instance.blockDestroy, called for the aimed block and then for the
     * 3x3x3 cube around it (the aimed block twice): 7 light sparks at every
     * position, the heavy punch dig rule for a block in it.
     */
    private static void ultimateOverdriveBlocks(
            LivingEntity user, BlockPos center) {
        if (!(user.level() instanceof ServerLevel level)
                || !JojoModUtil.breakingBlocksEnabled(level)) {
            return;
        }
        ultimateOverdriveBlock(level, user, center);
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    ultimateOverdriveBlock(level, user, center.offset(x, y, z));
                }
            }
        }
    }

    private static void ultimateOverdriveBlock(
            ServerLevel level, LivingEntity user, BlockPos pos) {
        Vec3 at = Vec3.atCenterOf(pos);
        level.sendParticles(ModParticles.LIGHT_SPARK.get(),
                at.x, at.y, at.z, 7, 0.0D, 0.0D, 0.0D, 0.0722D);
        heavyPunchBlock(user, pos);
    }

    /*
     * The 1.16 client side of the moves, run on the client copy of the
     * action: the barrage's hands, and the Hamon spark loop at the entity the
     * Ultimate Hamon Overdrive's tick-5 ray meets.
     */
    public static void tickClient(
            EntityActionInstance action,
            LivingEntity user,
            UltimateLifeformSpec spec) {
        if (!user.level().isClientSide()) {
            return;
        }
        UltimatePillarAuraClient.tick(action, user, spec);
        if (action.getPhase() != ActionPhase.PERFORM) {
            return;
        }
        switch (spec) {
            case ULTIMATE_BARRAGE ->
                    swingBarrageHands(user, (int) action.getPhaseTick() + 1);
            case ULTIMATE_HAMON_OVERDRIVE -> {
                if ((int) action.getPhaseTick() == 5
                        && ultimateOverdriveTarget(user).getMainEntity()
                                instanceof LivingEntity target) {
                    HamonSparksLoopSound.playSparkSound(target,
                            target.getBoundingBox().getCenter(), 1.0F, true);
                }
            }
            default -> {
            }
        }
    }

    /*
     * 1.16 UltimateLifeformBarrage.onHoldTickClientEffect, on every client
     * holding the barrage: every 2nd held tick
     * a fresh swing, the off hand at 2, the main hand at 4 and so on.
     */
    public static void swingBarrageHands(LivingEntity user, int ticksHeld) {
        if (ticksHeld % 2 == 0) {
            user.swinging = false;
            user.swing(ticksHeld % 4 == 0
                    ? InteractionHand.MAIN_HAND
                    : InteractionHand.OFF_HAND);
        }
    }

    private static List<LivingEntity> enemies(
            LivingEntity user, double radius) {
        return user.level().getEntitiesOfClass(
                LivingEntity.class,
                user.getBoundingBox().inflate(radius),
                target -> target != user
                        && target.isAlive()
                        && !user.isAlliedTo(target));
    }

    public static boolean canStartWallClimbing(
            LivingEntity user, ActionTarget target) {
        if (target == null
                || target.getType() != TargetType.BLOCK
                || target.getFace() == null
                || target.getFace().getAxis() == Direction.Axis.Y) {
            return false;
        }
        Vec3 grip = Vec3.atLowerCornerOf(
                target.getFace().getOpposite().getNormal()).scale(0.5D);
        Vec3 collided = HamonWallClimbingHelper.collide(
                user, user.getBoundingBox(), grip, true);
        return collided.subtract(grip).lengthSqr() >= 1.0E-7D;
    }

    // the vanilla crosshair target (1.16 InputHandler.pickMouseTarget) with no
    // longer ray behind it
    public static ActionTarget crosshairTarget(LivingEntity user) {
        return aimTarget(user);
    }

    // Only the 1.16 barrage that called Player.attack on the raw entity can recover a part from a
    // missing client ID. The ordinary aim stays empty for every other move, including Blade Barrage.
    private static ActionTarget barrageTarget(LivingEntity user) {
        var aim = user instanceof Player ? LivingComponentAction.getAim(user) : null;
        if (aim != null && aim.isClientEntityMissing()) {
            return aim.standAttackTarget(user);
        }
        return crosshairTarget(user);
    }

    // 1.16 read the client's mouse target on either side; the core's helper
    // gives the user's own client (the HUD, its check of a press) the aim it
    // sends, which its copy of the user never gets back, and the server the
    // aim that client sent
    private static ActionTarget aimTarget(LivingEntity user) {
        return LivingComponentAction.getAimTarget(user);
    }

    public static ActionTarget currentTarget(
            LivingEntity user, double range) {
        ActionTarget target = aimTarget(user);
        return target.getType() != TargetType.EMPTY
                ? target
                : ActionTarget.fromVanilla(rayTraceTarget(user, range));
    }

    /*
     * 1.16 PowerBaseImpl.checkTarget for UltimateLifeformAbsorbtion
     * (TargetRequirement.ENTITY): the entity under the crosshair, within 2
     * blocks (1 without a line of sight) at the natural size, and living
     * unless the user is in stone form.
     */
    @Nullable
    public static Entity absorptionTarget(
            LivingEntity user, UltimateLifeformData data) {
        Entity entity = absorptionAimEntity(user);
        if (entity == null
                || !ActionTargetRange.isEntityWithinRange(
                        user, entity, absorptionRangeSq(user))
                || !(entity instanceof LivingEntity living
                                && living.isAlive()
                        || data.isStoneForm())) {
            return null;
        }
        return entity;
    }

    public static double absorptionRangeSq(LivingEntity user) {
        return ActionTargetRange.scaledRangeSq(user, ABSORPTION_RANGE_SQ);
    }

    // the mouse target only (1.16 vanilla pick, no pick margin): a mob beside
    // an empty crosshair is no target
    @Nullable
    public static Entity absorptionAimEntity(LivingEntity user) {
        return entityTarget(user, crosshairTarget(user));
    }

    // only for the port's kept target_too_far refusal (owner Wave 25 Q2): an
    // entity farther along the look than the pick reaches
    @Nullable
    public static Entity absorptionLookEntity(LivingEntity user) {
        return entityTarget(user, currentTarget(user, 8.0D));
    }

    @Nullable
    private static Entity entityTarget(
            LivingEntity user, ActionTarget target) {
        Entity entity = target.getType() == TargetType.ENTITY
                ? target.getMainEntity()
                : null;
        return entity != user ? entity : null;
    }

    private static HitResult rayTraceTarget(
            LivingEntity user, double range) {
        Vec3 start = user.getEyePosition();
        Vec3 end = start.add(user.getLookAngle().normalize().scale(range));
        BlockHitResult blockHit = user.level().clip(new ClipContext(
                start,
                end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                user));
        Vec3 clipEnd = blockHit.getType() == HitResult.Type.MISS
                ? end
                : blockHit.getLocation();
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                user.level(),
                user,
                start,
                clipEnd,
                user.getBoundingBox()
                        .expandTowards(clipEnd.subtract(start))
                        .inflate(1.0D),
                entity -> entity != user
                        && entity instanceof LivingEntity living
                        && living.isAlive());
        return entityHit != null ? entityHit : blockHit;
    }

    private static void playAbilitySound(
            LivingEntity user,
            UltimateLifeformSpec spec) {
        if (spec == UltimateLifeformSpec.HEAVY_PUNCH) {
            return;
        }
        // 1.16 UltimateLifeformEnderTeleport.perform: Player.playSound on the
        // user's client, heard by the user alone (played by teleport)
        if (spec == UltimateLifeformSpec.ENDERMAN_TELEPORT) {
            return;
        }
        // 1.16 played these with playLocalSound on the user's client: only the
        // user heard them (MASTER, volume 1, pitch 1)
        String userSound = switch (spec) {
            case SCALE_SPLIT_SHOT -> "ultimate_lifeform_scale_shot";
            case ARMOR_PROTECTION -> "ultimate_lifeform_armor";
            case ARMOR_FIRE_PROTECTION -> "ultimate_lifeform_fire_armor";
            default -> null;
        };
        if (userSound != null) {
            playUserOnlySound(user,
                    UltimateLifeformAddon.SOUNDS.get(userSound).get());
            return;
        }
        // 1.16 had no start sound for the barrages, and the Scale Shot played
        // one with each scale
        String sound = switch (spec) {
            case BUNNY_SUMMON,
                    PHANTOM_SUMMON ->
                    "ultimate_lifeform_summon";
            // Kars' lines are 1.16 shouts, said by UltimateLifeformAbility
            default -> null;
        };
        if (sound == null) {
            return;
        }
        // 1.16 summon perform: playLocalSound(SUMMON, MASTER, 1.0, 1.0) at the
        // user on every client that ran the fired hold, the user's included
        user.level().playSound(
                null,
                user.getX(),
                user.getY(),
                user.getZ(),
                UltimateLifeformAddon.SOUNDS.get(sound).get(),
                user.getSoundSource(),
                1.0F,
                1.0F);
    }
}
