package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import com.mojang.datafixers.util.Either;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.state.KingCrimsonReflexErase;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.EraseKind;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.LedgerSummary;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The owner, 2026-12-06 (the lane's DECISIONS.md keeps his words whole): the passive time erase is also there to "直接規避致死傷害
 * 從而不受傷". A death that a fate brings about is such a killing hit: the core deals it as damage of the fate type, which
 * carries the bypass tags of the invulnerable states, so the passive used to turn it away as it does what pierces an erase,
 * and the core forced the death on him all the same. Now a fated death is answered as any killing hit is, the reflex first and
 * the last chance after it, and the core is told that the hit was avoided; what pierces an erase and is no fate (an operator's
 * kill, Requiem's death loop) is still not answered, and neither is a death dealt by what Over Heaven makes exempt from
 * answers. A fated death that comes while he already erases time, with his own erase or the passive's, or in the ten ticks of
 * his Time Skip, is avoided too, and spends nothing of the passive, which need be neither switched on nor free for it; in an
 * erase what pierces an erase and is no fate lands on him, and so does what Over Heaven makes exempt (its holder acts freely
 * there), while a skip stops a hit of Over Heaven as it stops every hit. The attacker a fated death names (the one whose
 * blow it was recorded as) did nothing now: it does not end his erase, and a mangled body does not stop it, which would
 * leave the death to the core with nothing of the passive to answer it. Every death is a real node of a real ledger that
 * comes due for a real server player.
 * <p>
 * What the core does with a death that was avoided and with an effect that a rule turned down (neither is recorded into the open
 * recordings, and the session counts both as void) is read here with the real passive: a harmful effect due in the very moment of
 * the death the reflex avoids meets the erase that began inside that hit, and attaches to nobody.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonFatedDeathAnswerGameTests {
    private static final String REFLEX = KingCrimsonReflexErase.REFLEX;
    private static final String LAST_CHANCE = KingCrimsonReflexErase.LAST_CHANCE;
    private static final ResourceLocation LEDGER = ResourceLocation.fromNamespaceAndPath("rotp_zkq", "bites_the_dust");
    private static final ResourceLocation CAUSE = KingCrimsonAddon.id("gametest_fated_death");

    private KingCrimsonFatedDeathAnswerGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_fated_reflex")
    public static void aFatedDeathIsAnsweredByTheReflexAndHeLivesAtFullHealth(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-reflex", 2.5D);
        StandPower power = scene.kingCrimson(player);
        float full = power.getMaxStamina();
        LedgerSession[] fate = new LedgerSession[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(player.getHealth() == player.getMaxHealth() && !power.isAbilityOnCooldown(REFLEX)
                            && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "Setup: he is not whole with both answers ready");
            fate[0] = scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(!fate[0].running(), "Setup: the death did not come due");
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth() && KingCrimsonEraseFixture.erasing(player)
                            && state.eraseKind() == EraseKind.REFLEX && state.eraseLengthTicks() == 40,
                    "a fated death on a user whose passive was ready was not escaped by the reflex's erase of 40 ticks: alive "
                            + player.isAlive() + ", health " + player.getHealth() + ", " + scene.erase(player));
            // read a few ticks after the hit: the stamina has come back a little and the wait has run down a little
            scene.rule(full - power.getStamina() > 250.0F && full - power.getStamina() <= 300.0F
                            && power.getAbilityCooldown(REFLEX) >= 580 && power.getAbilityCooldown(REFLEX) <= 600
                            && power.getAbilityCooldown(LAST_CHANCE) == 0,
                    "the answer cost " + (full - power.getStamina()) + " stamina (about 300), the reflex's wait is "
                            + power.getAbilityCooldown(REFLEX) + " (about 600) and the last chance's "
                            + power.getAbilityCooldown(LAST_CHANCE) + " (not 0: it was not the one used)");
        }));
        helper.runAfterDelay(2 + 8 + 50, () -> scene.fixture.guarded(() -> {
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth() && KingCrimsonEraseFixture.state(player).isIdle(),
                    "after the reflex's erase he was not alive at full health: alive " + player.isAlive() + ", health "
                            + player.getHealth() + ", " + scene.erase(player));
            scene.finish("A fated death is answered by the reflex");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_fated_last_chance")
    public static void aFatedDeathIsAnsweredByTheLastChanceWhileTheReflexWaits(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-last", 2.5D);
        StandPower power = scene.kingCrimson(player);
        float full = power.getMaxStamina();
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            power.setAbilityCooldown(REFLEX, 600);
            helper.assertTrue(power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "Setup: the reflex is not waiting with the last chance ready");
            scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth() && KingCrimsonEraseFixture.erasing(player)
                            && state.eraseKind() == EraseKind.LAST_CHANCE,
                    "a fated death on a user whose reflex waits was not escaped by the last chance: alive " + player.isAlive()
                            + ", health " + player.getHealth() + ", " + scene.erase(player));
            scene.rule(power.getStamina() >= full - 1.0F && power.getAbilityCooldown(LAST_CHANCE) >= 11980
                            && power.getAbilityCooldown(LAST_CHANCE) <= 12000,
                    "the last chance cost stamina (" + (full - power.getStamina()) + ") or its wait is "
                            + power.getAbilityCooldown(LAST_CHANCE) + " ticks, not about 12000");
            scene.finish("A fated death is answered by the last chance while the reflex waits");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_exempt")
    public static void aFatedDeathOfAnAttackExemptFromAnswersIsAnsweredByNeitherAndKillsHim(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-exempt", 2.5D);
        StandPower power = scene.kingCrimson(player);
        float full = power.getMaxStamina();
        Cow attacker = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 1.5D);
        UUID exempt = attacker.getUUID();
        var registration = HitAnswerExemptions.register(KingCrimsonAddon.id("gametest_fated_exempt"),
                (victim, source) -> victim == player && source.getEntity() != null && exempt.equals(source.getEntity().getUUID()));
        scene.fixture.onClose(registration::close);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() ->
                scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause().withAttacker(attacker)))));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            scene.rule(player.isDeadOrDying() && !KingCrimsonEraseFixture.erasing(player),
                    "a fated death that Over Heaven's attack brings was answered: dead " + player.isDeadOrDying() + ", "
                            + scene.erase(player));
            scene.rule(power.getStamina() >= full - 1.0F && !power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "the passive was spent on a death it does not answer: stamina " + power.getStamina() + ", the reflex waits "
                            + power.getAbilityCooldown(REFLEX) + ", the last chance " + power.getAbilityCooldown(LAST_CHANCE));
            scene.finish("A fated death of an attack exempt from answers is not answered");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fated_unanswered")
    public static void aFatedDeathKillsHimWithThePassiveOffOrWithBothAnswersSpent(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer off = scene.player("kc-fated-off", 2.5D);
        scene.kingCrimson(off);
        ServerPlayer spent = scene.player("kc-fated-spent", 4.5D);
        StandPower spentPower = scene.kingCrimson(spent);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            KingCrimsonConfig.REFLEX_ERASE.set(false);
            spentPower.setAbilityCooldown(REFLEX, 600);
            spentPower.setAbilityCooldown(LAST_CHANCE, 12000);
            scene.fate(ledger -> ledger.death(off.getUUID(), 3, scene.cause()).death(spent.getUUID(), 30, scene.cause()));
        }));
        helper.runAfterDelay(2 + 10, () -> scene.fixture.guarded(() -> {
            scene.rule(off.isDeadOrDying() && !KingCrimsonEraseFixture.erasing(off),
                    "a fated death on a user whose passive is switched off did not kill him: dead " + off.isDeadOrDying()
                            + ", " + scene.erase(off));
            scene.rule(!spent.isDeadOrDying(), "Setup: the second death came due early");
            KingCrimsonConfig.REFLEX_ERASE.set(true);
        }));
        helper.runAfterDelay(2 + 36, () -> scene.fixture.guarded(() -> {
            scene.rule(spent.isDeadOrDying() && !KingCrimsonEraseFixture.erasing(spent),
                    "a fated death on a user whose two answers are spent did not kill him: dead " + spent.isDeadOrDying()
                            + ", " + scene.erase(spent));
            scene.finish("A fated death kills with the passive off or both answers spent");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_defences")
    public static void aFatedDeathIsAKillingHitWhateverTheDefencesLeaveOfIt(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-defences", 2.5D);
        StandPower power = scene.kingCrimson(player);
        // The core's tags put the fate's damage in every bypass tag, so vanilla's defences leave all of it; what another add-on
        // does in the damage event is not known to the passive. Here an invulnerability that only holds from the moment the hit
        // arrives leaves nothing of it for the passive to work out, and the core forces the death all the same: so it is answered.
        boolean[] arrived = new boolean[1];
        Consumer<LivingIncomingDamageEvent> arrives = event -> {
            if (event.getEntity() == player && FateLedger.isFate(event.getSource())) {
                arrived[0] = true;
            }
        };
        Consumer<EntityInvulnerabilityCheckEvent> invulnerable = event -> {
            if (arrived[0] && event.getEntity() == player && FateLedger.isFate(event.getSource())) {
                event.setInvulnerable(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingIncomingDamageEvent.class, arrives);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityInvulnerabilityCheckEvent.class, invulnerable);
        scene.fixture.onClose(() -> {
            NeoForge.EVENT_BUS.unregister(arrives);
            NeoForge.EVENT_BUS.unregister(invulnerable);
        });
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()))));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(arrived[0], "Setup: the fated death did not arrive as a hit");
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth() && KingCrimsonEraseFixture.erasing(player)
                            && state.eraseKind() == EraseKind.REFLEX && power.getAbilityCooldown(REFLEX) >= 580,
                    "a fated death that his defences leave nothing of, which the core forces whatever they say, was not escaped: alive "
                            + player.isAlive() + ", health " + player.getHealth() + ", " + scene.erase(player));
            scene.finish("A fated death is a killing hit whatever the defences leave of it");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_cancelled")
    public static void aFatedDeathThatSomethingElseCancelsIsStillForcedAsTheCoreWasNotToldOfIt(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-cancelled", 2.5D);
        scene.kingCrimson(player);
        // another add-on's answer, called after the passive's own (the same priority, registered later), that cancels the hit and
        // does not tell the core: with the passive off the core's rule is the one that stands, a cancelled hit still kills him
        Consumer<LivingIncomingDamageEvent> cancels = event -> {
            if (event.getEntity() == player && FateLedger.isFate(event.getSource())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingIncomingDamageEvent.class, cancels);
        scene.fixture.onClose(() -> NeoForge.EVENT_BUS.unregister(cancels));
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            KingCrimsonConfig.REFLEX_ERASE.set(false);
            scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            scene.rule(player.isDeadOrDying() && !KingCrimsonEraseFixture.erasing(player),
                    "a fated death that another answer cancelled, with the passive off, did not kill him: the core was told that"
                            + " King Crimson avoided it: dead " + player.isDeadOrDying() + ", " + scene.erase(player));
            scene.finish("A fated death that something else cancels is still forced");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_refused")
    public static void aFatedDeathIsNotAvoidedWhenTheEraseThatWouldAnswerItDoesNotBegin(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-refused", 2.5D);
        StandPower power = scene.kingCrimson(player);
        // an add-on that refuses every erase of his: the passive is spent all the same, nobody is out of the world, and the
        // hit lands
        Consumer<TimeEraseStartEvent> veto = event -> {
            if (event.getEraser() == player) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TimeEraseStartEvent.class, veto);
        scene.fixture.onClose(() -> NeoForge.EVENT_BUS.unregister(veto));
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()))));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            scene.rule(player.isDeadOrDying() && !KingCrimsonEraseFixture.erasing(player),
                    "a fated death for which the erase was refused did not kill him: the core was told that it was avoided: dead "
                            + player.isDeadOrDying() + ", " + scene.erase(player));
            scene.rule(power.getAbilityCooldown(REFLEX) >= 580,
                    "the passive was not spent on the erase that was refused: the reflex's wait is " + power.getAbilityCooldown(REFLEX));
            scene.finish("A fated death is not avoided when the erase does not begin");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fated_pierces")
    public static void whatPiercesAnEraseAndIsNoFateIsStillNotAnswered(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer looped = scene.player("kc-pierce-loop", 2.5D);
        StandPower loopedPower = scene.kingCrimson(looped);
        ServerPlayer killed = scene.player("kc-pierce-kill", 4.5D);
        StandPower killedPower = scene.kingCrimson(killed);
        float full = loopedPower.getMaxStamina();
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            // damage that another add-on's type carries in its tag, as Requiem's death loop does: small, then killing
            Holder<DamageType> magic = looped.damageSources().magic().typeHolder();
            DamageSource loop = new DamageSource(new PiercingType(magic, DefencePiercing.INVULNERABILITY));
            looped.invulnerableTime = 0;
            boolean small = looped.hurt(loop, 6.0F);
            scene.rule(small && looped.getHealth() < looped.getMaxHealth() && !KingCrimsonEraseFixture.erasing(looped)
                            && loopedPower.getStamina() >= full - 1.0F && !loopedPower.isAbilityOnCooldown(REFLEX),
                    "a small hit that pierces an erase was answered: landed " + small + ", health " + looped.getHealth() + ", "
                            + scene.erase(looped));
            looped.invulnerableTime = 0;
            looped.hurt(loop, 1000.0F);
            scene.rule(looped.isDeadOrDying() && !KingCrimsonEraseFixture.erasing(looped) && !loopedPower.isAbilityOnCooldown(LAST_CHANCE),
                    "a killing hit that pierces an erase was answered: dead " + looped.isDeadOrDying() + ", " + scene.erase(looped));
            killed.invulnerableTime = 0;
            killed.hurt(killed.damageSources().genericKill(), 1000.0F);
            scene.rule(killed.isDeadOrDying() && !KingCrimsonEraseFixture.erasing(killed)
                            && !killedPower.isAbilityOnCooldown(REFLEX) && !killedPower.isAbilityOnCooldown(LAST_CHANCE),
                    "an operator's kill was answered: dead " + killed.isDeadOrDying() + ", " + scene.erase(killed));
            scene.finish("What pierces an erase and is no fate is not answered");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_erasing")
    public static void aFatedDeathThatComesWhileHeErasesIsAvoidedAndSpendsNothingOfThePassive(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-erasing", 2.5D);
        StandPower power = scene.kingCrimson(player);
        float full = power.getMaxStamina();
        LedgerSession[] fate = new LedgerSession[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonTemporalStateService.beginChargedTimeErase(player, 100, false)
                            && KingCrimsonEraseFixture.erasing(player),
                    "Setup: his own erase did not begin");
            fate[0] = scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(!fate[0].running(), "Setup: the death did not come due");
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth(),
                    "a fated death that came while he erased time was not avoided: alive " + player.isAlive() + ", health "
                            + player.getHealth());
            scene.rule(KingCrimsonEraseFixture.erasing(player) && state.eraseKind() == EraseKind.ACTIVE,
                    "his own erase did not go on as it was: " + scene.erase(player));
            // his own erase takes a few points of the bar as it runs; the reflex would take 300
            scene.rule(full - power.getStamina() < 50.0F && !power.isAbilityOnCooldown(REFLEX)
                            && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "the passive was spent on a death that his erase avoided: his bar went from " + full + " to " + power.getStamina()
                            + ", the reflex waits " + power.getAbilityCooldown(REFLEX) + ", the last chance "
                            + power.getAbilityCooldown(LAST_CHANCE));
            scene.finish("A fated death in his own erase is avoided and spends nothing of the passive");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fated_passive_erasing")
    public static void aFatedDeathThatComesInTheEraseOfThePassiveIsAvoidedWithoutSpendingTheLastChance(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-in-reflex", 2.5D);
        StandPower power = scene.kingCrimson(player);
        LedgerSession[] fate = new LedgerSession[1];
        long[] hitAt = new long[1];
        float[] right = new float[2];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            player.invulnerableTime = 0;
            boolean landed = player.hurt(player.damageSources().generic(), 1000.0F);
            helper.assertTrue(!landed && KingCrimsonEraseFixture.erasing(player)
                            && KingCrimsonEraseFixture.state(player).eraseKind() == EraseKind.REFLEX,
                    "Setup: the killing hit was not answered by the reflex: landed " + landed + ", " + scene.erase(player));
            hitAt[0] = helper.getLevel().getGameTime();
            right[0] = power.getStamina();
            right[1] = power.getAbilityCooldown(REFLEX);
            fate[0] = scene.fate(ledger -> ledger.death(player.getUUID(), 6, scene.cause()));
        }));
        helper.runAfterDelay(2 + 14, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            long elapsed = helper.getLevel().getGameTime() - hitAt[0];
            scene.rule(!fate[0].running(), "Setup: the death did not come due");
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth(),
                    "a fated death that came in the erase of his passive was not avoided: alive " + player.isAlive() + ", health "
                            + player.getHealth());
            scene.rule(KingCrimsonEraseFixture.erasing(player) && state.eraseKind() == EraseKind.REFLEX
                            && state.eraseLengthTicks() == 40,
                    "the erase of the passive did not go on as it was: " + scene.erase(player));
            scene.rule(!power.isAbilityOnCooldown(LAST_CHANCE),
                    "the last chance was spent on a death that the erase avoided: its wait is " + power.getAbilityCooldown(LAST_CHANCE));
            scene.rule(power.getAbilityCooldown(REFLEX) <= right[1] - elapsed + 3 && power.getAbilityCooldown(REFLEX) >= right[1] - elapsed - 3,
                    "the reflex's wait was set again: it was " + right[1] + " right after the hit and " + power.getAbilityCooldown(REFLEX)
                            + " " + elapsed + " ticks later");
            scene.rule(power.getStamina() >= right[0] - 1.0F,
                    "the passive cost stamina again: " + right[0] + " right after the hit, " + power.getStamina() + " later");
            scene.finish("A fated death in the erase of the passive is avoided and spends nothing more");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_fated_pierces_erase")
    public static void whatPiercesAnEraseAndIsNoFateStillLandsOnHimInHisErase(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer looped = scene.player("kc-erase-loop", 2.5D);
        StandPower loopedPower = scene.kingCrimson(looped);
        ServerPlayer killed = scene.player("kc-erase-kill", 4.5D);
        StandPower killedPower = scene.kingCrimson(killed);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonTemporalStateService.beginChargedTimeErase(looped, 100, false)
                            && KingCrimsonTemporalStateService.beginChargedTimeErase(killed, 100, false),
                    "Setup: his own erase did not begin");
            // the control: an ordinary hit does not reach him in it
            looped.invulnerableTime = 0;
            boolean plain = looped.hurt(looped.damageSources().generic(), 6.0F);
            scene.rule(!plain && looped.getHealth() == looped.getMaxHealth(),
                    "Setup: an ordinary hit reached him in his erase: landed " + plain + ", health " + looped.getHealth());
            // damage that another add-on's type carries in its tag, as Requiem's death loop does: small, then killing
            Holder<DamageType> magic = looped.damageSources().magic().typeHolder();
            DamageSource loop = new DamageSource(new PiercingType(magic, DefencePiercing.INVULNERABILITY));
            looped.invulnerableTime = 0;
            boolean small = looped.hurt(loop, 6.0F);
            scene.rule(small && looped.getHealth() < looped.getMaxHealth() && KingCrimsonEraseFixture.erasing(looped)
                            && !loopedPower.isAbilityOnCooldown(REFLEX) && !loopedPower.isAbilityOnCooldown(LAST_CHANCE),
                    "a small hit that pierces an erase did not land on him in it, or spent the passive: landed " + small + ", health "
                            + looped.getHealth() + ", " + scene.erase(looped));
            looped.invulnerableTime = 0;
            looped.hurt(loop, 1000.0F);
            scene.rule(looped.isDeadOrDying() && !loopedPower.isAbilityOnCooldown(LAST_CHANCE),
                    "a killing hit that pierces an erase did not kill him in it: dead " + looped.isDeadOrDying() + ", the last chance waits "
                            + loopedPower.getAbilityCooldown(LAST_CHANCE));
            killed.invulnerableTime = 0;
            killed.hurt(killed.damageSources().genericKill(), 1000.0F);
            scene.rule(killed.isDeadOrDying() && !killedPower.isAbilityOnCooldown(REFLEX) && !killedPower.isAbilityOnCooldown(LAST_CHANCE),
                    "an operator's kill did not kill him in his erase: dead " + killed.isDeadOrDying());
            scene.finish("What pierces an erase and is no fate still lands on him in his erase");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_exempt_erasing")
    public static void aFatedDeathOfAnAttackExemptFromAnswersStillKillsHimInHisErase(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-exempt-erasing", 2.5D);
        StandPower power = scene.kingCrimson(player);
        Cow attacker = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 1.5D);
        UUID exempt = attacker.getUUID();
        var registration = HitAnswerExemptions.register(KingCrimsonAddon.id("gametest_fated_exempt_erasing"),
                (victim, source) -> victim == player && source.getEntity() != null && exempt.equals(source.getEntity().getUUID()));
        scene.fixture.onClose(registration::close);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonTemporalStateService.beginChargedTimeErase(player, 100, false)
                            && KingCrimsonEraseFixture.erasing(player),
                    "Setup: his own erase did not begin");
            scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause().withAttacker(attacker)));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            scene.rule(player.isDeadOrDying(),
                    "a fated death that Over Heaven's attack brings was avoided by his erase: dead " + player.isDeadOrDying() + ", "
                            + scene.erase(player));
            scene.rule(!power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "the passive was spent on a death it does not answer");
            scene.finish("A fated death of an attack exempt from answers is not avoided in his erase");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_erasing_off")
    public static void aFatedDeathIsAvoidedByHisEraseWhateverBecameOfThePassive(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-erasing-off", 2.5D);
        StandPower power = scene.kingCrimson(player);
        boolean passive = KingCrimsonConfig.REFLEX_ERASE.get();
        scene.fixture.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(passive));
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            KingCrimsonConfig.REFLEX_ERASE.set(false);
            power.setAbilityCooldown(REFLEX, 400);
            power.setAbilityCooldown(LAST_CHANCE, 5000);
            helper.assertTrue(KingCrimsonTemporalStateService.beginChargedTimeErase(player, 100, false)
                            && KingCrimsonEraseFixture.erasing(player),
                    "Setup: his own erase did not begin");
            scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth() && KingCrimsonEraseFixture.erasing(player)
                            && KingCrimsonEraseFixture.state(player).eraseKind() == EraseKind.ACTIVE,
                    "a fated death that came while he erased time was not avoided with the passive switched off and both its answers"
                            + " waiting: alive " + player.isAlive() + ", health " + player.getHealth() + ", " + scene.erase(player));
            scene.rule(power.getAbilityCooldown(REFLEX) <= 400 && power.getAbilityCooldown(LAST_CHANCE) <= 5000,
                    "the waits of the passive were set again: the reflex " + power.getAbilityCooldown(REFLEX) + ", the last chance "
                            + power.getAbilityCooldown(LAST_CHANCE));
            scene.finish("A fated death is avoided by his erase whatever became of the passive");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_skipping")
    public static void aFatedDeathThatComesInHisTimeSkipIsAvoidedAndSpendsNothingOfThePassive(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-skipping", 2.5D);
        StandPower power = scene.kingCrimson(player);
        float full = power.getMaxStamina();
        LedgerSession[] fate = new LedgerSession[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            // standing still on the floor, so that the skip leaves him where he is
            helper.assertTrue(player.onGround() && KingCrimsonTemporalStateService.beginTimeSkip(player)
                            && KingCrimsonEraseFixture.state(player).isSkipping(helper.getLevel().getGameTime()),
                    "Setup: his time skip did not begin where he stands");
            fate[0] = scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause()));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(!fate[0].running(), "Setup: the death did not come due");
            scene.rule(!player.isAlive() || state.isSkipping(helper.getLevel().getGameTime()),
                    "Setup: the skip was over before the death came due");
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth(),
                    "a fated death that came in his time skip was not avoided: alive " + player.isAlive() + ", health "
                            + player.getHealth());
            scene.rule(!KingCrimsonEraseFixture.erasing(player) && full - power.getStamina() < 50.0F
                            && !power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "the passive was spent on a death that his skip avoided: mode " + state.mode() + ", his bar went from " + full
                            + " to " + power.getStamina() + ", the reflex waits " + power.getAbilityCooldown(REFLEX)
                            + ", the last chance " + power.getAbilityCooldown(LAST_CHANCE));
            scene.finish("A fated death in his time skip is avoided and spends nothing of the passive");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_exempt_skipping")
    public static void aFatedDeathOfAnAttackExemptFromAnswersIsStillAvoidedInHisTimeSkip(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-exempt-skipping", 2.5D);
        StandPower power = scene.kingCrimson(player);
        Cow attacker = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 1.5D);
        UUID exempt = attacker.getUUID();
        var registration = HitAnswerExemptions.register(KingCrimsonAddon.id("gametest_fated_exempt_skipping"),
                (victim, source) -> victim == player && source.getEntity() != null && exempt.equals(source.getEntity().getUUID()));
        scene.fixture.onClose(registration::close);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(player.onGround() && KingCrimsonTemporalStateService.beginTimeSkip(player)
                            && KingCrimsonEraseFixture.state(player).isSkipping(helper.getLevel().getGameTime()),
                    "Setup: his time skip did not begin where he stands");
            // the control: in a skip a hit of the attacker that Over Heaven makes exempt is stopped as every hit is
            player.invulnerableTime = 0;
            boolean plain = player.hurt(player.damageSources().mobAttack(attacker), 6.0F);
            scene.rule(!plain && player.getHealth() == player.getMaxHealth(),
                    "Setup: a hit of the exempt attacker reached him in his time skip: landed " + plain + ", health " + player.getHealth());
            scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause().withAttacker(attacker)));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            scene.rule(!player.isAlive() || KingCrimsonEraseFixture.state(player).isSkipping(helper.getLevel().getGameTime()),
                    "Setup: the skip was over before the death came due");
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth(),
                    "a fated death of an attack that Over Heaven makes exempt was not avoided in his time skip, where a hit of it is"
                            + " stopped as every hit is: alive " + player.isAlive() + ", health " + player.getHealth());
            scene.rule(!power.isAbilityOnCooldown(REFLEX) && !power.isAbilityOnCooldown(LAST_CHANCE),
                    "the passive was spent on a death that his skip avoided");
            scene.finish("A fated death of an attack exempt from answers is avoided in his time skip");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_blamed_erasing")
    public static void aFatedDeathDoesNotEndTheEraseOfTheKingCrimsonUserItNamesAsItsKiller(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer blamed = scene.player("kc-fated-blamed", 2.5D);
        scene.kingCrimson(blamed);
        ServerPlayer striker = scene.player("kc-fated-striker", 4.5D);
        scene.kingCrimson(striker);
        // a player does not take a blow of another unless the server allows pvp, which the test server does not: the victim is a cow
        Cow victim = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 1.5D);
        Cow cow = scene.place(EntityType.COW.create(helper.getLevel()), 8.5D, 1.5D);
        LedgerSession[] fate = new LedgerSession[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonTemporalStateService.beginChargedTimeErase(blamed, 100, false)
                            && KingCrimsonEraseFixture.erasing(blamed)
                            && KingCrimsonTemporalStateService.beginChargedTimeErase(striker, 100, false)
                            && KingCrimsonEraseFixture.erasing(striker),
                    "Setup: their erases did not begin");
            // the control: a real blow of an erasing user ends his erase, with the Stand's hit or his own
            cow.hurt(cow.damageSources().playerAttack(striker), 1.0F);
            scene.rule(!KingCrimsonEraseFixture.erasing(striker),
                    "Setup: a real blow of his did not end his erase: " + scene.erase(striker));
            fate[0] = scene.fate(ledger -> ledger.death(victim.getUUID(), 3, scene.cause().withAttacker(blamed)));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            scene.rule(!fate[0].running() && victim.isDeadOrDying(),
                    "Setup: the death did not come due and kill the cow: dead " + victim.isDeadOrDying());
            scene.rule(KingCrimsonEraseFixture.erasing(blamed) && KingCrimsonEraseFixture.state(blamed).eraseKind() == EraseKind.ACTIVE,
                    "a fated death recorded as his blow ended his erase, as if he had struck: " + scene.erase(blamed));
            scene.finish("A fated death does not end the erase of the one it names as its killer");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_fated_mangled")
    public static void aFatedDeathRecordedAsTheBlowOfAnAttackerWithAMangledBodyIsAnsweredAsAnyOtherFatedDeath(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer attacker = scene.player("kc-fated-mangled", 8.5D);
        ServerPlayer ready = scene.player("kc-fated-mangled-ready", 2.5D);
        StandPower readyPower = scene.kingCrimson(ready);
        ServerPlayer erasing = scene.player("kc-fated-mangled-erasing", 4.5D);
        StandPower erasingPower = scene.kingCrimson(erasing);
        Cow cow = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 3.5D);
        LedgerSession[] fate = new LedgerSession[1];
        // a player does not take a blow of another unless the server allows pvp, which the test server does not: the core's
        // hurt would be turned away before any handler of ours saw it
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        scene.fixture.onClose(() -> server.setPvpAllowed(pvp));
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            attacker.addEffect(new MobEffectInstance(KingCrimsonAddon.MANGLED_BODY, 400));
            helper.assertTrue(attacker.hasEffect(KingCrimsonAddon.MANGLED_BODY)
                            && KingCrimsonTemporalStateService.beginChargedTimeErase(erasing, 100, false)
                            && KingCrimsonEraseFixture.erasing(erasing),
                    "Setup: the mangled body or his own erase did not begin");
            for (InteractionHand hand : InteractionHand.values()) {
                scene.rule(!LivingHandUseBlockers.canUseHand(attacker, hand) && LivingHandUseBlockers.canUseHand(ready, hand),
                        "a gun must not fire from the " + hand + " of a mangled body, and only from that of a whole one");
            }
            // the control: a real blow of an attacker with a mangled body is stopped, as it always has been
            boolean landed = cow.hurt(cow.damageSources().playerAttack(attacker), 4.0F);
            scene.rule(!landed && cow.getHealth() == cow.getMaxHealth(),
                    "Setup: a real blow of an attacker with a mangled body landed: " + landed + ", the cow's health " + cow.getHealth());
            fate[0] = scene.fate(ledger -> ledger.death(ready.getUUID(), 3, scene.cause().withAttacker(attacker))
                    .death(erasing.getUUID(), 5, scene.cause().withAttacker(attacker)));
        }));
        helper.runAfterDelay(2 + 10, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState readyState = KingCrimsonEraseFixture.state(ready);
            KingCrimsonTemporalState erasingState = KingCrimsonEraseFixture.state(erasing);
            scene.rule(!fate[0].running(), "Setup: the deaths did not come due");
            scene.rule(ready.isAlive() && ready.getHealth() == ready.getMaxHealth() && KingCrimsonEraseFixture.erasing(ready)
                            && readyState.eraseKind() == EraseKind.REFLEX && readyPower.getAbilityCooldown(REFLEX) >= 560,
                    "a fated death recorded as the blow of an attacker with a mangled body was not answered by the reflex, which never saw it:"
                            + " alive " + ready.isAlive() + ", health " + ready.getHealth() + ", " + scene.erase(ready));
            scene.rule(erasing.isAlive() && erasing.getHealth() == erasing.getMaxHealth() && KingCrimsonEraseFixture.erasing(erasing)
                            && erasingState.eraseKind() == EraseKind.ACTIVE
                            && !erasingPower.isAbilityOnCooldown(REFLEX) && !erasingPower.isAbilityOnCooldown(LAST_CHANCE),
                    "a fated death recorded as the blow of an attacker with a mangled body was not avoided by his erase, which never saw it:"
                            + " alive " + erasing.isAlive() + ", health " + erasing.getHealth() + ", " + scene.erase(erasing));
            scene.finish("A fated death blamed on an attacker with a mangled body is answered as any fated death is");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fated_effect_moment")
    public static void aFatedDeathTheReflexAvoidsAndTheHarmfulEffectDueWithItAreNeitherAppliedNorRecordedAndBothCountVoid(
            GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player("kc-fated-effect", 2.5D);
        StandPower power = scene.kingCrimson(player);
        Cow bystander = scene.place(EntityType.COW.create(helper.getLevel()), 6.5D, 1.5D);
        LedgerRecording[] recording = new LedgerRecording[1];
        LedgerSession[] fate = new LedgerSession[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(player.getHealth() == player.getMaxHealth() && !power.isAbilityOnCooldown(REFLEX)
                            && !power.isAbilityOnCooldown(LAST_CHANCE) && !KingCrimsonEraseFixture.erasing(player),
                    "Setup: he is not whole, is out of an answer or erases time already");
            // An open recording, as Bites the Dust keeps one for its next loop, and one fate whose nodes come due together: his
            // death, then the effect that harms him, then the same effect for a creature that no answer protects.
            recording[0] = scene.record("gametest_fated_effect");
            fate[0] = scene.fate(ledger -> ledger.death(player.getUUID(), 3, scene.cause())
                    .node(FateKinds.EFFECT_GAINED, player.getUUID(), 3, weakness(), scene.cause())
                    .node(FateKinds.EFFECT_GAINED, bystander.getUUID(), 3, weakness(), scene.cause()));
        }));
        helper.runAfterDelay(2 + 8, () -> scene.fixture.guarded(() -> {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            scene.rule(!fate[0].running() && recording[0].open(), "Setup: the nodes did not come due, or the recording closed");
            scene.rule(bystander.hasEffect(MobEffects.WEAKNESS),
                    "Setup: the effect did not take hold on the creature that no answer protects");
            scene.rule(player.isAlive() && player.getHealth() == player.getMaxHealth() && KingCrimsonEraseFixture.erasing(player)
                            && state.eraseKind() == EraseKind.REFLEX && power.getAbilityCooldown(REFLEX) >= 580,
                    "the fated death was not escaped by the reflex's erase: alive " + player.isAlive() + ", health "
                            + player.getHealth() + ", " + scene.erase(player) + ", the reflex waits " + power.getAbilityCooldown(REFLEX));
            scene.rule(!player.hasEffect(MobEffects.WEAKNESS),
                    "the harmful effect due in the moment of the avoided death attached to him, though the erase that began in that hit lets none"
                            + " attach: " + player.getEffect(MobEffects.WEAKNESS));
            Ledger recorded = recording[0].cut();
            List<FateNode> death = nodesOf(recorded, player.getUUID(), FateKinds.DEATH);
            scene.rule(death.isEmpty(), "the death that his reflex avoided was recorded as if it had happened: " + shown(death));
            List<FateNode> effect = weaknessOf(recorded, player.getUUID());
            scene.rule(effect.isEmpty(), "the effect that his erase turned down was recorded as if it had happened: " + shown(effect));
            List<FateNode> held = weaknessOf(recorded, bystander.getUUID());
            scene.rule(held.size() == 1 && CAUSE.equals(held.get(0).cause().ability()),
                    "Setup: the effect that took hold on the creature was not recorded again as itself, so this recording takes nothing: "
                            + shown(held));
            LedgerSummary summary = fate[0].summary();
            scene.rule(summary.nodes() == 3 && summary.applied() == 1 && summary.voided() == 2,
                    "the session did not count the avoided death and the refused effect as void, and only the creature's effect as"
                            + " brought about: " + summary);
            scene.finish("A harmful effect due with an avoided fated death is refused and no recording keeps either");
        }));
    }

    /** The effect of a fated node that harms him: the vanilla Weakness, which an erase lets nobody carry. */
    private static CompoundTag weakness() {
        CompoundTag payload = new CompoundTag();
        payload.putString("Effect", "minecraft:weakness");
        payload.putInt("Amplifier", 1);
        payload.putInt("Duration", 200);
        payload.putBoolean("Ambient", false);
        payload.putBoolean("Visible", true);
        payload.putBoolean("ShowIcon", true);
        return payload;
    }

    private static List<FateNode> nodesOf(Ledger ledger, UUID subject, ResourceLocation kind) {
        return ledger.nodes().stream().filter(node -> subject.equals(node.subject()) && node.kind().equals(kind)).toList();
    }

    private static String shown(List<FateNode> nodes) {
        return nodes.stream().map(node -> node.kind().getPath() + "@" + node.offset()).toList().toString();
    }

    private static List<FateNode> weaknessOf(Ledger ledger, UUID subject) {
        return nodesOf(ledger, subject, FateKinds.EFFECT_GAINED).stream()
                .filter(node -> "minecraft:weakness".equals(node.payload().getString("Effect"))).toList();
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final KingCrimsonEraseFixture fixture;
        private final List<String> broken = new ArrayList<>();

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            fixture = new KingCrimsonEraseFixture(helper);
            fixture.floor(12, 6);
            boolean on = KingCrimsonConfig.REFLEX_ERASE.get();
            fixture.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(on));
            KingCrimsonConfig.REFLEX_ERASE.set(true);
        }

        private ServerPlayer player(String name, double x) {
            return fixture.player(name, x, 2.0D, 1.5D);
        }

        private StandPower kingCrimson(ServerPlayer player) {
            return fixture.kingCrimson(player, 4);
        }

        private FateCause cause() {
            return FateCause.ofAbility(CAUSE);
        }

        /** A ledger of Bites the Dust applied by hand, as an add-on applies one, and ended with the test. */
        private LedgerSession fate(UnaryOperator<Ledger.Builder> nodes) {
            Ledger ledger = nodes.apply(Ledger.builder(LEDGER)).build();
            LedgerSession session = FateLedger.apply(helper.getLevel().getServer(), ledger, ApplyRequest.plain()).orElseThrow();
            fixture.onClose(() -> session.end(CAUSE));
            return session;
        }

        /** A recording opened now, and closed with the test. */
        private LedgerRecording record(String name) {
            LedgerRecording recording = FateLedger.record(helper.getLevel().getServer(),
                    new LedgerRequest(KingCrimsonAddon.id(name), null, null)).orElseThrow();
            fixture.onClose(recording::close);
            return recording;
        }

        /** Something that stays where it is put. */
        private <T extends net.minecraft.world.entity.Entity> T place(T entity, double x, double z) {
            helper.assertTrue(entity != null, "Setup: no such creature");
            if (entity instanceof Mob mob) {
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            entity.setPos(helper.absoluteVec(new Vec3(x, 2.0D, z)));
            helper.getLevel().addFreshEntity(entity);
            return fixture.track(entity);
        }

        private String erase(ServerPlayer player) {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(player);
            return state.isIdle() ? "no erase" : "a " + state.eraseKind() + " erase of " + state.eraseLengthTicks() + " ticks";
        }

        private void rule(boolean holds, String broke) {
            if (!holds) {
                broken.add(broke);
            }
        }

        private void finish(String title) {
            fixture.guarded(() -> helper.assertTrue(broken.isEmpty(), title + ": " + String.join("; ", broken)));
            fixture.succeed();
        }
    }

    /** Magic damage that carries one of the core's piercing tags, as another add-on's damage type would through a data file. */
    private record PiercingType(Holder<DamageType> type, TagKey<DamageType> carried) implements Holder<DamageType> {
        @Override
        public DamageType value() {
            return type.value();
        }

        @Override
        public boolean isBound() {
            return type.isBound();
        }

        @Override
        public boolean is(ResourceLocation location) {
            return type.is(location);
        }

        @Override
        public boolean is(ResourceKey<DamageType> key) {
            return type.is(key);
        }

        @Override
        public boolean is(Predicate<ResourceKey<DamageType>> predicate) {
            return type.is(predicate);
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return tag == carried || type.is(tag);
        }

        @Override
        public boolean is(Holder<DamageType> holder) {
            return type.is(holder);
        }

        @Override
        public Stream<TagKey<DamageType>> tags() {
            return Stream.concat(type.tags(), Stream.of(carried));
        }

        @Override
        public Either<ResourceKey<DamageType>, DamageType> unwrap() {
            return type.unwrap();
        }

        @Override
        public Optional<ResourceKey<DamageType>> unwrapKey() {
            return type.unwrapKey();
        }

        @Override
        public Kind kind() {
            return type.kind();
        }

        @Override
        public boolean canSerializeIn(HolderOwner<DamageType> owner) {
            return type.canSerializeIn(owner);
        }
    }
}
