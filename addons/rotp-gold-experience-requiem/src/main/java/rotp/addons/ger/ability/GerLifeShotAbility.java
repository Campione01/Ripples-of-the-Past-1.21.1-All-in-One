package rotp.addons.ger.ability;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceBirthOrders;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

import rotp.addons.ger.GerSpecials;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.damage.GerDamageTypes;
import rotp.addons.ger.damage.GerUnavoidableDamage;
import rotp.addons.ger.entity.GerBeamEntity;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.state.GerStandProof;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class GerLifeShotAbility extends StandEntityAbility {
    public static final double LEGACY_RANGE = 150.0D;
    public static final int LEGACY_MAX_HITS = 8;
    public static final int LEGACY_COOLDOWN_TICKS = 100;
    public static final float LEGACY_STAMINA_COST = 100.0F;
    public static final int VISUAL_LIFETIME_TICKS = 16;
    public static final float MULTI_SPREAD_DEGREES = 5.0F;
    private static final double BORDER_MARGIN_BLOCKS = 0.01D;

    private final int shotCount;

    public GerLifeShotAbility(
            AbilityType<?> abilityType,
            AbilityId abilityId,
            int shotCount) {
        super(abilityType, abilityId, LifeShotAction::new);
        this.shotCount = Math.max(1, shotCount);
        if (this.shotCount > 1) {
            setDefaultPhaseLength(ActionPhase.BUTTON_CHARGE, 20);
        }
        // The beam leaves on the first tick, the arm stays up for the rest.
        setDefaultPhaseLength(ActionPhase.PERFORM, 10);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 5);
        partsRequired(StandPart.ARMS);
        cooldown(LEGACY_COOLDOWN_TICKS);
    }

    int shotCount() {
        return shotCount;
    }

    // 1.16 ger_life_shot_multi, holdToFire(20, true), set the cooldown when
    // the held shot fired, so a cancelled hold leaves none.
    @Override
    public boolean shouldSetCooldownOnKeyPress(
            InputMethod inputMethod) {
        return shotCount <= 1;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(
            EntityActionInstance action) {
        return GerActionAnimations.resolve(
                getAbilityId(), super.getEntityAnim(action));
    }

    @Override
    public ConditionCheck checkSpecificConditions(
            Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        if (!base.isPositive()) {
            return base;
        }
        LivingEntity user = context != null ? context.getUser() : null;
        StandPower power = user != null ? StandPower.get(user) : null;
        if (user == null || power == null) {
            return ConditionCheck.NEGATIVE;
        }
        return checkShotInputs(user);
    }

    // 1.16 tickHeldAction and stopHeldAction(true) re-ran checkConditions:
    // a charge that loses its offhand material stops with the message.
    // The cooldown stays a press/fire check, as in 1.16.
    @Override
    protected ConditionCheck checkHeldSpecificConditions(
            EntityActionInstance action, Power<?> context) {
        ConditionCheck base =
                super.checkHeldSpecificConditions(action, context);
        if (!base.isPositive()) {
            return base;
        }
        LivingEntity user = context != null ? context.getUser() : null;
        if (user == null) {
            return ConditionCheck.NEGATIVE;
        }
        return checkShotInputs(user);
    }

    // What the shot needs when pressed, while charging, on release and as it
    // is fired. The 1.16 add-on asked for no stamina before 1.2.3: a short bar
    // was emptied and nothing shot.
    private ConditionCheck checkShotInputs(LivingEntity user) {
        if (GoldExperienceRequiemAddon.activeStand(user) == null) {
            return ConditionCheck.NEGATIVE;
        }
        ItemStack offhand = user.getOffhandItem();
        // In creative nothing is used up, so one will do for every shot (the add-on's 1.2.3).
        int needed = user instanceof Player player && player.getAbilities().instabuild ? 1 : shotCount;
        if (offhand.isEmpty() || offhand.getCount() < needed || GerStandProof.keepsStack(offhand)) {
            return ConditionCheck.createNegative(
                    "life_shot_material");
        }
        // Weighed as it is paid: aging makes this skill dearer, which StandAbilityStamina.check cannot know.
        StandPower power = StandPower.get(user);
        float cost = power.getStaminaCostShare(
                StandStaminaCostFactors.apply(this, power, LEGACY_STAMINA_COST, false));
        return power.isStaminaInfinite() || power.getStamina() >= cost
                || ResolveModeEffect.getResolveEffectLvl(user) >= 0
                ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("not_enough_stamina");
    }

    public static final class LifeShotAction
            extends EntityActionInstance {
        public LifeShotAction(EntityActionType ability) {
            super(ability);
        }

        private boolean isHeldMultiShot() {
            return ability instanceof GerLifeShotAbility config
                    && config.shotCount() > 1;
        }

        // 1.16 holdToFire(20, true): a full charge waits until the key
        // is let go and fires then; letting go earlier cancels it.
        @Override
        protected boolean shouldHoldPhaseAtEnd() {
            return isHeldMultiShot()
                    && getPhase() == ActionPhase.BUTTON_CHARGE;
        }

        @Override
        public void onButtonStopHold() {
            if (isHeldMultiShot()
                    && getPhase() == ActionPhase.BUTTON_CHARGE) {
                // 1.16 stopHeldAction(true) checked the requirements once
                // more before the released charge fired.
                if (getPhaseTick() >= getCurPhaseLength()
                        && ability instanceof GerLifeShotAbility config
                        && config.canFireReleasedHold(this)) {
                    setPhaseStart(ActionPhase.WINDUP);
                }
                else {
                    forceStop();
                }
                syncPhaseChanges();
            }
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel serverLevel)
                    || !(getPowerUser()
                            instanceof ServerPlayer owner)
                    || !(getPerformer()
                            instanceof GerStandEntity stand)
                    || GoldExperienceRequiemAddon.activeStand(owner)
                            != stand
                    || !(ability instanceof GerLifeShotAbility config)) {
                return;
            }
            StandPower power = StandPower.get(owner);
            // The material or the stamina can be gone since the press.
            ConditionCheck shotInputs = config.checkShotInputs(owner);
            if (!shotInputs.isPositive()) {
                refuse(config, power, owner, shotInputs);
                return;
            }
            // As in 1.16: with no lifeform chosen, or none that can be made now,
            // the beam still hurts. The item of one that cannot be made lies at its end.
            EntitySubtype<?> kind = GoldExperienceLifeformState.get(owner)
                    .selectedLifeformSubtype(serverLevel).orElse(null);
            if (!StandAbilityStamina.consumeOrMessage(
                    ability,
                    power,
                    owner,
                    LEGACY_STAMINA_COST)) {
                return;
            }
            int shots = config.shotCount();
            if (shots > 1) {
                config.setCooldownOnUse(power);
            }
            ItemStack material = owner.getOffhandItem();
            ItemStack sourceItem = material.copy();
            sourceItem.setCount(1);
            if (!owner.getAbilities().instabuild) {
                material.shrink(shots);
            }

            StandUtil.playStandEntitySound(
                    stand,
                    GoldExperienceRequiemAddon.LIFE_SHOT_SOUND,
                    1.0F,
                    1.0F);
            ConditionCheck lifeless = ConditionCheck.POSITIVE;
            for (int index = 0; index < shots; index++) {
                Vec3 direction = ActionTargetRange.standLooker(stand, owner).getLookAngle().normalize();
                if (shots > 1) {
                    direction = applyRandomRotation(
                            direction,
                            serverLevel.getRandom());
                }
                ConditionCheck life = fire(serverLevel,
                        owner,
                        stand,
                        direction,
                        kind,
                        sourceItem.copy());
                if (lifeless.isPositive()) {
                    lifeless = life;
                }
            }
            if (!lifeless.isPositive()) {
                ConditionCheck.sendActionFailedMessage(config, lifeless, owner);
            }
        }

        // Nothing is shot, so the cooldown a single shot's press has set goes too.
        private static void refuse(
                GerLifeShotAbility config,
                StandPower power,
                ServerPlayer owner,
                ConditionCheck why) {
            ConditionCheck.sendActionFailedMessage(config, why, owner);
            if (config.shotCount() <= 1) {
                power.restoreAbilityCooldown(config.name(), 0);
            }
        }

        /** @return why the chosen lifeform does not come of it, positive if it does or none is chosen */
        private ConditionCheck fire(
                ServerLevel level,
                ServerPlayer owner,
                GerStandEntity stand,
                Vec3 direction,
                @Nullable EntitySubtype<?> kind,
                ItemStack sourceItem) {
            Vec3 start = stand.getEyePosition();
            Vec3 aimStart = ActionTargetRange.standLooker(stand, owner).getEyePosition();
            Vec3 rawEnd = withinFinishedLand(level, aimStart, aimStart.add(
                    direction.scale(LEGACY_RANGE
                            * StandUserSize.of(stand).rangeScale())));
            Vec3 end = traceToBlockAllowingTranslucent(
                    level,
                    owner,
                    aimStart,
                    rawEnd);

            List<BeamHit> hits = new ArrayList<>();
            AABB search = new AABB(start, end).inflate(1.0D);
            for (Entity entity : TargetContacts.candidates(level, stand, search, Entity::isPickable)) {
                if (!(TargetContacts.owner(entity) instanceof LivingEntity living)
                        || living == owner || !living.isAlive()) {
                    continue;
                }
                Vec3 delta = end.subtract(start);
                double lengthSqr = delta.lengthSqr();
                double projection = projectionT(
                        start,
                        delta,
                        lengthSqr,
                        entity.getBoundingBox().getCenter());
                if (projection < 0.0D || projection > 1.0D) {
                    continue;
                }
                Vec3 closest = start.add(delta.scale(projection));
                if (distanceToAabbSqr(
                        entity.getBoundingBox(),
                        closest) <= 0.5625D) {
                    hits.add(new BeamHit(entity, living, projection));
                }
            }
            hits.sort(Comparator.comparingDouble(BeamHit::distanceSqr));
            // Only the first intersection with each body counts toward the beam limit.
            var seen = new HashSet<LivingEntity>();
            hits.removeIf(hit -> !seen.add(hit.target()));
            int maxHits = GerSpecials.LIFE_SHOT_TARGETS.getInt(StandPower.get(owner));
            if (hits.size() > maxHits) {
                end = getEntityBeamEnd(
                        hits.get(maxHits - 1).contact(),
                        start,
                        end);
            }

            LivingEntity primary = null;
            int hitCount = 0;
            for (BeamHit hit : hits) {
                if (hitCount++ >= maxHits) {
                    break;
                }
                if (primary == null) {
                    primary = hit.target();
                }
                // 1.16 LifeShot.onHit hurt with
                // DamageSource.indirectMagic(stand, user), so armour, the
                // Stand damage multiplier and Stand-only rules never applied.
                // Requiem's type keeps those rules and cannot be avoided.
                GerUnavoidableDamage.deal(
                        hit.contact(),
                        GerDamageTypes.source(
                                level,
                                GerDamageTypes.REQUIEM_LIFE_SHOT,
                                stand,
                                owner),
                        (float) stand.getAttackDamage());
            }

            ConditionCheck life = ConditionCheck.POSITIVE;
            if (kind != null) {
                Vec3 place = end.subtract(direction.scale(0.5D));
                life = giveLife(level, owner, kind, sourceItem, place, primary);
                if (!life.isPositive() && !owner.getAbilities().instabuild) {
                    ItemEntity left = new ItemEntity(level, place.x, place.y, place.z, sourceItem);
                    left.setDeltaMovement(Vec3.ZERO);
                    level.addFreshEntity(left);
                }
            }
            level.addFreshEntity(new GerBeamEntity(
                    owner,
                    start,
                    end,
                    VISUAL_LIFETIME_TICKS));
            return life;
        }

        /**
         * As Create Lifeform does it, and as 1.16 did: the item lies at the beam's end and takes shape there.
         *
         * @return Create Lifeform's own refusal if it cannot; then the item has not been taken
         */
        private static ConditionCheck giveLife(
                ServerLevel level,
                ServerPlayer owner,
                EntitySubtype<?> kind,
                ItemStack sourceItem,
                Vec3 place,
                @Nullable LivingEntity primary) {
            StandPower power = StandPower.get(owner);
            // The core checks the current budget after the hits and each preceding beam.
            ConditionCheck creatable = GoldExperienceLifeforms.creatable(kind, level, power);
            if (!creatable.isPositive()) {
                return creatable;
            }
            Entity lifeform = GoldExperienceLifeforms.createEntity(kind, level, owner);
            GETransformationEntity forming = lifeform != null
                    ? ModEntityTypes.GE_LIFEFORM_TRANSFORMATION.get().create(level) : null;
            if (forming == null) {
                return ConditionCheck.createNegative("ge_lifeform_spawn");
            }
            List<BirthOrder> birthOrders = GoldExperienceBirthOrders.presetOf(owner);
            int points = LifeformPoints.of(kind, level);
            float yaw = ActionTargetRange.standLooker(owner).getYRot();
            forming.moveTo(place.x, place.y, place.z, yaw, 0.0F);
            lifeform.moveTo(place.x, place.y, place.z, yaw, 0.0F);
            if (lifeform instanceof LivingEntity living) {
                living.setYHeadRot(living.getYRot());
            }
            forming.withSourceItem(sourceItem)
                    .withTransformationTarget(lifeform)
                    .withDuration(GoldExperienceCreateLifeformAbility.getTicksToCreate(owner, power, lifeform))
                    .withDormantTicks(GoldExperienceBirthOrders.delayTicks(birthOrders, power));
            if (primary != null && primary.isAlive()) {
                forming.withFollowTarget(
                        primary.getUUID(),
                        GETransformationEntity.FollowTargetMode.AGGRO_TRACK,
                        owner);
            }
            if (!level.addFreshEntity(forming)) {
                lifeform.discard();
                return ConditionCheck.createNegative("ge_lifeform_spawn");
            }
            GECreatedLifeformEffect effect =
                    ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(level);
            effect.setSourceItem(sourceItem);
            effect.setLifeformPoints(kind.getId().toString(), points);
            effect.setFollowTarget(
                    forming.getFollowTarget(), forming.getFollowTargetMode());
            effect.setBirthOrders(birthOrders);
            effect.withTarget(forming);
            power.userStandEffects.addEffect(effect);
            GoldExperienceLifeformState.onBudgetMayHaveChanged(owner);
            return ConditionCheck.POSITIVE;
        }

        /**
         * The end of the way, or the last of it before the first chunk that is not there yet: a look at its blocks would stop
         * the server until they are made.
         */
        private static Vec3 withinFinishedLand(ServerLevel level, Vec3 start, Vec3 end) {
            int chunkX = SectionPos.posToSectionCoord(start.x);
            int chunkZ = SectionPos.posToSectionCoord(start.z);
            double alongX = end.x - start.x;
            double alongZ = end.z - start.z;
            // as shares of the way: where it enters the next chunk to this side, and how far it is from there to the one after
            double nextX = shareToTheBorder(start.x, alongX, chunkX);
            double nextZ = shareToTheBorder(start.z, alongZ, chunkZ);
            double entered = 0.0D;
            while (entered < 1.0D) {
                if (!FinishedChunks.isReady(level, chunkX, chunkZ)) {
                    double before = Math.max(0.0D, entered - BORDER_MARGIN_BLOCKS / start.distanceTo(end));
                    return start.lerp(end, before);
                }
                if (nextX < nextZ) {
                    entered = nextX;
                    chunkX += alongX > 0.0D ? 1 : -1;
                    nextX += LevelChunkSection.SECTION_WIDTH / Math.abs(alongX);
                }
                else {
                    entered = nextZ;
                    chunkZ += alongZ > 0.0D ? 1 : -1;
                    nextZ += LevelChunkSection.SECTION_WIDTH / Math.abs(alongZ);
                }
            }
            return end;
        }

        private static double shareToTheBorder(double from, double along, int chunk) {
            return along == 0.0D ? Double.POSITIVE_INFINITY
                    : (SectionPos.sectionToBlockCoord(along > 0.0D ? chunk + 1 : chunk) - from) / along;
        }

        private static Vec3 traceToBlockAllowingTranslucent(
                ServerLevel level,
                Entity shooter,
                Vec3 start,
                Vec3 maxEnd) {
            Vec3 delta = maxEnd.subtract(start);
            if (delta.lengthSqr() < 1.0E-6D) {
                return maxEnd;
            }
            Vec3 direction = delta.normalize();
            Vec3 currentStart = start;
            for (int index = 0; index < 64; index++) {
                BlockHitResult hit = level.clip(new ClipContext(
                        currentStart,
                        maxEnd,
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,
                        shooter));
                if (hit.getType() == HitResult.Type.MISS) {
                    return maxEnd;
                }
                BlockPos pos = hit.getBlockPos();
                BlockState state = level.getBlockState(pos);
                if (!state.isAir()
                        && state.isSolidRender(level, pos)) {
                    return hit.getLocation();
                }
                currentStart = hit.getLocation().add(
                        direction.scale(0.01D));
            }
            return maxEnd;
        }

        private static double projectionT(
                Vec3 start,
                Vec3 delta,
                double lengthSqr,
                Vec3 point) {
            return lengthSqr < 1.0E-6D
                    ? 0.0D
                    : point.subtract(start).dot(delta) / lengthSqr;
        }

        private static Vec3 getEntityBeamEnd(
                Entity entity,
                Vec3 start,
                Vec3 end) {
            Vec3 delta = end.subtract(start);
            double lengthSqr = delta.lengthSqr();
            if (lengthSqr < 1.0E-6D) {
                return entity.getBoundingBox().getCenter();
            }
            double projection = projectionT(
                    start,
                    delta,
                    lengthSqr,
                    entity.getBoundingBox().getCenter());
            return start.add(delta.scale(
                    Math.max(0.0D, Math.min(1.0D, projection))));
        }

        private static double distanceToAabbSqr(
                AABB box,
                Vec3 point) {
            double dx = point.x < box.minX
                    ? box.minX - point.x
                    : point.x > box.maxX
                            ? point.x - box.maxX
                            : 0.0D;
            double dy = point.y < box.minY
                    ? box.minY - point.y
                    : point.y > box.maxY
                            ? point.y - box.maxY
                            : 0.0D;
            double dz = point.z < box.minZ
                    ? box.minZ - point.z
                    : point.z > box.maxZ
                            ? point.z - box.maxZ
                            : 0.0D;
            return dx * dx + dy * dy + dz * dz;
        }

        private static Vec3 applyRandomRotation(
                Vec3 vector,
                RandomSource random) {
            double x = randomAngle(random);
            double y = randomAngle(random);
            double z = randomAngle(random);
            Vec3 rotated = rotateAroundX(vector, x);
            rotated = rotateAroundY(rotated, y);
            rotated = rotateAroundZ(rotated, z);
            return rotated.lengthSqr() < 1.0E-6D
                    ? vector
                    : rotated.normalize();
        }

        private static double randomAngle(RandomSource random) {
            return Math.toRadians(
                    -MULTI_SPREAD_DEGREES
                            + random.nextDouble()
                                    * MULTI_SPREAD_DEGREES
                                    * 2.0D);
        }

        private static Vec3 rotateAroundX(
                Vec3 vector,
                double radians) {
            double cos = Math.cos(radians);
            double sin = Math.sin(radians);
            return new Vec3(
                    vector.x,
                    vector.y * cos - vector.z * sin,
                    vector.y * sin + vector.z * cos);
        }

        private static Vec3 rotateAroundY(
                Vec3 vector,
                double radians) {
            double cos = Math.cos(radians);
            double sin = Math.sin(radians);
            return new Vec3(
                    vector.x * cos - vector.z * sin,
                    vector.y,
                    vector.x * sin + vector.z * cos);
        }

        private static Vec3 rotateAroundZ(
                Vec3 vector,
                double radians) {
            double cos = Math.cos(radians);
            double sin = Math.sin(radians);
            return new Vec3(
                    vector.x * cos - vector.y * sin,
                    vector.x * sin + vector.y * cos,
                    vector.z);
        }
    }

    private record BeamHit(
            Entity contact, LivingEntity target, double distanceSqr) {}
}
