package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.impl.stands.boyiiman.BoyIIManStandPartTakenEffect;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.uniqueness.CreatureStands;

/** A creature with a Stand turns into another kind and Mandom goes back behind that: it is there once, with its one Stand. */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomTurnedCreatureGameTests {
    private static final String BATCH = "mandom_turned_";
    /** The history is as long as a rewind goes back, and some ticks more. */
    private static final int READY_TICKS = MandomRollbackGate.REWIND_TICKS + 5;
    private static final int TIMEOUT_TICKS = READY_TICKS + 60;
    private static final int LEVEL = 3;
    private static final Vec3 PLACE = new Vec3(3.5, 2.0, 2.5);
    private static final Vec3 THIRD = new Vec3(5.5, 2.0, 2.5);
    private static final Item SWORD = Items.DIAMOND_SWORD;
    private static final String WATCHER = "MandomWatcher";
    /** Between two looks at a remembered place, on a slow machine. */
    private static final int LONGEST_LOOK_TICKS = 80;

    static {
        AreaHistory.remember(MandomAddon.id("gametest_turned"),
                player -> player.getGameProfile().getName().equals(WATCHER) ? new AreaMemory(8, 200) : null);
    }

    private final GameTestHelper helper;
    private final ServerLevel level;
    private final List<UUID> bodies = new ArrayList<>();
    private final FakePlayer user;
    private Mob skeleton;
    @Nullable private WholeWorldSession mark;
    @Nullable private GameTestStandUsers.AutoCloseableScope counted;
    @Nullable private ServerPlayer watcher;

    private MandomTurnedCreatureGameTests(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        MandomRewindService.clear(level.getServer());
        user = mandomUser(new Vec3(1.5, 2.0, 2.5));
        skeleton = standUser();
    }

    private FakePlayer mandomUser(Vec3 at) {
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomTurned"));
        player.setNoGravity(true);
        player.setInvulnerable(true);
        player.setPos(helper.absoluteVec(at));
        level.addNewPlayer(player);
        bodies.add(player.getUUID());
        PowerClass.STAND.attachGet(player).setStand(MandomAddon.MANDOM.get());
        return player;
    }

    private Mob standUser() {
        Mob mob = mob(EntityType.SKELETON, PLACE);
        StandPower power = PowerClass.STAND.attachGet(mob);
        power.setStand(ModStands.BOY_II_MAN.get());
        power.setSelectedSkin(Optional.of(JojoMod.resLoc("gametest_mandom_look")));
        power.setResolveLevel(LEVEL);
        return mob;
    }

    private <M extends Mob> M mob(EntityType<M> type, Vec3 at) {
        M mob = type.create(level);
        mob.setPos(helper.absoluteVec(at));
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        helper.assertTrue(level.addFreshEntity(mob), "setup: could not add " + mob);
        bodies.add(mob.getUUID());
        return mob;
    }

    // What its Stand has of somebody else is with its Stand all the way, and once.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "effect", timeoutTicks = TIMEOUT_TICKS)
    public static void theStandAndWhatItHasTakenGoBackWithTheTurn(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> {
            Mob cow = test.mob(EntityType.COW, THIRD);
            StandPower theirs = PowerClass.STAND.attachGet(cow);
            theirs.setStand(ModStands.STAR_PLATINUM.get());
            StandInstance whole = theirs.getStandInstance().orElseThrow();
            StandInstance arms = whole.copy();
            arms.removePart(StandPart.LEGS);
            arms.removePart(StandPart.MAIN_BODY);
            whole.removePart(StandPart.ARMS);
            BoyIIManStandPartTakenEffect taken = new BoyIIManStandPartTakenEffect(arms);
            taken.withTarget(cow);
            StandPower.get(test.skeleton).userStandEffects.addEffect(taken);
            helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
                Mob stray = test.turn();
                test.assertHasTheArms(stray, cow, "The stray");
                helper.assertTrue(StandPower.get(test.skeleton).userStandEffects.getEffects().isEmpty(), "The old body kept the arms");
                helper.runAfterDelay(5, () -> test.run(() -> {
                    test.rewind();
                    LivingEntity back = test.assertBack(stray);
                    helper.runAfterDelay(2, () -> test.run(() -> {
                        test.assertHasTheArms(back, level(helper, cow), "The skeleton after the rewind");
                        test.succeed();
                    }));
                }));
            }));
        });
    }

    // It is out of the reach of the rewind by then, and stays as it is like anybody there.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "far", timeoutTicks = TIMEOUT_TICKS)
    public static void whoTurnedAndWentFarAwayIsNotThereTwice(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
            Mob stray = test.turn();
            stray.setPos(stray.position().add(0.0, MandomRollbackGate.RANGE_BLOCKS + 10.0, 0.0));
            helper.runAfterDelay(2, () -> test.run(() -> {
                test.rewind();
                helper.assertTrue(stray.isAlive() && test.level.getEntity(test.skeleton.getUUID()) == null,
                        "The stray is far away, and a skeleton is here beside it: " + test.level.getEntity(test.skeleton.getUUID()));
                test.assertGrown(stray, "The stray");
                test.succeed();
            }));
        })));
    }

    // It was out of reach six seconds ago, and goes back there as what it was.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "came", timeoutTicks = TIMEOUT_TICKS)
    public static void whoCameFromFarAwayAndTurnedIsNotGone(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> {
            Vec3 here = test.skeleton.position();
            Vec3 far = here.add(0.0, MandomRollbackGate.RANGE_BLOCKS + 10.0, 0.0);
            test.skeleton.setPos(far);
            helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
                test.skeleton.setPos(here);
                Mob stray = test.turn();
                helper.runAfterDelay(2, () -> test.run(() -> {
                    test.rewind();
                    LivingEntity back = test.assertBack(stray);
                    helper.assertTrue(back.position().distanceTo(far) < 1.0, "The skeleton is not where it was: " + back.position());
                    test.succeed();
                }));
            }));
        });
    }

    // Nobody here knows what it was six seconds ago, so it stays where it is, as it would without the turn.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "portal", timeoutTicks = TIMEOUT_TICKS)
    public static void whoCameThroughAPortalAndTurnedIsNotGone(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
            Vec3 here = test.skeleton.position();
            test.goThrough(helper.getLevel().getServer().getLevel(Level.NETHER), new Vec3(8.5, 100.0, 8.5));
            test.goThrough(test.level, here);
            helper.runAfterDelay(2, () -> test.run(() -> {
                Mob stray = test.turn();
                helper.runAfterDelay(2, () -> test.run(() -> {
                    test.rewind();
                    test.assertStays(stray);
                    test.succeed();
                }));
            }));
        })));
    }

    // What it threw away as a stray is out of reach, and was the skeleton's: neither body goes back.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "thrown", timeoutTicks = TIMEOUT_TICKS)
    public static void whoseSwordLeftTheReachStaysTurned(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> {
            test.arm();
            helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
                Mob stray = test.turn();
                test.sendFar(stray.spawnAtLocation(stray.getMainHandItem().copyAndClear()));
                helper.runAfterDelay(2, () -> test.run(() -> {
                    test.rewind();
                    test.assertStays(stray);
                    test.assertOneSword();
                    test.succeed();
                }));
            }));
        });
    }

    // Its gear is out of reach, so it stays dead, as it would without the turn.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "killed", timeoutTicks = TIMEOUT_TICKS)
    public static void whoseGearLeftTheReachAfterItsDeathDoesNotComeBackWithIt(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> {
            test.arm();
            helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
                Mob stray = test.turn();
                stray.setHealth(1.0F);
                stray.hurt(test.level.damageSources().playerAttack(test.user), 3.0F);
                List<ItemEntity> gear = test.swords();
                helper.assertTrue(stray.isDeadOrDying() && gear.size() == 1, "setup: the dead stray's sword lies there: " + gear);
                test.sendFar(gear.getFirst());
                // the dead lie there for twenty ticks
                helper.runAfterDelay(25, () -> test.run(() -> {
                    helper.assertTrue(stray.isRemoved(), "setup: the stray is still there");
                    test.rewind();
                    helper.assertTrue(test.level.getEntity(test.skeleton.getUUID()) == null && stray.isRemoved(),
                            "It is alive again: " + test.level.getEntity(test.skeleton.getUUID()));
                    test.assertOneSword();
                    test.succeed();
                }));
            }));
        });
    }

    // One died and one lost its Stand, and both Stands are with creatures out of the reach of the rewind by then.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "stand_far", timeoutTicks = TIMEOUT_TICKS)
    public static void aStandThatIsOutOfReachByNowDoesNotComeBack(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.counted = GameTestStandUsers.counted(test.level.getServer());
        test.run(() -> {
            CreatureStands.sync(test.skeleton);
            Mob cow = test.mob(EntityType.COW, THIRD);
            PowerClass.STAND.attachGet(cow).setStand(ModStands.STAR_PLATINUM.get());
            Vec3 far = THIRD.add(0.0, MandomRollbackGate.RANGE_BLOCKS + 10.0, 0.0);
            Mob first = test.mob(EntityType.HUSK, far);
            Mob second = test.mob(EntityType.HUSK, far.add(0.0, 4.0, 0.0));
            helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
                test.skeleton.discard();
                PowerClass.STAND.attachGet(first).setStand(ModStands.BOY_II_MAN.get());
                PowerClass.STAND.attachGet(cow).setStand(null);
                PowerClass.STAND.attachGet(second).setStand(ModStands.STAR_PLATINUM.get());
                helper.assertTrue(StandPower.get(first).hasPower() && StandPower.get(second).hasPower(), "setup: the husks have no Stands");
                helper.runAfterDelay(2, () -> test.run(() -> {
                    test.rewind();
                    helper.runAfterDelay(2, () -> test.run(() -> {
                        helper.assertTrue(level(helper, test.skeleton) != null, "setup: the skeleton is not back");
                        helper.assertTrue(!StandPower.get(level(helper, test.skeleton)).hasPower() && !StandPower.get(level(helper, cow)).hasPower()
                                        && StandPower.get(first).hasPower() && StandPower.get(second).hasPower(),
                                "Two creatures have one Stand, or those who stayed have lost theirs");
                        test.succeed();
                    }));
                }));
            }));
        });
    }

    // It came into the place and turned there; Mandom has it back outside, and then the place alone goes back to a moment
    // between the two, as The World Over Heaven takes it back.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "place",
            timeoutTicks = TIMEOUT_TICKS + MandomRollbackGate.REWIND_TICKS)
    public static void whoCameBackOutsideAPlaceIsNotInItAsTheStray(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> {
            AreaShape place = new AreaShape(BlockPos.containing(test.skeleton.position()), 2, 2, 1);
            Vec3 inside = test.skeleton.position();
            Vec3 outside = inside.add(0.0, 20.0, 0.0);
            test.skeleton.setPos(outside);
            test.watcher(inside.add(1.0, 0.0, 0.0));
            helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
                test.skeleton.setPos(inside);
                Mob stray = test.turn();
                helper.assertTrue(AreaHistory.rememberedTicks(test.level, place) > 0, "setup: the place is not remembered");
                helper.runAfterDelay(LONGEST_LOOK_TICKS, () -> test.run(() -> {
                    long between = test.level.getGameTime();
                    helper.runAfterDelay(2, () -> test.run(() -> {
                        test.rewind();
                        LivingEntity back = test.assertBack(stray);
                        helper.assertTrue(back.position().distanceTo(outside) < 1.0, "setup: the skeleton is back at " + back.position());
                        WorldHistory.runAtSafePoint(test.level.getServer(), () -> AreaHistory.planMoment(test.level, place,
                                (int) (test.level.getGameTime() - between), AreaRules.NONE)
                                .write(new AreaLabel(UUID.randomUUID(), MandomAddon.id("gametest_turned"), null, new CompoundTag())));
                        helper.runAfterDelay(2, () -> test.run(() -> {
                            test.assertBack(stray);
                            test.succeed();
                        }));
                    }));
                }));
            }));
        });
    }

    /** Somebody on the player list, around whom the places are remembered. */
    private void watcher(Vec3 at) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), WATCHER);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        watcher = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, watcher, cookie);
        watcher.setNoGravity(true);
        watcher.setInvulnerable(true);
        watcher.setPos(at);
    }

    // The first goes back before the skeleton was there at all, the second to a moment when it was a stray already.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "two_users",
            timeoutTicks = TIMEOUT_TICKS + MandomRollbackGate.REWIND_TICKS)
    public static void whoWasTakenAwayByOneUserComesBackForAnother(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> {
            FakePlayer second = test.mandomUser(new Vec3(1.5, 2.0, 4.5));
            test.skeleton.discard();
            helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
                test.skeleton = test.standUser();
                helper.runAfterDelay(2, () -> test.run(() -> {
                    UUID stray = test.turn().getUUID();
                    helper.runAfterDelay(8, () -> test.run(() -> {
                        test.rewind();
                        helper.assertTrue(test.level.getEntity(stray) == null && test.level.getEntity(test.skeleton.getUUID()) == null,
                                "setup: the first rewind goes behind both bodies");
                    }));
                    helper.runAfterDelay(4 + MandomRollbackGate.REWIND_TICKS, () -> test.run(() -> {
                        test.rewind(second);
                        helper.assertTrue(test.level.getEntity(stray) instanceof LivingEntity
                                && test.level.getEntity(test.skeleton.getUUID()) == null, "The stray has to be there again, and no skeleton: "
                                        + test.level.getEntity(stray) + ", " + test.level.getEntity(test.skeleton.getUUID()));
                        test.assertGrown((LivingEntity) test.level.getEntity(stray), "The stray");
                        test.succeed();
                    }));
                }));
            }));
        });
    }

    // Requiem sets such a mark by itself right before somebody else's rewind, and knows the stray only.
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = BATCH + "marked", timeoutTicks = TIMEOUT_TICKS)
    public static void whoCameBackIsNotThereBesideTheStrayOfAMark(GameTestHelper helper) {
        var test = new MandomTurnedCreatureGameTests(helper);
        test.run(() -> helper.runAfterDelay(READY_TICKS, () -> test.run(() -> {
            Mob stray = test.turn();
            var opened = WorldHistory.openWholeWorld(test.level.getServer(), WholeWorldRequest.of(
                    MandomAddon.id("gametest_turned"), null, new WholeWorldRequest.Square(test.level.dimension(),
                            stray.chunkPosition(), 0)).surviveRewinds());
            helper.assertTrue(opened.opened(), "setup: no mark: " + opened.refusal());
            test.mark = opened.session();
            helper.runAfterDelay(2, () -> test.run(() -> {
                test.rewind();
                LivingEntity back = test.assertBack(stray);
                back.setPos(back.position().add(SectionPos.SECTION_SIZE, 0.0, 0.0));
                boolean[] ran = new boolean[1];
                WorldHistory.runAtSafePoint(test.level.getServer(), () -> ran[0] = test.mark.prepareRewind(RewindRequest.EVERYTHING).run());
                helper.runAfterDelay(2, () -> test.run(() -> {
                    helper.assertTrue(ran[0], "setup: the square did not go back");
                    helper.assertTrue(test.level.getEntity(stray.getUUID()) instanceof LivingEntity
                            && test.level.getEntity(test.skeleton.getUUID()) == null, "The stray of the mark has to be there, and no skeleton: "
                                    + test.level.getEntity(stray.getUUID()) + ", " + test.level.getEntity(test.skeleton.getUUID()));
                    test.assertGrown((LivingEntity) test.level.getEntity(stray.getUUID()), "The stray");
                    test.succeed();
                }));
            }));
        })));
    }

    private void goThrough(ServerLevel into, Vec3 at) {
        skeleton = (Mob) skeleton.changeDimension(new DimensionTransition(into, at, Vec3.ZERO, 0.0F, 0.0F,
                DimensionTransition.DO_NOTHING));
        helper.assertTrue(skeleton != null && skeleton.level() == into, "setup: the skeleton did not come through");
    }

    private void arm() {
        skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(SWORD));
        skeleton.setGuaranteedDrop(EquipmentSlot.MAINHAND);
    }

    private void sendFar(ItemEntity sword) {
        bodies.add(sword.getUUID());
        sword.setNoGravity(true);
        sword.setDeltaMovement(Vec3.ZERO);
        sword.setPos(sword.position().add(0.0, MandomRollbackGate.RANGE_BLOCKS + 10.0, 0.0));
    }

    private List<ItemEntity> swords() {
        List<ItemEntity> swords = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity item && item.isAlive() && item.getItem().is(SWORD)) {
                swords.add(item);
            }
        }
        return swords;
    }

    private void assertOneSword() {
        List<Entity> with = new ArrayList<>(swords());
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && mob.getMainHandItem().is(SWORD)) {
                with.add(mob);
            }
        }
        helper.assertTrue(with.size() == 1, "The sword is there " + with.size() + " times: " + with);
    }

    private void assertStays(Mob stray) {
        helper.assertTrue(stray.isAlive() && level.getEntity(stray.getUUID()) == stray && level.getEntity(skeleton.getUUID()) == null,
                "The stray has to stay, and no skeleton to be there beside it: " + level.getEntity(stray.getUUID()) + ", "
                        + level.getEntity(skeleton.getUUID()));
        assertGrown(stray, "The stray");
    }

    private static LivingEntity level(GameTestHelper helper, LivingEntity then) {
        return (LivingEntity) helper.getLevel().getEntity(then.getUUID());
    }

    private Mob turn() {
        Mob stray = skeleton.convertTo(EntityType.STRAY, true);
        stray.setNoGravity(true);
        bodies.add(stray.getUUID());
        assertGrown(stray, "The stray");
        return stray;
    }

    private void rewind() {
        rewind(user);
    }

    private void rewind(FakePlayer by) {
        var result = MandomRewindService.rewind(level, by, null);
        helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
    }

    private LivingEntity assertBack(Mob stray) {
        helper.assertTrue(level.getEntity(skeleton.getUUID()) instanceof LivingEntity && level.getEntity(stray.getUUID()) == null,
                "The skeleton has to be there again, and the stray gone: " + level.getEntity(skeleton.getUUID()) + ", "
                        + level.getEntity(stray.getUUID()));
        LivingEntity back = (LivingEntity) level.getEntity(skeleton.getUUID());
        assertGrown(back, "The skeleton");
        return back;
    }

    private void assertGrown(LivingEntity body, String who) {
        StandPower power = StandPower.get(body);
        helper.assertTrue(power != null && power.getPowerType() == ModStands.BOY_II_MAN.get() && power.getResolveLevel() == LEVEL
                && power.getSelectedSkin().equals(Optional.of(JojoMod.resLoc("gametest_mandom_look"))), who + " has not the Stand as it was");
        List<LivingEntity> others = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity living && living != body && bodies.contains(entity.getUUID())
                    && !(entity instanceof StandEntity) && !(entity instanceof Player) && StandPower.getOptional(living)
                            .filter(other -> other.getPowerType() == ModStands.BOY_II_MAN.get()).isPresent()) {
                others.add(living);
            }
        }
        helper.assertTrue(others.isEmpty(), who + " is not the only one with the Stand: " + others);
    }

    private void assertHasTheArms(LivingEntity taker, LivingEntity loser, String who) {
        var effects = StandPower.get(taker).userStandEffects.getEffects();
        helper.assertTrue(effects.size() == 1 && effects.stream().allMatch(effect -> effect.getTarget() == loser && !effect.isStopped()),
                who + " has not the one hold on the cow's arms: " + effects);
        helper.assertTrue(!StandPower.get(loser).getStandInstance().orElseThrow().hasPart(StandPart.ARMS), "The cow has its arms besides");
    }

    private void succeed() {
        close();
        helper.succeed();
    }

    private void run(Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private void close() {
        if (mark != null) {
            mark.close();
        }
        for (UUID id : bodies) {
            Entity present = level.getEntity(id);
            if (present != null) {
                present.discard();
            }
        }
        if (counted != null) {
            counted.close();
        }
        // a rewind may have made another object of them
        ServerPlayer online = watcher != null ? level.getServer().getPlayerList().getPlayer(watcher.getUUID()) : null;
        if (online != null) {
            online.connection.disconnect(Component.literal("Mandom's scene is over"));
        }
        AreaHistory.writes(level.getServer()).stream().map(AreaEntry::label)
                .filter(label -> label.source().equals(MandomAddon.id("gametest_turned")))
                .forEach(label -> AreaHistory.forgetWrite(level.getServer(), label.id()));
        MandomRewindService.clear(level.getServer());
    }
}
