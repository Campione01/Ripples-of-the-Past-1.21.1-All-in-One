package rotp.addons.ger.gametest;

import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.evolution.GerEvolutionRise;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import rotp.addons.ger.gametest.GerEvolutionSequenceGameTests.Evolution;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.mixin.entity_like_player.npc.LivingEntityAccessor;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/** The end of the first evolution: its user goes up with Requiem, is held there, and is free again however it ends. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerEvolutionRiseGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + GerEvolutionTimeline.TOTAL + 100;
    private static final int UP = GerEvolutionTimeline.RISE_TOP + 10;
    private static final double FULL_HEIGHT = 1.5D;
    private static final double REQUIEM_HEIGHT = 2.65D;
    /** How much higher than a user of ordinary size Requiem stands where there is room. */
    private static final float REQUIEM_UP = 0.32F;
    private static final double REQUIEM_ASIDE = Math.hypot(0.94D, 0.5D);
    private static final double EPS = 1.0E-4D;

    private GerEvolutionRiseGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_held")
    public static void theUserStaysWhereTheyAreUntilTheRiseThenIsHeldInTheAirAndLetGo(GameTestHelper helper) {
        new Evolution(helper, "rise/held") {
            private Vec3 ground;
            private double lastHeight;
            private float health;

            @Override
            void beforeStart() {
                // Without it a player cannot be hurt by a player's blow, their own included.
                boolean pvp = scene.level.getServer().isPvpAllowed();
                scene.level.getServer().setPvpAllowed(true);
                scene.onClose(() -> scene.level.getServer().setPvpAllowed(pvp));
            }

            @Override
            boolean check() {
                if (elapsed == 0) {
                    ground = user.position();
                }
                health = user.getHealth();
                if (elapsed == UP) {
                    // What a client that walks on would send, and a blow
                    user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(
                            user.getX() + 0.4D, user.getY() - 0.3D, user.getZ(), 35.0F, 10.0F, false));
                    user.knockback(1.0D, 1.0D, 0.0D);
                }
                advance();
                require(!user.hasEffect(MobEffects.LEVITATION), "the evolution levitated its user at " + elapsed);
                double height = user.getY() - ground.y;
                require(Math.abs(user.getX() - ground.x) < EPS && Math.abs(user.getZ() - ground.z) < EPS,
                        "the user was moved sideways at " + elapsed + ": " + user.position());
                if (elapsed < GerEvolutionTimeline.RISE) {
                    require(height == 0.0D && state.rise() == null && !mayHang(), "the user left the ground at " + elapsed);
                    return false;
                }
                require(height >= lastHeight, "the user sank from " + lastHeight + " to " + height + " at " + elapsed);
                lastHeight = height;
                if (elapsed == UP + 1) {
                    require(user.getYRot() == 35.0F && user.getXRot() == 10.0F, "the user's look must stay free");
                    require(user.getDeltaMovement().equals(Vec3.ZERO), "a blow must not push the held user");
                }
                if (elapsed >= GerEvolutionTimeline.RISE_TOP) {
                    require(Math.abs(height - FULL_HEIGHT) < EPS, "the user must be at the top at " + elapsed
                            + ", is at " + height);
                }
                if (elapsed < GerEvolutionTimeline.TOTAL) {
                    require(state.rise() != null && mayHang(),
                            "a server without flight throws out whoever hangs in the air at " + elapsed);
                    return false;
                }
                completed(true);
                require(state.rise() == null && !mayHang(), "the finished evolution still holds its user");
                require(user.hasEffect(MobEffects.SLOW_FALLING) && user.getDeltaMovement().equals(Vec3.ZERO),
                        "the user must sink slowly and without a push: " + user.getDeltaMovement());
                DamageSource blow = user.getLastDamageSource();
                require(user.getHealth() == health - 1.0F && blow != null && blow.getEntity() == user
                                && blow.is(DamageTypeTags.IS_PLAYER_ATTACK) && blow.is(Tags.DamageTypes.IS_PHYSICAL),
                        "the end must hurt the user by one point as their own blow, from " + health + " to "
                                + user.getHealth() + " by " + blow);
                noSignOfABlow(this, health);
                return true;
            }

            private boolean mayHang() {
                return user.getAttributeValue(NeoForgeMod.CREATIVE_FLIGHT) > 0.0D;
            }
        }.start();
    }

    /** Neither for those around the user, whom the server tells of a blow as it starts hurtTime, nor on their own screen. */
    private static void noSignOfABlow(Evolution evolution, float before) {
        ServerPlayer user = evolution.user;
        evolution.require(user.hurtTime == 0, "a blow was shown to everybody");
        float shown = before;
        boolean told = false;
        for (Object packet : evolution.actor.received()) {
            if (packet instanceof ClientboundSetEntityDataPacket data && data.id() == user.getId()) {
                for (var value : data.packedItems()) {
                    if (value.id() == LivingEntityAccessor.jojo_ripples$healthData().id()) {
                        shown = (Float) value.value();
                    }
                }
            }
            else if (packet instanceof ClientboundSetHealthPacket health) {
                evolution.require(health.getHealth() >= shown, "the user's own client takes the fall from " + shown + " to "
                        + health.getHealth() + " for a blow");
                shown = health.getHealth();
                told = true;
            }
        }
        evolution.require(told && shown == user.getHealth(), "the user's own client shows " + shown + " for "
                + user.getHealth());
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_ceiling")
    public static void aCeilingStopsTheRiseAQuarterOfABlockAboveTheHead(GameTestHelper helper) {
        // 3 - 1.8 - 0.25
        ceiling(helper, "ceiling", 3, 0, 0.95D);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_no_room")
    public static void withoutRoomTheUserIsHeldOnTheGround(GameTestHelper helper) {
        ceiling(helper, "no-room", 2, 0, 0.0D);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_late_ceiling")
    public static void aCeilingThatComesOnTheWayStopsTheRiseToo(GameTestHelper helper) {
        ceiling(helper, "late-ceiling", 3, GerEvolutionTimeline.RISE + 5, 0.95D);
    }

    private static void ceiling(GameTestHelper helper, String id, int above, int atTick, double highest) {
        new Risen(helper, "rise/" + id) {
            private boolean placed;

            @Override
            boolean check() {
                if (!placed && elapsed >= atTick) {
                    // Wide enough to be over Requiem too
                    BlockPos middle = BlockPos.containing(ground).above(above);
                    for (BlockPos stone : BlockPos.betweenClosed(middle.offset(-2, 0, -2), middle.offset(2, 0, 2))) {
                        BlockPos place = stone.immutable();
                        scene.premise(scene.level.isEmptyBlock(place), "there is room for a ceiling at " + place);
                        scene.level.setBlockAndUpdate(place, Blocks.STONE.defaultBlockState());
                        scene.onClose(() -> scene.level.setBlockAndUpdate(place, Blocks.AIR.defaultBlockState()));
                    }
                    placed = true;
                }
                advance();
                double height = user.getY() - ground.y;
                require(height <= highest + EPS, "the user's head came too near to the ceiling at " + elapsed + ": "
                        + height);
                if (elapsed < GerEvolutionTimeline.TOTAL) {
                    require(elapsed < GerEvolutionTimeline.RISE || state.rise() != null, "the user was let go early");
                    return false;
                }
                require(atTick > 0 ? height > 0.0D : Math.abs(height - highest) < EPS,
                        "the user must have gone up as far as there is room: " + height);
                completed(true);
                StandEntity requiem = actor.power().getSummonedStandEntity();
                double up = requiem.getY() - ground.y;
                require(atTick > 0 ? up >= height - EPS : Math.abs(up - Math.max(above - REQUIEM_HEIGHT, 0.0D)) < EPS,
                        "Requiem must keep her head below the ceiling and her feet on the floor, is " + up + " above it");
                user.setPos(ground);
                requiem.updatePosition(user);
                require(requiem.getY() >= ground.y - EPS, "Requiem sank into the floor with her user: "
                        + (requiem.getY() - ground.y));
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_death")
    public static void deathLetsGoOfTheUser(GameTestHelper helper) {
        new Risen(helper, "rise/death", true) {
            @Override
            boolean check() {
                if (!reach(UP)) {
                    return false;
                }
                scene.premise(user.hurt(scene.level.damageSources().generic(), 1000) && !user.isAlive(), "the user dies");
                ended(Outcome.RETURNED);
                scene.owned.addAll(arrowDrops());
                require(state.rise() == null && user.getAttributeValue(NeoForgeMod.CREATIVE_FLIGHT) == 0.0D,
                        "the dead user is still held");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_logout")
    public static void loggingOutLetsGoOfTheUser(GameTestHelper helper) {
        wayOut(helper, "logout", false,
                evolution -> NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(evolution.user)));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_dimension")
    public static void changingDimensionsLetsGoOfTheUser(GameTestHelper helper) {
        wayOut(helper, "dimension", false, evolution -> NeoForge.EVENT_BUS.post(
                new PlayerEvent.PlayerChangedDimensionEvent(evolution.user, Level.OVERWORLD, Level.NETHER)));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_stand_change")
    public static void losingTheStandLetsGoOfTheUser(GameTestHelper helper) {
        wayOut(helper, "stand-change", false, evolution -> {
            evolution.scene.premise(StandPowerTransitions.replace(evolution.actor.power(),
                    evolution.actor.type().getId(), new StandInstance(ModStands.THE_WORLD.get())).applied(),
                    "The World replaces Gold Experience");
            evolution.advance();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_nullified")
    public static void nullificationLetsGoOfTheUser(GameTestHelper helper) {
        wayOut(helper, "nullified", false, evolution -> {
            GoldExperienceRequiemAddon.livingState(evolution.user).applyDisabler(UUID.randomUUID(), 20);
            evolution.advance();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_spectator")
    public static void becomingASpectatorLetsGoOfTheUser(GameTestHelper helper) {
        wayOut(helper, "spectator", false, evolution -> {
            evolution.scene.premise(evolution.user.gameMode.changeGameModeForPlayer(GameType.SPECTATOR),
                    "the user becomes a spectator");
            evolution.advance();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_rewind_ends")
    public static void aRewindToBeforeTheStartLetsGoOfTheUser(GameTestHelper helper) {
        wayOut(helper, "rewind-ends", false, evolution -> evolution.rewindBy(-5));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_rewind_goes_on")
    public static void aRewindThatLetsTheEvolutionGoOnLetsGoOfTheUserToo(GameTestHelper helper) {
        wayOut(helper, "rewind-goes-on", true, evolution -> evolution.rewindBy(5));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_teleport")
    public static void aTeleportTakesTheUserOutOfTheRise(GameTestHelper helper) {
        wayOut(helper, "teleport", true, evolution -> {
            Vec3 there = evolution.user.position().add(1.0D, 0.0D, 0.0D);
            evolution.user.connection.teleport(there.x, there.y, there.z, 0.0F, 0.0F);
            evolution.advance();
            evolution.require(evolution.user.position().distanceTo(there) < EPS, "the teleport was undone");
        });
    }

    private interface Way {
        void take(Evolution evolution);
    }

    private static void wayOut(GameTestHelper helper, String id, boolean goesOn, Way way) {
        new Risen(helper, "rise/" + id) {
            @Override
            boolean check() {
                if (!reach(UP)) {
                    return false;
                }
                scene.premise(state.rise() != null && user.getY() > ground.y + 1.0D, "the user is held in the air");
                way.take(this);
                require(state.isEvolving() == goesOn && state.rise() == null
                                && user.getAttributeValue(NeoForgeMod.CREATIVE_FLIGHT) == 0.0D,
                        "the user is still held, evolving " + state.isEvolving());
                Vec3 lower = user.position().add(0.0D, -0.5D, 0.0D);
                user.setPos(lower);
                advance();
                require(state.rise() == null && user.position().distanceTo(lower) < EPS,
                        "the user was pulled back into the air: " + user.position());
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_mount")
    public static void aRidingUserStaysOnTheirMount(GameTestHelper helper) {
        new Risen(helper, "rise/mount") {
            private Pig mount;

            @Override
            boolean check() {
                if (mount == null) {
                    mount = EntityType.PIG.create(scene.level);
                    mount.setNoAi(true);
                    mount.setNoGravity(true);
                    mount.setPos(ground);
                    scene.owned.add(mount);
                    scene.level.addFreshEntity(mount);
                    scene.premise(user.startRiding(mount, true), "the user rides");
                }
                advance();
                require(state.rise() == null && user.getVehicle() == mount, "the rider was taken up at " + elapsed);
                if (elapsed < GerEvolutionTimeline.TOTAL) {
                    return false;
                }
                completed(true);
                GerStandEntity requiem = (GerStandEntity) actor.power().getSummonedStandEntity();
                Vec3 there = GerEvolutionRise.requiemOffset(user, user.getYHeadRot(), 0.0F);
                require(requiem.risenTime(0.0F) >= 0.0F
                                && requiem.position().subtract(user.position()).distanceTo(there) < EPS,
                        "Requiem must come in beside the rider at " + there + ", is at "
                                + requiem.position().subtract(user.position()));
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_time_stop")
    public static void stoppedTimeKeepsTheUserWhereTheyAre(GameTestHelper helper) {
        new Risen(helper, "rise/time-stop") {
            private static final int STOPPED = GerEvolutionTimeline.RISE + 10;

            @Override
            boolean check() {
                if (!reach(STOPPED)) {
                    return false;
                }
                Vec3 place = user.position();
                GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, new ChunkPos(user.blockPosition()), 1, 60);
                try {
                    scene.premise(TimeStopState.shouldFreezeOnServer(user), "the user is frozen");
                    for (int i = 0; i < 10; i++) {
                        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
                    }
                    require(state.evolutionElapsed() == STOPPED && state.rise() != null && user.position().equals(place),
                            "the rise went on in stopped time");
                }
                finally {
                    stop.release();
                }
                advance();
                require(state.evolutionElapsed() == STOPPED + 1 && user.getY() > place.y,
                        "the rise must go on when time does");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_summon")
    public static void requiemComesInWhereThePictureEndsWhereverTheUserLooks(GameTestHelper helper) {
        new Requiem(helper, "rise/summon") {
            private Vec3 last;

            @Override
            void beforeStart() {
                user.getAttribute(Attributes.SCALE).setBaseValue(1.5D);
            }

            @Override
            boolean out() {
                double size = requiem.offsetFromUser.horizontalScale(user);
                Vec3 there = GerEvolutionRise.requiemOffset(user, turn, (float) (REQUIEM_UP * size));
                Vec3 now = requiem.position().subtract(user.position());
                if (last == null) {
                    requireWholeSpawnData(requiem);
                    last = now;
                    scene.premise(size > 1.0D, "the user is larger than others: " + size);
                    require(Math.abs(there.horizontalDistance() - size * REQUIEM_ASIDE) < EPS,
                            "the picture must take the user's size as the core does for a Stand's place: " + size + ", "
                                    + there);
                }
                require(now.distanceTo(last) < 0.25D, "Requiem jumped from " + last + " to " + now + " in its tick "
                        + requiem.tickCount);
                last = now;
                if (requiem.tickCount <= GerEvolutionTimeline.REQUIEM_STAYS_TICKS) {
                    require(now.distanceTo(there) < EPS && Math.abs(Mth.wrapDegrees(requiem.getYRot() - turn)) < EPS,
                            "Requiem must stay at " + there + " turned " + turn + ", is at " + now + " turned "
                                    + requiem.getYRot() + " in its tick " + requiem.tickCount + ", risen "
                                    + requiem.risenTime(0.0F) + ", action " + requiem.getCurStandAction() + ", follows "
                                    + requiem.isFollowingUser() + ", called back " + requiem.isBeingRetracted()
                                    + ", effects " + requiem.getActiveEffects());
                    return false;
                }
                if (requiem.risenTime(0.0F) >= 0.0F) {
                    return false;
                }
                require(requiem.tickCount >= GerEvolutionTimeline.REQUIEM_STAYS_TICKS
                                + GerEvolutionTimeline.REQUIEM_GOES_OVER_TICKS
                                && requiem.position().distanceTo(requiem.offsetFromUser.getPosition(user)) < EPS
                                && Math.abs(Mth.wrapDegrees(requiem.getYRot() - user.getYRot())) < EPS,
                        "Requiem must end at its usual place, is at " + now + " in its tick " + requiem.tickCount);
                return true;
            }

            private void requireWholeSpawnData(GerStandEntity requiem) {
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
                requiem.writeSpawnData(buffer);
                require(buffer.getFloat(buffer.writerIndex() - Float.BYTES) == turn,
                        "the clients must hear of the turn Requiem comes in with");
                GerStandEntity copy = GoldExperienceRequiemAddon.GER_STAND_ENTITY.get().create(scene.level);
                copy.readSpawnData(buffer);
                require(!buffer.isReadable(), "Requiem's spawn data must be read as they are written");
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_other_side")
    public static void requiemGoesBehindAUserWhoKeepsTheirStandOnTheOtherSide(GameTestHelper helper) {
        new Risen(helper, "rise/other-side") {
            private GerStandEntity requiem;
            private boolean behind;

            @Override
            void beforeStart() {
                user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standSide = HumanoidArm.LEFT;
            }

            @Override
            boolean check() {
                if (requiem == null) {
                    advance();
                    if (elapsed < GerEvolutionTimeline.TOTAL) {
                        return false;
                    }
                    completed(true);
                    requiem = (GerStandEntity) actor.power().getSummonedStandEntity();
                }
                // Left of the user and before them, in their own axes
                Vec3 now = requiem.position().subtract(user.position()).yRot(user.getYRot() * Mth.DEG_TO_RAD);
                require(now.horizontalDistance() > 0.7D, "Requiem went through the user at " + now + " in its tick "
                        + requiem.tickCount);
                if (Math.abs(now.x) < 0.3D) {
                    require(now.z < 0.0D, "Requiem went across before the user at " + now);
                    behind = true;
                }
                if (requiem.risenTime(0.0F) >= 0.0F) {
                    return false;
                }
                require(behind && Math.abs(now.x + 0.75D) < EPS && Math.abs(now.z + 0.75D) < EPS,
                        "Requiem must end behind the user on their right, is at " + now);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_order")
    public static void anOrderEndsRequiemsWayOverAtOnce(GameTestHelper helper) {
        new Requiem(helper, "rise/order") {
            @Override
            boolean out() {
                if (requiem.tickCount < GerEvolutionTimeline.REQUIEM_STAYS_TICKS + 2) {
                    return false;
                }
                scene.premise(requiem.risenTime(0.0F) > 0.0F, "Requiem is on its way over");
                actor.power().getPowerType().onUserSummonCommand(user, actor.power());
                require(requiem.getCurStandAction() != null && requiem.risenTime(0.0F) < 0.0F,
                        "a recall must not wait for Requiem to have gone over");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_repeat")
    public static void aRepeatedEvolutionDoesNotTakeTheUserUp(GameTestHelper helper) {
        new Evolution(helper, "rise/repeat") {
            private Vec3 ground;

            @Override
            void beforeStart() {
                state.embedArrow(ItemStack.EMPTY);
                ground = user.position();
            }

            @Override
            boolean check() {
                advance();
                require(state.rise() == null && user.position().equals(ground), "the repeat moved its user at " + elapsed);
                if (elapsed < GerEvolutionTimeline.REPEAT_TOTAL) {
                    return false;
                }
                completed(true);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rise_repeat_entrance")
    public static void afterARepeatRequiemComesInWhereGoldExperienceStood(GameTestHelper helper) {
        new Evolution(helper, "rise/repeat-entrance", 30.0F, false) {
            private Vec3 stood;
            private GerStandEntity requiem;
            private Vec3 last;

            @Override
            void beforeStart() {
                state.embedArrow(ItemStack.EMPTY);
            }

            @Override
            boolean check() {
                if (requiem == null) {
                    advance();
                    if (stood == null && actor.power().getSummonedStandEntity() == null) {
                        stood = goldExperience.position().subtract(user.position());
                        scene.premise(stood.horizontalDistance() > 3.0D, "Gold Experience stood before its user: " + stood);
                        // Her usual place is behind them then, seen from where she comes in.
                        user.setYRot(-60.0F);
                        user.setYHeadRot(-60.0F);
                    }
                    if (elapsed < GerEvolutionTimeline.REPEAT_TOTAL) {
                        return false;
                    }
                    completed(true);
                    requiem = (GerStandEntity) actor.power().getSummonedStandEntity();
                    last = stood;
                }
                Vec3 now = requiem.position().subtract(user.position());
                require(now.distanceTo(last) < 0.5D && now.horizontalDistance() > 0.7D,
                        "Requiem jumped or went through the user, from " + last + " to " + now + " in its tick "
                                + requiem.tickCount);
                last = now;
                if (requiem.tickCount <= GerEvolutionTimeline.REQUIEM_STAYS_TICKS) {
                    require(now.distanceTo(stood) < EPS && Math.abs(Mth.wrapDegrees(requiem.getYRot() - 30.0F)) < EPS,
                            "Requiem must come in at " + stood + ", is at " + now + " turned " + requiem.getYRot());
                }
                if (requiem.isComingIn()) {
                    require(requiem.risenTime(0.0F) < 0.0F, "nobody was in the air in a repeat");
                    return false;
                }
                require(requiem.tickCount >= GerEvolutionTimeline.REQUIEM_STAYS_TICKS
                                + GerEvolutionTimeline.REQUIEM_GOES_OVER_TICKS
                                && requiem.position().distanceTo(requiem.offsetFromUser.getPosition(user)) < EPS,
                        "Requiem must end at its usual place, is at " + now + " in its tick " + requiem.tickCount);
                return true;
            }
        }.start();
    }

    /** From the moment Requiem is there, its user looking elsewhere than when they rose. */
    private abstract static class Requiem extends Risen {
        GerStandEntity requiem;

        Requiem(GameTestHelper helper, String id) {
            super(helper, id);
        }

        /** Once in each tick of the level while Requiem is out. */
        abstract boolean out();

        @Override
        boolean check() {
            if (requiem != null) {
                return out();
            }
            if (elapsed == UP) {
                user.setYRot(turn + 90.0F);
                user.setYHeadRot(turn + 90.0F);
            }
            advance();
            if (elapsed < GerEvolutionTimeline.TOTAL) {
                return false;
            }
            completed(true);
            requiem = (GerStandEntity) actor.power().getSummonedStandEntity();
            return out();
        }
    }

    /** An evolution that is about to take its user up. */
    private abstract static class Risen extends Evolution {
        Vec3 ground;
        float turn;

        Risen(GameTestHelper helper, String id) {
            this(helper, id, false);
        }

        Risen(GameTestHelper helper, String id, boolean waitForSpawnGrace) {
            super(helper, id, 30.0F, waitForSpawnGrace);
        }

        @Override
        void takeArrow() {
            super.takeArrow();
            ground = user.position();
            turn = user.getYRot();
            elapsed = GerEvolutionTimeline.RISE - 3;
            state.skipEvolutionTo(elapsed);
        }
    }
}
