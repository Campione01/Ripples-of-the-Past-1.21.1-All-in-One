package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.GrabBlinkPositionPayload;
import rotp.addons.twoh.net.GrabInPlacePayload;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohGrabBlinkGameTests {
    private static final int READY = 24;
    private static final TwohGrabBlinkAbility.Settings DEFAULTS = TwohGrabBlinkAbility.Settings.DEFAULTS;

    private TwohGrabBlinkGameTests() {}

    @GameTest(template = "empty", batch = "twohA51Far", timeoutTicks = 70)
    public static void a51FarGrabCarriesThroughNativeGrip(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(11, 0, 0));
        s.floor();
        helper.runAtTickTime(READY, () -> {
            s.aim(target);
            helper.assertTrue(s.target() == target, "A51 crosshair did not select the far living target");
            var action = s.press();
            helper.assertValueEqual(action.phasesLength.getFloat(ActionPhase.WINDUP), 2F, "A51 outbound time");
            helper.assertValueEqual(action.phasesLength.getFloat(ActionPhase.PERFORM), 6F, "A51 grip and return time");
            s.perform(action);
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(s.stand) == target,
                    "A51 outbound snap did not acquire the normal grab");
            helper.assertTrue(s.stand.position().distanceToSqr(s.origin) > 64,
                    "A51 Stand did not teleport to the far grab");
            action.actionPerformEnd();
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(s.stand) == target
                            && LivingComponentGrab.getEntityGrabbing(target) == s.stand,
                    "A51 return did not keep the native grip");
            helper.assertTrue(s.stand.position().distanceToSqr(s.origin) < 9
                            && target.position().distanceToSqr(s.origin) < 20,
                    "A51 safe return did not carry both entities to the user front");
            helper.assertValueEqual(s.power.getAbilityCooldown("grab"), 60, "A51 remote cooldown adds 60 ticks");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA51FlatFloor", timeoutTicks = 70)
    public static void a51FarGrabClearsShallowFloorAndKeepsGrip(GameTestHelper helper) {
        var clear = new Scene(helper, -4);
        var blocked = new Scene(helper, 4);
        var target = clear.mob(EntityType.ZOMBIE, clear.origin.add(12, 0, 0));
        var obstructed = blocked.mob(EntityType.ZOMBIE, blocked.origin.add(12, 0, 0));
        target.setBaby(false);
        obstructed.setBaby(false);
        clear.floor(12);
        blocked.floor(12);

        helper.runAtTickTime(READY, () -> {
            clear.aim(target);
            var action = clear.press();
            clear.perform(action);
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(clear.stand) == target
                            && clear.stand.position().distanceToSqr(clear.origin) > 64,
                    "A51 flat stone witness never acquired the far adult zombie");
            action.actionPerformEnd();
            helper.assertTrue(clear.stand.position().distanceToSqr(clear.origin) < 9
                            && target.position().distanceToSqr(clear.origin) < 20,
                    "A51 shallow floor left the adult zombie at the far grip");
            helper.assertValueEqual(clear.power.getAbilityCooldown("grab"), 60, "A51 flat floor remote cooldown");

            blocked.aim(obstructed);
            var blockedAction = blocked.press();
            blocked.perform(blockedAction);
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(blocked.stand) == obstructed,
                    "A51 low ceiling witness never acquired the far adult zombie");
            Vec3 held = obstructed.position();
            Vec3 front = blocked.owner.position().add(
                    Vec3.directionFromRotation(0, blocked.owner.getYHeadRot()).scale(2));
            Vec3 blockedLanding = held.add(front.subtract(blocked.stand.position()));
            blocked.block(BlockPos.containing(blockedLanding.x, blocked.origin.y + 1, blockedLanding.z),
                    Blocks.STONE.defaultBlockState());
            helper.assertTrue(TwohGrabBlinkAbility.safePosition(blocked.level, blocked.stand, front),
                    "A51 low ceiling fixture also blocked the Stand's landing");
            blockedAction.actionPerformEnd();
            obstructed.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabbedPos();
            helper.assertTrue(blocked.stand.position().distanceToSqr(blocked.origin) < 9
                            && obstructed.position().distanceToSqr(held) < 1.0E-8
                            && LivingComponentGrab.getEntityGrabbing(obstructed) == blocked.stand,
                    "A51 obstructed target did not remain safely anchored at the far grip");
            helper.assertValueEqual(blocked.power.getAbilityCooldown("grab"), 60, "A51 obstructed remote cooldown");
        });

        for (int tick = READY + 1; tick <= READY + 3; tick++) {
            helper.runAtTickTime(tick, () -> {
                helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(clear.stand) == target
                                && LivingComponentGrab.getEntityGrabbing(target) == clear.stand,
                        "A51 flat floor return lost its native grip");
                helper.assertTrue(target.position().distanceToSqr(clear.origin) < 20
                                && target.getBoundingBox().minY >= clear.origin.y - 1.0E-7
                                && !clear.level.getBlockCollisions(target, target.getBoundingBox()).iterator().hasNext(),
                        "A51 ongoing grip moved the adult zombie into the stone floor");
            });
        }
        helper.runAtTickTime(READY + 4, helper::succeed);
    }

    @GameTest(template = "empty", batch = "twohA51Near", timeoutTicks = 70)
    public static void a51NearGrabStaysOnNativePath(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(2.2, 0, 0));
        helper.runAtTickTime(READY, () -> {
            s.aim(target);
            var action = s.press();
            helper.assertValueEqual(action.phasesLength.getFloat(ActionPhase.WINDUP), 9F, "A51 ordinary grab windup");
            s.stand.updatePosition(s.owner);
            s.aim(target);
            s.perform(action);
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(s.stand) == target,
                    "A51 ordinary grab lost its close target");
            action.actionPerformEnd();
            helper.assertValueEqual(s.power.getAbilityCooldown("grab"), 0, "A51 ordinary grab got a blink cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA51Wall", timeoutTicks = 70)
    public static void a51WallBlocksFarGrab(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(11, 0, 0));
        helper.runAtTickTime(READY, () -> {
            s.aim(target);
            helper.assertTrue(s.target() == target, "A51 clear far line did not find its target");
            for (int y = 0; y < 3; y++) {
                s.block(BlockPos.containing(s.origin.add(6, y, 0)), Blocks.BEDROCK.defaultBlockState());
            }
            helper.assertTrue(s.target() == null, "A51 distant grab looked through a wall");
            var action = s.press();
            s.perform(action);
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(s.stand) == null,
                    "A51 wall-obstructed grab bound the distant target");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA51Protected", timeoutTicks = 70)
    public static void a51FarGrabRejectsBossAndOccupiedTargets(GameTestHelper helper) {
        var s = new Scene(helper);
        var boss = s.mob(EntityType.WITHER, s.origin.add(11, 0, 0));
        var target = s.mob(EntityType.COW, s.origin.add(0, 0, 11));
        var other = s.mob(EntityType.PIG, s.origin.add(0, 0, 14));
        helper.runAtTickTime(READY, () -> {
            s.aim(boss);
            helper.assertTrue(TwohGrabBlinkAbility.nativeGripFilter(s.stand, s.owner).test(boss),
                    "A51 boss witness was already excluded from the native base predicate");
            helper.assertTrue(s.target() == null, "A51 distant grab accepted a boss");
            s.aim(target);
            helper.assertTrue(s.target() == target, "A51 free living witness was not eligible");
            other.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(target);
            helper.assertTrue(LivingComponentGrab.getEntityGrabbing(target) == other && s.target() == null,
                    "A51 distant grab accepted a target in another grip");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA51Unsafe", timeoutTicks = 70)
    public static void a51UnsafeReturnHoldsAtFarPosition(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(11, 0, 0));
        helper.runAtTickTime(READY, () -> {
            s.aim(target);
            var action = s.press();
            s.perform(action);
            var grip = target.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
            var held = target.position();
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(s.stand) == target,
                    "A51 unsafe-return witness never acquired a grip");
            action.actionPerformEnd();
            grip.setGrabbedPos();
            helper.assertTrue(s.stand.position().distanceToSqr(s.origin) < 9,
                    "A51 Stand failed to return alone when the landing was unsafe");
            helper.assertTrue(target.position().distanceToSqr(held) < 1.0E-8
                            && LivingComponentGrab.getEntityGrabbing(target) == s.stand,
                    "A51 unsafe return moved or released the held target");
            helper.assertValueEqual(s.power.getAbilityCooldown("grab"), 60,
                    "A51 unsafe remote return failed to apply the extra cooldown");
            s.stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null);
            helper.assertValueEqual(TwohGrabBlinkSync.gripPosition(target, s.stand, s.origin), s.origin,
                    "A51 releasing a grip left its remote anchor installed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA51Legs", timeoutTicks = 70)
    public static void a51LegsExtendAimFrom15To25(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(20, 0, 0));
        var legs = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_legs");
        helper.runAtTickTime(READY, () -> {
            s.aim(target);
            helper.assertValueEqual(TwohGrabBlinkAbility.range(s.owner, DEFAULTS), 15.0, "A51 base grab blink range");
            helper.assertTrue(s.target() == null, "A51 starter grab exceeded 15 blocks");
            if (BuiltInRegistries.ITEM.containsKey(legs)) {
                s.owner.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(legs)));
                s.owner.tickCount = 20;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(s.owner));
                helper.assertTrue(CorpsePower.partIds(s.owner).contains(legs), "A51 no published legs fixture");
                helper.assertValueEqual(TwohGrabBlinkAbility.range(s.owner, DEFAULTS), 25.0, "A51 held legs extend reach");
                helper.assertTrue(s.target() == target, "A51 legs could not target a reachable mob at 20 blocks");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA51FrozenGrab", timeoutTicks = 70)
    public static void a51FrozenGrabKeepsTheNewGripPosition(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(11, 0, 0));
        s.floor();
        helper.runAtTickTime(READY, () -> {
            var state = s.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            int stop = -s.owner.getId();
            Vec3 waiting = new Vec3(0.25, 0.1, -0.1);
            target.setDeltaMovement(waiting);
            s.owner.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
            helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(stop, 200, 200,
                    new ChunkPos(target.blockPosition()), 2, s.owner.getId(), "a51_test", s.owner.getId(), 0)),
                    "A51 could not begin the mock time stop");
            try {
                helper.assertTrue(state.shouldFreeze(target), "A51 victim was not frozen");
                s.aim(target);
                var action = s.press();
                s.perform(action);
                action.actionPerformEnd();
                Vec3 landed = target.position();
                helper.assertTrue(landed.distanceToSqr(s.origin) < 20
                                && LivingComponentGrab.getEntityGrabbing(target) == s.stand,
                        "A51 stopped-time return did not move the held target");
                state.reconcileFrozenEntity(target);
                helper.assertTrue(target.position().distanceToSqr(landed) < 1.0E-8,
                        "A51 frozen tick restored the target's old position");
                helper.assertValueEqual(target.getDeltaMovement(), waiting, "A51 blink erased frozen momentum");
            } finally {
                state.removeInstance(stop);
                s.owner.removeEffect(ModStatusEffects.TIME_STOP);
            }
            helper.succeed();
        });
    }
    @GameTest(template = "empty", batch = "twohA51Snap")
    public static void a51SnapAndAnchorWireClearOldPosition(GameTestHelper helper) {
        var target = EntityType.COW.create(helper.getLevel());
        Vec3 location = helper.absoluteVec(new Vec3(0.5, 2, 0.5));
        target.setPos(location);
        target.lerpTo(location.x - 10, location.y, location.z, 0, 0, 3);
        Vec3 newPos = location.add(4.25, 0, 2.5);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var snap = new GrabBlinkPositionPayload(target.getId(), newPos);
            GrabBlinkPositionPayload.STREAM_CODEC.encode(buf, snap);
            var decoded = GrabBlinkPositionPayload.STREAM_CODEC.decode(buf);
            helper.assertValueEqual(decoded, snap, "A51 position payload round trip");
            decoded.apply(target);
            helper.assertTrue(target.position().equals(newPos) && target.xo == newPos.x && target.xOld == newPos.x
                            && target.lerpTargetX() == newPos.x && target.lerpTargetZ() == newPos.z,
                    "A51 snap retained an old interpolation target");
            var anchor = new GrabInPlacePayload(target.getId(), 412, location, true);
            GrabInPlacePayload.STREAM_CODEC.encode(buf, anchor);
            helper.assertValueEqual(GrabInPlacePayload.STREAM_CODEC.decode(buf), anchor, "A51 anchor payload round trip");
            helper.assertValueEqual(buf.readableBytes(), 0, "A51 payload decoding left extra bytes");
        } finally {
            buf.release();
        }
        helper.succeed();
    }

    private static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 origin;
        final TwohMockPlayer owner;
        final StandPower power;
        final StandEntity stand;
        final TwohGrabBlinkAbility ability;
        final List<Mob> targets = new ArrayList<>();
        final Map<BlockPos, BlockState> changed = new LinkedHashMap<>();

        Scene(GameTestHelper helper) {
            this(helper, 0);
        }

        Scene(GameTestHelper helper, int offsetZ) {
            this.helper = helper;
            helper.testInfo.addListener(this);
            level = helper.getLevel();
            BlockPos start = helper.absolutePos(BlockPos.ZERO);
            var chunk = new ChunkPos(start);
            origin = new Vec3(chunk.getMinBlockX() + 3.5, start.getY() + 10, chunk.getMinBlockZ() + 8.5 + offsetZ);
            owner = new TwohMockPlayer(helper);
            owner.setPos(origin);
            owner.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(owner), "A51 mock owner was not placed");
            power = PowerClass.STAND.attachGet(owner);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(owner, power), "A51 mock could not summon TWOH");
            stand = power.getSummonedStandEntity();
            power.setStamina(power.getMaxStamina());
            ability = new TwohGrabBlinkAbility(TwohUtilityAbilities.GRAB.get(),
                    new AbilityId(PowerClass.STAND, TheWorldOverHeavenAddon.STAND_ID, "grab"));
        }

        <T extends Mob> T mob(EntityType<T> type, Vec3 at) {
            T body = type.create(level);
            helper.assertTrue(body != null, "A51 test target could not be created");
            body.setPos(at);
            body.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(body), "A51 test target could not be placed");
            body.removeFreeWill();
            targets.add(body);
            return body;
        }

        void aim(Mob target) {
            Vec3 at = target.getBoundingBox().getCenter();
            owner.lookAt(Anchor.EYES, at);
            stand.lookAt(Anchor.EYES, at);
            var aim = new ActionTarget(target);
            LivingComponentAction.getComponent(owner).entityAim.setTarget(aim);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(aim);
        }

        net.minecraft.world.entity.LivingEntity target() {
            return TwohGrabBlinkAbility.distantTarget(level, owner, stand, DEFAULTS);
        }

        TwohGrabBlinkAbility.BlinkGrabAction press() {
            var click = BufferingState.clickOnly();
            ability.onKeyPress(level, owner, null, InputMethod.CLICK, 0, click);
            var action = stand.getCurStandAction();
            helper.assertTrue(click.isActionSuccess && action instanceof TwohGrabBlinkAbility.BlinkGrabAction,
                    "A51 actual Grab click did not start");
            return (TwohGrabBlinkAbility.BlinkGrabAction) action;
        }

        void perform(TwohGrabBlinkAbility.BlinkGrabAction action) {
            action.setPhaseStart(ActionPhase.PERFORM);
            action._tickAction();
        }

        void block(BlockPos pos, BlockState replacement) {
            changed.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, replacement);
        }

        void floor() {
            floor(4);
        }

        void floor(int maxX) {
            for (BlockPos pos : BlockPos.betweenClosed(
                    BlockPos.containing(origin.add(0, -1, -3)), BlockPos.containing(origin.add(maxX, -1, 3)))) {
                block(pos.immutable(), Blocks.STONE.defaultBlockState());
            }
        }

        private void close() {
            for (var target : targets) {
                TwohGrabBlinkSync.clearAnchor(target);
                target.discard();
            }
            changed.forEach(level::setBlockAndUpdate);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}