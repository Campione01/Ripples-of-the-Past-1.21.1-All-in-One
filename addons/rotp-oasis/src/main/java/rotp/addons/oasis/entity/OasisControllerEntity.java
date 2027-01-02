package rotp.addons.oasis.entity;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.Melting;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.OasisSuit;
import rotp.addons.oasis.ability.DomainAbility;
import rotp.addons.oasis.ability.ListenAbility;
import rotp.addons.oasis.ability.OasisBarrageAbility;
import rotp.addons.oasis.ability.OasisPunchAbility;
import rotp.addons.oasis.building.SunkenBuildings;
import rotp.addons.oasis.ground.Domain;
import rotp.addons.oasis.ground.DomainView;
import rotp.addons.oasis.ground.GroundHearing;
import rotp.addons.oasis.ground.HardLand;
import rotp.addons.oasis.ground.SoftGround;
import rotp.addons.oasis.ground.Sunken;
import rotp.addons.oasis.ground.SunkenBodies;
import rotp.addons.oasis.melt.MeltSteps;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Oasis as the core knows it: never seen, always at its wearer's place, keeper of what is switched on. The suit is drawn on the wearer. */
public final class OasisControllerEntity extends StandEntity {
    /** The game time at which the ground round the wearer went soft, {@link #HARD} while it is not. */
    private static final EntityDataAccessor<Long> SOFT_SINCE =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> ELBOW =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.BOOLEAN);
    /** Whether his finisher has somebody under the ground and does not beat them where they stand. */
    private static final EntityDataAccessor<Boolean> DRAGS_UNDER =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.BOOLEAN);
    /** The last ground shock, for whoever comes to see it while its ground is still soft. */
    private static final EntityDataAccessor<Long> SHOCKED_SINCE =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<BlockPos> SHOCKED_AT =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.BLOCK_POS);
    /** The land in each of the two that stays hard, so that nobody is shown waves there. */
    private static final EntityDataAccessor<CompoundTag> HARD_LAND =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> SHOCKED_HARD_LAND =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> DOMAIN =
            SynchedEntityData.defineId(OasisControllerEntity.class, EntityDataSerializers.COMPOUND_TAG);
    public static final long HARD = -1;
    /** What the core reads as a block no blow of this Stand breaks. */
    private static final float UNBREAKABLE = -1;
    /** Less than half a block between two sounds is no swimming. */
    private static final double SWUM_SQR = 0.25;
    /** Below this the core counts the stamina as spent. */
    private static final float SPENT_STAMINA = 2;
    /** So often he looks whether blocks he has laid have come into his world. */
    private static final int LAID_BLOCKS_EVERY_TICKS = 10;

    @Nullable private LivingEntity wearing;
    @Nullable private HardLand toldLand;
    private int toldChanges;
    private int offGroundTicks;
    private long deafUntil;
    private Vec3 soundedAt = Vec3.ZERO;
    @Nullable private Domain openDomain;
    private int domainTicksLeft;
    private long domainSince;
    private int toldDomainChanges;

    public OasisControllerEntity(EntityType<? extends OasisControllerEntity> type, Level level) {
        super(type, level);
        stayUnseen();
    }

    private void stayUnseen() {
        noPhysics = true;
        setNoGravity(true);
        setInvisible(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SOFT_SINCE, HARD);
        builder.define(ELBOW, false);
        builder.define(DRAGS_UNDER, false);
        builder.define(SHOCKED_SINCE, HARD);
        builder.define(SHOCKED_AT, BlockPos.ZERO);
        builder.define(HARD_LAND, new CompoundTag());
        builder.define(SHOCKED_HARD_LAND, new CompoundTag());
        builder.define(DOMAIN, new CompoundTag());
    }

    public boolean isGroundSoft() {
        return entityData.get(SOFT_SINCE) != HARD;
    }

    /** @return the game time, or {@link #HARD} */
    public long groundSoftSince() {
        return entityData.get(SOFT_SINCE);
    }

    /** Server: said anew each time the finisher goes off. */
    public void setDragsUnder(boolean under) {
        entityData.set(DRAGS_UNDER, under);
    }

    public boolean dragsUnder() {
        return entityData.get(DRAGS_UNDER);
    }

    /** Server: his fist has gone into the ground here. */
    public void shocked(BlockPos at, HardLand land) {
        entityData.set(SHOCKED_AT, at);
        entityData.set(SHOCKED_HARD_LAND, land.save());
        entityData.set(SHOCKED_SINCE, level().getGameTime());
    }

    /** @return the game time of the last ground shock, or {@link #HARD} */
    public long shockedSince() {
        return entityData.get(SHOCKED_SINCE);
    }

    public BlockPos shockedAt() {
        return entityData.get(SHOCKED_AT);
    }

    /** The land round the wearer that stays hard while his ground is soft. On both sides, read anew at each call. */
    public HardLand hardLand() {
        return HardLand.load(entityData.get(HARD_LAND));
    }

    /** The land the last ground shock left hard. On both sides, read anew at each call. */
    public HardLand shockedHardLand() {
        return HardLand.load(entityData.get(SHOCKED_HARD_LAND));
    }

    /** The domain he has open, on both sides, read anew at each call; null for none. */
    @Nullable
    public DomainView domain() {
        return DomainView.load(entityData.get(DOMAIN));
    }

    /** Whether he has one open, on both sides. */
    public boolean hasDomain() {
        return !entityData.get(DOMAIN).isEmpty();
    }

    /**
     * Server: opens a domain where the wearer stands, for as long as the server's settings say.
     *
     * @return false if he has one already or stands on nothing that softens; then nothing happens
     */
    public boolean openDomain() {
        LivingEntity user = getUser();
        BlockPos middle = level().isClientSide() || user == null || openDomain != null ? null : Domain.middleUnder(user);
        if (middle == null) {
            return false;
        }
        openDomain = SunkenBodies.softenSquare(this, user, middle, open -> open == openDomain);
        domainTicksLeft = OasisConfig.domainTicks();
        domainSince = level().getGameTime();
        tellDomain();
        level().playSound(null, middle, OasisAddon.DOMAIN.get(), getSoundSource(), 1, 1);
        SunkenBuildings.begin(openDomain);
        return true;
    }

    /**
     * Server: ends his domain, for whatever reason; from now on the move cools down.
     *
     * @return false if he has none; then nothing happens
     */
    public boolean closeDomain() {
        Domain ending = openDomain;
        if (ending == null) {
            return false;
        }
        openDomain = null;
        entityData.set(DOMAIN, new CompoundTag());
        ending.level().playSound(null, ending.middle(), OasisAddon.HARDEN.get(), getSoundSource(), 1, 1);
        SunkenBuildings.end(ending);
        StandPower power = StandPower.get(ending.wearer());
        if (power != null && power.getAbility(OasisAddon.DOMAIN_MOVE) instanceof DomainAbility move) {
            move.setCooldownOnUse(power);
        }
        return true;
    }

    private void tellDomain() {
        toldDomainChanges = openDomain.land().changes();
        entityData.set(DOMAIN, new DomainView(openDomain.middle(), domainSince, openDomain.land()).save());
    }

    private void keepDomain(LivingEntity user) {
        if (openDomain == null) {
            return;
        }
        if (domainTicksLeft-- <= 0 || user != openDomain.wearer() || user.level() != openDomain.level()) {
            closeDomain();
            return;
        }
        openDomain.askAgain();
        if (toldDomainChanges != openDomain.land().changes()) {
            tellDomain();
        }
        SunkenBuildings.tick(openDomain);
    }

    private void tellLand(LivingEntity user) {
        HardLand land = Sunken.find(user) instanceof Sunken sunken ? sunken.land() : HardLand.NONE;
        if (toldLand != land || toldChanges != land.changes()) {
            toldLand = land;
            toldChanges = land.changes();
            entityData.set(HARD_LAND, land.save());
        }
    }

    /** Server: softens the ground round the wearer. Does nothing if it is soft or somebody has hold of him. */
    public void soften() {
        LivingEntity user = getUser();
        if (!isGroundSoft() && user != null && !SunkenBodies.isHeld(user)) {
            sound(OasisAddon.SOFTEN.get());
            softenAgain();
        }
    }

    /** Server: as {@link #soften}, silently, for a wearer whom a rewind has put back into his soft ground. */
    public void softenAgain() {
        LivingEntity user = getUser();
        if (level().isClientSide() || user == null) {
            return;
        }
        long since = level().getGameTime();
        entityData.set(SOFT_SINCE, since);
        offGroundTicks = 0;
        SunkenBodies.softenRound(this, user, () -> isWorn() && groundSoftSince() == since);
        tellLand(user);
    }

    /** Server: lets the ground harden. Whoever is in it comes up in the next tick. */
    public void harden() {
        if (!level().isClientSide() && isGroundSoft()) {
            entityData.set(SOFT_SINCE, HARD);
            sound(OasisAddon.HARDEN.get());
        }
    }

    // Everybody hears the ground, not Stand users alone.
    private void sound(SoundEvent sound) {
        level().playSound(null, getX(), getY(), getZ(), sound, getSoundSource(), 1, 1);
    }

    /** Whether this is the Oasis its user has on. */
    public boolean isWorn() {
        LivingEntity user = getUser();
        return user != null && OasisAddon.controller(user) == this;
    }

    @Override
    public void tick() {
        super.tick();
        stayUnseen();
        LivingEntity user = getUser();
        if (user == null || !user.isAlive() || user.isRemoved()) {
            if (!level().isClientSide()) {
                harden();
                closeDomain();
            }
            return;
        }
        // Its eyes are the wearer's: the core measures the reach of a blow from there.
        setPos(user.getX(), user.getEyeY() - getEyeHeight(), user.getZ());
        // By the head: a creature's own yaw is where its body points.
        setYRot(user.getViewYRot(1));
        setXRot(user.getViewXRot(1));
        yBodyRot = user.yBodyRot;
        yBodyRotO = user.yBodyRotO;
        yHeadRot = user.yHeadRot;
        yHeadRotO = user.yHeadRotO;
        if (!level().isClientSide()) {
            if (isWorn()) {
                if (wearing != user) {
                    GroundHearing.add(this);
                }
                wearing = user;
                OasisSuit.putOn(user);
                keepSoft(user);
                keepDomain(user);
                if (tickCount % LAID_BLOCKS_EVERY_TICKS == 0) {
                    SunkenBodies.softenLaid(this, user);
                }
                boolean elbow = Sunken.find(user) instanceof Sunken sunken && sunken.way() == Sunken.Way.DIVER
                        && SoftGround.share(level(), user.getBoundingBox(), sunken.land()) >= OasisSpec.ELBOW_SHARE_IN_GROUND;
                entityData.set(ELBOW, elbow);
                double reach = elbow ? OasisSpec.ELBOW_REACH_BLOCKS : OasisSpec.REACH_BLOCKS;
                getAttribute(Attributes.ENTITY_INTERACTION_RANGE).setBaseValue(reach);
                getAttribute(Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(reach);
            }
            else {
                harden();
                closeDomain();
            }
        }
    }

    /** Server: how far he hears through the ground now; 0 while he does not listen or is deaf. */
    public double hearsBlocks() {
        LivingEntity user = getUser();
        if (user == null || level().getGameTime() < deafUntil) {
            return 0;
        }
        if (isInOwnGround()) {
            return OasisSpec.HEARS_IN_GROUND_BLOCKS;
        }
        EntityActionInstance action = LivingComponentAction.getCurEntityAction(this);
        return action != null && !action.isOver() && action.ability instanceof ListenAbility ? OasisSpec.HEARS_BLOCKS : 0;
    }

    /** Server: an explosion close by takes his hearing for a while. */
    public void deafen() {
        deafUntil = level().getGameTime() + OasisSpec.DEAF_TICKS;
    }

    /** Whether half of the wearer is in his soft ground, so that an elbow against it drives his fist. On both sides. */
    public boolean strikesWithElbow() {
        return entityData.get(ELBOW);
    }

    /** Server: what one hears of the elbow, if it is the elbow. */
    public void soundElbow() {
        if (!level().isClientSide() && strikesWithElbow()) {
            sound(OasisAddon.ELBOW.get());
        }
    }

    @Override
    public boolean hurtWithStandAttack(Entity contact, DamageSource source, float amount) {
        boolean hurt = super.hurtWithStandAttack(contact, source, isElbowBlow() ? amount * OasisSpec.ELBOW_DAMAGE_FACTOR : amount);
        if (hurt && !level().isClientSide()) {
            MeltSteps.struck(this, contact);
        }
        return hurt;
    }

    /**
     * Server: whether the wearer is in his own soft ground, his round or his domain, be it by a hair. None of his blows breaks a
     * block from there.
     */
    public boolean isInOwnGround() {
        return getUser() instanceof LivingEntity user && Sunken.find(user) instanceof Sunken sunken
                && sunken.way() == Sunken.Way.DIVER && sunken.isInside();
    }

    // The nearest block is always his own soft ground then, and his fist goes through that.
    @Override
    public float getBlockHardnessForStandBreak(BlockState blockState, Level level, BlockPos blockPos) {
        return isInOwnGround() ? UNBREAKABLE : super.getBlockHardnessForStandBreak(blockState, level, blockPos);
    }

    private boolean isElbowBlow() {
        EntityActionInstance action = strikesWithElbow() ? LivingComponentAction.getCurEntityAction(this) : null;
        return action != null && (action.ability instanceof OasisPunchAbility || action.ability instanceof OasisBarrageAbility);
    }

    private void keepSoft(LivingEntity user) {
        boolean inside = isInOwnGround();
        actInside(user, inside);
        if (!isGroundSoft()) {
            return;
        }
        // Another wearer's hand or a rewind can take it from him; soft ground he cannot dive in is not his any more.
        if (!SunkenBodies.carriesSoftGround(user)) {
            harden();
            return;
        }
        tellLand(user);
        offGroundTicks = inside || user.onGround() ? 0 : offGroundTicks + 1;
        StandPower power = StandPower.get(user);
        boolean paid = power != null && power.consumeStamina(
                inside ? OasisSpec.IN_GROUND_STAMINA_PER_TICK : OasisSpec.SOFT_STAMINA_PER_TICK, true)
                && (power.isStaminaInfinite() || power.getStamina() > SPENT_STAMINA);
        if (!paid || offGroundTicks > OasisSpec.OFF_GROUND_TICKS) {
            harden();
        }
    }

    // One hears him swim, and whoever is sunk near him melts.
    private void actInside(LivingEntity user, boolean inside) {
        if (tickCount % OasisSpec.SWIM_SOUND_EVERY_TICKS == 0) {
            if (inside && user.position().distanceToSqr(soundedAt) > SWUM_SQR) {
                sound(OasisAddon.SWIM.get());
            }
            soundedAt = user.position();
        }
        if (inside && tickCount % 20 == 0 && level() instanceof ServerLevel level) {
            for (LivingEntity body : SunkenBodies.sunkenNear(level, user.position(), OasisSpec.MELTS_NEAR_BLOCKS)) {
                if (canAttack(body)) {
                    Melting.hurt(level, body, user, OasisSpec.MELTS_NEAR_DAMAGE_PER_SECOND);
                }
            }
        }
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        SuitsInWorld.of(level()).add(this);
    }

    @Override
    public void onRemovedFromLevel() {
        SuitsInWorld.of(level()).remove(this);
        super.onRemovedFromLevel();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide()) {
            harden();
            closeDomain();
            GroundHearing.remove(this);
            if (wearing != null) {
                OasisSuit.takeOff(wearing);
                wearing = null;
            }
        }
        super.remove(reason);
    }

    // It stands at the wearer's eyes, from where whoever strikes him close by would be below. So the angle is taken from that
    // height of his body which is nearest to the blow.
    @Override
    public boolean canBlockFromAngle(@Nullable Vec3 from) {
        LivingEntity user = getUser();
        return super.canBlockFromAngle(from == null || user == null ? from
                : from.add(0, getY() - Mth.clamp(from.y, user.getY(), user.getEyeY()), 0));
    }

    // Heard by whoever hears a Stand, as its voice is.
    @Override
    public void playStandSummonSound() {
        super.playStandSummonSound();
        if (!level().isClientSide()) {
            playSound(OasisAddon.THEME.get(), 1, 1);
        }
    }

    @Override
    protected SoundEvent getStandBlockSound(DamageSource source) {
        return OasisAddon.GUARD.get();
    }

    // The core forgives a fall by the strength of a leap, also where the Stand has none.
    @Override
    public float getLeapStrength() {
        return 0;
    }

    @Override
    public boolean canHoldItems() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canCollideWith(Entity entity) {
        return false;
    }
}
