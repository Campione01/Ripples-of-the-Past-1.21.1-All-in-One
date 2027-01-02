package rotp.addons.cmoon.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.cmoon.CMoonAddon;
import rotp.addons.cmoon.ability.InversionUtil;
import rotp.addons.cmoon.entity.CMoonStandEntity;
import rotp.addons.cmoon.field.GravityField;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * R773: the rows of the Disabler table C-Moon answers (CM1, CM2, CM4; CM2's Destroy chase from evidence row 65(2)). Each
 * test posts the nullification of a caster at the middle of its own cell, high over the other tests of this level, and a
 * test has its own batch: the fields reach 100 blocks.
 */
@GameTestHolder(CMoonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CMoonNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final int HEIGHT = 48;
    // beyond the 100 blocks a field of a user at the middle holds
    private static final double FAR = 120.0D;
    // the Destroy pairs at x -1..1 are inside, the far pair at x 9..11 outside
    private static final double DESTROY_RANGE = 3.0D;
    // over 2 s: a chase hits every 10 ticks (4 in its barrage)
    private static final int AFTER_PRESS_TICKS = 45;

    private CMoonNullificationGameTests() {}

    @GameTest(template = "empty", batch = "cmTargetDispelField", timeoutTicks = 100)
    public static void targetDispelReleasesOnlyTheSelectedGravityFieldVictim(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        f.ceiling(-3, 10);
        Cow owner = f.user(f.at(6.0D, 0.0D, 0.0D));
        Cow target = f.user(f.at(1.0D, 0.0D, 0.0D));
        Cow bystander = f.cow(target.position());
        Cow caster = f.cow(f.origin);
        GravityField field = f.field(owner);
        helper.assertTrue(GravityField.holding(target) == field && GravityField.holding(bystander) == field
                        && DirectionalGravityApi.getEffectiveDirection(target) == Direction.UP,
                "The external field must first hold the target and the overlapping bystander");

        StandNullificationEvent.postStandTarget(caster, target, DISABLER);

        helper.assertTrue(GravityField.of(owner) == field && GravityField.holding(bystander) == field
                        && DirectionalGravityApi.getEffectiveDirection(bystander) == Direction.UP,
                "The external field must keep holding its other victim after the dispel");
        helper.assertTrue(GravityField.holding(target) == null
                        && DirectionalGravityApi.getEffectiveDirection(target) == Direction.DOWN,
                "The selected target must be released and regain its gravity");
        helper.assertTrue(target.hasEffect(MobEffects.SLOW_FALLING) && !bystander.hasEffect(MobEffects.SLOW_FALLING),
                "Landing protection must apply to the released target only");
        GravityField.tickUser(owner);
        helper.assertTrue(GravityField.holding(target) == null, "The same live field recaptured the dispelled target");
        helper.assertTrue(GravityField.of(owner) == field && f.level.getBlockState(f.base.offset(1, 3, 0)).is(Blocks.STONE),
                "The dispel must preserve the live field and its existing blocks");

        field.end();
        GravityField renewed = f.field(owner);
        helper.assertTrue(GravityField.holding(target) == renewed, "A new field must be able to hold the target");
        StandNullificationEvent.postStandTarget(owner, target, DISABLER);
        helper.assertTrue(GravityField.holding(target) == renewed, "The dispeller's own field must keep holding the target");

        GravityField own = f.field(target);
        StandNullificationEvent.postStandTarget(caster, target, DISABLER);
        helper.assertTrue(GravityField.of(target) == own && GravityField.holding(target) == null
                        && GravityField.holding(bystander) == renewed,
                "The target's own field must stay active when an external field releases it");
        GravityField.tickUser(target);
        helper.assertTrue(GravityField.holding(target) == own, "The target's own field must still be able to hold it");
        f.finish();
    }

    @GameTest(template = "empty", batch = "cmTargetDispelPursuit", timeoutTicks = 100)
    public static void targetDispelSelectsExternalInversionAndDestroy(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        Cow caster = f.user(f.at(-2.0D, 0.0D, 0.0D));
        Cow target = f.user(f.at(1.0D, 0.0D, 0.0D));
        Cow bystander = f.cow(target.position());
        Cow externalUser = f.user(f.at(6.0D, 0.0D, 0.0D));
        Cow unrelatedUser = f.user(f.at(4.0D, 0.0D, 0.0D));
        CMoonStandEntity external = f.destroying(externalUser, target);
        CMoonStandEntity unrelated = f.destroying(unrelatedUser, bystander);
        CMoonStandEntity protectedChase = f.destroying(caster, target);
        CMoonStandEntity own = f.shifting(target);
        own.setCounterActive(true);
        own.setAutoAttackTarget(bystander);
        lendShiftSpeed(target);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
        InversionUtil.applyStandard(target, external);
        InversionUtil.applyStandard(bystander, unrelated);
        helper.assertTrue(target.hasEffect(CMoonAddon.CM_INVERSION) && isMisshapen(target) && isMisshapen(bystander),
                "The external Stands must first invert and injure both victims");

        StandNullificationEvent.postStandTarget(caster, target, DISABLER);

        helper.assertTrue(!target.hasEffect(CMoonAddon.CM_INVERSION) && !isMisshapen(target),
                "The target must lose the external Inversion and its associated injury");
        helper.assertTrue(!external.hasAutoAttackTarget(), "The external Destroy chase of the target went on");
        helper.assertTrue(unrelated.getAutoAttackTarget() == bystander
                        && bystander.hasEffect(CMoonAddon.CM_INVERSION) && isMisshapen(bystander),
                "The overlapping bystander must keep its own chase and effects");
        helper.assertTrue(own.getAutoAttackTarget() == bystander && own.isShiftActive() && own.isCounterActive()
                        && hasShiftSpeed(target),
                "The target must keep its own Destroy, Shift and Counter");
        helper.assertTrue(protectedChase.getAutoAttackTarget() == target, "The dispeller's Destroy chase must continue");
        helper.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "The ordinary Slowness must stay");

        InversionUtil.applyHeart(target, protectedChase);
        InversionUtil.applyStandard(target, external);
        StandNullificationEvent.postStandTarget(caster, target, DISABLER);
        MobEffectInstance remaining = target.getEffect(CMoonAddon.CM_INVERSION);
        helper.assertTrue(remaining != null && remaining.getDuration() == InversionUtil.HEART_DURATION && !isMisshapen(target),
                "The dispeller's Heart Inversion must survive the removal of another user's Standard Inversion");

        target.removeEffect(CMoonAddon.CM_INVERSION);
        target.addEffect(new MobEffectInstance(CMoonAddon.CM_INVERSION, 100, 1));
        StandNullificationEvent.postStandTarget(caster, target, DISABLER);
        helper.assertTrue(!target.hasEffect(CMoonAddon.CM_INVERSION), "Legacy standalone Inversion stayed on the target");
        f.finish();
    }

    // R773 CM1: a field that holds a creature in range, or whose user stands there, ends and lets its creatures land
    // through the core; the caster's own field and a field out of reach stay
    @GameTest(template = "empty", batch = "cmNullifyField", timeoutTicks = 100)
    public static void anotherUsersGravityFieldEndsAndItsCreaturesLandThroughTheCore(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        f.ceiling(-3, 10);
        f.ceiling(FAR - 3, FAR + 10);
        Cow holder = f.user(f.at(6.0D, 0.0D, 0.0D));
        Cow held = f.cow(f.at(1.0D, 0.0D, 0.0D));
        Cow standing = f.user(f.at(1.0D, 0.0D, 1.0D));
        Cow caster = f.user(f.at(0.0D, 0.0D, 0.0D));
        Cow farUser = f.user(f.at(FAR, 0.0D, 0.0D));
        Cow farHeld = f.cow(f.at(FAR + 2.0D, 0.0D, 0.0D));

        GravityField holderField = f.field(holder);
        GravityField standingField = f.field(standing);
        GravityField casterField = f.field(caster);
        GravityField farField = f.field(farUser);
        helper.assertTrue(GravityField.holding(held) == holderField && GravityField.holding(caster) == holderField,
                "Premise: the holder's field took the creatures in range");
        helper.assertTrue(GravityField.holding(farHeld) == farField, "Premise: the far field holds its own creature");

        StandNullificationEvent.post(caster, f.origin, 2.0D, DISABLER);

        helper.assertTrue(GravityField.of(holder) == null && GravityField.holding(held) == null
                        && DirectionalGravityApi.getEffectiveDirection(held) == Direction.DOWN,
                "The field that held a creature in range must end and let it go");
        helper.assertTrue(GravityField.of(standing) == null,
                "The field of a user who stands in range must end");
        MobEffectInstance landing = held.getEffect(MobEffects.SLOW_FALLING);
        helper.assertTrue(landing != null && landing.getDuration() > GravityField.FALL_PROTECTION_TICKS,
                "A creature let go in the air lands through the core's protection, not the field's own: " + landing);
        helper.assertTrue(GravityField.of(caster) == casterField, "The caster's own field was ended");
        helper.assertTrue(GravityField.of(farUser) == farField && GravityField.holding(farHeld) == farField,
                "A field of a user out of range was ended");
        f.finish();
    }

    // R773 CM2: Inversion ends on a creature in range but the caster's; one out of range keeps it
    @GameTest(template = "empty", batch = "cmNullifyInversion", timeoutTicks = 100)
    public static void inversionEndsOnCreaturesInRangeButTheCasters(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        Zombie caster = EntityType.ZOMBIE.create(f.level);
        caster.moveTo(f.origin.x, f.origin.y, f.origin.z, 0.0F, 0.0F);
        Cow inRange = f.cow(f.at(1.0D, 0.0D, 0.0D));
        Cow outOfRange = f.cow(f.at(8.0D, 0.0D, 0.0D));
        for (LivingEntity victim : List.of(caster, inRange, outOfRange)) {
            helper.assertTrue(victim.addEffect(new MobEffectInstance(CMoonAddon.CM_INVERSION, 600, 1)),
                    "Premise: " + victim + " was inverted");
        }

        StandNullificationEvent.post(caster, f.origin, 2.0D, DISABLER);

        helper.assertTrue(!inRange.hasEffect(CMoonAddon.CM_INVERSION), "Inversion stayed on a creature in range");
        helper.assertTrue(outOfRange.hasEffect(CMoonAddon.CM_INVERSION), "Inversion ended out of range");
        helper.assertTrue(caster.hasEffect(CMoonAddon.CM_INVERSION), "Inversion ended on the caster");
        f.finish();
    }

    // R773 CM2, evidence row 65(2): Destroy leaves the Stand on its target, and each of its hits inverts the target again.
    // Another user's chase of a creature in range ends with the press, so the inversion stays off and Instant Health heals;
    // the caster's own chase and one out of range go on.
    @GameTest(template = "empty", batch = "cmNullifyDestroy", timeoutTicks = 240)
    public static void anotherUsersDestroyStopsInvertingItsTargetAfterThePress(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        Cow other = f.user(f.at(-1.0D, 0.0D, 0.0D));
        Cow otherTarget = f.target(f.at(1.0D, 0.0D, 0.0D));
        Cow caster = f.user(f.at(-1.0D, 0.0D, 2.0D));
        Cow casterTarget = f.target(f.at(1.0D, 0.0D, 2.0D));
        Cow away = f.user(f.at(9.0D, 0.0D, 0.0D));
        Cow awayTarget = f.target(f.at(11.0D, 0.0D, 0.0D));
        CMoonStandEntity otherStand = f.destroying(other, otherTarget);
        CMoonStandEntity casterStand = f.destroying(caster, casterTarget);
        CMoonStandEntity awayStand = f.destroying(away, awayTarget);
        List<String> after = new ArrayList<>();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(otherTarget.hasEffect(CMoonAddon.CM_INVERSION)
                                && casterTarget.hasEffect(CMoonAddon.CM_INVERSION)
                                && awayTarget.hasEffect(CMoonAddon.CM_INVERSION),
                        "Premise: Destroy's hits invert their targets"))
                .thenExecute(() -> {
                    helper.assertTrue(otherStand.getAutoAttackTarget() == otherTarget, "Premise: the chase goes on");
                    StandNullificationEvent.post(caster, f.origin, DESTROY_RANGE, DISABLER);
                })
                .thenExecuteFor(AFTER_PRESS_TICKS, () -> {
                    if (otherTarget.hasEffect(CMoonAddon.CM_INVERSION) || isMisshapen(otherTarget)) {
                        after.add(otherTarget.tickCount + ": " + otherTarget.getActiveEffects());
                    }
                })
                .thenExecute(() -> {
                    helper.assertTrue(after.isEmpty(), "Inversion came back on a creature in range within "
                            + AFTER_PRESS_TICKS + " ticks of the press (Destroy's hits went on): " + after);
                    helper.assertTrue(!otherStand.hasAutoAttackTarget(),
                            "Another user's Destroy chase in range went on: " + otherStand.getAutoAttackTarget());
                    float hurt = otherTarget.getHealth();
                    helper.assertTrue(hurt < otherTarget.getMaxHealth(), "Premise: Destroy hurt its target");
                    MobEffects.HEAL.value().applyInstantenousEffect(null, null, otherTarget, 0, 1.0D);
                    helper.assertTrue(otherTarget.getHealth() > hurt,
                            "Instant Health did not heal a creature in range after the press: " + otherTarget.getHealth());
                    helper.assertTrue(casterStand.getAutoAttackTarget() == casterTarget,
                            "The caster's own Destroy chase was ended");
                    helper.assertTrue(awayStand.getAutoAttackTarget() == awayTarget
                                    && awayTarget.hasEffect(CMoonAddon.CM_INVERSION),
                            "A Destroy chase out of range was ended");
                    f.close();
                })
                .thenSucceed();
    }

    /** As the Stand's own tick lends it (CMoonStandEntity.tickGravityShift). */
    private static void lendShiftSpeed(LivingEntity user) {
        NativeGifts.lendModifiers(user, CMoonAddon.CM_SHIFT.getId(), CMoonAddon.CM_SHIFT, 1, 100);
    }

    private static boolean hasShiftSpeed(LivingEntity user) {
        return user.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream()
                .anyMatch(modifier -> modifier.id().getPath().startsWith(CMoonAddon.CM_SHIFT.getId().getPath()));
    }

    private static boolean isMisshapen(LivingEntity entity) {
        return entity.hasEffect(ModStatusEffects.MISSHAPEN_ARMS) || entity.hasEffect(ModStatusEffects.MISSHAPEN_LEGS)
                || entity.hasEffect(ModStatusEffects.MISSHAPEN_FACE);
    }

    // R773 CM4: a Gravity Shift of another user in range ends through its Stand and a Gravity Counter another user's Stand has
    // armed is disarmed; the caster's own and those out of range stay
    @GameTest(template = "empty", batch = "cmNullifyShift", timeoutTicks = 100)
    public static void anotherUsersGravityShiftAndCounterEndAndTheCastersStay(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        Cow other = f.user(f.at(1.0D, 0.0D, 0.0D));
        Cow caster = f.user(f.at(0.0D, 0.0D, 0.0D));
        Cow away = f.user(f.at(9.0D, 0.0D, 0.0D));
        CMoonStandEntity otherStand = f.shifting(other);
        CMoonStandEntity casterStand = f.shifting(caster);
        CMoonStandEntity awayStand = f.shifting(away);
        for (CMoonStandEntity stand : List.of(otherStand, casterStand, awayStand)) {
            stand.setCounterActive(true);
        }
        lendShiftSpeed(other);
        helper.assertTrue(hasShiftSpeed(other), "Premise: the shift gives no speed");
        helper.assertTrue(DirectionalGravityApi.getEffectiveDirection(other) != Direction.DOWN
                        && DirectionalGravityApi.getEffectiveDirection(caster) != Direction.DOWN
                        && DirectionalGravityApi.getEffectiveDirection(away) != Direction.DOWN,
                "Premise: every user's gravity is shifted");

        StandNullificationEvent.post(caster, f.origin, 2.0D, DISABLER);

        helper.assertTrue(!otherStand.isShiftActive() && DirectionalGravityApi.getEffectiveDirection(other) == Direction.DOWN,
                "The shift of another user in range must end and his gravity come back");
        helper.assertTrue(!hasShiftSpeed(other), "The shift's speed stayed on another user in range");
        helper.assertTrue(!otherStand.isCounterActive(), "The counter of another user's Stand in range stayed armed");
        helper.assertTrue(casterStand.isShiftActive() && casterStand.isCounterActive()
                        && DirectionalGravityApi.getEffectiveDirection(caster) != Direction.DOWN,
                "The caster's own shift or counter was ended");
        helper.assertTrue(awayStand.isShiftActive() && awayStand.isCounterActive()
                        && DirectionalGravityApi.getEffectiveDirection(away) != Direction.DOWN,
                "The shift or counter of a user out of range was ended");
        f.finish();
    }

    private static final class Fixture implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos base;
        final Vec3 origin;
        final List<Entity> entities = new ArrayList<>();
        final List<StandPower> summoned = new ArrayList<>();
        final List<BlockPos> blocks = new ArrayList<>();
        boolean closed;

        Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            base = helper.absolutePos(BlockPos.ZERO).above(HEIGHT);
            origin = Vec3.atBottomCenterOf(base);
            helper.testInfo.addListener(this);
            new CMoonChunkTickets(helper).hold(origin.add(-8.0D, 0.0D, -8.0D), origin.add(12.0D, 0.0D, 8.0D));
        }

        Vec3 at(double x, double y, double z) {
            return origin.add(x, y, z);
        }

        /** A stone plate three blocks over the cell, between the two offsets east, which is the nearest surface there. */
        void ceiling(double fromX, double toX) {
            if (fromX > 20.0D) {
                new CMoonChunkTickets(helper).hold(origin.add(fromX, 0.0D, -8.0D), origin.add(toX + 4.0D, 0.0D, 8.0D));
            }
            for (int x = (int) fromX; x <= (int) toX; x++) {
                for (int z = -3; z <= 3; z++) {
                    BlockPos plate = base.offset(x, 3, z);
                    level.setBlockAndUpdate(plate, Blocks.STONE.defaultBlockState());
                    blocks.add(plate);
                }
            }
        }

        Cow cow(Vec3 at) {
            Cow cow = EntityType.COW.create(level);
            helper.assertTrue(cow != null, "Premise: no cow");
            cow.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            cow.setPersistenceRequired();
            cow.setNoAi(true);
            helper.assertTrue(level.addFreshEntity(cow), "Premise: the cow was not added");
            entities.add(cow);
            return cow;
        }

        /** A creature that holds C-Moon. */
        Cow user(Vec3 at) {
            Cow cow = cow(at);
            StandPower power = PowerClass.STAND.attachGet(cow);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(CMoonAddon.C_MOON.get())).status()
                    == StandPowerTransitions.Status.APPLIED, "Premise: a creature can hold C-Moon");
            power.setResolveLevel(power.getMaxResolveLevel());
            return cow;
        }

        GravityField field(LivingEntity user) {
            GravityField.toggle(user);
            GravityField field = GravityField.of(user);
            helper.assertTrue(field != null && field.direction() == Direction.UP,
                    "Premise: the ceiling is the nearest surface of " + user);
            return field;
        }

        /** A cow with 200 health, as the evidence row's, which the hits and the Inversion do not kill in the test. */
        Cow target(Vec3 at) {
            Cow cow = cow(at);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0D);
            cow.setHealth(200.0F);
            return cow;
        }

        /** The user's Stand out. */
        CMoonStandEntity summon(Cow user) {
            StandPower power = StandPower.get(user);
            helper.assertTrue(CMoonAddon.C_MOON.get().summon(user, power)
                    && power.getSummonedStandEntity() instanceof CMoonStandEntity, "Premise: C-Moon summoned");
            summoned.add(power);
            CMoonStandEntity stand = (CMoonStandEntity) power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            return stand;
        }

        /** The user's Stand out, with its shift on. */
        CMoonStandEntity shifting(Cow user) {
            CMoonStandEntity stand = summon(user);
            stand.setShiftActive(true);
            return stand;
        }

        /** The user's Stand out, on the target as Destroy's perform puts it (DestroyAbility.DestroyAction). */
        CMoonStandEntity destroying(Cow user, Cow target) {
            CMoonStandEntity stand = summon(user);
            stand.setAutoAttackTarget(target);
            return stand;
        }

        void finish() {
            close();
            helper.succeed();
        }

        void close() {
            if (closed) return;
            closed = true;
            for (StandPower power : summoned) {
                if (power.isSummoned() && power.getUser() != null) {
                    CMoonAddon.C_MOON.get().forceUnsummon(power.getUser(), power);
                }
            }
            entities.forEach(Entity::discard);
            blocks.forEach(plate -> level.setBlockAndUpdate(plate, Blocks.AIR.defaultBlockState()));
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo newInfo, GameTestRunner runner) { close(); }
    }
}
