package rotp.addons.kingcrimson.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;

/**
 * The full prediction form under the owner's rule of 2026-11-22: Epitaph never leaves its caster worse off than he
 * would be without it.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphNoHarmGameTests {
    private static final int PRESS_AT = 5;

    private KingCrimsonEpitaphNoHarmGameTests() {}

    // NH-06: a player under the crosshair who is no foe of the caster is neither walked nor fought, in the vision or for real.
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_nh06_friend_not_walked")
    public static void aFriendUnderTheCrosshairIsNeitherWalkedNorFought(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-nh06", 3, 16, 8);
        fixture.budget(0);
        var server = fixture.level.getServer();
        boolean allowed = server.isPvpAllowed();
        fixture.base.onClose(() -> server.setPvpAllowed(allowed));
        server.setPvpAllowed(true);
        ServerPlayer user = fixture.user;
        ServerPlayer friend = fixture.other("kc-nh06-him", 6.5D, 2.5D);
        fixture.base.tickAsConnection(friend);
        EpitaphSession[] running = new EpitaphSession[1];
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.pressAtFriend(friend);
            health[0] = friend.getHealth();
            helper.assertTrue(session.isFriend(friend), "Setup: the player under the crosshair is a foe");
            fixture.rule(!EpitaphPredictions.isForcedWalking(friend) && session.binder().of(friend) == null,
                    "a friend under the crosshair is walked");
            session.foreseeAll();
            long struck = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                    .filter(hit -> hit.victim().equals(ActorKey.of(friend)) && hit.actor().equals(ActorKey.of(user))).count();
            fixture.rule(struck == 0L, "the caster's foreseen self struck the friend under his crosshair " + struck + " times");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || !session.ended() && session.passed() < 20) {
                return;
            }
            running[0] = null;
            fixture.rule(friend.getHealth() == health[0] && !EpitaphPredictions.isForcedWalking(friend),
                    "after the prediction the friend has " + friend.getHealth() + " of " + health[0] + " health");
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A friend under the crosshair is neither walked nor fought");
        }));
    }

    // NH-12: what the caster's foreseen self drew on itself in the vision is not his: a neutral creature it angered in the
    // room is, when its track ends, as it was at the press, set on nobody.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_nh12_no_drawn_anger")
    public static void aCreatureIsSetAtItsReleaseOnWhatItWasSetOnAtThePress(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-nh12", 3, 16, 8);
        fixture.budget(0);
        ServerPlayer user = fixture.user;
        ZombifiedPiglin piglin = fixture.mob(EntityType.ZOMBIFIED_PIGLIN, 5.5D, 2.5D);
        fixture.base.onClose(piglin::discard);
        EpitaphSession[] running = new EpitaphSession[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            helper.assertTrue(piglin.getTarget() == null && piglin.getPersistentAngerTarget() == null,
                    "Setup: the piglin is set on somebody at the press");
            EpitaphSession session = fixture.press(piglin);
            session.foreseeAll();
            boolean struck = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                    .anyMatch(hit -> hit.victim().equals(ActorKey.of(piglin)) && hit.actor().equals(ActorKey.of(user)));
            helper.assertTrue(struck, "Setup: the caster's foreseen self never struck the piglin he aimed at");
            helper.assertTrue(EpitaphSessions.isOnTrack(piglin), "Setup: the piglin is on no track");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || EpitaphSessions.isOnTrack(piglin) && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(piglin.getPersistentAngerTarget() == null && piglin.getTarget() == null,
                    "released, the piglin is angry at " + piglin.getPersistentAngerTarget() + " and set on " + piglin.getTarget()
                            + ": what the vision drew on the caster was handed to him");
            fixture.rule(piglin.getHealth() == piglin.getMaxHealth(), "the caster's foreseen blows were dealt on the piglin: "
                    + piglin.getHealth());
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A creature is set at its release on what it was set on at the press");
        }));
    }

    // The passive erase would answer a foreseen blast: where a test is about the blast itself, it is switched off.
    private static void withoutReflex(KingCrimsonEpitaphFixture fixture) {
        boolean reflex = rotp.addons.kingcrimson.KingCrimsonConfig.REFLEX_ERASE.get();
        fixture.base.onClose(() -> rotp.addons.kingcrimson.KingCrimsonConfig.REFLEX_ERASE.set(reflex));
        rotp.addons.kingcrimson.KingCrimsonConfig.REFLEX_ERASE.set(false);
    }

    private static int[] detonations(KingCrimsonEpitaphFixture fixture) {
        int[] count = new int[1];
        fixture.listen(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate.class, event -> {
            if (event.getLevel() == fixture.level) {
                count[0]++;
            }
        });
        return count;
    }

    private static int blastTick(EpitaphSession session, Entity source) {
        return KingCrimsonEpitaphFixture.ops(session, RecordedOp.Explode.class).stream()
                .filter(blast -> blast.origin().equals(ActorKey.of(source)))
                .mapToInt(blast -> KingCrimsonEpitaphFixture.tickOf(session, blast)).min().orElse(-1);
    }

    // R4-01 (keep unbound players out): a foreseen blast replayed where the caster stands leaves him alone; his phantom
    // stood still in the room and was caught, he stands there for real and is not.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_r4_01_blast_spares")
    public static void aReplayedBlastLeavesTheCasterAlone(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-r401a", 3, 16, 8);
        fixture.budget(0);
        withoutReflex(fixture);
        fixture.userKeepsControl();
        ServerPlayer user = fixture.user;
        var creeper = fixture.hunter(EntityType.CREEPER, 4.5D, 2.5D);
        fixture.base.onClose(creeper::discard);
        int[] blasts = detonations(fixture);
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = {-1};
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            creeper.ignite();
            health[0] = user.getHealth();
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            at[0] = blastTick(session, creeper);
            helper.assertTrue(at[0] > 0, "Setup: the lit creeper did not go off in the room");
            blasts[0] = 0;
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] + 2 && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(blasts[0] >= 1, "Setup: the foreseen blast was not replayed");
            fixture.rule(user.getHealth() == health[0], "the replayed blast hurt the caster: " + user.getHealth() + " of " + health[0]);
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A replayed blast leaves the caster alone");
        }));
    }

    // The coordinator, stop 31e: nor does it touch his summoned Stand, whose hurt is passed on to him, whether his phantom
    // stands still or acts; nor is any foreseen blow on his Stand carried out.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_s31e_blast_spares_stand")
    public static void aReplayedBlastLeavesHisStandAlone(GameTestHelper helper) {
        blastSparesHisStand(helper, "kc-s31e", true);
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_s31e_blast_spares_stand_acting")
    public static void aReplayedBlastLeavesHisStandAloneWhenHisPhantomActs(GameTestHelper helper) {
        blastSparesHisStand(helper, "kc-s31e-act", false);
    }

    private static void blastSparesHisStand(GameTestHelper helper, String name, boolean stands) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, name, 3, 16, 8);
        fixture.budget(0);
        withoutReflex(fixture);
        if (stands) {
            fixture.userKeepsControl();
        }
        ServerPlayer user = fixture.user;
        var stand = fixture.power.getSummonedStandEntity();
        var creeper = fixture.hunter(EntityType.CREEPER, stands ? 4.5D : 3.5D, 2.5D);
        fixture.base.onClose(creeper::discard);
        int[] blasts = detonations(fixture);
        java.util.List<String> standHurt = new java.util.ArrayList<>();
        fixture.listen(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate.class, event -> {
            if (rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox.depth == 0 && event.getAffectedEntities().contains(stand)) {
                standHurt.add("caught by the blast");
            }
        });
        fixture.listen(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == stand && rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox.depth == 0) {
                standHurt.add(event.getSource().getMsgId() + " " + event.getAmount());
            }
        });
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = {-1};
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            helper.assertTrue(stand != null && !stand.isRemoved() && stand.distanceTo(creeper) < 4.0D,
                    "Setup: his Stand is not out within the creeper's reach");
            if (stands) {
                creeper.ignite();
            } else {
                // too near its end for anybody to get away: the blast catches his Stand's phantom in the room
                var data = new net.minecraft.nbt.CompoundTag();
                creeper.saveWithoutId(data);
                data.putShort("Fuse", (short) 3);
                data.putBoolean("ignited", true);
                creeper.load(data);
            }
            health[0] = user.getHealth();
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            at[0] = blastTick(session, creeper);
            helper.assertTrue(at[0] > 0, "Setup: the lit creeper did not go off in the room");
            if (!stands) {
                // King Crimson is hurt only by Stands, so no blast of the room hurts its phantom; a foreseen blow on it
                // is not carried out on it either, whoever deals it
                helper.assertTrue(session.record().track(ActorKey.of(stand)) != null, "Setup: his acting self's Stand is not in the room");
                var blow = new RecordedOp.Damage(ActorKey.of(creeper), ActorKey.of(stand), creeper.damageSources().mobAttack(creeper), 4.0F,
                        stand.getMaxHealth() - 4.0F, stand.getMaxHealth());
                fixture.rule(session.skips(blow), "a foreseen blow on his Stand would be carried out on it");
            }
            blasts[0] = 0;
            standHurt.clear();
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] + 2 && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(blasts[0] >= 1, "Setup: the foreseen blast was not replayed");
            fixture.rule(standHurt.isEmpty(), "the replay hurt his Stand: " + standHurt);
            fixture.rule(user.getHealth() == health[0], "the replayed blast hurt the caster: " + user.getHealth() + " of " + health[0]);
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A replayed blast leaves his Stand alone");
        }));
    }

    // R4-01, the reviewer's case: he kills the creeper foreseen to blow up later; nothing blows up and he is whole.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_r4_01_killed_creeper")
    public static void aCreeperHeKillsFirstNeverBlows(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-r401", 3, 16, 8);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        var creeper = fixture.hunter(EntityType.CREEPER, 5.5D, 2.5D);
        fixture.base.onClose(creeper::discard);
        int[] blasts = detonations(fixture);
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = {-1};
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            creeper.ignite();
            health[0] = user.getHealth();
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            at[0] = blastTick(session, creeper);
            helper.assertTrue(at[0] > 3, "Setup: the lit creeper did not go off in the room, or at once: " + at[0]);
            blasts[0] = 0;
            running[0] = session;
        }));
        helper.runAfterDelay(PRESS_AT + 2, () -> fixture.guarded(() -> {
            creeper.invulnerableTime = 0;
            creeper.hurt(user.damageSources().playerAttack(user), 1000.0F);
            helper.assertTrue(creeper.isDeadOrDying(), "Setup: the creeper did not die");
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] + 2 && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(blasts[0] == 0, "a creeper killed before its foreseen blast blew up " + blasts[0] + " times");
            fixture.rule(user.getHealth() == health[0], "the caster has " + user.getHealth() + " of " + health[0]);
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A creeper he kills first never blows");
        }));
    }

    // R4-01 (void what a creature that left its track early would still do): an iron golem killed before its foreseen
    // blows on a zombie deals none of them.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_r4_01_killed_zombie")
    public static void aCreatureKilledBeforeItsBlowsDealsNoneOfThem(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-r401b", 3, 16, 8);
        fixture.budget(0);
        ServerPlayer user = fixture.user;
        var villager = fixture.mob(EntityType.ZOMBIE, 9.5D, 2.5D);
        var zombie = fixture.mob(EntityType.IRON_GOLEM, 11.5D, 2.5D);
        fixture.base.onClose(villager::discard);
        fixture.base.onClose(zombie::discard);
        // still until the press: what the golem does is foreseen, not done before it
        villager.setNoAi(true);
        zombie.setNoAi(true);
        EpitaphSession[] running = new EpitaphSession[1];
        int[] firstBlow = {-1};
        float[] health = new float[1];
        boolean[] killed = new boolean[1];
        int[] afterDeath = new int[1];
        fixture.listen(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post.class, event -> {
            if (killed[0] && event.getEntity() == villager
                    && event.getSource().is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)) {
                afterDeath[0]++;
            }
        });
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            zombie.setNoAi(false);
            zombie.setTarget(villager);
            EpitaphSession session = fixture.predict(zombie, villager);
            session.foreseeAll();
            firstBlow[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                    .filter(hit -> hit.victim().equals(ActorKey.of(villager)) && hit.actor().equals(ActorKey.of(zombie)))
                    .mapToInt(hit -> KingCrimsonEpitaphFixture.tickOf(session, hit)).min().orElse(-1);
            helper.assertTrue(firstBlow[0] > 3, "Setup: the golem never struck the zombie in the room, or at once: " + firstBlow[0]);
            helper.assertTrue(EpitaphSessions.isOnTrack(villager), "Setup: the zombie is on no track");
            health[0] = villager.getHealth();
            running[0] = session;
        }));
        helper.runAfterDelay(PRESS_AT + 2, () -> fixture.guarded(() -> {
            zombie.invulnerableTime = 0;
            zombie.hurt(user.damageSources().playerAttack(user), 1000.0F);
            helper.assertTrue(zombie.isDeadOrDying(), "Setup: the golem did not die");
            killed[0] = true;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || !session.ended() && session.passed() < firstBlow[0] + 25) {
                return;
            }
            running[0] = null;
            fixture.rule(afterDeath[0] == 0, "a golem killed before its foreseen blows dealt " + afterDeath[0] + " of them on the zombie");
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A creature killed before its blows deals none of them");
        }));
    }

    // R4-02: his own creature under his crosshair is no track's: its foreseen killer, killed first, kills it not, and it
    // takes no foreseen blow.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_r4_02_pet")
    public static void hisPetLivesWhenHeKillsItsForeseenKillerFirst(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-r402", 3, 16, 8);
        fixture.budget(0);
        ServerPlayer user = fixture.user;
        var wolf = fixture.mob(EntityType.WOLF, 6.5D, 2.5D);
        wolf.tame(user);
        wolf.setHealth(1.0F);
        var zombie = fixture.mob(EntityType.ZOMBIE, 7.5D, 2.5D);
        fixture.base.onClose(wolf::discard);
        fixture.base.onClose(zombie::discard);
        wolf.setNoAi(true);
        zombie.setNoAi(true);
        EpitaphSession[] running = new EpitaphSession[1];
        int[] died = {-1};
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            // his wolf sets on the zombie, which strikes back; in the room he is no target of the zombie's (creative)
            wolf.setNoAi(false);
            zombie.setNoAi(false);
            wolf.setTarget(zombie);
            zombie.setTarget(wolf);
            user.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            EpitaphSession session = EpitaphSessions.predict(user, java.util.List.of(wolf, zombie), wolf);
            session.foreseeAll();
            user.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            died[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Death.class).stream()
                    .filter(death -> death.victim().equals(ActorKey.of(wolf)))
                    .mapToInt(death -> KingCrimsonEpitaphFixture.tickOf(session, death)).min().orElse(-1);
            helper.assertTrue(died[0] > session.passed(), "Setup: the zombie did not kill the wolf in the room, or it is past: " + died[0]);
            fixture.rule(session.isHisCreature(wolf) && session.binder().of(wolf) == null && !EpitaphSessions.isOnTrack(wolf),
                    "his own wolf under his crosshair is on a track");
            // he kills the zombie before the blow it was foreseen to strike
            zombie.invulnerableTime = 0;
            zombie.hurt(user.damageSources().playerAttack(user), 1000.0F);
            helper.assertTrue(zombie.isDeadOrDying(), "Setup: the zombie did not die");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || !session.ended() && session.passed() < died[0] + 3) {
                return;
            }
            running[0] = null;
            fixture.rule(wolf.isAlive() && wolf.getHealth() == 1.0F, "his wolf, whose foreseen killer he killed first, has "
                    + wolf.getHealth() + " health, alive " + wolf.isAlive());
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("His pet lives when he kills its foreseen killer first");
        }));
    }

    // R4-01 (c): a blast whose source is gone before it does not go off. A ghast's fireball is a thing of its own on a
    // track of its own: taken away in flight, its recorded blast (its ghast still there, its own track no longer) is void.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_r4_01_fireball_gone")
    public static void aFireballTakenAwayInFlightNeverBlows(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-r401c", 3, 24, 10);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        var ghast = fixture.hunter(EntityType.GHAST, 16.5D, 4.5D);
        fixture.base.onClose(ghast::discard);
        int[] blasts = detonations(fixture);
        EpitaphSession[] running = new EpitaphSession[1];
        ActorKey[] ball = new ActorKey[1];
        int[] at = {-1};
        boolean[] taken = new boolean[1];
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            health[0] = user.getHealth();
            EpitaphSession session = fixture.predict(ghast);
            session.foreseeAll();
            var shot = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Spawn.class).stream()
                    .filter(spawn -> spawn.type() == EntityType.FIREBALL).findFirst().orElse(null);
            helper.assertTrue(shot != null, "Setup: the ghast shot no fireball in the room");
            ball[0] = shot.child();
            at[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Explode.class).stream()
                    .filter(blast -> blast.origin().equals(ball[0]))
                    .mapToInt(blast -> KingCrimsonEpitaphFixture.tickOf(session, blast)).min().orElse(-1);
            helper.assertTrue(at[0] > KingCrimsonEpitaphFixture.tickOf(session, shot), "Setup: its fireball did not blow up in the room");
            blasts[0] = 0;
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null) {
                return;
            }
            Entity flying = session.bodyOf(ball[0]);
            if (!taken[0] && flying != null) {
                // the fireball for real, in flight: taken away (a wall of another mod, a despawn)
                taken[0] = true;
                flying.discard();
            }
            if (session.passed() < at[0] + 2 && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(taken[0], "Setup: the fireball never came for real");
            fixture.rule(blasts[0] == 0, "a fireball taken away in flight blew up " + blasts[0] + " times");
            fixture.rule(user.getHealth() == health[0], "the caster has " + user.getHealth() + " of " + health[0]);
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A fireball taken away in flight never blows");
        }));
    }

    // N2: with releaseOnVoidBlow on, a creature let go at a foreseen blow that no longer lands has nothing more foreseen of
    // it happen: its later ops are left out.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_n2_let_go")
    public static void aCreatureLetGoAtAVoidBlowDoesNothingMoreOfItsTrack(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-n2", 3, 16, 8);
        fixture.budget(0);
        withoutReflex(fixture);
        boolean release = rotp.addons.kingcrimson.KingCrimsonConfig.EPITAPH_RELEASE_ON_VOID_BLOW.get();
        fixture.base.onClose(() -> rotp.addons.kingcrimson.KingCrimsonConfig.EPITAPH_RELEASE_ON_VOID_BLOW.set(release));
        rotp.addons.kingcrimson.KingCrimsonConfig.EPITAPH_RELEASE_ON_VOID_BLOW.set(true);
        ServerPlayer user = fixture.user;
        var zombie = fixture.sturdy(fixture.hunter(EntityType.ZOMBIE, 5.5D, 2.5D));
        EpitaphSession[] running = new EpitaphSession[1];
        int[] struck = {-1};
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            struck[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                    .filter(hit -> hit.victim().equals(ActorKey.of(zombie)) && session.record().ownerOf(hit).equals(ActorKey.of(user)))
                    .mapToInt(hit -> KingCrimsonEpitaphFixture.tickOf(session, hit)).min().orElse(-1);
            helper.assertTrue(struck[0] > 0, "Setup: the caster's foreseen self never struck the zombie: " + struck[0]);
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || !session.ended() && session.passed() <= struck[0] + 1) {
                return;
            }
            running[0] = null;
            fixture.rule(!EpitaphSessions.isOnTrack(zombie), "Setup: the zombie was not let go at the blow that no longer lands");
            int later = 0;
            for (int tick = struck[0] + 1; tick <= session.record().foresight(); tick++) {
                for (RecordedOp op : session.record().ops(tick)) {
                    if (ActorKey.of(zombie).equals(session.record().ownerOf(op))) {
                        later++;
                        fixture.rule(session.skips(op), "an op of the let-go zombie at tick " + tick + " is still carried out: " + op);
                    }
                }
            }
            fixture.rule(later > 0, "Setup: the zombie has no op after the blow");
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A creature let go at a void blow does nothing more of its track");
        }));
    }

    // a skeleton set on a still cow, the caster no target of its (creative while the room is lived): its shot and its hit
    private record Shot(EpitaphSession session, ActorKey arrow, int hit) {}

    private static Shot shotAtTheCow(KingCrimsonEpitaphFixture fixture, GameTestHelper helper,
            net.minecraft.world.entity.monster.Skeleton skeleton, net.minecraft.world.entity.animal.Cow cow) {
        ServerPlayer user = fixture.user;
        skeleton.setNoAi(false);
        skeleton.setTarget(cow);
        user.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        EpitaphSession session = EpitaphSessions.predict(user, java.util.List.of(skeleton, cow));
        session.foreseeAll();
        user.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var spawn = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Spawn.class).stream()
                .filter(made -> made.type() == EntityType.ARROW).findFirst().orElse(null);
        helper.assertTrue(spawn != null, "Setup: the skeleton shot no arrow in the room");
        var hit = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                .filter(blow -> blow.victim().equals(ActorKey.of(cow)) && blow.actor().equals(spawn.child())).findFirst().orElse(null);
        helper.assertTrue(hit != null, "Setup: its arrow did not strike the cow in the room");
        return new Shot(session, spawn.child(), KingCrimsonEpitaphFixture.tickOf(session, hit));
    }

    private static int[] arrowHits(KingCrimsonEpitaphFixture fixture, Entity victim) {
        int[] hits = new int[1];
        fixture.listen(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post.class, event -> {
            if (event.getEntity() == victim && event.getSource().is(net.minecraft.world.damagesource.DamageTypes.ARROW)) {
                hits[0]++;
            }
        });
        return hits;
    }

    // N3: a shot already flying when its shooter is killed lands its foreseen hit: it is a thing of its own, still there.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_n3_shooter_killed")
    public static void aShotFlyingWhenItsShooterIsKilledStillLands(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-n3a", 3, 16, 8);
        fixture.budget(0);
        ServerPlayer user = fixture.user;
        var skeleton = fixture.mob(EntityType.SKELETON, 12.5D, 2.5D);
        skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
        var cow = fixture.mob(EntityType.COW, 5.5D, 2.5D);
        skeleton.setNoAi(true);
        cow.setNoAi(true);
        fixture.base.onClose(skeleton::discard);
        fixture.base.onClose(cow::discard);
        int[] hits = arrowHits(fixture, cow);
        Shot[] shot = new Shot[1];
        boolean[] killed = new boolean[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> shot[0] = shotAtTheCow(fixture, helper, skeleton, cow)));
        helper.onEachTick(() -> fixture.guarded(() -> {
            if (shot[0] == null) {
                return;
            }
            EpitaphSession session = shot[0].session();
            if (!killed[0] && session.bodyOf(shot[0].arrow()) != null) {
                // the arrow is out for real: its shooter dies
                killed[0] = true;
                skeleton.invulnerableTime = 0;
                skeleton.hurt(user.damageSources().playerAttack(user), 1000.0F);
            }
            if (!session.ended() && session.passed() < shot[0].hit() + 2) {
                return;
            }
            Shot done = shot[0];
            shot[0] = null;
            fixture.rule(killed[0] && skeleton.isDeadOrDying(), "Setup: the shooter was not killed with its arrow in flight");
            fixture.rule(hits[0] == 1, "the arrow in flight when its shooter died struck the cow " + hits[0] + " times, not once");
            if (!done.session().ended()) {
                done.session().end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A shot flying when its shooter is killed still lands");
        }));
    }

    // N3: a shot taken away in flight, its shooter still there, lands nothing.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_n3_shot_gone")
    public static void aShotTakenAwayInFlightLandsNothing(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-n3b", 3, 16, 8);
        fixture.budget(0);
        var skeleton = fixture.mob(EntityType.SKELETON, 12.5D, 2.5D);
        skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
        var cow = fixture.mob(EntityType.COW, 5.5D, 2.5D);
        skeleton.setNoAi(true);
        cow.setNoAi(true);
        fixture.base.onClose(skeleton::discard);
        fixture.base.onClose(cow::discard);
        int[] hits = arrowHits(fixture, cow);
        Shot[] shot = new Shot[1];
        boolean[] taken = new boolean[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> shot[0] = shotAtTheCow(fixture, helper, skeleton, cow)));
        helper.onEachTick(() -> fixture.guarded(() -> {
            if (shot[0] == null) {
                return;
            }
            EpitaphSession session = shot[0].session();
            Entity arrow = session.bodyOf(shot[0].arrow());
            if (!taken[0] && arrow != null) {
                taken[0] = true;
                arrow.discard();
            }
            if (!session.ended() && session.passed() < shot[0].hit() + 2) {
                return;
            }
            Shot done = shot[0];
            shot[0] = null;
            fixture.rule(taken[0], "Setup: the arrow never came for real");
            fixture.rule(hits[0] == 0, "an arrow taken away in flight struck the cow " + hits[0] + " times");
            if (!done.session().ended()) {
                done.session().end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A shot taken away in flight lands nothing");
        }));
    }

    // the blasts near this scene's caster: the tests beside it share the level
    private static int[] detonationsNear(KingCrimsonEpitaphFixture fixture) {
        int[] count = new int[1];
        fixture.listen(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate.class, event -> {
            if (event.getLevel() == fixture.level && event.getExplosion().center().distanceToSqr(fixture.user.position()) < 32.0D * 32.0D) {
                count[0]++;
            }
        });
        return count;
    }

    // N6: a ghast killed with its fireball in flight: the fireball is a thing of its own and still there, so its foreseen
    // blast goes off, once, as it would without Epitaph.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_n6_ghast_killed")
    public static void aFireballInFlightWhenItsGhastIsKilledStillBlows(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-n6", 3, 24, 10);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        var ghast = fixture.hunter(EntityType.GHAST, 16.5D, 4.5D);
        fixture.base.onClose(ghast::discard);
        int[] blasts = detonationsNear(fixture);
        EpitaphSession[] running = new EpitaphSession[1];
        ActorKey[] ball = new ActorKey[1];
        int[] at = {-1};
        boolean[] killed = new boolean[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.predict(ghast);
            session.foreseeAll();
            var shot = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Spawn.class).stream()
                    .filter(spawn -> spawn.type() == EntityType.FIREBALL).findFirst().orElse(null);
            helper.assertTrue(shot != null, "Setup: the ghast shot no fireball in the room");
            ball[0] = shot.child();
            at[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Explode.class).stream()
                    .filter(blast -> blast.origin().equals(ball[0]))
                    .mapToInt(blast -> KingCrimsonEpitaphFixture.tickOf(session, blast)).min().orElse(-1);
            helper.assertTrue(at[0] > KingCrimsonEpitaphFixture.tickOf(session, shot), "Setup: its fireball did not blow up in the room");
            blasts[0] = 0;
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null) {
                return;
            }
            if (!killed[0] && session.bodyOf(ball[0]) != null) {
                // the fireball is out for real: its ghast dies
                killed[0] = true;
                ghast.invulnerableTime = 0;
                ghast.hurt(user.damageSources().playerAttack(user), 1000.0F);
            }
            if (session.passed() < at[0] + 2 && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(killed[0] && ghast.isDeadOrDying(), "Setup: the ghast was not killed with its fireball in flight");
            fixture.rule(blasts[0] == 1, "the fireball of a ghast killed while it flew blew up " + blasts[0] + " times, not once");
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A fireball in flight when its ghast is killed still blows");
        }));
    }

    // Pass 4f A1-S22 (the owner's rule: a fired shot is the attack, its shooter's death does not undo it, a dodge is exact):
    // a fireball in flight at the press, its ghast under his crosshair and killed while it flies. His foreseen self saw it
    // and stepped aside, so it passes where he stands, bound to its track, and blows where it was foreseen to: on the glass
    // behind him, which it breaks, and on what stands there; its blast neither hurts nor moves him (R3-01).
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_s31d_dodged_fireball")
    public static void aFireballHeDodgedPassesHimAndBlowsBehindHimWhenItsGhastIsKilled(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-s31d-ball", 3, 28, 10);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        fixture.other("kc-s31d-ball-o", 2.5D, 9.5D);
        var server = fixture.level.getServer();
        var griefing = fixture.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING);
        boolean griefed = griefing.get();
        fixture.base.onClose(() -> griefing.set(griefed, server));
        griefing.set(true, server);
        net.minecraft.world.phys.Vec3 here = fixture.spot(6.5D, 2.0D, 4.5D);
        user.teleportTo(here.x, here.y, here.z);
        user.setYRot(-90.0F);
        user.setYHeadRot(-90.0F);
        user.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 600, 0));
        java.util.List<net.minecraft.core.BlockPos> wall = new java.util.ArrayList<>();
        for (int y = 1; y <= 5; y++) {
            for (int z = 0; z <= 9; z++) {
                wall.add(fixture.absolute(4, y, z));
                fixture.level.setBlockAndUpdate(fixture.absolute(4, y, z), net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState());
            }
        }
        var cow = fixture.mob(EntityType.COW, 5.5D, 5.0D);
        cow.setNoAi(true);
        var ghast = fixture.mob(EntityType.GHAST, 25.5D, 4.5D);
        ghast.setNoAi(true);
        ghast.teleportTo(ghast.getX(), ghast.getY() + 3.0D, ghast.getZ());
        fixture.base.onClose(ghast::discard);
        int[] blasts = detonations(fixture);
        net.minecraft.world.entity.projectile.LargeFireball[] ball = new net.minecraft.world.entity.projectile.LargeFireball[1];
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = {-1};
        int[] ticks = {0};
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            var from = ghast.position().add(-2.5D, 0.0D, 0.0D);
            ball[0] = new net.minecraft.world.entity.projectile.LargeFireball(fixture.level, ghast,
                    user.getEyePosition().subtract(from).normalize(), 1);
            ball[0].setPos(from.x, from.y, from.z);
            fixture.thing(ball[0]);
        }));
        helper.runAfterDelay(PRESS_AT + 1, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.pressAtFriend(ghast);
            session.foreseeAll();
            ActorKey key = ActorKey.of(ball[0]);
            var track = session.record().track(key);
            var me = session.record().track(ActorKey.of(user));
            double nearest = Double.MAX_VALUE;
            for (int tick = track == null ? 1 : track.firstTick(); track != null && tick <= track.lastTick(); tick++) {
                if (track.has(tick) && me != null && me.has(tick)) {
                    nearest = Math.min(nearest, track.frame(tick).position().distanceTo(me.frame(tick).position().add(0.0D, 0.9D, 0.0D)));
                }
            }
            helper.assertTrue(session.binder().of(ball[0]) != null && nearest > 1.5D,
                    "Setup: the fireball is not on its track, or his foreseen self did not step out of its way (nearest " + nearest + ")");
            at[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Explode.class).stream().filter(blast -> blast.origin().equals(key)
                    && !blast.blocks().isEmpty()).mapToInt(blast -> KingCrimsonEpitaphFixture.tickOf(session, blast)).min().orElse(-1);
            helper.assertTrue(at[0] > 0 && KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream()
                    .noneMatch(hit -> hit.victim().equals(ActorKey.of(user))),
                    "Setup: the fireball did not blow on the glass behind him in the room, or it hit him there");
            blasts[0] = 0;
            running[0] = session;
        }));
        net.minecraft.world.phys.Vec3[] stood = new net.minecraft.world.phys.Vec3[1];
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null) {
                return;
            }
            ticks[0]++;
            if (ticks[0] == 10) {
                ghast.kill();
                stood[0] = user.position();
                helper.assertTrue(ball[0].isAlive() && blasts[0] == 0, "Setup: the fireball was gone before its ghast was killed");
            }
            if (session.passed() < at[0] + 2 && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(ghast.isDeadOrDying(), "Setup: the ghast was not killed while its fireball flew");
            fixture.rule(blasts[0] == 1, "the dodged fireball of a dead ghast blew " + blasts[0] + " times, not once, for real");
            fixture.rule(wall.stream().anyMatch(pos -> !fixture.level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.GLASS)),
                    "its blast broke none of the glass behind him");
            fixture.rule(cow.getHealth() < cow.getMaxHealth(), "its blast spared the cow by the glass");
            fixture.rule(user.getHealth() == user.getMaxHealth() && user.position().distanceTo(stood[0]) < 1.0E-3D,
                    "the blast of the fireball he dodged hurt or moved him: health " + user.getHealth() + ", moved "
                            + user.position().distanceTo(stood[0]));
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A fireball he dodged passes him and blows behind him when its ghast is killed");
        }));
    }

    // R4-01 (c): a creeper dead before its foreseen blast, by no blow (its health set to nothing, as a kill that is no hurt
    // does, or a replayed hit after outsiders' harm): it is still on its track, and its blast does not go off.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_r4_01_dead_creeper")
    public static void aCreeperDeadByNoBlowNeverBlows(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-r401d", 3, 16, 8);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        var creeper = fixture.hunter(EntityType.CREEPER, 5.5D, 2.5D);
        fixture.base.onClose(creeper::discard);
        int[] blasts = detonationsNear(fixture);
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = {-1};
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            creeper.ignite();
            health[0] = user.getHealth();
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            at[0] = blastTick(session, creeper);
            helper.assertTrue(at[0] > 3, "Setup: the lit creeper did not go off in the room, or at once: " + at[0]);
            blasts[0] = 0;
            running[0] = session;
        }));
        helper.runAfterDelay(PRESS_AT + 2, () -> fixture.guarded(() -> {
            creeper.setHealth(0.0F);
            helper.assertTrue(creeper.isDeadOrDying() && EpitaphSessions.isOnTrack(creeper),
                    "Setup: the creeper is not dead on its track: dead " + creeper.isDeadOrDying());
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] + 2 && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(blasts[0] == 0, "a creeper dead before its foreseen blast blew up " + blasts[0] + " times");
            fixture.rule(user.getHealth() == health[0], "the caster has " + user.getHealth() + " of " + health[0]);
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A creeper dead by no blow never blows");
        }));
    }
}
