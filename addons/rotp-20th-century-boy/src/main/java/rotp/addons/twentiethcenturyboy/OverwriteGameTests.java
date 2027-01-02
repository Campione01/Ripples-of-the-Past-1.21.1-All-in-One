package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.twentiethcenturyboy.DefenseGameTests.Scene;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteGameTests {
    private static final String GUARD = "20thcb_mobile_guard";
    private static final String BREAK = "20thcb_ground_break";
    private static final String STASIS = "mob_ground_stasis";
    private static final String ZONE = "ground_conduction_zone";

    private OverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twenty_overwrite_registration")
    public static void overwriteRegistration(GameTestHelper helper) {
        var registry = OverwriteProviders.snapshot();
        schema(helper, registry, GUARD, SubjectRef.Kind.SELF, "mobile", "armor");
        schema(helper, registry, BREAK, SubjectRef.Kind.PLAYER, "release", "kneel");
        schema(helper, registry, STASIS, SubjectRef.Kind.MOB, "stasis", "strip");
        schema(helper, registry, ZONE, SubjectRef.Kind.AREA, "ground", "reflect");
        helper.succeed();
    }

    private static void schema(GameTestHelper helper, OverwriteProviders.Snapshot registry, String name,
            SubjectRef.Kind target, String... modes) {
        var registration = registry.find(id(name));
        helper.assertTrue(registration.isPresent(), "Missing handler " + id(name));
        var handler = registration.orElseThrow();
        var operation = id("sbr/" + name);
        helper.assertTrue(handler.owner().equals("rotp_20thcenturyboy")
                && handler.schemas().keySet().equals(Set.of(operation)), "Wrong owner or operation for " + name);
        var schema = handler.schemas().get(operation);
        helper.assertTrue(schema.receiptVersion() == 1 && schema.modes().keySet().equals(Set.of(modes)),
                "Wrong receipt version or modes for " + operation);
        for (String key : modes) {
            var mode = schema.modes().get(key);
            helper.assertTrue(mode.targets().equals(Set.of(target)) && mode.magnitude().isEmpty()
                    && mode.selfAccess() == OperationSchema.SelfAccess.DIRECT && mode.shapes().isEmpty()
                    && mode.inputs().isEmpty() && schema.accepts(target, parameters(key)),
                    "Invalid schema for " + operation + "/" + key);
        }
        helper.assertTrue(!schema.accepts(target, parameters("")), "Accepted a missing option for " + operation);
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_guard", timeoutTicks = 300)
    public static void mobileGuard(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        ServerPlayer writer = s.user;
        equipWriter(s, writer);
        s.at(0, () -> {
            double speed = writer.getAttributeValue(Attributes.MOVEMENT_SPEED);
            Cow witness = cow(s, 2, 0);
            refuse(s, entity(writer, GUARD, "mobile", witness));
            s.check(!locked(writer) && !locked(witness), "A refused self write lent the suit to a stranger");
            for (String leg : List.of("left_leg", "right_leg")) {
                var oneLeg = apply(s, entity(writer, GUARD, "mobile", writer, leg), 200);
                checkSpeed(s, speed, 0.4);
                oneLeg.undo(s);
            }
            var legs = apply(s, entity(writer, GUARD, "mobile", writer, "left_leg", "right_leg"), 400);
            checkSpeed(s, speed, 0.75);
            legs.undo(s);
            var parts = LivingOverwrite.CORPSE_PARTS;
            var allButOne = parts.subList(1, parts.size()).toArray(String[]::new);
            var almost = apply(s, entity(writer, GUARD, "mobile", writer, allButOne), 400);
            checkSpeed(s, speed, 0.75);
            almost.undo(s);
            var peak = apply(s, entity(writer, GUARD, "mobile", writer, parts.toArray(String[]::new)), 600);
            checkSpeed(s, speed, 1);
            peak.undo(s);
            var armor = apply(s, entity(writer, GUARD, "armor", writer), 200);
            s.check(movementLocked(writer) && mobileSpeed(writer) == 0, "Borrowed armor allowed walking");
            s.blockedHit(writer.damageSources().generic(), 4);
            walk(s, 0.025, 0, false);
            armor.undo(s);
            s.check(!locked(writer) && !defending(writer), "Borrowed armor survived undo");
            s.exposedHit();

            var mobile = apply(s, entity(writer, GUARD, "mobile", writer), 200);
            helper.runAfterDelay(3, () -> {
                checkSpeed(s, speed, 0.4);
                s.blockedHit(writer.damageSources().generic(), 4);
                s.check(LivingHandUseBlockers.isBlocked(writer, InteractionHand.MAIN_HAND)
                        && LivingHandUseBlockers.isBlocked(writer, InteractionHand.OFF_HAND),
                        "Mobile defense freed a hand");
                writer.attack(witness);
                s.check(witness.getHealth() == witness.getMaxHealth(), "The mobile wearer could attack");
                walk(s, 0.025, 0, true);
                walk(s, 0, 0.42, false);
                // Walking climbs a slab. The same rise where nothing holds the feet is a jump.
                s.place(s.feet.east(), Blocks.SMOOTH_STONE_SLAB);
                walk(s, -0.25, 0.5, false);
                walk(s, 0.25, 0.5, true);
            });
            helper.runAfterDelay(199, () -> checkSpeed(s, speed, 0.4));
            helper.runAfterDelay(201, () -> {
                s.check(!locked(writer) && !worn(writer) && mobileSpeed(writer) == 0
                        && Math.abs(writer.getAttributeValue(Attributes.MOVEMENT_SPEED) - speed) < 1E-6
                        && s.power.getPowerType() == ModStands.STAR_PLATINUM.get(),
                        "Expired mobile defense left a restriction or changed the writer's Stand");
                mobile.expire(s);
                s.exposedHit();
                helper.succeed();
            });
        });
    }

    private static void checkSpeed(Scene s, double baseline, double fraction) {
        s.check(locked(s.user) && defending(s.user) && !movementLocked(s.user) && !anchored(s.user)
                && Math.abs(mobileSpeed(s.user) - fraction) < 1E-6
                && Math.abs(s.user.getAttributeValue(Attributes.MOVEMENT_SPEED) - baseline * fraction) < 1E-6
                && s.power.getPowerType() == ModStands.STAR_PLATINUM.get() && !s.power.isSummoned(),
                "Guard changed the Stand, movement policy or speed at " + fraction);
    }

    private static void walk(Scene s, double dx, double dy, boolean allowed) {
        ServerPlayer player = s.user;
        player.setDeltaMovement(Vec3.ZERO);
        player.connection.tick();
        Vec3 from = player.position();
        Vec3 to = from.add(dx, dy, 0);
        s.correction = -1;
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, dy == 0 || allowed));
        s.check((s.correction < 0) == allowed && player.position().distanceToSqr(allowed ? to : from) < 1E-8,
                "Movement packet disagreed with the guard for step " + dx + ", " + dy);
        if (!allowed) {
            player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(s.correction));
        }
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_break", timeoutTicks = 115)
    public static void groundBreak(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var writer = new FakePlayer(s.level, new GameProfile(UUID.randomUUID(), "GroundWriter"));
        s.place(s.feet.west(2).below(), Blocks.OBSIDIAN);
        writer.moveTo(Vec3.atBottomCenterOf(s.feet.west(2)));
        writer.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        s.level.addNewPlayer(writer);
        s.spawned.add(writer);
        StandPower power = equipWriter(s, writer);
        s.at(0, s::summon);
        s.at(3, () -> {
            var release = entity(writer, BREAK, "release", s.user, "right_eye");
            refuse(s, withoutContact(release));
            power.setStamina(120);
            plan(s, entity(writer, BREAK, "release", s.user), 100);
            var ready = plan(s, release, 240);
            var stamina = ResourceLocation.parse("jojo_ripples:stand_stamina");
            s.check(ready.price().resourceCosts().equals(Map.of(stamina, 40D))
                    && power.getStamina() == 120 && defending(s.user) && !groundBanned(s.user),
                    "Preview charged stamina, released the wearer or quoted the wrong price");
            power.setStamina(20);
            s.check(provider(release).apply(context(release, ready), ready) instanceof Refusal
                    && power.getStamina() == 20 && defending(s.user) && !groundBanned(s.user),
                    "An underfunded commit charged the writer or broke the victim's brace");
            power.setStamina(120);
            var broken = apply(s, release, 240);
            s.check(power.getStamina() == 80 && !s.power.isSummoned() && !worn(s.user) && groundBanned(s.user),
                    "Release failed or did not charge exactly 40 stamina");
            // Wait out normal dismissal recovery so only the overwrite can prevent a fresh summon.
            helper.runAfterDelay(6, () -> {
                STAND.get().onUserSummonCommand(s.user, s.power);
                s.check(!s.power.isSummoned() && !s.available(DEFENSE) && groundBanned(s.user),
                        "The command or brace action bypassed the ban");
                float paid = power.getStamina();
                broken.undo(s);
                s.check(!groundBanned(s.user) && s.power.isSummoned() && worn(s.user) && power.getStamina() == paid,
                        "Undo lost the original brace or refunded stamina");
                STAND.get().forceUnsummon(s.user, s.power);
                s.check(StandPowerTransitions.extract(s.power, STAND.getId()).applied(), "Could not remove the suit");
                helper.runAfterDelay(6, () -> {
                    s.check(!locked(s.user) && !s.power.hasPower(), "The kneel fixture still has native protection");
                    power.setStamina(120);
                    plan(s, entity(writer, BREAK, "kneel", s.user), 100);
                    var kneel = apply(s, entity(writer, BREAK, "kneel", s.user, "left_eye"), 200);
                    s.check(power.getStamina() == 80 && anchored(s.user) && movementLocked(s.user) && defending(s.user)
                            && PowerEffectImmunity.isImmune(s.user, writer, PowerEffectImmunity.Kind.DISPLACEMENT),
                            "A player without the suit did not kneel or the price was not paid once");
                    walk(s, 0.025, 0, false);
                    kneel.expire(s);
                    s.check(!locked(s.user) && !defending(s.user) && !s.power.hasPower() && power.getStamina() == 80
                            && !PowerEffectImmunity.isImmune(s.user, writer, PowerEffectImmunity.Kind.DISPLACEMENT),
                            "Kneel expiry left a suit, a lock or an incorrect balance");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_stasis", timeoutTicks = 200)
    public static void mobGroundStasis(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        equipWriter(s, s.user);
        s.at(0, () -> {
            Cow target = cow(s, 2, 0);
            Cow far = cow(s, -8, -8);
            var boss = grounded(s, EntityType.WITHER, 2, 2);

            var strip = entity(s.user, STASIS, "strip", target);
            target.invulnerableTime = 18;
            refuse(s, withoutContact(strip));
            s.check(target.invulnerableTime == 18 && !locked(target), "Missing contact still removed immunity");
            var stripped = apply(s, strip, 300);
            s.check(target.invulnerableTime == 0 && !locked(target), "Strip did not expose the target");
            stripped.undo(s);
            s.check(target.invulnerableTime == 18, "Immediate undo did not restore the unused immunity frames");
            target.invulnerableTime = 0;
            s.check(target.hurt(target.damageSources().generic(), 2)
                    && !target.hurt(target.damageSources().generic(), 2),
                    "The control hit did not establish ordinary damage immunity");
            var exposed = apply(s, strip, 300);
            float hurt = target.getHealth();
            s.check(target.hurt(target.damageSources().generic(), 2) && target.getHealth() < hurt,
                    "Strip did not let a second equal hit through");
            exposed.undo(s);
            target.invulnerableTime = 0;
            target.setDeltaMovement(Vec3.ZERO);

            var single = apply(s, entity(s.user, STASIS, "stasis", target), 300);
            s.check(locked(target) && defending(target) && !locked(boss), "Base stasis spread to a second mob");
            single.undo(s);
            s.check(!locked(target) && !defending(target), "Single-target stasis survived undo");
            var group = entity(s.user, STASIS, "stasis", target, "head");
            Cow edge = cow(s, -7, -5);
            var few = plan(s, group, 600);
            s.check(few.participants().size() == 3, "Head ignored the twelve-block boundary before hitting the cap");
            var members = List.of(target, boss, edge, cow(s, 0, 2), cow(s, 4, 0), cow(s, -1, -2));
            Cow seventh = cow(s, -8, -6);
            var ready = plan(s, group, 600);
            s.check(ready.participants().size() == 6 && members.stream().noneMatch(TwentiethCenturyBoyAddon::locked),
                    "Head preview mutated a mob or selected the wrong count");
            for (LivingEntity mob : members) {
                var member = subject(SubjectRef.Kind.MOB, mob);
                long duration = ready.participants().stream().filter(p -> p.subject().equals(member))
                        .mapToLong(p -> p.durationTicks().orElse(ready.durationTicks())).findFirst().orElse(-1);
                s.check(duration == (mob == boss ? 100 : 600), "Incorrect Head duration for " + mob.getType());
            }
            s.check(provider(group).apply(context(withoutContact(group), ready), ready) instanceof Refusal
                    && members.stream().noneMatch(TwentiethCenturyBoyAddon::locked),
                    "A group commit without contact left partial stasis behind");
            var frozen = commit(s, group, ready);
            s.check(members.stream().allMatch(TwentiethCenturyBoyAddon::defending) && !locked(far) && !locked(seventh),
                    "Stasis missed a member, exceeded six mobs or left the radius");
            float before = target.getHealth();
            target.hurt(target.damageSources().generic(), 4);
            target.push(new Vec3(0.25, 0, 0));
            s.check(target.getHealth() == before && target.getDeltaMovement().horizontalDistanceSqr() == 0,
                    "A mob in stasis took damage or moved under a push");
            float whole = edge.getHealth();
            s.check(edge.hurt(edge.damageSources().genericKill(), 2) && edge.getHealth() < whole,
                    "Stasis stopped an operator's kill");
            helper.runAfterDelay(99, () -> s.check(defending(boss), "The boss left stasis before five seconds"));
            helper.runAfterDelay(101, () -> {
                s.check(!locked(boss) && defending(target) && defending(edge),
                        "The boss did not expire independently from the rest of the group");
                frozen.undo(s);
                s.check(members.stream().noneMatch(TwentiethCenturyBoyAddon::locked)
                        && !locked(far) && !locked(seventh),
                        "Group undo missed a surviving member or reactivated the boss");
                target.invulnerableTime = 0;
                s.check(target.hurt(target.damageSources().generic(), 4) && target.getHealth() < before,
                        "Undo left the mob invulnerable");
                helper.succeed();
            });
        });
    }

    private static Cow cow(Scene s, int x, int z) {
        return grounded(s, EntityType.COW, x, z);
    }

    private static <T extends Mob> T grounded(Scene s, EntityType<T> type, int x, int z) {
        T mob = type.create(s.level);
        s.check(mob != null, "Could not create " + type);
        // Skip the optional mob add-on's random Stand roll on join.
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        s.place(s.feet.offset(x, -1, z), Blocks.OBSIDIAN);
        mob.moveTo(Vec3.atBottomCenterOf(s.feet.offset(x, 0, z)));
        s.spawn(mob);
        return mob;
    }

    /** A base-tier ground stasis on the mob, written by the scene's player. The result undoes it. */
    public static Runnable stasis(Scene s, Mob target) {
        var held = apply(s, entity(s.user, STASIS, "stasis", target), 300);
        return () -> held.undo(s);
    }

    private static FakePlayer groundWriter(Scene s) {
        var writer = new FakePlayer(s.level, new GameProfile(UUID.randomUUID(), "GroundWriter"));
        s.place(s.feet.west(2).below(), Blocks.OBSIDIAN);
        writer.moveTo(Vec3.atBottomCenterOf(s.feet.west(2)));
        writer.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        s.level.addNewPlayer(writer);
        s.spawned.add(writer);
        equipWriter(s, writer);
        return writer;
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_hover", timeoutTicks = 150)
    public static void aKneelInTheAirIsNotFlying(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        var writer = groundWriter(s);
        s.at(0, () -> {
            ServerPlayer target = s.user;
            target.setDeltaMovement(Vec3.ZERO);
            target.moveTo(target.getX(), target.getY() + 3, target.getZ());
            target.connection.tick();
            var kneel = apply(s, entity(writer, BREAK, "kneel", target), 100);
            for (int i = 0; i < 100 && s.kicked == null; i++) {
                target.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                        target.getX(), target.getY(), target.getZ(), false));
                target.connection.tick();
            }
            s.check(s.kicked == null && anchored(target), "A kneel held in the air kicked the player for flying");
            kneel.undo(s);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_layers", timeoutTicks = 150)
    public static void aReturningSuitTakesHoldAgain(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        ServerPlayer wearer = s.user;
        var writer = groundWriter(s);
        s.at(0, () -> {
            var armor = apply(s, entity(wearer, GUARD, "armor", wearer), 200);
            var ban = apply(s, entity(writer, BREAK, "release", wearer), 100);
            s.check(!worn(wearer) && groundBanned(wearer), "The ban did not cover the borrowed armor");
            Boat boat = EntityType.BOAT.create(s.level);
            s.check(boat != null, "Could not create a boat");
            boat.moveTo(wearer.position().add(0, 0, 2));
            s.spawn(boat);
            s.check(wearer.startRiding(boat, true), "The banned wearer could not board a boat");
            wearer.setSprinting(true);
            ban.undo(s);
            s.check(worn(wearer) && movementLocked(wearer) && !wearer.isPassenger() && !wearer.isSprinting(),
                    "The armor came back without taking hold of the wearer");
            armor.undo(s);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_fallen", timeoutTicks = 150)
    public static void undoDoesNotWaitForAFallenMember(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        s.at(0, () -> {
            Cow target = cow(s, 2, 0);
            Cow fallen = cow(s, 0, 2);
            var group = apply(s, entity(s.user, STASIS, "strip", target, "head"), 600);
            s.check(group.plan().participants().size() == 2 && stripped(target) && stripped(fallen),
                    "The strip missed a member of the group");
            fallen.kill();
            helper.runAfterDelay(25, () -> {
                s.check(fallen.isRemoved(), "The killed member was not removed");
                group.undo(s);
                s.check(!stripped(target), "Undo left the surviving member stripped");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_death", timeoutTicks = 150)
    public static void aGroundBanOutlivesDeath(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var writer = groundWriter(s);
        s.at(0, s::summon);
        s.at(3, () -> {
            var ban = apply(s, entity(writer, BREAK, "release", s.user), 100);
            s.check(groundBanned(s.user) && s.user.getData(WRITES).contains("resume"),
                    "The ban did not put away the worn suit");
            var reborn = new FakePlayer(s.level, s.user.getGameProfile());
            reborn.restoreFrom(s.user, false);
            s.check(GroundLayers.has(reborn, ban.context().recordId()) && !reborn.getData(WRITES).contains("resume"),
                    "Death dropped the ban or carried the old life's suit into the new one");
            GroundLayers.refresh(reborn, GroundLayers.now(reborn));
            s.check(groundBanned(reborn), "The respawned player was free of the ban");
            ban.undo(s);
            helper.succeed();
        });
    }

    /** A rewind gives a player a new body, which joins the world with the writes of now and only then gets those of the mark. */
    @GameTest(template = "empty", batch = "twenty_overwrite_rewind", timeoutTicks = 150)
    public static void aRewindLeavesTheWritesOfItsMark(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        equipWriter(s, s.user);
        PlayerList players = s.level.getServer().getPlayerList();
        UUID id = s.user.getUUID();
        WholeWorldSession[] session = new WholeWorldSession[1];
        double[] speed = new double[1];
        s.afterwards(() -> {
            if (session[0] != null) {
                session[0].close();
            }
            ServerPlayer last = players.getPlayer(id);
            if (last != null) {
                // the server keeps the Stand of a player who is offline
                StandPower.get(last).setStand(null);
                players.remove(last);
            }
        });
        s.at(0, () -> {
            // only the server's own list of players is rewound
            ServerPlayer listed = players.respawn(s.user, true, Entity.RemovalReason.CHANGED_DIMENSION);
            listed.connection.player = listed;
            speed[0] = listed.getAttributeValue(Attributes.MOVEMENT_SPEED);
            session[0] = mark(s);
        });
        s.at(2, () -> {
            ServerPlayer player = players.getPlayer(id);
            apply(s, entity(player, GUARD, "mobile", player), 200);
            s.check(worn(player) && mobileSpeed(player) == 0.4, "fixture: nothing is written on the player");
            rewind(s, session[0]);
        });
        s.at(4, () -> {
            ServerPlayer player = players.getPlayer(id);
            s.check(!GroundLayers.otherWrite(player), "fixture: the rewind left the write");
            s.check(!worn(player) && mobileSpeed(player) == 0
                    && Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - speed[0]) < 1E-6,
                    "A suit written after the mark still holds the player at " + player.getAttributeValue(Attributes.MOVEMENT_SPEED));
            apply(s, entity(player, GUARD, "mobile", player), 200);
            session[0].close();
            session[0] = mark(s);
        });
        s.at(6, () -> {
            ServerPlayer player = players.getPlayer(id);
            apply(s, entity(player, GUARD, "armor", player), 200);
            s.check(movementLocked(player), "fixture: the second write does not cover the first");
            rewind(s, session[0]);
        });
        s.at(8, () -> {
            ServerPlayer player = players.getPlayer(id);
            s.check(worn(player) && !movementLocked(player) && mobileSpeed(player) == 0.4
                    && Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - speed[0] * 0.4) < 1E-6,
                    "The suit of the mark is not the one the player wears after the rewind, his speed is "
                            + player.getAttributeValue(Attributes.MOVEMENT_SPEED) + " of " + speed[0]);
            helper.succeed();
        });
    }

    /** King Crimson puts the living body back: it neither joins nor respawns. */
    @GameTest(template = "empty", batch = "twenty_overwrite_body_put_back", timeoutTicks = 100)
    public static void aBodyPutBackWearsTheSuitOfThatMoment(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        equipWriter(s, s.user);
        EntityStateRestore.Snapshot[] then = new EntityStateRestore.Snapshot[1];
        double[] speed = new double[1];
        s.at(0, () -> {
            speed[0] = s.user.getAttributeValue(Attributes.MOVEMENT_SPEED);
            s.check(!s.user.hasData(WRITES), "fixture: something was written on the player before");
            then[0] = EntityStateRestore.capture(s.user);
            apply(s, entity(s.user, GUARD, "mobile", s.user), 200);
            checkSpeed(s, speed[0], 0.4);
            EntityStateRestore.restore(s.user, then[0], ProofItems.STAY);
        });
        s.at(2, () -> {
            s.check(!worn(s.user) && mobileSpeed(s.user) == 0
                    && Math.abs(s.user.getAttributeValue(Attributes.MOVEMENT_SPEED) - speed[0]) < 1E-6,
                    "A suit written after that moment still holds the player at "
                            + s.user.getAttributeValue(Attributes.MOVEMENT_SPEED) + " of " + speed[0]);
            apply(s, entity(s.user, GUARD, "mobile", s.user), 200);
            then[0] = EntityStateRestore.capture(s.user);
            apply(s, entity(s.user, GUARD, "armor", s.user), 200);
            s.check(movementLocked(s.user), "fixture: the second write does not cover the first");
            EntityStateRestore.restore(s.user, then[0], ProofItems.STAY);
        });
        s.at(4, () -> {
            checkSpeed(s, speed[0], 0.4);
            helper.succeed();
        });
    }

    private static WholeWorldSession mark(Scene s) {
        var opened = WorldHistory.openWholeWorld(s.level.getServer(), WholeWorldRequest.of(id("gametest_writes"), null));
        s.check(opened.opened(), "The world's history did not open: " + opened.refusal());
        return opened.session();
    }

    private static void rewind(Scene s, WholeWorldSession session) {
        s.check(WorldHistory.runAtSafePoint(s.level.getServer(), () -> {
            RewindTransaction rewind = session.prepareRewind(RewindRequest.EVERYTHING);
            s.check(rewind.run(), "The rewind did not happen: " + rewind.status() + " " + rewind.refusal());
        }), "The rewind was not taken");
    }

    @GameTest(template = "empty", batch = "twenty_overwrite_zone", timeoutTicks = 100)
    public static void groundConductionZone(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        equipWriter(s, s.user);
        s.at(0, () -> {
            BlockPos origin = s.feet.west(6);
            Vec3 center = Vec3.atCenterOf(origin);
            s.place(origin.below(), Blocks.STONE);
            Cow witness = cow(s, -4, 0);
            BlockPos near = origin.below();
            BlockPos rim = near.east(10);
            BlockPos outside = near.east(13);
            var field = new SubjectRef.Area(s.level.dimension().location(), origin, Optional.empty());
            refuse(s, request(s.user, ZONE, "ground", field, WriteRequest.Route.SELF, Optional.empty()));
            s.check(ConductionZone.modeAt(s.level, center).isEmpty(), "A refused world write created a zone");
            var base = request(s.user, ZONE, "ground", field, WriteRequest.Route.WORLD, Optional.empty());
            var proposal = plan(s, base, 900);
            var ground = commit(s, base, proposal);
            try {
                s.check(provider(base).apply(context(base, proposal), proposal) instanceof Refusal,
                        "A stale zone plan was allowed to cover the new field");
                s.check(ConductionZone.modeAt(s.level, center.add(8, 0, 0)).equals("ground")
                        && ConductionZone.modeAt(s.level, center.add(9, 0, 0)).isEmpty(), "Wrong base radius");
                s.check(explosion(s, center, witness, true, near, rim, outside).equals(List.of(rim, outside))
                        && witness.getDeltaMovement().horizontalDistanceSqr() == 0
                        && s.level.getBlockState(near).is(Blocks.STONE),
                        "Grounding failed to protect the nearby blocks");
                float health = witness.getHealth();
                witness.hurt(witness.damageSources().explosion(null, null), 4);
                s.check(witness.getHealth() == health, "Grounding failed to intercept direct explosion damage");
            } finally {
                ground.undo(s);
            }
            s.check(explosion(s, center, witness, false, near, rim, outside).equals(List.of(near, rim, outside)),
                    "The restored field still intercepted an explosion");
            var reflect = apply(s, request(s.user, ZONE, "reflect", field, WriteRequest.Route.WORLD,
                    Optional.empty(), "head", "spine", "left_leg"), 2400);
            try {
                var cover = apply(s, base, 900);
                try {
                    var registries = s.level.registryAccess();
                    var data = ConductionZoneData.existing(s.level.getServer());
                    s.check(data != null, "The world did not own the conduction zones");
                    var loaded = ConductionZoneData.load(data.save(new CompoundTag(), registries), registries);
                    var upper = loaded.at(field.dimension(), origin, s.level.getGameTime());
                    var lower = loaded.at(field.dimension(), origin, cover.context().expiresAt().orElseThrow());
                    s.check(upper != null && upper.recordId().equals(cover.context().recordId())
                            && lower != null && lower.recordId().equals(reflect.context().recordId()),
                            "Saving and loading lost the order or the lifetime of the overlapping zones");
                } finally {
                    cover.undo(s);
                }
                s.check(ConductionZone.modeAt(s.level, center).equals("reflect"), "Undo erased the older field");
                s.check(ConductionZone.modeAt(s.level, center.add(12, 0, 0)).equals("reflect")
                        && ConductionZone.modeAt(s.level, center.add(13, 0, 0)).isEmpty(), "Wrong Head radius");
                float health = witness.getHealth();
                witness.setDeltaMovement(Vec3.ZERO);
                s.check(explosion(s, center, witness, true, near, rim, outside).equals(List.of(outside)),
                        "Head failed to extend the protected area to twelve blocks");
                s.check(witness.getDeltaMovement().x > 0 && witness.getDeltaMovement().y == 0
                        && witness.getHealth() == health, "Reflection did not send energy outward along the ground");
            } finally {
                reflect.expire(s);
            }
            s.check(ConductionZone.modeAt(s.level, center).isEmpty()
                    && explosion(s, center, witness, false, near, rim, outside).equals(List.of(near, rim, outside)),
                    "An expired conduction zone continued to protect blocks");
            helper.succeed();
        });
    }

    private static List<BlockPos> explosion(Scene s, Vec3 center, Cow witness, boolean protectedByZone,
            BlockPos... blocks) {
        var blast = new Explosion(s.level, null, center.x, center.y, center.z, 4, false,
                Explosion.BlockInteraction.DESTROY, List.of(blocks));
        List<Entity> affected = new ArrayList<>(List.of(witness));
        EventHooks.onExplosionDetonate(s.level, blast, affected, 8);
        s.check(affected.isEmpty() == protectedByZone, "Wrong affected-entity list after detonation");
        return blast.getToBlow();
    }

    private static StandPower equipWriter(Scene s, ServerPlayer writer) {
        StandPower power = PowerClass.STAND.attachGet(writer);
        s.check(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).applied(),
                "Could not grant the writer a core Stand");
        power.setStamina(power.getMaxStamina());
        s.check(!power.isStaminaInfinite() && power.getStamina() >= 120, "Expected finite survival stamina");
        return power;
    }

    private static SubjectRef.Entity subject(SubjectRef.Kind kind, LivingEntity target) {
        return new SubjectRef.Entity(kind, target.level().dimension().location(), target.getUUID());
    }

    private static WriteRequest.Parameters parameters(String option) {
        return new WriteRequest.Parameters(0, option, "", false, Map.of());
    }

    private static WriteRequest entity(ServerPlayer writer, String name, String mode, LivingEntity target,
            String... parts) {
        if (name.equals(GUARD)) {
            return request(writer, name, mode, subject(SubjectRef.Kind.SELF, target),
                    WriteRequest.Route.SELF, Optional.empty(), parts);
        }
        var kind = name.equals(BREAK) ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB;
        return request(writer, name, mode, subject(kind, target), WriteRequest.Route.CONTACT,
                Optional.of(target.position()), parts);
    }

    private static WriteRequest request(ServerPlayer writer, String name, String mode, SubjectRef target,
            WriteRequest.Route route, Optional<Vec3> contact, String... parts) {
        Set<ResourceLocation> held = new HashSet<>();
        for (String part : parts) {
            held.add(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_" + part));
        }
        return new WriteRequest(writer.serverLevel(), writer, writer.level().getGameTime(), id("sbr/" + name),
                id(name), target, route, parameters(mode), new TierView(held, Map.of(), Map.of(), false),
                new WriteRequest.Evidence(Optional.empty(), contact, Optional.empty(), Optional.empty()));
    }

    private static WriteRequest withoutContact(WriteRequest request) {
        return new WriteRequest(request.level(), request.writer(), request.gameTime(), request.operationId(),
                request.handlerId(), request.target(), request.route(), request.parameters(), request.tier(),
                WriteRequest.Evidence.NONE);
    }

    private static OverwriteProvider provider(WriteRequest request) {
        return OverwriteProviders.find(request.handlerId()).orElseThrow().provider();
    }

    private static void refuse(Scene s, WriteRequest request) {
        s.check(provider(request).plan(request) instanceof Refusal,
                "Accepted invalid request " + request.operationId());
    }

    private static WritePlan.Ready plan(Scene s, WriteRequest request, long duration) {
        var result = provider(request).plan(request);
        s.check(result instanceof WritePlan.Ready, "Planning failed for " + request.operationId() + ": " + result);
        var ready = (WritePlan.Ready) result;
        s.check(ready.durationTicks() == duration && ready.effective().equals(request.parameters()),
                "Unexpected effective mode or duration for " + request.operationId() + ": " + ready.durationTicks());
        return ready;
    }

    private static ApplyContext context(WriteRequest request, WritePlan.Ready plan) {
        return new ApplyContext(request, UUID.randomUUID(), request.gameTime(),
                OptionalLong.of(request.gameTime() + plan.durationTicks()), Optional.empty());
    }

    private static Applied apply(Scene s, WriteRequest request, long duration) {
        return commit(s, request, plan(s, request, duration));
    }

    private static Applied commit(Scene s, WriteRequest request, WritePlan.Ready ready) {
        var context = context(request, ready);
        var result = provider(request).apply(context, ready);
        s.check(result instanceof Receipt, "Commit failed for " + request.operationId() + ": " + result);
        Receipt receipt = (Receipt) result;
        s.check(receipt.version() == 1, "Unexpected receipt version for " + request.operationId());
        return new Applied(context, ready, new Receipt(receipt.version(), receipt.data()));
    }

    private record Applied(ApplyContext context, WritePlan.Ready plan, Receipt receipt) {
        void undo(Scene s) {
            var outcome = restore(RestoreContext.Reason.MANUAL, s.level.getGameTime());
            s.check(outcome == RestoreOutcome.RESTORED,
                    "Undo failed for " + context.request().operationId() + ": " + outcome);
        }

        void expire(Scene s) {
            // Supply the host deadline without changing the level clock or the world's tick rate.
            var outcome = restore(RestoreContext.Reason.EXPIRED, context.expiresAt().orElseThrow());
            s.check(outcome == RestoreOutcome.RESTORED || outcome == RestoreOutcome.FINISHED,
                    "Expiry failed for " + context.request().operationId() + ": " + outcome);
        }

        private RestoreOutcome restore(RestoreContext.Reason reason, long now) {
            var request = context.request();
            var restore = new RestoreContext(request.server(), context.recordId(), request.writer().getUUID(),
                    request.operationId(), request.handlerId(), plan.effective(), plan.participants(),
                    plan.dependency(), context.gameTime(), context.expiresAt(), context.realmSession(), now,
                    reason == RestoreContext.Reason.MANUAL ? Optional.of(request.writer()) : Optional.empty(), reason);
            return provider(request).restore(restore, receipt);
        }
    }
}
