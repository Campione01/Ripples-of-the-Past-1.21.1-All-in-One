package rotp.addons.inasilentway.construct;

import static rotp.addons.inasilentway.construct.ConstructAbilities.DEFLECT;
import static rotp.addons.inasilentway.construct.ConstructAbilities.HOMUNCULUS;
import static rotp.addons.inasilentway.construct.ConstructAbilities.PLATFORM;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundBank;
import rotp.addons.inasilentway.SoundKind;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.item.SteelBallItem;
import rotp.addons.spin.power.SpinData;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConstructGameTests {
    private ConstructGameTests() {}

    @GameTest(template = "empty", setupTicks = 1)
    public static void whooshReflectsOnlyIncomingProjectiles(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        helper.assertTrue(!scene.allowed(DEFLECT) && !scene.allowed(PLATFORM),
                "Neither WHOOSH construct can precede its first harvest");
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.press(DEFLECT, InputMethod.CLICK, 25, 80);
        KanaConstruct shield = scene.kana(false);
        Vec3 start = shield.position().add(0, 0, 2.5);
        Arrow incoming = shot(helper, start, -3.25, null);
        helper.assertTrue(incoming.getDeltaMovement().z > 3.24 && incoming.getDeltaMovement().length() < 3.26,
                "A fast incoming arrow must reflect at its original speed");
        helper.assertTrue(shot(helper, start.add(2, 0, 0), -3.25, null).getDeltaMovement().z < 0,
                "A shot outside the letter must pass");
        helper.assertTrue(shot(helper, shield.position().add(0, 0, -1), 3, null).getDeltaMovement().z > 0,
                "The back of the shield must let outgoing shots pass");
        helper.assertTrue(shot(helper, start, -3.25, scene.user).getDeltaMovement().z < 0,
                "The caster's own projectile must be spared");
        BlockPos wall = BlockPos.containing(start.add(0, 0, -1));
        helper.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        helper.assertTrue(shot(helper, start, -3.25, null).getDeltaMovement().z < 0,
                "An earlier solid wall must prevent a deflection");
        assertLifetime(helper, shield, 15);
        helper.succeed();
    }

    // R775 review ISW p1 6: the reflection reversed the whole step, so an arrow turned back up to a step before the letter.
    @GameTest(template = "empty", setupTicks = 1)
    public static void aShotTurnsBackAtTheLetter(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.press(DEFLECT, InputMethod.CLICK, 25, 80);
        KanaConstruct shield = scene.kana(false);
        Vec3 start = shield.position().add(0, 0, 2.5);
        Arrow incoming = shot(helper, start, -3.25, null);
        helper.assertTrue(incoming.getDeltaMovement().z > 3.24 && incoming.position().distanceTo(shield.position()) < 1.0E-4,
                "The arrow turned back before it reached the letter");
        Cow between = helper.spawnWithNoFreeWill(EntityType.COW, 9, 3, 9);
        between.setNoGravity(true);
        between.setPos(shield.position().add(0, -0.7, 1.25));
        Arrow blocked = shot(helper, start, -3.25, null);
        helper.assertTrue(close(blocked.getDeltaMovement().z, -3.25) && blocked.position().equals(start),
                "An arrow skipped the cow in its path to bounce off the letter");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aReflectedArrowOnlyFliesTheUnusedDistance(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.press(DEFLECT, InputMethod.CLICK, 25, 80);
        Vec3 point = scene.kana(false).position();
        Cow beyond = cow(helper, 10, 9);
        beyond.setPos(point.add(1.8, -0.7, 2.25));
        float health = beyond.getHealth();
        Arrow arrow = new Arrow(EntityType.ARROW, helper.getLevel());
        arrow.setPos(point.add(-2, 0, 2.5));
        arrow.setDeltaMovement(2.4, 0, -3);
        helper.getLevel().addFreshEntity(arrow);
        helper.getLevel().tickNonPassenger(arrow);
        helper.assertTrue(arrow.isAlive() && beyond.getHealth() == health
                        && arrow.position().distanceTo(point.add(0.4, 0, 0.5)) < 1.0E-4,
                "The arrow hit or travelled beyond its remaining sixth of a step");
        Vec3 next = arrow.getDeltaMovement();
        helper.assertTrue(close(next.x, 2.4 * 0.99F) && close(next.z, 3 * 0.99F) && close(next.y, -arrow.getGravity()),
                "The shortened rebound must carry the full reflected velocity through drag and gravity");
        arrow.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aDistantShieldSkipsTheShooterLookup(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.press(DEFLECT, InputMethod.CLICK, 25, 80);
        KanaConstruct shield = scene.kana(false);
        var arrow = new Arrow(EntityType.ARROW, helper.getLevel()) {
            int ownerChecks;

            @Override
            public Entity getOwner() {
                ownerChecks++;
                return super.getOwner();
            }
        };
        arrow.setDeltaMovement(0, 0, -5);
        arrow.setPos(shield.position().add(6, 1.4, 4));
        arrow.ownerChecks = 0;
        ActiveConstructs.beforeFlight(new EntityTickEvent.Pre(arrow));
        helper.assertTrue(arrow.ownerChecks == 0, "A distant shield still resolved the shooter");
        arrow.setPos(shield.position().add(0, 1.4, 4));
        ActiveConstructs.beforeFlight(new EntityTickEvent.Pre(arrow));
        helper.assertTrue(arrow.ownerChecks > 0 && arrow.getDeltaMovement().z > 0,
                "The swept query missed the top of the shield or the fast incoming shot");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void goldenTagAndTuskNailsPierceKanaShield(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.press(DEFLECT, InputMethod.CLICK, 25, 80);
        Vec3 start = scene.kana(false).position().add(0, 0, 2.5);
        helper.assertTrue(close(shot(helper, start, -3.25, null, "rotp_golden_spin").getDeltaMovement().z, -3.25),
                "A shot tagged with Golden Spin must pass through the shield unchanged");
        helper.assertTrue(shot(helper, start, -3.25, null).getDeltaMovement().z > 0,
                "The same incoming arrow without a Spin tag must bounce");
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_t", "nail"));
        helper.assertTrue(type.isPresent(), "Setup: Tusk is not loaded");
        Cow shooter = cow(helper, 9, 3);
        for (boolean spinning : new boolean[] {false, true}) {
            Projectile nail = (Projectile) type.orElseThrow().create(helper.getLevel());
            nail.setOwner(shooter);
            nail.setPos(start);
            nail.setDeltaMovement(0, 0, -3.25);
            // An ACT1 nail has no Spin. A nail of a later act has at least this much.
            if (spinning) Interplay.charge(nail, Element.SPIN, 1, 20, shooter.getUUID());
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(nail));
            helper.assertTrue(close(nail.getDeltaMovement().z, spinning ? -3.25 : 3.25),
                    "Only a spinning nail passes, wrong for spinning=" + spinning);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void elementalSpinPiercesKanaShield(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.press(DEFLECT, InputMethod.CLICK, 25, 80);
        Vec3 start = scene.kana(false).position().add(0, 0, 2.5);
        Cow shooter = cow(helper, 9, 3);
        helper.assertTrue(shot(helper, start, -3.25, shooter).getDeltaMovement().z > 0,
                "The uncharged control arrow must bounce");
        for (int strength = 1; strength <= 3; strength++) {
            Arrow arrow = EntityType.ARROW.create(helper.getLevel());
            arrow.setOwner(shooter);
            arrow.setPos(start);
            arrow.setNoGravity(true);
            arrow.setDeltaMovement(0, 0, -3.25);
            Interplay.charge(arrow, Element.SPIN, strength, 20, shooter.getUUID());
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(arrow));
            helper.assertTrue(close(arrow.getDeltaMovement().z, strength < 2 ? 3.25 : -3.25),
                    "Only a Golden Spin or stronger passes, wrong for Spin level " + strength);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aSteelBallNeedsGoldenSpinToPierceKanaShield(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.press(DEFLECT, InputMethod.CLICK, 25, 80);
        Vec3 start = scene.kana(false).position().add(0, 0, 2.5);
        FakePlayer thrower = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "silent_way_spin"));
        thrower.setPos(helper.absoluteVec(new Vec3(9.5, 3, 3.5)));
        helper.assertTrue(PowerClass.PLAYER_POWER.attachGet(thrower).trySetPowerType(SpinAddon.SPIN.get()),
                "Setup: no Spin user");
        for (int lesson : new int[] {3, 5}) {
            SpinData.of(thrower).orElseThrow().setLesson(thrower, lesson, false);
            thrower.getData(SpinAddon.ENERGY).set(100, 100);
            thrower.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SpinAddon.STEEL_BALL.get()));
            thrower.getCooldowns().removeCooldown(thrower.getMainHandItem().getItem());
            helper.assertTrue(SteelBallItem.throwFromHand(helper.getLevel(), thrower, InteractionHand.MAIN_HAND, 0),
                    "Setup: the ball of lesson " + lesson + " was not thrown");
            var balls = helper.getLevel().getEntitiesOfClass(AbstractArrow.class, thrower.getBoundingBox().inflate(6),
                    ball -> ball.getOwner() == thrower);
            helper.assertTrue(balls.size() == 1, "Setup: expected one ball, found " + balls.size());
            AbstractArrow ball = balls.getFirst();
            int spin = Interplay.strength(ball, Element.SPIN);
            ball.setPos(start);
            ball.setDeltaMovement(0, 0, -3.25);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(ball));
            double flight = ball.getDeltaMovement().z;
            ball.discard();
            helper.assertTrue(spin == (lesson == 5 ? 2 : 1), "Setup: lesson " + lesson + " threw Spin level " + spin);
            helper.assertTrue(close(flight, lesson == 5 ? -3.25 : 3.25), "Only the golden ball passes the shield, wrong for"
                    + " lesson " + lesson + ": " + flight);
        }
        thrower.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void steppingLetterHasSolidEdgesAndExpires(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.user.setXRot(90);
        scene.press(PLATFORM, InputMethod.HOLD, 20, 40);
        KanaConstruct step = scene.kana(true);
        double floor = scene.user.getY();
        helper.assertTrue(Math.abs(step.getBoundingBox().maxY - floor) < 1.0E-5
                && step.getBbWidth() == 3.0F && helper.getLevel().getBlockState(step.blockPosition()).isAir(),
                "The whole 3x3 step must sit at the caster's feet without placing blocks");
        Cow walker = cow(helper, 9, 3);
        walker.setPos(step.getX() + 1.45, floor + 1, step.getZ() + 1.45);
        walker.move(MoverType.SELF, new Vec3(0, -1.5, 0));
        helper.assertTrue(Math.abs(walker.getY() - floor) < 1.0E-5 && walker.onGround(),
                "A real falling mob must land on the platform corner");
        walker.setPos(step.getX() + 2.25, floor + 1, step.getZ());
        walker.move(MoverType.SELF, new Vec3(0, -1.5, 0));
        helper.assertTrue(walker.getY() < floor, "A mob beyond the edge must keep falling");
        scene.ready(PLATFORM);
        scene.press(PLATFORM, InputMethod.CLICK, 20, 40);
        scene.ready(PLATFORM);
        helper.assertTrue(!scene.allowed(PLATFORM), "A third active platform must be refused");
        assertLifetime(helper, step, 80);
        helper.assertTrue(scene.allowed(PLATFORM), "An expired platform must release its owner's slot");
        helper.succeed();
    }

    // The step is three blocks wide for a caster of size 1; the caster's body size scales it.
    @GameTest(template = "empty", setupTicks = 1)
    public static void theSteppingLetterIsAsWideAsTheCastersBodySize(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        scene.user.setXRot(90);
        for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
            scene.user.getAttribute(Attributes.SCALE).setBaseValue(size);
            scene.press(PLATFORM, InputMethod.HOLD, 20, 40);
            KanaConstruct step = scene.kana(true);
            boolean near = holds(helper, step, 1.6D);
            boolean far = holds(helper, step, 2.4D);
            step.discard();
            scene.ready(PLATFORM);
            helper.assertTrue(near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                    + " the step held a cow 1.6 blocks from its middle: " + near + ", 2.4 blocks: " + far);
        }
        helper.succeed();
    }

    private static boolean holds(GameTestHelper helper, KanaConstruct step, double off) {
        Cow walker = cow(helper, 9, 3);
        double floor = step.getBoundingBox().maxY;
        walker.setPos(step.getX() + off, floor + 1, step.getZ());
        walker.move(MoverType.SELF, new Vec3(0, -1.5, 0));
        boolean held = Math.abs(walker.getY() - floor) < 1.0E-5;
        walker.discard();
        return held;
    }

    @GameTest(template = "empty", setupTicks = 1, skyAccess = true)
    public static void chaserCarriesOneHarvestedSoundThroughAWall(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        SoundBank bank = SoundBank.get(scene.user);
        bank.harvest(SoundKind.BURN);
        bank.select(SoundKind.BURN);
        // The side walls are barriers within range. Only the open sky gives a genuine miss.
        scene.user.setXRot(-90);
        helper.assertTrue(!scene.allowed(HOMUNCULUS) && bank.has(SoundKind.BURN),
                "A miss must leave the selection learned");
        scene.user.setXRot(0);
        helper.setBlock(new BlockPos(7, 4, 6), Blocks.STONE);
        Cow target = cow(helper, 7, 12);
        scene.user.setLastHurtMob(target);
        scene.press(HOMUNCULUS, InputMethod.CLICK, 45, 120);
        SoundHomunculus chaser = scene.chaser();
        helper.assertTrue(chaser.sound() == SoundKind.BURN && bank.has(SoundKind.BURN),
                "BURN must remain learned after release");
        scene.ready(HOMUNCULUS);
        helper.assertTrue(scene.allowed(HOMUNCULUS), "One harvest must allow a second release");
        bank.select(SoundKind.NONE);
        advance(chaser);
        helper.assertTrue(chaser.getDeltaMovement().z < 0, "The first stone contact must rebound");
        target.setPos(target.position().add(1, 0, 0));
        advance(chaser);
        helper.assertTrue(chaser.getDeltaMovement().x > 0, "The chaser must turn after the moving target");
        for (int tick = 0; tick < 30 && chaser.isAlive(); tick++) advance(chaser);
        var source = target.getLastDamageSource();
        helper.assertTrue(!chaser.isAlive() && target.isOnFire() && close(target.getHealth(), 5)
                && source != null && source.getDirectEntity() == chaser && source.getEntity() == scene.user,
                "The original sound must strike once through the barrier, credited to its caster");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void chaserCrossesWaterMudSoulSandAndWool(GameTestHelper helper) {
        cross(helper, 3, Blocks.WATER, 6.0F, 0.455D);
        cross(helper, 6, Blocks.MUD, 2.6F, 0.35D);
        cross(helper, 9, Blocks.SOUL_SAND, 2.6F, 0.35D);
        cross(helper, 12, Blocks.BLUE_WOOL, 2.6F, 0.35D);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "silent_way_chaser_lifetime", setupTicks = 1)
    public static void chasersStartInWaterAndLeaveOnlyTwoSlots(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        helper.setBlock(new BlockPos(7, 4, 6), Blocks.WATER);
        helper.assertTrue(!scene.allowed(HOMUNCULUS), "No free sound when the selection is empty");
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        SoundBank.get(scene.user).select(SoundKind.WHOOSH);
        scene.press(HOMUNCULUS, InputMethod.CLICK, 35, 120);
        SoundHomunculus first = scene.chaser();
        helper.assertTrue(SoundMedium.at(helper.getLevel(), BlockPos.containing(first.getBoundingBox().getCenter()))
                == SoundMedium.WATER, "Aiming at water must release the chaser inside that water");
        scene.ready(HOMUNCULUS);
        scene.press(HOMUNCULUS, InputMethod.CLICK, 35, 120);
        scene.ready(HOMUNCULUS);
        helper.assertTrue(!scene.allowed(HOMUNCULUS), "A third active homunculus must be refused");
        assertLifetime(helper, first, 160);
        helper.assertTrue(scene.allowed(HOMUNCULUS), "The expired homunculus must release its slot");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "silent_way_chaser_lifetime", setupTicks = 1)
    public static void anIdleChaserChecksCommandsBetweenSearches(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        var bystander = new Cow(EntityType.COW, helper.getLevel()) {
            int checks;

            @Override
            public LivingEntity getTarget() {
                checks++;
                return super.getTarget();
            }
        };
        bystander.setNoAi(true);
        bystander.setPos(helper.absoluteVec(new Vec3(7.5, 3, 11.5)));
        helper.getLevel().addFreshEntity(bystander);
        SoundHomunculus chaser = chaserAt(scene, helper.absoluteVec(new Vec3(7.5, 4, 6.5)));
        bystander.checks = 0;
        for (int i = 0; i < 6; i++) advance(chaser);
        helper.assertTrue(bystander.checks == 2 && chaser.getDeltaMovement().lengthSqr() == 0,
                "Expected two failed mob searches in six idle ticks, got " + bystander.checks);
        scene.user.setLastHurtMob(bystander);
        advance(chaser);
        helper.assertTrue(chaser.getDeltaMovement().z > 0 && bystander.checks == 2,
                "A newly selected enemy must be pursued immediately, without another broad search");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aChaserReboundsAtTheWallAndReturnsThroughIt(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        Vec3 wall = wallFace(helper);
        Cow target = cow(helper, 7, 12);
        target.setPos(wall.add(0, -target.getBbHeight() / 2, 3));
        scene.user.setLastHurtMob(target);
        SoundHomunculus chaser = chaserAt(scene, wall.add(0, 0, -0.25));
        advance(chaser);
        helper.assertTrue(close(chaser.getZ(), wall.z - 0.10) && close(chaser.getDeltaMovement().z, -0.35),
                "Only the final tenth of the step should carry the chaser back from the wall");
        advance(chaser);
        helper.assertTrue(close(chaser.getZ(), wall.z + 0.25),
                "The return to the same wall must pass through it");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aReboundingChaserChecksBothLegsForContact(GameTestHelper helper) {
        Scene scene = scene(helper, 7);
        Vec3 wall = wallFace(helper);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        // A cow just beside the right edge of the stone. Its inflated hitbox reaches around the corner.
        for (Vec3 start : new Vec3[] {wall.add(0.25, 0, -0.2), wall.add(0.15, 0, -0.05)}) {
            Cow target = cow(helper, 9, 9);
            target.setPos(wall.add(1, -target.getBbHeight() / 2, 0.6));
            scene.user.setLastHurtMob(target);
            SoundHomunculus chaser = chaserAt(scene, start);
            advance(chaser);
            helper.assertTrue(chaser.isRemoved() && close(target.getHealth(), 6),
                    "The chaser missed the contact before or after the turn from " + start);
            target.discard();
        }
        helper.succeed();
    }

    private static Vec3 wallFace(GameTestHelper helper) {
        BlockPos stone = new BlockPos(7, 4, 8);
        helper.setBlock(stone, Blocks.STONE);
        return Vec3.atCenterOf(helper.absolutePos(stone)).add(0, 0, -0.5);
    }

    private static SoundHomunculus chaserAt(Scene scene, Vec3 center) {
        SoundHomunculus chaser = new SoundHomunculus(ConstructAbilities.CHASER.get(), scene.helper.getLevel());
        chaser.setOwner(scene.user);
        chaser.setPos(center.add(0, -chaser.getBbHeight() / 2, 0));
        scene.helper.getLevel().addFreshEntity(chaser);
        return chaser;
    }

    private static void cross(GameTestHelper helper, int x, Block medium, float damage, double speed) {
        Scene scene = scene(helper, x);
        SoundBank.get(scene.user).harvest(SoundKind.WHOOSH);
        SoundBank.get(scene.user).select(SoundKind.WHOOSH);
        helper.setBlock(new BlockPos(x, 4, 6), Blocks.STONE);
        helper.setBlock(new BlockPos(x, 3, 8), medium);
        helper.setBlock(new BlockPos(x, 4, 8), medium);
        Cow target = cow(helper, x, 12);
        scene.user.setLastHurtMob(target);
        scene.press(HOMUNCULUS, InputMethod.CLICK, 35, 120);
        SoundHomunculus chaser = scene.chaser();
        boolean crossed = false;
        for (int tick = 0; tick < 32 && chaser.isAlive(); tick++) {
            var here = BlockPos.containing(chaser.getBoundingBox().getCenter());
            boolean inside = helper.getLevel().getBlockState(here).is(medium);
            advance(chaser);
            if (inside) {
                crossed = true;
                helper.assertTrue(close(chaser.getDeltaMovement().length(), speed), "Wrong speed in " + medium);
            }
        }
        helper.assertTrue(crossed && !chaser.isAlive() && close(10 - target.getHealth(), damage),
                "The last medium must scale the hit exactly once after leaving " + medium);
    }

    private static Arrow shot(GameTestHelper helper, Vec3 start, double dz, Cow owner, String... tags) {
        Arrow arrow = EntityType.ARROW.create(helper.getLevel());
        arrow.setPos(start);
        arrow.setNoGravity(true);
        if (owner != null) arrow.setOwner(owner);
        for (String tag : tags) arrow.addTag(tag);
        arrow.setDeltaMovement(0, 0, dz);
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(arrow));
        return arrow;
    }

    private static void assertLifetime(GameTestHelper helper, Entity entity, int ticks) {
        for (int i = 1; i < ticks; i++) advance(entity);
        helper.assertTrue(entity.isAlive(), "The construct disappeared before tick " + ticks);
        advance(entity);
        helper.assertTrue(entity.isRemoved(), "The construct outlived tick " + ticks);
    }

    // Match ServerLevel.tickNonPassenger without moving other entities or advancing neighbouring test fixtures.
    private static void advance(Entity entity) {
        entity.tickCount++;
        entity.tick();
    }

    private static boolean close(double a, double b) {
        return Math.abs(a - b) < 1.0E-4;
    }

    private static Cow cow(GameTestHelper helper, int x, int z) {
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, x, 3, z);
        cow.setNoGravity(true);
        cow.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 3, z))));
        return cow;
    }

    private static Scene scene(GameTestHelper helper, int x) {
        Cow user = cow(helper, x, 3);
        user.setYRot(0);
        user.setYHeadRot(0);
        user.setXRot(0);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(InASilentWayAddon.STAND.get());
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(InASilentWayAddon.STAND.get().summon(user, power), "Could not summon In a Silent Way");
        StandEntity stand = power.getSummonedStandEntity();
        stand.summonLockTicks = 0;
        return new Scene(helper, user, power, stand);
    }

    private record Scene(GameTestHelper helper, Cow user, StandPower power, StandEntity stand) {
        boolean allowed(String name) {
            return power.getAbility(name).checkSpecificConditions(power).isPositive();
        }

        void ready(String name) {
            LivingComponentAction.getComponent(stand).setAction(null, SyncType.NO_SYNC);
            power.restoreAbilityCooldown(name, 0);
        }

        void press(String name, InputMethod input, int cost, int cooldown) {
            var ability = power.getAbility(name);
            helper.assertTrue(ability != null && allowed(name), "The construct was unavailable: " + name);
            float before = power.getStamina();
            var state = BufferingState.clickOnly();
            AbilityInput.keyPress((short) 84, ability, user, null, input, 0, state, ability.abilityId);
            helper.assertTrue(state.isActionSuccess, "The native input refused " + name);
            LivingComponentAction.getComponent(stand).tick();
            AbilityInput.keyRelease((short) 84, user);
            helper.assertTrue(power.getAbilityCooldown(name) == power.getAbilityCooldownShare(cooldown)
                    && close(ability.getStaminaCost(power), cost)
                    && (power.isStaminaInfinite() || close(before - power.getStamina(), power.getStaminaCostShare(cost))),
                    "A successful release must pay one cost and set its cooldown: " + name);
        }

        KanaConstruct kana(boolean platform) {
            var result = helper.getLevel().getEntities(ConstructAbilities.KANA.get(),
                    entity -> entity.getOwner() == user && entity.isPlatform() == platform);
            helper.assertTrue(result.size() == 1, "Expected exactly one owned letter");
            return result.getFirst();
        }

        SoundHomunculus chaser() {
            var result = helper.getLevel().getEntities(ConstructAbilities.CHASER.get(), chaser -> chaser.ownedBy(user));
            helper.assertTrue(result.size() == 1, "Expected exactly one owned chaser");
            return result.getFirst();
        }
    }
}
