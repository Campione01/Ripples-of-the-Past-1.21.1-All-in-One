package rotp.addons.kingcrimson.gametest;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.api.FateVisions;
import rotp.addons.kingcrimson.epitaph.human.ForcedWalk;
import rotp.addons.kingcrimson.epitaph.record.PacketBytes;
import rotp.addons.kingcrimson.network.EpitaphNoticePayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;
import rotp.addons.kingcrimson.network.EpitaphSessionPayload;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The visions of fate other add-ons ask King Crimson for (FateVisions; Made in Heaven, DESIGN D.4): one per cluster,
 * shown in gold to its players alone; Time Erase and Return to Zero each free only their own user; Mandom and Bites the
 * Dust change nothing; an exempt player is shown it and is free, and walked once his exemption ends. Gold Experience
 * Requiem is not loaded here: the test makes the calls its press and its rewind make.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonFateVisionGameTests {
    private static final int BEGIN_AT = 5;
    private static final ResourceLocation CAUSE = KingCrimsonAddon.id("fate_of_a_test");

    private KingCrimsonFateVisionGameTests() {}

    // The passive erase would answer a foreseen hit, nobody heals by himself, and the rooms live only what the bodies need.
    private static void quiet(KingCrimsonEpitaphFixture fixture) {
        boolean reflex = KingCrimsonConfig.REFLEX_ERASE.get();
        int budget = FateVisions.budgetMillis();
        fixture.base.onClose(() -> {
            KingCrimsonConfig.REFLEX_ERASE.set(reflex);
            FateVisions.budget(budget);
        });
        KingCrimsonConfig.REFLEX_ERASE.set(false);
        FateVisions.budget(0);
        fixture.steadyHealth();
    }

    private static ServerPlayer player(KingCrimsonEpitaphFixture fixture, String name, double x, double z) {
        ServerPlayer player = fixture.other(name, x, z);
        fixture.base.tickAsConnection(player);
        return player;
    }

    private static FateVisions.Vision begin(KingCrimsonEpitaphFixture fixture, int leadTicks, ServerPlayer... players) {
        FateVisions.Vision vision = FateVisions.begin(new FateVisions.Cluster(List.of(players), 8.0D, 24), FateVisions.Look.GOLD,
                FateVisions.Lock.BOUND, leadTicks);
        fixture.helper.assertTrue(vision != null, "Setup: no vision of fate began");
        for (ServerPlayer player : players) {
            KingCrimsonEpitaphFixture.acceptTeleport(player);
        }
        return vision;
    }

    @Nullable
    private static EpitaphSession sessionOf(FateVisions.Vision vision) {
        for (EpitaphSession session : EpitaphSessions.all()) {
            if (session.id() == vision.id()) {
                return session;
            }
        }
        return null;
    }

    private static List<EpitaphSessionPayload> begins(ServerPlayer to) {
        return KingCrimsonEraseFixture.listener(to).payloads(EpitaphSessionPayload.class).stream()
                .filter(payload -> payload.kind() == EpitaphSessionPayload.Kind.BEGIN).toList();
    }

    // The visions whose frames this player was sent.
    private static Set<Integer> framed(ServerPlayer to) {
        Set<Integer> sessions = new HashSet<>();
        for (EpitaphPhantomFramePayload frame : KingCrimsonEraseFixture.listener(to).payloads(EpitaphPhantomFramePayload.class)) {
            sessions.add(frame.session());
        }
        return sessions;
    }

    // The ids of the phantoms the frames this player was sent make on his client.
    private static Set<Integer> made(ServerPlayer to) {
        Set<Integer> ids = new HashSet<>();
        for (EpitaphPhantomFramePayload frame : KingCrimsonEraseFixture.listener(to).payloads(EpitaphPhantomFramePayload.class)) {
            for (byte[] bytes : frame.packets()) {
                for (Packet<?> packet : PacketBytes.decode(bytes, to.registryAccess())) {
                    if (packet instanceof ClientboundAddEntityPacket add) {
                        ids.add(add.getId());
                    }
                }
            }
        }
        return ids;
    }

    private static boolean toldGold(ServerPlayer to, FateVisions.Vision vision) {
        List<EpitaphSessionPayload> begun = begins(to);
        return begun.size() == 1 && begun.get(0).session() == vision.id() && begun.get(0).fateLook() == FateVisions.Look.GOLD;
    }

    private static AABB around(KingCrimsonEpitaphFixture fixture) {
        return AABB.encapsulatingFullBlocks(fixture.absolute(-2, 0, -2), fixture.absolute(26, 8, 14));
    }

    // D.4: a vision per cluster, each told in gold to its own players alone, each walking its own bodies to the end
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_fate_clusters")
    public static void eachClusterHasAVisionOfItsOwn(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-fate-two", 4, 24, 12);
        quiet(fixture);
        ServerPlayer user = fixture.user;
        ServerPlayer near = player(fixture, "kc-fate-two-a", 6.5D, 2.5D);
        ServerPlayer far = player(fixture, "kc-fate-two-b", 18.5D, 2.5D);
        ServerPlayer farther = player(fixture, "kc-fate-two-c", 18.5D, 8.5D);
        Zombie zombie = fixture.sturdy(fixture.mob(EntityType.ZOMBIE, 4.5D, 6.5D));
        zombie.setTarget(near);
        Pig pig = fixture.mob(EntityType.PIG, 20.5D, 6.5D);
        FateVisions.Vision[] running = new FateVisions.Vision[2];
        EpitaphSession[] sessions = new EpitaphSession[2];
        helper.runAfterDelay(BEGIN_AT, () -> fixture.guarded(() -> {
            FateVisions.Vision first = begin(fixture, 40, user, near);
            FateVisions.Vision second = begin(fixture, 40, far, farther);
            sessions[0] = sessionOf(first);
            sessions[1] = sessionOf(second);
            helper.assertTrue(sessions[0] != null && sessions[1] != null && first.id() != second.id(), "Setup: the two visions are"
                    + " not two sessions");
            fixture.rule(first.walks(user) && first.walks(near) && second.walks(far) && second.walks(farther) && !first.walks(far)
                    && !second.walks(user), "the players of each cluster are not all walked by their own vision, or one is walked by"
                            + " the other's");
            fixture.rule(EpitaphPredictions.isOnTrack(zombie) && EpitaphPredictions.isOnTrack(pig), "the creature near a cluster is "
                    + (EpitaphPredictions.isOnTrack(zombie) ? "" : "not ") + "on a track, the one near the other "
                    + (EpitaphPredictions.isOnTrack(pig) ? "is" : "is not"));
            fixture.rule(EpitaphSessions.of(user) == null && !user.hasData(KingCrimsonAddon.EPITAPH_FORESEEING), "a vision of fate"
                    + " counts as the prediction of its first player, or marks him as one who foresees");
            fixture.rule(FateVisions.running().size() == 2, "the running visions are " + FateVisions.running().size() + ", not 2");
            // A vision's own share of its lead for the phantoms, not Epitaph's: 40% of 40 ticks.
            fixture.rule(sessions[0].clock().phase() == 16 && sessions[1].clock().phase() == 16, "the phantoms of a 40-tick vision"
                    + " play it in " + sessions[0].clock().phase() + " ticks, not 16");
            running[0] = first;
            running[1] = second;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            if (running[0] == null || running[0].running() || running[1].running()) {
                return;
            }
            FateVisions.Vision first = running[0];
            FateVisions.Vision second = running[1];
            running[0] = null;
            for (ServerPlayer player : List.of(user, near)) {
                fixture.rule(toldGold(player, first) && framed(player).equals(Set.of(first.id())), player.getScoreboardName()
                        + " was told of " + begins(player).size() + " visions, or in another look, or sent the frames of "
                        + framed(player));
            }
            for (ServerPlayer player : List.of(far, farther)) {
                fixture.rule(toldGold(player, second) && framed(player).equals(Set.of(second.id())), player.getScoreboardName()
                        + " was told of " + begins(player).size() + " visions, or in another look, or sent the frames of "
                        + framed(player));
            }
            fixture.rule(made(near).containsAll(Set.of(user.getId(), near.getId(), zombie.getId())) && !made(near).contains(pig.getId()),
                    "a player of the first cluster was shown the phantoms " + made(near));
            fixture.rule(made(farther).containsAll(Set.of(far.getId(), farther.getId(), pig.getId())) && !made(farther).contains(user.getId()),
                    "a player of the second cluster was shown the phantoms " + made(farther));
            int notices = 0;
            for (ServerPlayer player : List.of(user, near, far, farther)) {
                notices += KingCrimsonEraseFixture.listener(player).payloads(EpitaphNoticePayload.class).size();
            }
            fixture.rule(notices == 0, "a vision of fate sent " + notices + " notices that a prediction is aimed at a player");
            fixture.rule(first.completed() && second.completed() && sessions[0].record().failed() == 0
                    && sessions[1].record().failed() == 0, "the visions ended as " + sessions[0].endedAs() + " and "
                            + sessions[1].endedAs() + " with " + sessions[0].record().failed() + " and " + sessions[1].record().failed()
                            + " ops that failed");
            fixture.rule(!EpitaphPredictions.isForcedWalking(user) && !EpitaphPredictions.isForcedWalking(far)
                    && !EpitaphPredictions.isOnTrack(zombie), "after its end a vision still holds a body");
            fixture.finish("Each cluster has a vision of its own");
        }));
    }

    // D.3: Time Erase is an exit of fate, and frees its user alone; every other key of a walked player stays refused
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_fate_erase")
    public static void timeEraseFreesOnlyItsUser(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-fate-erase", 4, 20, 8);
        quiet(fixture);
        ServerPlayer user = fixture.user;
        ServerPlayer other = player(fixture, "kc-fate-erase-b", 10.5D, 2.5D);
        FateVisions.Vision[] running = new FateVisions.Vision[1];
        int[] held = new int[1];
        helper.runAfterDelay(BEGIN_AT, () -> fixture.guarded(() -> {
            // The holder of King Crimson is not the first player: the room is lived for the other.
            running[0] = begin(fixture, 100, other, user);
            helper.assertTrue(running[0].walks(user) && running[0].walks(other), "Setup: the two players are not walked");
        }));
        helper.runAfterDelay(BEGIN_AT + 4, () -> fixture.guarded(() -> {
            boolean punched = fixture.base.press(user, "punch", (short) 34, InputMethod.CLICK, false).isActionSuccess;
            boolean went = fixture.base.holdErase(user).isActionSuccess;
            fixture.rule(!punched && went, "of a walked player the key of the punch was " + (punched ? "taken" : "refused")
                    + " and the key of Time Erase " + (went ? "taken" : "refused"));
            held[0] = 1;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            FateVisions.Vision vision = running[0];
            if (held[0] == 0) {
                return;
            }
            if (held[0] > 0) {
                if (KingCrimsonEraseFixture.erasing(user) || ++held[0] >= 120 || !vision.running()) {
                    held[0] = -held[0];
                }
                return;
            }
            held[0] = 0;
            boolean erasing = KingCrimsonEraseFixture.erasing(user);
            fixture.rule(erasing && !vision.walks(user) && !EpitaphPredictions.isForcedWalking(user), "the player who erases time is "
                    + (erasing ? "erasing" : "not erasing") + " and " + (vision.walks(user) ? "still walked" : "let go"));
            fixture.rule(vision.running() && vision.walks(other), "the erase of one player ended the vision or let the other go");
            fixture.base.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            KingCrimsonTemporalStateService.terminate(user);
            vision.end(CAUSE);
            fixture.finish("Time Erase frees only its user from fate");
        }));
    }

    // D.3: Return to Zero is the other exit, by its press and by its rewind, and frees its user alone
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_fate_rtz")
    public static void returnToZeroFreesOnlyItsUser(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-fate-rtz", 4, 20, 12);
        quiet(fixture);
        ServerPlayer presser = player(fixture, "kc-fate-rtz-a", 8.5D, 2.5D);
        ServerPlayer rewinder = player(fixture, "kc-fate-rtz-b", 8.5D, 8.5D);
        ServerPlayer bystander = player(fixture, "kc-fate-rtz-c", 14.5D, 5.5D);
        FateVisions.Vision[] running = new FateVisions.Vision[1];
        helper.runAfterDelay(BEGIN_AT, () -> fixture.guarded(() -> {
            running[0] = begin(fixture, 100, presser, rewinder, bystander);
        }));
        helper.runAfterDelay(BEGIN_AT + 4, () -> fixture.guarded(() -> {
            FateVisions.Vision vision = running[0];
            helper.assertTrue(vision.running() && vision.walks(presser) && vision.walks(rewinder) && vision.walks(bystander),
                    "Setup: four ticks in, the three players are not all walked");
            Ability returnToZero = new AbilityType<>(FateVisions.RETURN_TO_ZERO_ABILITY, Ability::new)._defaultAbilityInstance;
            Ability another = new AbilityType<>(KingCrimsonAddon.id("no_exit_of_a_test"), Ability::new)._defaultAbilityInstance;
            StandPower power = StandPower.get(presser);
            fixture.rule(ForcedWalk.refuse(returnToZero, power, presser) == null && ForcedWalk.refuse(another, power, presser) != null,
                    "a walked player's Return to Zero is " + (ForcedWalk.refuse(returnToZero, power, presser) == null ? "let through"
                            : "refused") + " and another ability " + (ForcedWalk.refuse(another, power, presser) == null
                                    ? "let through" : "refused"));
            // The call its press makes, and one for another cause, which is no exit.
            boolean broke = EpitaphPredictions.breakPrediction(presser, FateVisions.RETURN_TO_ZERO);
            boolean again = EpitaphPredictions.breakPrediction(presser, FateVisions.RETURN_TO_ZERO);
            boolean otherCause = EpitaphPredictions.breakPrediction(rewinder, CAUSE);
            fixture.rule(broke && !again && !otherCause, "the press of Return to Zero answered " + broke + ", a second one " + again
                    + ", and a break for another cause " + otherCause);
            fixture.rule(!vision.walks(presser) && vision.walks(rewinder) && vision.walks(bystander) && vision.running(), "after the"
                    + " press the presser is " + (vision.walks(presser) ? "still walked" : "free") + "; the others are not both walked,"
                    + " or the vision ended");
            // The rewind of Return to Zero over all of them frees the one who rewound, and nobody else (I.8).
            Vec3 at = bystander.position();
            RewindAppliedEvent.post(rewinder, fixture.level, fixture.level.getGameTime() - 20L, around(fixture), FateVisions.RETURN_TO_ZERO);
            RewindAppliedEvent.post(null, fixture.level, fixture.level.getGameTime() - 20L, around(fixture), FateVisions.RETURN_TO_ZERO);
            fixture.rule(!vision.walks(rewinder) && vision.walks(bystander) && vision.running(), "after the rewind the one who rewound"
                    + " is " + (vision.walks(rewinder) ? "still walked" : "free") + ", the bystander "
                    + (vision.walks(bystander) ? "walked" : "free") + ", and the vision " + (vision.running() ? "runs" : "ended"));
            fixture.rule(bystander.position().distanceTo(at) < 1.0E-9D, "the rewind moved the bystander");
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            FateVisions.Vision vision = running[0];
            if (vision == null || vision.running()) {
                return;
            }
            running[0] = null;
            fixture.rule(vision.completed(), "the vision did not run to its end after the two exits");
            fixture.finish("Return to Zero frees only its user from fate");
        }));
    }

    // D.3: the owner's rule, only two exits: the rewinds of Mandom and of Bites the Dust leave a vision as it is
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_fate_mandom")
    public static void mandomAndBitesTheDustDoNotChangeFate(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-fate-mandom", 4, 20, 12);
        quiet(fixture);
        ServerPlayer first = player(fixture, "kc-fate-mandom-a", 8.5D, 2.5D);
        ServerPlayer second = player(fixture, "kc-fate-mandom-b", 8.5D, 8.5D);
        Zombie zombie = fixture.sturdy(fixture.mob(EntityType.ZOMBIE, 12.5D, 2.5D));
        zombie.setTarget(first);
        FateVisions.Vision[] running = new FateVisions.Vision[1];
        EpitaphSession[] session = new EpitaphSession[1];
        helper.runAfterDelay(BEGIN_AT, () -> fixture.guarded(() -> {
            running[0] = begin(fixture, 60, first, second);
            session[0] = sessionOf(running[0]);
        }));
        helper.runAfterDelay(BEGIN_AT + 4, () -> fixture.guarded(() -> {
            FateVisions.Vision vision = running[0];
            helper.assertTrue(vision.walks(first) && vision.walks(second) && EpitaphPredictions.isOnTrack(zombie),
                    "Setup: four ticks in, the players are not walked or the zombie is not on its track");
            long point = fixture.level.getGameTime() - 20L;
            for (ResourceLocation source : List.of(ResourceLocation.fromNamespaceAndPath("rotp_mandom", "time_rewind"),
                    ResourceLocation.fromNamespaceAndPath("rotp_zkq", "bite_the_dust"),
                    ResourceLocation.fromNamespaceAndPath("rotp_zkq", "bites_the_dust"),
                    ResourceLocation.fromNamespaceAndPath("rotp_zkq8", "bites_the_dust"))) {
                RewindAppliedEvent.post(first, fixture.level, point, around(fixture), source);
                RewindAppliedEvent.post(second, fixture.level, point, around(fixture), source);
                RewindAppliedEvent.post(null, fixture.level, point, around(fixture), source);
            }
            fixture.rule(vision.running() && vision.walks(first) && vision.walks(second) && EpitaphPredictions.isOnTrack(zombie),
                    "a rewind of Mandom or Bites the Dust changed the vision: it " + (vision.running() ? "runs" : "ended") + ", the"
                            + " players are " + (vision.walks(first) && vision.walks(second) ? "walked" : "not both walked")
                            + " and the zombie " + (EpitaphPredictions.isOnTrack(zombie) ? "is" : "is not") + " on its track");
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            FateVisions.Vision vision = running[0];
            if (vision == null || vision.running()) {
                return;
            }
            running[0] = null;
            fixture.rule(vision.completed() && session[0].endedAs() == EpitaphEnd.COMPLETE && session[0].record().failed() == 0,
                    "the vision ended as " + session[0].endedAs() + " with " + session[0].record().failed() + " ops that failed");
            fixture.finish("Mandom and Bites the Dust do not change fate");
        }));
    }

    // D.3: the user of Made in Heaven is exempt until completion: shown the vision, his phantom shown, not walked; once
    // his exemption ends, the next vision walks him. F.3: endAll ends the visions and leaves Epitaph's own predictions be.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_fate_exempt")
    public static void anExemptPlayerIsShownTheVisionAndWalkedOnceItEnds(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-fate-free", 4, 20, 12);
        quiet(fixture);
        ServerPlayer user = fixture.user;
        ServerPlayer free = player(fixture, "kc-fate-free-a", 8.5D, 2.5D);
        ServerPlayer bound = player(fixture, "kc-fate-free-b", 8.5D, 8.5D);
        fixture.base.onClose(() -> FateVisions.endExemption(free));
        FateVisions.exempt(free);
        FateVisions.Vision[] running = new FateVisions.Vision[1];
        Vec3[] stood = new Vec3[1];
        boolean[] second = new boolean[1];
        helper.runAfterDelay(BEGIN_AT, () -> fixture.guarded(() -> {
            stood[0] = free.position();
            // The exempt player first: the room is lived for him.
            FateVisions.Vision vision = begin(fixture, 40, free, bound);
            fixture.rule(vision.exempts(free) && !vision.walks(free) && !EpitaphPredictions.isForcedWalking(free)
                    && !EpitaphPredictions.isPredictedPlayer(free) && vision.walks(bound), "at the beginning the exempt player is "
                            + (vision.walks(free) ? "walked" : "free") + " and counts " + (EpitaphPredictions.isPredictedPlayer(free)
                                    ? "as predicted" : "as free") + "; the other is " + (vision.walks(bound) ? "walked" : "free"));
            running[0] = vision;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            FateVisions.Vision vision = running[0];
            if (vision == null || vision.running()) {
                return;
            }
            running[0] = null;
            if (!second[0]) {
                second[0] = true;
                fixture.rule(toldGold(free, vision) && made(free).containsAll(Set.of(free.getId(), bound.getId())),
                        "the exempt player was not told of the vision in gold, or not shown his own phantom and the other's: "
                                + made(free));
                fixture.rule(made(bound).contains(free.getId()), "the phantom of the exempt player was not shown to the other: "
                        + made(bound));
                fixture.rule(vision.completed() && free.position().distanceTo(stood[0]) < 1.0E-9D, "the first vision ended "
                        + (vision.completed() ? "complete" : "early") + " and moved the exempt player "
                        + free.position().distanceTo(stood[0]) + " blocks");
                // Completion: fate is fixed for him too.
                FateVisions.endExemption(free);
                FateVisions.Vision next = begin(fixture, 100, free, bound);
                fixture.rule(!next.exempts(free) && next.walks(free) && next.walks(bound), "once his exemption ended the next vision "
                        + (next.walks(free) ? "walks" : "does not walk") + " the player");
                EpitaphSession own = EpitaphSessions.predict(user, List.of());
                helper.assertTrue(own != null, "Setup: no prediction of Epitaph began beside the vision");
                KingCrimsonEpitaphFixture.acceptTeleport(user);
                int ended = FateVisions.endAll(CAUSE);
                fixture.rule(ended == 1 && !next.running() && !next.walks(free) && !own.ended(), "endAll ended " + ended
                        + " visions; the vision " + (next.running() ? "runs" : "ended") + " and the prediction of Epitaph "
                        + (own.ended() ? "ended" : "runs"));
                own.end(EpitaphEnd.CANCELLED);
                fixture.finish("An exempt player is shown the vision, and walked once his exemption ends");
            }
        }));
    }
}
