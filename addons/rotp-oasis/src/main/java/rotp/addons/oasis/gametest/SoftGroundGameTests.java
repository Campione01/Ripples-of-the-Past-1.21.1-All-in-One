package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.addons.oasis.ground.HardLand;
import rotp.addons.oasis.ground.SoftGround;
import rotp.addons.oasis.ground.Sunken;
import rotp.addons.oasis.ground.SunkenBodies;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.controls.InputMethod;

/** The soft ground as a rule for bodies: who goes down, that server and client agree on it, and that nobody stays in it. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoftGroundGameTests {
    private static final TicketType<ChunkPos> ASKED_FOR =
            TicketType.create("rotp_oasis_gametest", Comparator.comparingLong(ChunkPos::toLong));

    private SoftGroundGameTests() {}

    @GameTest(template = "empty", batch = "oasis_swim", timeoutTicks = 200)
    public static void theWearerSwimsAndTheServerFollows(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        s.clientsFrom(1, 70);
        s.at(0, user::summon);
        s.at(2, () -> user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(6, () -> {
            s.check(user.stand().isGroundSoft() && SunkenBodies.carriesSoftGround(user.player), "The ground did not go soft");
            s.check(s.depthOf(user.player) == 0, "He sank without sneaking");
            user.sneak(true);
        });
        s.at(16, () -> {
            s.check(s.depthOf(user.player) > 1.9, () -> "Ten ticks of diving took him only " + s.depthOf(user.player) + " down");
            user.sneak(false);
            user.look(90, 0);
            user.forward = 1;
        });
        double[] from = new double[1];
        s.at(22, () -> from[0] = user.player.getX());
        s.at(28, () -> {
            double swum = from[0] - user.player.getX();
            s.check(Math.abs(swum / 6 - OasisSpec.SWIM_BLOCKS_PER_TICK) < 0.01, () -> "Six ticks of swimming took him " + swum + " blocks");
            user.checkFollowed("swimming");
            s.check(user.player.getHealth() == user.player.getMaxHealth(), "He suffocated in his own ground");
            user.forward = 0;
            user.jump = true;
        });
        s.at(50, () -> user.jump = false);
        s.at(68, () -> {
            user.checkFollowed("coming up");
            s.check(Math.abs(s.depthOf(user.player)) < 0.01 && user.player.onGround(),
                    () -> "He does not stand on the ground again but at " + s.depthOf(user.player) + " below it");
            helper.succeed();
        });
    }

    // Owner, 2026-12-31: the soft ground takes nobody in while a stop of time holds its wearer
    @GameTest(template = "empty", batch = "oasis_still", timeoutTicks = 200)
    public static void whoeverMovesStandsOnAFrozenWearersGround(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        GameTestTimeStops.Held[] stop = new GameTestTimeStops.Held[1];
        Cow[] mover = new Cow[1];
        s.at(0, s.user::summon);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(6, () -> {
            s.check(s.user.stand().isGroundSoft(), "The ground did not go soft");
            stop[0] = GameTestTimeStops.hold(helper, new ChunkPos(s.feet), 3, 1200);
            mover[0] = s.mob(EntityType.COW, 3, 0);
            mover[0].addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 1200));
            s.check(StoppedTime.holds(s.user.player) && StoppedTime.movesIn(mover[0]), "The stop holds the wrong ones");
        });
        s.at(26, () -> {
            s.check(s.depthOf(mover[0]) < 0.02, () -> "A frozen wearer's ground took the cow " + s.depthOf(mover[0]) + " deep");
            stop[0].release();
        });
        s.at(56, () -> {
            s.check(s.depthOf(mover[0]) > 0.5, "The ground does not take the cow in as time resumed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_waist", timeoutTicks = 260)
    public static void anotherPlayerSinksToTheWaistAndClimbsOut(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor other = s.player(3, 0);
        s.at(0, s.user::summon);
        s.clientsFrom(1, 134);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(30, () -> {
            s.check(Math.abs(s.depthOf(other.player) - OasisSpec.SINK_MAX_BLOCKS) < 0.02,
                    () -> "He is " + s.depthOf(other.player) + " deep, not to the waist");
            s.check(other.player.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.1 * (OasisSpec.SUNK_WALK_SHARE + 0.01),
                    "He walks as if on firm ground");
            other.checkFollowed("sinking");
            other.look(0, 0);
            other.forward = 1;
        });
        s.at(45, () -> {
            other.checkFollowed("wading");
            s.check(other.player.getZ() > s.feet.getZ() + 0.6 && s.depthOf(other.player) > 0.8, "He does not wade");
            other.forward = 0;
            other.jump = true;
        });
        s.at(72, () -> {
            other.jump = false;
            other.checkFollowed("climbing");
            s.check(s.depthOf(other.player) < 0.02, () -> "A second of climbing left him " + s.depthOf(other.player) + " deep");
        });
        s.at(120, () -> {
            s.check(s.depthOf(other.player) > 0.5, "The ground does not take him again after a while");
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        // Nine ticks to rise by a tenth of a block each, and one for the server to see it.
        s.at(133, () -> {
            other.checkFollowed("the end");
            s.check(s.isFree(other.player), "The ground hardened round him");
            helper.succeed();
        });
    }

    /** Below the slabs is a storey of two blocks: whoever went through them would stand there. */
    @GameTest(template = "empty", batch = "oasis_floor", timeoutTicks = 200)
    public static void nobodySinksThroughAThinFloor(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.slabFloor();
        Actor other = s.player(3, 0);
        Cow[] cow = new Cow[1];
        double surface = s.feet.getY() + OasisScene.SLAB_FLOOR;
        s.at(0, () -> {
            s.user.put(0, OasisScene.SLAB_FLOOR, 0);
            other.put(3, OasisScene.SLAB_FLOOR, 0);
            cow[0] = s.mob(EntityType.COW, -3, 0);
            cow[0].setPos(cow[0].getX(), surface, cow[0].getZ());
            s.user.summon();
        });
        s.clientsFrom(1, 70);
        s.at(3, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(45, () -> {
            for (LivingEntity body : new LivingEntity[] { other.player, cow[0] }) {
                double depth = surface - body.getY();
                s.check(depth > 0.35 && depth < 0.5, () -> body + " is " + depth + " deep in a floor of half a block");
            }
            other.checkFollowed("in the floor");
            other.look(0, 0);
            other.forward = 1;
        });
        s.at(65, () -> {
            other.checkFollowed("wading in the floor");
            s.check(surface - other.player.getY() < 0.5, "He fell through as he walked");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_sunk_wearer", timeoutTicks = 160)
    public static void aSunkWearerWhoSoftensHisOwnGroundIsNotSlowed(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor other = s.player(3, 0);
        other.takeStand();
        s.at(0, () -> {
            s.user.summon();
            other.summon();
        });
        s.clientsFrom(1, 40);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(25, () -> {
            s.check(s.depthOf(other.player) > 0.8 && isSlowed(other), "The scene did not come about");
            other.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(28, () -> {
            s.check(SunkenBodies.carriesSoftGround(other.player) && other.stand().isGroundSoft(), "His own ground is not soft");
            s.check(!isSlowed(other), "He walks as if he were still sunk");
            helper.succeed();
        });
    }

    private static boolean isSlowed(Actor actor) {
        return actor.player.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(OasisAddon.id("sunk_walk"));
    }

    /** As Mandom puts a player back to a moment before the ground had him: the mark goes, the place too, the ground is not told. */
    @GameTest(template = "empty", batch = "oasis_end_mark", timeoutTicks = 200)
    public static void whoLosesTheMarkIsOutOnBothSides(GameTestHelper helper) {
        OasisScene s = dived(helper);
        Actor other = s.player(3, 0);
        int[] corrections = new int[2];
        s.at(24, () -> {
            s.check(s.depthOf(other.player) > 0.8, "The other did not sink");
            for (Actor actor : new Actor[] { s.user, other }) {
                actor.player.removeData(OasisAddon.SUNKEN);
                actor.player.connection.teleport(actor.player.getX(), s.feet.getY(), actor.player.getZ(), 0, 0);
            }
        });
        s.at(30, () -> {
            s.check(!s.user.stand().isGroundSoft(), "He still pays for ground he cannot dive in");
            s.check(s.isFree(s.user.player) && s.isFree(other.player), "Somebody is in the ground");
            corrections[0] = s.user.corrections;
            corrections[1] = other.corrections;
            s.user.forward = other.forward = 1;
        });
        s.at(50, () -> {
            for (Actor actor : new Actor[] { s.user, other }) {
                int before = corrections[actor == other ? 1 : 0];
                s.check(actor.corrections == before, () -> "Thrown back " + (actor.corrections - before) + " times");
                s.check(Math.abs(s.depthOf(actor.player)) < 0.01 && actor.player.getZ() > s.feet.getZ() + 1.5,
                        () -> "He walked to " + actor.player.position().subtract(Vec3.atBottomCenterOf(s.feet)));
                s.check(actor.player.position().distanceToSqr(actor.client.position()) < 1.0E-6, "Server and client do not agree");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_who", timeoutTicks = 160)
    public static void whomTheGroundTakes(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[1];
        Wolf[] own = new Wolf[1];
        Warden[] boss = new Warden[1];
        LivingEntity[] onHard = new LivingEntity[1];
        s.at(0, () -> {
            s.user.summon();
            cow[0] = s.mob(EntityType.COW, 2.5, 0);
            own[0] = s.mob(EntityType.WOLF, 0, 2.5);
            own[0].tame(s.user.player);
            boss[0] = s.mob(EntityType.WARDEN, -3, 0);
            for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(-1, -1, -5), s.feet.offset(1, -1, -3))) {
                s.place(pos.immutable(), Blocks.OBSIDIAN);
            }
            onHard[0] = s.mob(EntityType.COW, 0, -4);
        });
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(40, () -> {
            s.check(Math.abs(s.depthOf(cow[0]) - cow[0].getBbHeight() / 2) < 0.05, () -> "The cow is " + s.depthOf(cow[0]) + " deep");
            s.check(s.depthOf(own[0]) < 0.01, "His own wolf sank");
            s.check(s.depthOf(boss[0]) < 0.01, "The Warden sank");
            s.check(s.depthOf(onHard[0]) < 0.01, "Obsidian went soft");
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(60, () -> {
            s.check(s.isFree(cow[0]) && s.depthOf(cow[0]) < 0.01, () -> "The cow is left " + s.depthOf(cow[0]) + " deep in hard ground");
            helper.succeed();
        });
    }

    /** The game has a creature that goes anywhere jump whenever its feet are lower than the block they are in. */
    @GameTest(template = "empty", batch = "oasis_hunter", timeoutTicks = 220)
    public static void aCreatureOnItsWaySinksAndStaysIn(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Vindicator[] hunter = new Vindicator[1];
        double[] from = new double[1];
        double goal = s.feet.getX() - 4;
        s.at(0, () -> {
            s.user.summon();
            hunter[0] = s.mob(EntityType.VINDICATOR, 4, 3);
        });
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        for (int i = 3; i < 90; i++) {
            s.at(i, () -> hunter[0].getMoveControl().setWantedPosition(goal, s.feet.getY(), hunter[0].getZ(), 1));
        }
        s.at(28, () -> from[0] = hunter[0].getX());
        for (int i = 28; i < 90; i++) {
            int tick = i;
            s.at(i, () -> s.check(Math.abs(s.depthOf(hunter[0]) - OasisSpec.SINK_MAX_BLOCKS) < 0.05,
                    () -> "At tick " + tick + " it is " + s.depthOf(hunter[0]) + " deep"));
        }
        s.at(90, () -> {
            s.check(from[0] - hunter[0].getX() > 0.5, () -> "It went only " + (from[0] - hunter[0].getX()) + " blocks");
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(110, () -> {
            s.check(s.isFree(hunter[0]) && s.depthOf(hunter[0]) < 0.01, () -> "It is left " + s.depthOf(hunter[0]) + " deep in hard ground");
            s.check(hunter[0].getAttributeValue(Attributes.JUMP_STRENGTH) > 0.4, "It cannot jump any more");
            helper.succeed();
        });
    }

    // ---- every end brings him up

    @GameTest(template = "empty", batch = "oasis_end_off", timeoutTicks = 160)
    public static void switchedOffHeComesUp(GameTestHelper helper) {
        ends(helper, s -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
    }

    @GameTest(template = "empty", batch = "oasis_end_recall", timeoutTicks = 160)
    public static void recalledHeComesUp(GameTestHelper helper) {
        ends(helper, s -> OasisAddon.OASIS.get().forceUnsummon(s.user.player, s.user.power()));
    }

    @GameTest(template = "empty", batch = "oasis_end_stamina", timeoutTicks = 160)
    public static void outOfStaminaHeComesUp(GameTestHelper helper) {
        ends(helper, s -> s.user.power().setStamina(3));
    }

    @GameTest(template = "empty", batch = "oasis_end_death", timeoutTicks = 160)
    public static void deadHeLiesOnTheGround(GameTestHelper helper) {
        ends(helper, s -> s.user.player.hurt(s.user.player.damageSources().fellOutOfWorld(), 1000));
    }

    @GameTest(template = "empty", batch = "oasis_end_logout", timeoutTicks = 160)
    public static void whoLeavesIsSavedOnTheGround(GameTestHelper helper) {
        OasisScene s = dived(helper);
        Cow[] cow = new Cow[1];
        s.at(3, () -> cow[0] = s.mob(EntityType.COW, 2.5, 0));
        s.at(24, () -> {
            s.check(s.depthOf(cow[0]) > 0.5, "The cow did not sink");
            s.user.player.connection.onDisconnect(new DisconnectionDetails(Component.literal("He leaves")));
            // The player of his next log-in, read from the file that was written now.
            ServerPlayer again = new ServerPlayer(s.level.getServer(), s.level, s.user.player.getGameProfile(), ClientInformation.createDefault());
            s.check(s.level.getServer().getPlayerList().load(again).isPresent(), "He was not saved");
            s.check(s.isFree(again) && Math.abs(s.depthOf(again)) < 0.01, () -> "He comes back " + s.depthOf(again) + " below the ground");
        });
        s.at(40, () -> {
            s.check(s.isFree(cow[0]) && s.depthOf(cow[0]) < 0.01, "The cow stays in the ground of somebody who has left");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_end_world", timeoutTicks = 160)
    public static void inAnotherWorldNobodyIsInTheGround(GameTestHelper helper) {
        OasisScene s = dived(helper);
        Cow[] cow = new Cow[1];
        s.at(3, () -> cow[0] = s.mob(EntityType.COW, 2.5, 0));
        s.at(24, () -> {
            s.check(s.depthOf(cow[0]) > 0.5, "The cow did not sink");
            ServerLevel nether = s.level.getServer().getLevel(Level.NETHER);
            Vec3 there = Vec3.atBottomCenterOf(s.feet.atY(100));
            s.user.player.changeDimension(new DimensionTransition(nether, there, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
            s.check(s.user.player.level() == nether && Sunken.find(s.user.player) == null, "He took the soft ground along");
        });
        s.at(40, () -> {
            s.check(s.isFree(cow[0]) && s.depthOf(cow[0]) < 0.01, "The cow stays in the ground of somebody who has left the world");
            s.check(Sunken.find(s.user.player) == null, "The ground there went soft by itself");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_end_nullified", timeoutTicks = 160)
    public static void nullifiedHeComesUp(GameTestHelper helper) {
        ends(helper, s -> {
            StandNullificationEvent.post(s.player(4, 4).player, s.user.player.position(), 8, OasisAddon.id("test"));
            s.check(OasisAddon.controller(s.user.player) == null, "The suit is still on");
        });
    }

    /** What the end of a time erase does: it puts bodies elsewhere, and asks for room with the shapes they feel. */
    @GameTest(template = "empty", batch = "oasis_end_carried", timeoutTicks = 200)
    public static void whoIsCarriedOffInTheGroundComesUp(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor other = s.player(0, 2);
        Cow[] cow = new Cow[1];
        s.at(0, () -> {
            s.user.put(-5, 0);
            s.user.summon();
            cow[0] = s.mob(EntityType.COW, 0, -2);
        });
        s.clientsFrom(1, 80);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(30, () -> {
            s.check(s.depthOf(cow[0]) > 0.5 && s.depthOf(other.player) > 0.8, "They did not sink");
            cow[0].moveTo(cow[0].getX() + 5, cow[0].getY(), cow[0].getZ());
            other.player.connection.teleport(other.player.getX() + 5, other.player.getY(), other.player.getZ(), 0, 0);
            s.check(!s.level.noBlockCollision(null, cow[0].getBoundingBox()), "The cow is not in the ground there");
        });
        s.at(75, () -> {
            s.check(s.user.stand().isGroundSoft(), "The ground went hard by itself");
            s.check(s.isFree(cow[0]) && Math.abs(s.depthOf(cow[0])) < 0.01, () -> "The cow is left " + s.depthOf(cow[0]) + " deep");
            s.check(s.isFree(other.player) && Math.abs(s.depthOf(other.player)) < 0.01,
                    () -> "The player is left " + s.depthOf(other.player) + " deep");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_off_ground", timeoutTicks = 200)
    public static void offTheGroundItHardensAndSoftItCatchesHim(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        s.at(0, user::summon);
        s.clientsFrom(1, 130);
        s.at(2, () -> user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(4, () -> user.lift(10, false));
        s.at(38, () -> {
            s.check(user.stand().isGroundSoft(), "A fall of a second hardened the ground");
            s.check(user.player.onGround() && s.depthOf(user.player) == 0, () -> "He has not landed but is at " + -s.depthOf(user.player));
            s.check(user.player.getHealth() == user.player.getMaxHealth(), () -> "Soft ground left him " + user.player.getHealth());
            user.lift(3, true);
        });
        s.at(70, () -> s.check(user.stand().isGroundSoft(), "It hardened too soon"));
        s.at(84, () -> {
            s.check(!user.stand().isGroundSoft(), "Two seconds in the air left it soft");
            user.lift(7, false);
        });
        s.at(125, () -> {
            s.check(user.player.onGround(), () -> "He is still " + -s.depthOf(user.player) + " above the ground, his client at " + user.client.position());
            // Ten blocks, six of them safe. What he has healed since is less than what is asked for.
            s.check(user.player.getHealth() < user.player.getMaxHealth() - 1, () -> "Hard ground left him " + user.player.getHealth());
            user.checkFollowed("falling");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_claim_wade", timeoutTicks = 200)
    public static void whoIsSunkStopsAtProtectedLandOnBothSides(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor other = s.player(0, 3);
        // The columns from four blocks east on are somebody else's.
        int border = Math.floorDiv(s.feet.getX(), 4) * 4 + 4;
        Consumer<LivingDestroyBlockEvent> claim = event -> {
            if (event.getEntity() == s.user.player && event.getPos().getX() >= border) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingDestroyBlockEvent.class, claim);
        s.at(0, s.user::summon);
        s.clientsFrom(1, 130);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(25, () -> {
            s.check(s.depthOf(other.player) > 0.8, "He did not sink");
            other.look(-90, 0);
            other.forward = 1;
        });
        s.at(125, () -> {
            NeoForge.EVENT_BUS.unregister(claim);
            other.checkFollowed("at the border");
            HardLand shown = s.user.stand().hardLand();
            s.check(shown.test(new BlockPos(border, s.feet.getY() - 1, s.feet.getZ()))
                    && !shown.test(new BlockPos(border - 1, s.feet.getY() - 1, s.feet.getZ())), "Others are shown waves on the wrong land");
            s.check(other.player.getX() > border - 0.5 && other.player.getX() < border, () -> "He stands at "
                    + (other.player.getX() - border) + " from the border");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_end_stop", timeoutTicks = 160)
    public static void aStoppingServerLeavesNobodyBelow(GameTestHelper helper) {
        OasisScene s = dived(helper);
        Cow[] cow = new Cow[1];
        s.at(3, () -> cow[0] = s.mob(EntityType.COW, 2.5, 0));
        s.at(24, () -> {
            s.check(s.depthOf(cow[0]) > 0.5, "The cow did not sink");
            SunkenBodies.onServerStopping(new ServerStoppingEvent(s.level.getServer()));
            s.check(s.isFree(s.user.player) && s.isFree(cow[0]), "Somebody would be saved in the ground");
            helper.succeed();
        });
    }

    /** A chunk that went with somebody in the ground, or a server that broke down. */
    @GameTest(template = "empty", batch = "oasis_end_load", timeoutTicks = 160)
    public static void whoIsLoadedInTheGroundComesUp(GameTestHelper helper) {
        OasisScene s = dived(helper);
        Cow[] cow = new Cow[2];
        s.at(3, () -> cow[0] = s.mob(EntityType.COW, 2.5, 0));
        s.at(24, () -> {
            CompoundTag saved = new CompoundTag();
            s.check(cow[0].save(saved), "The cow cannot be saved");
            cow[0].discard();
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
            cow[1] = (Cow) EntityType.create(saved, s.level).orElseThrow();
            s.remember(cow[1]);
            s.check(s.depthOf(cow[1]) > 0.5 && s.level.addFreshEntity(cow[1]), "The cow was not loaded where it was");
        });
        s.at(27, () -> {
            s.check(s.isFree(cow[1]) && s.depthOf(cow[1]) < 0.01, () -> "The cow is loaded " + s.depthOf(cow[1]) + " deep in hard ground");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_end_rewind", timeoutTicks = 160)
    public static void aRewindIntoTheGroundLeavesNobodyThere(GameTestHelper helper) {
        OasisScene s = dived(helper);
        Cow[] cow = new Cow[1];
        CompoundTag then = new CompoundTag();
        s.at(3, () -> cow[0] = s.mob(EntityType.COW, 2.5, 0));
        s.at(24, () -> {
            s.check(s.depthOf(cow[0]) > 0.5, "The cow did not sink");
            cow[0].saveWithoutId(then);
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(40, () -> {
            s.check(s.isFree(cow[0]), "The cow did not come up");
            cow[0].load(then);
            s.check(s.depthOf(cow[0]) > 0.5, "The cow was not put back into the ground");
            RewindAppliedEvent.post(null, s.level, s.level.getGameTime() - 16, AABB.ofSize(cow[0].position(), 8, 8, 8), OasisAddon.id("test"));
        });
        s.at(43, () -> {
            s.check(s.isFree(cow[0]) && s.depthOf(cow[0]) < 0.01, "The rewind left the cow in hard ground");
            helper.succeed();
        });
    }

    /** The core's own whole-world rewind: everybody but its players is a new object afterwards. */
    @GameTest(template = "empty", batch = "oasis_end_world_rewind", timeoutTicks = 300)
    public static void aRewindOfTheWholeWorldLeavesNobodyInTheGround(GameTestHelper helper) {
        OasisScene s = dived(helper);
        Cow[] cow = new Cow[1];
        WholeWorldSession[] session = new WholeWorldSession[1];
        boolean[] done = new boolean[1];
        s.at(3, () -> cow[0] = s.mob(EntityType.COW, 2.5, 0));
        s.at(24, () -> {
            s.check(s.depthOf(cow[0]) > 0.5, "The cow did not sink");
            var mark = WorldHistory.openWholeWorld(s.level.getServer(), WholeWorldRequest.of(OasisAddon.id("test"), null));
            s.check(mark.opened(), () -> "No mark: " + mark.refusal());
            session[0] = mark.session();
        });
        s.at(26, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(44, () -> {
            s.check(s.isFree(cow[0]), "The cow did not come up");
            s.check(WorldHistory.runAtSafePoint(s.level.getServer(), () -> {
                var rewind = session[0].prepareRewind(RewindRequest.EVERYTHING);
                done[0] = rewind.ready() && rewind.run();
            }), "The rewind was not taken");
        });
        s.at(49, () -> {
            session[0].close();
            s.check(done[0], "The world was not rewound");
            s.check(s.level.getEntity(cow[0].getUUID()) instanceof Cow, "The cow is gone");
            Cow back = (Cow) s.level.getEntity(cow[0].getUUID());
            s.remember(back);
            s.check(back != cow[0], "The cow was not put back");
            s.check(s.isFree(back) && s.depthOf(back) < 0.01, () -> "The cow is left " + s.depthOf(back) + " deep in hard ground");
            helper.succeed();
        });
    }

    private static OasisScene dived(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.at(0, s.user::summon);
        s.clientsFrom(1, 60);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(5, () -> s.user.sneak(true));
        s.at(18, () -> s.user.sneak(false));
        s.at(23, () -> {
            s.check(s.depthOf(s.user.player) > 1.9 && Sunken.find(s.user.player).isInside(), "He is not in the ground");
            s.user.checkFollowed("before the end");
        });
        return s;
    }

    private static void ends(GameTestHelper helper, Consumer<OasisScene> end) {
        OasisScene s = dived(helper);
        s.at(24, () -> end.accept(s));
        s.at(28, () -> {
            s.check(s.isFree(s.user.player), () -> "The ground hardened round him at " + s.depthOf(s.user.player));
            s.check(Math.abs(s.depthOf(s.user.player)) < 0.1, () -> "He came up " + -s.depthOf(s.user.player) + " above the ground");
            helper.succeed();
        });
    }

    // ---- what stays hard

    @GameTest(template = "empty", batch = "oasis_claim", timeoutTicks = 160)
    public static void landHeMayNotChangeStaysHard(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        // As a claim answers for the player it does not know.
        Consumer<LivingDestroyBlockEvent> claim = event -> {
            if (event.getEntity() == s.user.player) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingDestroyBlockEvent.class, claim);
        s.at(0, s.user::summon);
        s.clientsFrom(1, 40);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(5, () -> s.user.sneak(true));
        s.at(30, () -> {
            NeoForge.EVENT_BUS.unregister(claim);
            s.check(s.user.stand().isGroundSoft(), "The move itself was refused");
            s.check(s.depthOf(s.user.player) == 0, () -> "He dived " + s.depthOf(s.user.player) + " into somebody else's land");
            s.user.checkFollowed("on claimed land");
            helper.succeed();
        });
    }

    // Land that is asked for and still being made counts as loaded, and a look at its blocks holds the server up until it is there.
    @GameTest(template = "empty", batch = "oasis_unmade_land", timeoutTicks = 160)
    public static void nobodyWaitsForLandStillBeingMade(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        ServerChunkCache chunks = s.level.getChunkSource();
        ChunkPos land = new ChunkPos(s.feet.offset(65536, 0, 0));
        BlockPos middle = land.getMiddleBlockPosition(s.feet.getY());
        // The game makes the land a body stands on, so the wearer stands on the first block beside it.
        ChunkPos beside = new ChunkPos(land.x + 1, land.z);
        BlockPos rim = beside.getBlockAt(0, s.feet.getY(), 8);
        Consumer<LivingDestroyBlockEvent> claim = event -> {
            if (event.getEntity() == s.user.player) {
                event.setCanceled(true);
            }
        };
        s.at(0, s.user::summon);
        s.at(3, () -> {
            Cow cow = EntityType.COW.create(s.level);
            cow.moveTo(Vec3.atBottomCenterOf(middle));
            AABB inTheGround = cow.getBoundingBox().move(0, -1, 0);
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingDestroyBlockEvent.class, claim);
            try {
                Method update = ServerChunkCache.class.getDeclaredMethod("runDistanceManagerUpdates");
                update.setAccessible(true);
                s.level.getChunk(beside.x, beside.z);
                s.user.player.moveTo(Vec3.atBottomCenterOf(rim));
                chunks.addRegionTicket(ASKED_FOR, land, 0, land);
                update.invoke(chunks);
                s.check(s.level.hasChunkAt(middle) && chunks.getChunkNow(land.x, land.z) == null,
                        () -> "Setup: the land must be asked for and not there yet; asked for " + s.level.hasChunkAt(middle)
                                + ", there " + (chunks.getChunkNow(land.x, land.z) != null));
                s.check(!SoftGround.touches(s.level, inTheGround, HardLand.NONE)
                        && Double.isNaN(SoftGround.surface(s.level, cow.getBoundingBox(), 0, HardLand.NONE))
                        && SoftGround.underFoot(s.level, cow, HardLand.NONE) == null, "Land that is not there is soft");
                HardLand asked = hardLandRound(s.user);
                s.check(asked.test(rim) && !asked.test(rim.west()), "Not only the land that is there was asked about");
                s.check(chunks.getChunkNow(land.x, land.z) == null, "The server waited for the land");

                s.level.getChunk(land.x, land.z);
                s.level.setBlockAndUpdate(middle.below(), Blocks.STONE.defaultBlockState());
                s.check(SoftGround.touches(s.level, inTheGround, HardLand.NONE)
                        && SoftGround.surface(s.level, cow.getBoundingBox(), 0, HardLand.NONE) == middle.getY()
                        && SoftGround.underFoot(s.level, cow, HardLand.NONE) != null, "Finished land is not soft");
                s.check(hardLandRound(s.user).test(rim.west()),"Nobody was asked about finished land");
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("ServerChunkCache.runDistanceManagerUpdates is not reachable", e);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(claim);
                s.user.put(0, 0);
                chunks.removeRegionTicket(ASKED_FOR, land, 0, land);
            }
            helper.succeed();
        });
    }

    private static HardLand hardLandRound(Actor wearer) {
        return SunkenBodies.softenPlace(wearer.stand(), wearer.player, wearer.player.position(), 1, () -> false);
    }

    @GameTest(template = "empty", batch = "oasis_hard", timeoutTicks = 160)
    public static void hardBlocksStopTheWearer(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        s.at(0, () -> {
            s.user.summon();
            for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(-2, -3, -2), s.feet.offset(2, -3, 2))) {
                s.place(pos.immutable(), Blocks.OBSIDIAN);
            }
        });
        s.clientsFrom(1, 40);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(5, () -> s.user.sneak(true));
        s.at(35, () -> {
            s.check(Math.abs(s.depthOf(s.user.player) - 2) < 0.01, () -> "He is " + s.depthOf(s.user.player) + " deep, not on the obsidian");
            s.user.checkFollowed("on the obsidian");
            helper.succeed();
        });
    }

    // ---- the suit

    @GameTest(template = "empty", batch = "oasis_suit", timeoutTicks = 120)
    public static void theSuitGivesAndTakes(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        double[] before = new double[2];
        s.at(0, () -> {
            before[0] = s.user.player.getAttributeValue(Attributes.MOVEMENT_SPEED);
            before[1] = s.user.player.getAttributeValue(Attributes.JUMP_STRENGTH);
            s.user.summon();
        });
        s.at(3, () -> {
            s.check(s.user.player.getArmorValue() == 8, () -> "The suit alone gives " + s.user.player.getArmorValue());
            s.check(Math.abs(s.user.player.getAttributeValue(Attributes.MOVEMENT_SPEED) / before[0] - 1.4) < 1.0E-3, "He is not faster by 40 %");
            s.check(Math.abs(s.user.player.getAttributeValue(Attributes.JUMP_STRENGTH) - before[1] - 0.2) < 1.0E-3, "He jumps no higher");
            OasisAddon.OASIS.get().forceUnsummon(s.user.player, s.user.power());
        });
        s.at(5, () -> {
            s.check(s.user.player.getArmorValue() == 0
                    && s.user.player.getAttributeValue(Attributes.MOVEMENT_SPEED) == before[0]
                    && s.user.player.getAttributeValue(Attributes.JUMP_STRENGTH) == before[1], "Something of the suit is left on him");
            helper.succeed();
        });
    }
}
