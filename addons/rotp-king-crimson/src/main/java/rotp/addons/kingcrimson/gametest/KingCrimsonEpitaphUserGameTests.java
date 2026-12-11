package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.PacketBytes;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxDriver;
import rotp.addons.kingcrimson.network.EpitaphForcedWalkPayload;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Epitaph, the user (EPITAPH-ARCH 3.1 to 3.4 and section 4). His phantom fights what hunts him and gets out of the
 * way of harm. Under the owner's rule of 2026-11-22 (NH-04) he is never walked along it: nothing foreseen of or for him
 * happens to him; he keeps control of himself, his Stand, his stamina and his cooldowns.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphUserGameTests {
    private static final short STEP_KEY = 33;

    private KingCrimsonEpitaphUserGameTests() {}

    // The passive erase would answer a foreseen hit: where a test is about the hit itself, it is switched off.
    private static void withoutReflex(KingCrimsonEpitaphFixture fixture) {
        boolean reflex = KingCrimsonConfig.REFLEX_ERASE.get();
        fixture.base.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(reflex));
        KingCrimsonConfig.REFLEX_ERASE.set(false);
        fixture.steadyHealth();
    }

    // The press comes before a creature that was just put there has had the time to reach the user for real.
    private static final int PRESS_AT = 5;

    private static List<RecordedOp.Damage> blowsOf(EpitaphSession session, Entity striker) {
        ActorKey key = ActorKey.of(striker);
        return KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream().filter(hit -> hit.actor().equals(key)).toList();
    }

    private static List<RecordedOp.Damage> hitsOn(EpitaphSession session, Entity struck) {
        ActorKey key = ActorKey.of(struck);
        return KingCrimsonEpitaphFixture.ops(session, RecordedOp.Damage.class).stream().filter(hit -> hit.victim().equals(key)).toList();
    }

    // C1
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_epitaph_user_foes")
    public static void userPhantomFightsOnlyWhatHuntsTheUser(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-foes", 4, 20, 8);
        withoutReflex(fixture);
        Zombie hunter = fixture.hunter(EntityType.ZOMBIE, 9.5D, 2.5D);
        // Beside the user, nearer than what hunts him, and after nobody.
        Cow cow = fixture.mob(EntityType.COW, 3.5D, 4.5D);
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.predict(hunter, cow);
            session.foreseeAll();
            List<RecordedOp.Damage> blows = blowsOf(session, fixture.user);
            ActorKey zombie = ActorKey.of(hunter);
            ActorKey beside = ActorKey.of(cow);
            fixture.rule(blows.stream().anyMatch(hit -> hit.victim().equals(zombie)), "Setup: in " + session.record().foresight()
                    + " ticks the phantom of the user never struck the zombie that hunts him (" + blows.size() + " blows in all)");
            long onCow = blows.stream().filter(hit -> hit.victim().equals(beside)).count();
            fixture.rule(onCow == 0L, "the phantom of the user struck a cow " + onCow + " times that stood beside it and was after nobody");
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("The phantom of the user fights only what hunts him");
        }));
    }


    // C2
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_creeper")
    public static void userPhantomAvoidsTheSwellingCreeper(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-creeper", 4, 24, 12);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        Creeper creeper = fixture.hunter(EntityType.CREEPER, 5.5D, 2.5D);
        EpitaphSession[] running = new EpitaphSession[1];
        RecordedOp.Explode[] foreseen = new RecordedOp.Explode[1];
        int[] at = new int[1];
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            // It will go off whatever its target does: a blast there is no talking it out of.
            creeper.ignite();
            health[0] = user.getHealth();
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            List<RecordedOp.Explode> blasts = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Explode.class);
            helper.assertTrue(!blasts.isEmpty(), "Setup: the lit creeper did not go off in the room");
            RecordedOp.Explode blast = blasts.get(0);
            foreseen[0] = blast;
            at[0] = KingCrimsonEpitaphFixture.tickOf(session, blast);
            EntityTrack own = session.record().track(user.getId());
            Vec3 centre = new Vec3(blast.x(), blast.y(), blast.z());
            double away = KingCrimsonEpitaphFixture.on(own, at[0]).distanceTo(centre);
            fixture.rule(away > 2.0D * blast.radius(), "at the blast of tick " + at[0] + " the phantom of the user stood " + away
                    + " blocks from it: a blast of power " + blast.radius() + " harms within " + 2.0D * blast.radius());
            long burnt = hitsOn(session, user).stream().filter(hit -> hit.source().is(DamageTypeTags.IS_EXPLOSION)).count();
            fixture.rule(burnt == 0L, "the phantom of the user was caught by the blast " + burnt + " times");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] && !session.ended()) {
                return;
            }
            running[0] = null;
            // For real: walked along what his phantom did, he is out of the blast when it comes, and unhurt.
            // NH-04: for real he is not walked: where he goes is his to choose, as without Epitaph; and the replayed blast
            // leaves him alone (R4-01)
            fixture.rule(!EpitaphPredictions.isForcedWalking(user), "the caster is walked out of the way his phantom went");
            fixture.rule(user.getHealth() == health[0], "when the foreseen blast was replayed the caster has " + user.getHealth()
                    + " of " + health[0]);
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("The phantom of the user gets out of the blast of a creeper");
        }));
    }


    // C4, and T4 of section 4: the hit comes as a real hit, with the amount it was dealt with.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_hit")
    public static void aForeseenHitIsNotForcedOnTheCaster(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-hit", 3, 16, 6);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerLevel level = fixture.level;
        ServerPlayer user = fixture.user;
        // On hard a player takes half as much again of a blow of a creature: the blow is scaled once, by him.
        Difficulty difficulty = level.getDifficulty();
        fixture.base.onClose(() -> level.getServer().setDifficulty(difficulty, true));
        level.getServer().setDifficulty(Difficulty.HARD, true);
        Zombie zombie = fixture.sturdy(fixture.hunter(EntityType.ZOMBIE, 5.5D, 2.5D));
        EpitaphSession[] running = new EpitaphSession[1];
        RecordedOp.Damage[] foreseen = new RecordedOp.Damage[1];
        int[] at = new int[1];
        List<String> landed = new ArrayList<>();
        fixture.listen(LivingIncomingDamageEvent.class, event -> {
            EpitaphSession session = running[0];
            if (session != null && event.getEntity() == user) {
                landed.add("while tick " + (session.passed() + 1) + " was carried out a hit of " + event.getAmount() + " by "
                        + (event.getSource().getEntity() == zombie ? "the zombie" : String.valueOf(event.getSource().getEntity())));
            }
        });
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            List<RecordedOp.Damage> hits = hitsOn(session, user);
            helper.assertTrue(!hits.isEmpty(), "Setup: in " + session.record().foresight() + " ticks the zombie never hit the phantom of the user");
            foreseen[0] = hits.get(0);
            at[0] = KingCrimsonEpitaphFixture.tickOf(session, foreseen[0]);
            // A zombie strikes once a second, and a player can be hit again half a second after a hit.
            fixture.rule(hits.size() >= 2, "in the " + (session.record().foresight() - at[0]) + " ticks after its first hit the zombie that"
                    + " stands at the phantom of the user never hit it again: the frames after a hit do not run down for it");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] && !session.ended()) {
                return;
            }
            running[0] = null;
            RecordedOp.Damage hit = foreseen[0];
            fixture.rule(KingCrimsonGroundGameTestFixture.near(hit.amount(), 3.0F), "the blow of a zombie was recorded as " + hit.amount()
                    + ", not as the 3 it was dealt with");
            // NH-04: what was foreseen for him is not forced on him: no blow of the record lands on him
            fixture.rule(landed.isEmpty() && user.getHealth() == user.getMaxHealth(), "foreseen for tick " + at[0]
                    + ", a hit was forced on the caster: " + landed + "; he has " + user.getHealth());
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("A foreseen hit is not forced on the caster");
        }));
    }


    // C9 (rulings after stages A and B, R1): a player foreseen to die takes his last foreseen blow for real.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_death")
    public static void aForeseenDeathOfTheCasterIsNotForcedOnHim(GameTestHelper helper) {
        foreseenDeath(helper, "kc-ep-death", false);
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_death_forced")
    public static void withTheSettingTheCastersForeseenDeathIsNotForced(GameTestHelper helper) {
        foreseenDeath(helper, "kc-ep-forced", true);
    }

    private static void foreseenDeath(GameTestHelper helper, String name, boolean forced) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, name, 2, 16, 6);
        fixture.budget(0);
        withoutReflex(fixture);
        boolean was = KingCrimsonConfig.EPITAPH_FORCE_PLAYER_DEATH.get();
        fixture.base.onClose(() -> KingCrimsonConfig.EPITAPH_FORCE_PLAYER_DEATH.set(was));
        KingCrimsonConfig.EPITAPH_FORCE_PLAYER_DEATH.set(forced);
        ServerPlayer user = fixture.user;
        fixture.sturdy(fixture.hunter(EntityType.ZOMBIE, 5.5D, 2.5D));
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = new int[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            // Nearly dead as his future is foreseen: his copy dies of the first blow.
            user.setHealth(2.0F);
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            ActorKey key = ActorKey.of(user);
            List<RecordedOp.Death> deaths = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Death.class).stream()
                    .filter(death -> death.victim().equals(key)).toList();
            helper.assertTrue(!deaths.isEmpty(), "Setup: the phantom of a user with 2 health was not killed by the zombie");
            at[0] = KingCrimsonEpitaphFixture.tickOf(session, deaths.get(0));
            // The Stand of a phantom that dies leaves the room with it, in the tick of its death.
            ActorKey standKey = ActorKey.of(fixture.power.getSummonedStandEntity());
            List<Integer> left = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Remove.class).stream()
                    .filter(gone -> gone.actor().equals(standKey)).map(gone -> KingCrimsonEpitaphFixture.tickOf(session, gone)).toList();
            fixture.rule(left.size() == 1 && left.get(0) == at[0], "the phantom of the user died at tick " + at[0]
                    + " and its Stand left the room at " + left);
            // What his copy did not have: he is whole when the blow comes.
            user.setHealth(user.getMaxHealth());
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            // Not forced, he is looked at three ticks past his foreseen death: what followed from it in the room has its ticks then.
            if (session == null || session.passed() < at[0] + (forced ? 0 : 3) && !session.ended()) {
                return;
            }
            running[0] = null;
            // NH-10 and NH-04: neither his last foreseen blow nor his foreseen death is forced on him, whatever the setting
            fixture.rule(user.isAlive() && user.getHealth() == user.getMaxHealth() && !EpitaphPredictions.isForcedWalking(user),
                    "foreseen to die at tick " + at[0] + (forced ? " with the setting on" : "") + ", the caster has " + user.getHealth()
                            + " health, " + (EpitaphPredictions.isForcedWalking(user) ? "walked" : "free"));
            var stand = fixture.power.getSummonedStandEntity();
            fixture.rule(stand != null && !stand.isRemoved() && session.binder().of(stand) == null,
                    "past the death foreseen for him, the Stand of the caster is " + (stand == null || stand.isRemoved() ? "gone"
                            : "out, on a track"));
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish(forced ? "With the setting the caster's foreseen death is not forced" : "The caster's foreseen death is not forced on him");
        }));
    }


    private static boolean onItsTrack(EpitaphSession session, Entity body) {
        EntityTrack track = session.record().track(body.getId());
        return EpitaphSessions.isOnTrack(body) && track != null
                && body.position().distanceTo(KingCrimsonEpitaphFixture.on(track, session.clock().body())) < 1.0E-6D;
    }

    private static void voidedPart(GameTestHelper helper, String name, boolean letGo) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, name, 4, 24, 10);
        fixture.budget(0);
        withoutReflex(fixture);
        boolean was = KingCrimsonConfig.EPITAPH_RELEASE_ON_VOID_BLOW.get();
        fixture.base.onClose(() -> KingCrimsonConfig.EPITAPH_RELEASE_ON_VOID_BLOW.set(was));
        KingCrimsonConfig.EPITAPH_RELEASE_ON_VOID_BLOW.set(letGo);
        ServerPlayer user = fixture.user;
        // One blow of his kills the near one; the far one cannot be stopped, and reaches him.
        Zombie weak = fixture.hunter(EntityType.ZOMBIE, 8.5D, 2.5D);
        weak.setHealth(1.0F);
        Zombie strong = fixture.sturdy(fixture.hunter(EntityType.ZOMBIE, 13.5D, 5.5D));
        EpitaphSession[] running = new EpitaphSession[1];
        // The ticks of the future: the step, the death of the weak one, the next hit on him, his next blow on the strong one.
        int[] stepAt = new int[1];
        int[] death = new int[1];
        int[] hit = new int[1];
        int[] blow = new int[1];
        boolean[] stepped = {false};
        int[] struck = new int[1];
        float[] health = new float[1];
        fixture.listen(LivingIncomingDamageEvent.class, event -> {
            if (!stepped[0] || event.getEntity() != user) {
                return;
            }
            if (EpitaphSandbox.replaying()) {
                struck[0]++;
                return;
            }
            // A released zombie can land a live hit before the test observes its release.
            Entity attacker = event.getSource().getDirectEntity();
            if ((attacker == weak || attacker == strong) && !EpitaphSessions.isOnTrack(attacker)) {
                event.setCanceled(true);
            }
        });
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            ActorKey own = ActorKey.of(user);
            ActorKey near = ActorKey.of(weak);
            ActorKey far = ActorKey.of(strong);
            death[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Death.class).stream()
                    .filter(died -> died.victim().equals(near) && died.actor().equals(own))
                    .mapToInt(died -> KingCrimsonEpitaphFixture.tickOf(session, died)).findFirst().orElse(-1);
            stepAt[0] = death[0] - 4;
            helper.assertTrue(stepAt[0] >= 2, "Setup: the phantom of the user did not kill the zombie that one blow kills, or too soon: at tick "
                    + death[0]);
            hit[0] = hitsOn(session, user).stream().mapToInt(landed -> KingCrimsonEpitaphFixture.tickOf(session, landed))
                    .filter(tick -> tick > stepAt[0] + 8).findFirst().orElse(-1);
            blow[0] = blowsOf(session, user).stream().filter(landed -> landed.victim().equals(far))
                    .mapToInt(landed -> KingCrimsonEpitaphFixture.tickOf(session, landed)).filter(tick -> tick > stepAt[0]).findFirst().orElse(-1);
            helper.assertTrue(hit[0] > 0 && blow[0] > 0, "Setup: after tick " + stepAt[0] + " the zombie that cannot be stopped never hit the phantom"
                    + " of the user (tick " + hit[0] + "), or his phantom never struck it (tick " + blow[0] + ")");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null) {
                return;
            }
            if (!stepped[0] && session.passed() >= stepAt[0]) {
                health[0] = user.getHealth();
                Vec3 stood = user.position();
                helper.assertTrue(EpitaphPredictions.isForcedWalking(user), "Setup: at tick " + stepAt[0] + " the user is not walked");
                EpitaphPredictions.onUserStepped(user);
                stepped[0] = true;
                fixture.rule(session.userVoid() && !EpitaphPredictions.isForcedWalking(user) && user.position().distanceTo(stood) < 1.0E-9D,
                        "the step did not let the user go where he stood: void " + session.userVoid() + ", walked "
                                + EpitaphPredictions.isForcedWalking(user) + ", moved " + user.position().distanceTo(stood));
            }
            if (!session.ended()) {
                boolean weakFree = session.passed() >= death[0];
                fixture.rule(weakFree ? weak.isAlive() && !EpitaphSessions.isOnTrack(weak) : onItsTrack(session, weak), weakFree
                        ? "past tick " + death[0] + ", where his phantom would have killed it, the zombie is dead or still held"
                        : "at tick " + session.clock().body() + " the zombie his phantom would kill at " + death[0] + " is off its track");
                if (weakFree) {
                    // Let go, it would come at him by itself: that is not what is looked at here.
                    weak.setNoAi(true);
                }
                boolean strongFree = letGo && session.passed() >= blow[0];
                fixture.rule(strongFree ? strong.isAlive() && !EpitaphSessions.isOnTrack(strong) : onItsTrack(session, strong), strongFree
                        ? "with the setting, past his blow of tick " + blow[0] + " that no longer lands the zombie is still held, or dead"
                        : "at tick " + session.clock().body() + " the zombie that hunts him is off its track");
                if (!strongFree) {
                    return;
                }
                session.end(EpitaphEnd.CANCELLED);
            }
            running[0] = null;
            fixture.rule(letGo || session.endedAs() == EpitaphEnd.COMPLETE, "his prediction ended as " + session.endedAs());
            fixture.rule(letGo || session.passed() >= hit[0] && struck[0] == 0 && user.getHealth() == health[0], "a hit foreseen for tick " + hit[0]
                    + ", after his step: " + struck[0] + " hits of the record landed on him, health " + health[0] + " -> "
                    + user.getHealth() + ", carried out to tick " + session.passed());
            fixture.rule(session.record().skipped() > 0, "Setup: no op of the record was left out");
            fixture.finish(letGo ? "With the setting a creature is let go at a blow that no longer lands" : "A step voids only the user's part");
        }));
    }



    // Question 2 of the owner, the other answer, behind its setting: the user keeps control.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_free")
    public static void theCasterIsNeverWalked(GameTestHelper helper) {
        // Resolve 4: a zombie made a moment ago begins its attack a second late, and its phantom with it (the warm start).
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-free", 4, 16, 6);
        fixture.budget(0);
        withoutReflex(fixture);
        // NH-04: set to follow his phantom, he is not walked all the same
        boolean follows = KingCrimsonConfig.EPITAPH_USER_FOLLOWS_PHANTOM.get();
        fixture.base.onClose(() -> KingCrimsonConfig.EPITAPH_USER_FOLLOWS_PHANTOM.set(follows));
        KingCrimsonConfig.EPITAPH_USER_FOLLOWS_PHANTOM.set(true);
        ServerPlayer user = fixture.user;
        fixture.sturdy(fixture.hunter(EntityType.ZOMBIE, 5.5D, 2.5D));
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = new int[1];
        float[] health = new float[1];
        Vec3[] stood = new Vec3[1];
        boolean[] slowed = new boolean[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            health[0] = user.getHealth();
            stood[0] = user.position();
            EpitaphSession session = fixture.press(null);
            session.foreseeAll();
            List<RecordedOp.Damage> hits = hitsOn(session, user);
            helper.assertTrue(!hits.isEmpty(), "Setup: the zombie never hit the phantom of a user who stands still");
            at[0] = KingCrimsonEpitaphFixture.tickOf(session, hits.get(0));
            fixture.rule(session.userVoid() && !EpitaphPredictions.isForcedWalking(user), "set to follow his phantom, the caster is walked");
            // his foreseen self is foreseen and shown, as in the manga form: it fights what hunts him
            fixture.rule(session.room().info(ActorKey.of(user)) != null
                    && session.room().shows(session.room().info(ActorKey.of(user)).entity),
                    "the phantom of the caster is not shown to him");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session != null && !session.ended() && session.clock().inPhase()) {
                // NH-05: in the slow phase he, his stamina and his cooldowns live at the server's pace
                slowed[0] |= rotp.addons.kingcrimson.epitaph.EpitaphSessions.staminaGain(fixture.power) != 1.0F;
            }
            if (session == null || session.passed() < at[0] && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(user.getHealth() == health[0] && user.position().distanceTo(stood[0]) < 1.0E-9D && session.record().skipped() > 0,
                    "past the hit foreseen for tick " + at[0] + " the caster has " + user.getHealth() + " of " + health[0]
                            + " health and stands " + user.position().distanceTo(stood[0]) + " blocks from where he stood; "
                            + session.record().skipped() + " ops were left out");
            fixture.rule(!slowed[0], "in the slow phase the stamina of the caster filled at a slowed pace");
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("The caster is never walked");
        }));
    }

    // A user who keeps control keeps his seat and his mount: neither is foreseen, and nothing holds the mount.
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_epitaph_user_rides_free")
    public static void aUserWhoRidesAndKeepsControlIsNotForeseen(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-rides-free", 2, 16, 6);
        fixture.userKeepsControl();
        aRidingUserIsLeftOut(fixture, "A user who rides and keeps control is not foreseen");
    }

    // What he rides cannot be foreseen (the setting names its type): he is not foreseen either, as before the ruling.
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_epitaph_user_rides_denied")
    public static void aUserWhoRidesWhatCannotBeForeseenIsNotForeseen(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-rides-denied", 2, 16, 6);
        String denied = KingCrimsonConfig.EPITAPH_DENIED_ENTITIES.get();
        fixture.base.onClose(() -> KingCrimsonConfig.EPITAPH_DENIED_ENTITIES.set(denied));
        KingCrimsonConfig.EPITAPH_DENIED_ENTITIES.set(denied.isBlank() ? "minecraft:pig" : denied + ",minecraft:pig");
        aRidingUserIsLeftOut(fixture, "A user who rides what cannot be foreseen is not foreseen");
    }

    private static void aRidingUserIsLeftOut(KingCrimsonEpitaphFixture fixture, String title) {
        GameTestHelper helper = fixture.helper;
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        Pig mount = fixture.mob(EntityType.PIG, 2.5D, 2.5D);
        mount.setNoAi(true);
        Zombie zombie = fixture.sturdy(fixture.hunter(EntityType.ZOMBIE, 9.5D, 2.5D));
        EpitaphSession[] running = new EpitaphSession[1];
        float[] health = new float[1];
        helper.runAfterDelay(2, () -> fixture.guarded(
                () -> helper.assertTrue(user.startRiding(mount, true), "Setup: the user did not mount the pig")));
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            helper.assertTrue(user.getVehicle() == mount, "Setup: at the press the user does not ride");
            health[0] = user.getHealth();
            EpitaphSession session = fixture.press(null);
            fixture.rule(session.room().phantom(user.getId()) == null && session.room().phantom(mount.getId()) == null,
                    "the user was given " + (session.room().phantom(user.getId()) == null ? "no" : "a") + " phantom and what he rides "
                            + (session.room().phantom(mount.getId()) == null ? "none" : "one"));
            fixture.rule(session.userVoid() && !EpitaphPredictions.isForcedWalking(user) && !EpitaphSessions.isOnTrack(mount),
                    "the user is walked, or his part is not void, or his mount is held: void " + session.userVoid() + ", walked "
                            + EpitaphPredictions.isForcedWalking(user) + ", the mount on a track " + EpitaphSessions.isOnTrack(mount));
            fixture.rule(EpitaphSessions.isOnTrack(zombie), "the zombie that hunts a user who rides is not foreseen");
            running[0] = session;
        }));
        helper.runAfterDelay(PRESS_AT + 12, () -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            fixture.rule(!session.ended() && EpitaphSessions.isOnTrack(zombie), "twelve ticks after the press his prediction "
                    + (session.ended() ? "ended as " + session.endedAs() : "goes on") + " and the zombie is "
                    + (EpitaphSessions.isOnTrack(zombie) ? "on its track" : "off its track"));
            fixture.rule(user.getVehicle() == mount && !EpitaphPredictions.isForcedWalking(user) && user.getHealth() == health[0],
                    "twelve ticks after the press the user who rode " + (user.getVehicle() == mount ? "still rides" : "is off his mount")
                            + (EpitaphPredictions.isForcedWalking(user) ? ", is walked" : "") + ", health " + health[0] + " -> " + user.getHealth());
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish(title);
        }));
    }

    // 3.1, the dodges of the mind. A mind that dodges wrongly walks the real user wrongly: each is seen in the room and for real.
    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_tnt")
    public static void userPhantomRunsFromPrimedTnt(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-tnt", 4, 24, 12);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        EpitaphSession[] running = new EpitaphSession[1];
        RecordedOp.Explode[] foreseen = new RecordedOp.Explode[1];
        PrimedTnt[] lit = new PrimedTnt[1];
        int[] at = new int[1];
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            // Between him and the edge of the floor: the way out is across the floor.
            Vec3 beside = fixture.spot(0.5D, 2.0D, 2.5D);
            PrimedTnt tnt = fixture.thing(new PrimedTnt(fixture.level, beside.x, beside.y, beside.z, null));
            tnt.setFuse(60);
            tnt.setDeltaMovement(Vec3.ZERO);
            lit[0] = tnt;
            health[0] = user.getHealth();
            // Under the crosshair: the one thing a press foresees whatever it is.
            EpitaphSession session = fixture.press(tnt);
            session.foreseeAll();
            List<RecordedOp.Explode> blasts = KingCrimsonEpitaphFixture.ops(session, RecordedOp.Explode.class);
            helper.assertTrue(!blasts.isEmpty(), "Setup: the primed TNT did not go off in the room");
            RecordedOp.Explode blast = blasts.get(0);
            foreseen[0] = blast;
            at[0] = KingCrimsonEpitaphFixture.tickOf(session, blast);
            EntityTrack own = session.record().track(user.getId());
            Vec3 centre = new Vec3(blast.x(), blast.y(), blast.z());
            double away = KingCrimsonEpitaphFixture.on(own, at[0]).distanceTo(centre);
            fixture.rule(away > 2.0D * blast.radius(), "at the blast of tick " + at[0] + " the phantom of the user stood " + away
                    + " blocks from the TNT: a blast of power " + blast.radius() + " harms within " + 2.0D * blast.radius());
            long burnt = hitsOn(session, user).stream().filter(hit -> hit.source().is(DamageTypeTags.IS_EXPLOSION)).count();
            fixture.rule(burnt == 0L, "the phantom of the user was caught by the blast of the TNT " + burnt + " times");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] && !session.ended()) {
                return;
            }
            running[0] = null;
            // NH-04: for real he is not walked: where he goes is his to choose, as without Epitaph; and the replayed blast
            // leaves him alone (R4-01)
            fixture.rule(!EpitaphPredictions.isForcedWalking(user), "the caster is walked out of the way his phantom went");
            fixture.rule(user.getHealth() == health[0], "when the foreseen blast was replayed the caster has " + user.getHealth()
                    + " of " + health[0]);
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("The phantom of the user runs out of the blast of primed TNT");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_anvil")
    public static void userPhantomStepsFromUnderAFallingBlock(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-under", 4, 16, 8);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerLevel level = fixture.level;
        ServerPlayer user = fixture.user;
        EpitaphSession[] running = new EpitaphSession[1];
        RecordedOp.SetBlock[] landing = new RecordedOp.SetBlock[1];
        int[] at = new int[1];
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            // Straight above him, and it hurts what it lands on, as an anvil that fell by itself does.
            FallingBlockEntity anvil = fixture.base.track(FallingBlockEntity.fall(level, user.blockPosition().above(14),
                    Blocks.ANVIL.defaultBlockState()));
            anvil.setHurtsEntities(2.0F, 40);
            health[0] = user.getHealth();
            EpitaphSession session = fixture.press(anvil);
            session.foreseeAll();
            landing[0] = KingCrimsonEpitaphFixture.ops(session, RecordedOp.SetBlock.class).stream()
                    .filter(set -> set.state().getBlock() instanceof AnvilBlock).findFirst().orElse(null);
            helper.assertTrue(landing[0] != null, "Setup: the anvil did not land in the room");
            at[0] = KingCrimsonEpitaphFixture.tickOf(session, landing[0]);
            helper.assertTrue(landing[0].pos().getX() == user.getBlockX() && landing[0].pos().getZ() == user.getBlockZ(),
                    "Setup: the anvil did not come down where the user stood, but at " + landing[0].pos());
            EntityTrack own = session.record().track(user.getId());
            double aside = beside(KingCrimsonEpitaphFixture.on(own, at[0]), landing[0].pos());
            fixture.rule(aside > 0.8D, "when the anvil landed at tick " + at[0] + " the phantom of the user stood " + aside
                    + " blocks from the middle of its column: under it");
            long struck = hitsOn(session, user).stream().filter(hit -> hit.source().is(DamageTypes.FALLING_ANVIL)).count();
            fixture.rule(struck == 0L, "the phantom of the user was struck by the anvil " + struck + " times");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] && !session.ended()) {
                return;
            }
            running[0] = null;
            // NH-04: for real he is not walked: where he goes is his to choose, as without Epitaph
            fixture.rule(!EpitaphPredictions.isForcedWalking(user), "the caster is walked out of the way his phantom went");
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("The phantom of the user steps from under a falling block");
        }));
    }

    // How far a place is, on the flat, from the middle of the column of a block.
    private static double beside(Vec3 place, BlockPos column) {
        double dx = place.x - (column.getX() + 0.5D);
        double dz = place.z - (column.getZ() + 0.5D);
        return Math.sqrt(dx * dx + dz * dz);
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "kc_epitaph_user_shot")
    public static void userPhantomStepsOutOfTheFlightOfAShot(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-shot", 4, 24, 8);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerLevel level = fixture.level;
        ServerPlayer user = fixture.user;
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = new int[1];
        float[] health = new float[1];
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            // Lobbed at him from fourteen blocks, as a skeleton lobs its arrow from afar: it comes down on him.
            Vec3 from = fixture.spot(16.5D, 3.3D, 2.5D);
            Arrow arrow = new Arrow(level, from.x, from.y, from.z, new ItemStack(Items.ARROW), null);
            double dx = user.getX() - from.x;
            double dy = user.getY(0.3333D) - from.y;
            double dz = user.getZ() - from.z;
            arrow.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.2D, dz, 1.6F, 0.0F);
            fixture.thing(arrow);
            health[0] = user.getHealth();
            Vec3 stood = user.position();
            EpitaphSession session = fixture.press(arrow);
            session.foreseeAll();
            EntityTrack flight = session.record().track(arrow.getId());
            EntityTrack own = session.record().track(user.getId());
            helper.assertTrue(flight != null && own != null, "Setup: the arrow under the crosshair or the user is not foreseen");
            // Where he stood at the press the arrow came through: it was coming at him.
            double nearest = Double.MAX_VALUE;
            for (int tick = flight.firstTick(); tick < flight.lastTick(); tick++) {
                Vec3 a = flight.frame(tick).position();
                Vec3 b = flight.frame(tick + 1).position();
                for (int part = 0; part <= 8; part++) {
                    Vec3 on = a.lerp(b, part / 8.0D);
                    if (on.y >= stood.y - 0.3D && on.y <= stood.y + 2.1D) {
                        nearest = Math.min(nearest, Math.sqrt((on.x - stood.x) * (on.x - stood.x) + (on.z - stood.z) * (on.z - stood.z)));
                    }
                }
            }
            helper.assertTrue(nearest < 0.55D, "Setup: the arrow passed " + nearest + " blocks from where the user stood at the press: it was"
                    + " not coming at him");
            at[0] = flight.lastTick();
            long struck = hitsOn(session, user).stream().filter(hit -> hit.source().is(DamageTypeTags.IS_PROJECTILE)).count();
            fixture.rule(struck == 0L, "the phantom of the user was struck by the arrow " + struck + " times");
            double aside = Math.abs(KingCrimsonEpitaphFixture.on(own, own.lastTick()).z - stood.z);
            fixture.rule(aside > 0.5D, "the phantom of the user ended " + aside + " blocks to the side of where he stood: it did not step out");
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(session.passed() >= at[0] && user.getHealth() == health[0], "when the real arrow had flown (tick " + session.passed()
                    + " of " + at[0] + ") the user has " + user.getHealth() + " of " + health[0] + " health");
            session.end(EpitaphEnd.CANCELLED);
            fixture.finish("The phantom of the user steps out of the flight of a shot");
        }));
    }

    // The ticks of the future, up to one, at which the poison of the user harmed his phantom.
    private static List<Integer> poisonTicks(EpitaphSession session, ServerPlayer user, int upTo) {
        List<Integer> ticks = new ArrayList<>();
        for (RecordedOp.Damage hit : hitsOn(session, user)) {
            int tick = KingCrimsonEpitaphFixture.tickOf(session, hit);
            if (tick <= upTo && hit.source().is(NeoForgeMod.POISON_DAMAGE)) {
                ticks.add(tick);
            }
        }
        return ticks;
    }

    // The core ends a sprint in a stun as the tick of a player starts: for a phantom that is after its mind has steered it
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_epitaph_user_stun")
    public static void aStunnedPhantomDoesNotSprint(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-stun", 4, 24, 12);
        fixture.budget(0);
        withoutReflex(fixture);
        ServerPlayer user = fixture.user;
        helper.runAfterDelay(PRESS_AT, () -> fixture.guarded(() -> {
            // Something to run from: the mind of his phantom wants to sprint, stunned or not.
            Vec3 beside = fixture.spot(0.5D, 2.0D, 2.5D);
            PrimedTnt tnt = fixture.thing(new PrimedTnt(fixture.level, beside.x, beside.y, beside.z, null));
            tnt.setFuse(60);
            tnt.setDeltaMovement(Vec3.ZERO);
            int[] sprinted = new int[2];
            int leaks = EpitaphSandbox.leaks();
            for (int round = 0; round < 2; round++) {
                if (round == 1) {
                    user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 200, 0));
                    helper.assertTrue(ModStatusEffects.isStunned(user) && ModStatusEffects.isStunned(fixture.power.getSummonedStandEntity()),
                            "Setup: the user and his Stand could not be stunned");
                }
                EpitaphSession session = fixture.press(tnt);
                helper.assertTrue(session.room().phantom(user.getId()) instanceof ServerPlayer, "Setup: the user has no phantom");
                ServerPlayer phantom = (ServerPlayer) session.room().phantom(user.getId());
                if (round == 1) {
                    // The core gives a Stand the stun of its user as it is summoned: the Stand of the copy is summoned so.
                    StandPower copied = StandPower.get(phantom);
                    fixture.rule(copied != null && copied.getSummonedStandEntity() != null
                            && ModStatusEffects.isStunned(copied.getSummonedStandEntity()), "the Stand of a stunned user is stunned,"
                                    + " and the Stand of his phantom is not");
                }
                for (int tick = 0; tick < 30; tick++) {
                    SandboxDriver.step(session.room());
                    sprinted[round] += phantom.isSprinting() ? 1 : 0;
                }
                session.end(EpitaphEnd.CANCELLED);
            }
            helper.assertTrue(sprinted[0] >= 5, "Setup: with primed TNT beside it the phantom of the user was sprinting at the end of"
                    + " only " + sprinted[0] + " of 30 ticks of the room");
            fixture.rule(sprinted[1] == 0, "stunned, the phantom of the user was sprinting at the end of " + sprinted[1]
                    + " of 30 ticks of the room");
            fixture.rule(EpitaphSandbox.leaks() == leaks, "making the phantoms of a stunned user and his Stand counted as reaching"
                    + " past the room: " + EpitaphSandbox.firstLeak());
            fixture.finish("A stunned phantom does not sprint");
        }));
    }
}
