package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.GoldExperienceRequiemGameEvents;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerRtzPayloads.StopPayload;
import rotp.addons.ger.state.GerHitAnswerService;
import rotp.addons.ger.state.GerLivingState;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;

/**
 * The second use: the user and every creature that is not hostile stay where they are and keep what helps them; hostile
 * creatures and other players go back to their places at the first use.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzPressGameTests {
    private static final String RTZ = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME;
    private static final float STAMINA_COST = 200.0F;
    private static EntityImmunity protectedEntities;
    private static boolean entityRulesRegistered;

    private record EntityImmunity(ServerLevel level, long point, Set<Entity> live, UUID absent,
            TimeImmunities.Rewinder rewinder) {
        boolean matches(ServerLevel level, long point) {
            return this.level == level && this.point == point;
        }
    }

    private GerRtzPressGameTests() {}

    private static GerLivingState state(LivingEntity entity) {
        return GoldExperienceRequiemAddon.livingState(entity);
    }

    private static Husk husk(GerMeleeGameTestScene scene, Vec3 position) {
        Husk husk = EntityType.HUSK.create(scene.level);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        return scene.add(husk, position);
    }

    private static void hurt(LivingEntity entity, float amount) {
        entity.invulnerableTime = 0;
        entity.hurt(entity.damageSources().generic(), amount);
    }

    private static void poison(LivingEntity entity) {
        GerHitAnswerService.applyingOwnEffects(() ->
                entity.addEffect(new MobEffectInstance(MobEffects.POISON, 2000, 0)));
    }

    private static void weaken(LivingEntity entity) {
        entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 2000, 0));
    }

    private static boolean near(Entity entity, Vec3 place) {
        return entity.position().distanceTo(place) < 1.0E-3;
    }

    private static void pressAcrossEntry(GerMeleeGameTestScene scene, Actor owner, List<Object> events) {
        var ability = owner.power().getAbility(RTZ);
        float stamina = owner.power().getStamina();
        owner.user().setHealth(170);
        scene.premise(ability.checkConditions(owner.power()).isPositive(), "the second use is ready before entry");
        try (var ignored = GerBlockedDimension.block(scene.level)) {
            scene.helper.assertTrue(!ability.checkConditions(owner.power()).isPositive(),
                    "A blocked dimension offered the key");
            BufferingState input = BufferingState.clickOnly();
            ability.onKeyPress(scene.level, owner.user(), null, InputMethod.CLICK, 0, input);
            scene.helper.assertTrue(!input.isActionSuccess && owner.stand().getCurStandAction() == null,
                    "A cached press started an action after entry");
        }
        var action = scene.pressAction(owner, null, RTZ, RTZ, InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
        try (var ignored = GerBlockedDimension.block(scene.level)) {
            action.actionPerformStart();
            scene.helper.assertTrue(events.isEmpty() && GerRtzRewindService.isRunning(owner.user())
                            && !GerRtzRewindService.hasActivePresentation(owner.user()) && owner.user().getHealth() == 170
                            && owner.power().getStamina() == stamina && owner.power().getAbilityCooldown(RTZ) == 0,
                    "A delayed second use put the skill out, changed health, stamina or cooldown, or posted an event");
        }
    }

    private static void blockedPresentation(GameTestHelper helper, Actor owner) {
        try (var ignored = GerBlockedDimension.block(helper.getLevel())) {
            GerRtzRewindService.syncPlayer(owner.user());
            GerRtzRewindService.setMark(helper.getLevel(), owner.user());
            helper.assertTrue(!GoldExperienceRequiemAddon.playerState(owner.user()).returnToZeroPresentationActive()
                            && !owner.power().getAbility(RTZ).checkConditions(owner.power()).isPositive()
                            && !GerRtzRewindService.pressDuringShow(owner.user())
                            && !GerRtzRewindService.isRunning(owner.user())
                            && GerRtzRewindService.hasActivePresentation(owner.user()),
                    "The original presentation became controllable or closed after entry");
        }
        GerRtzRewindService.syncPlayer(owner.user());
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_rtz_close_press")
    public static void aRewindPressClosesItsPresentationOnCooldownWithNoStamina(GameTestHelper helper) {
        new Sequence(helper, "rtz/close-press", 140) {
            private final List<Object> events = new ArrayList<>();
            private Actor owner;
            private GerRtzUses uses;
            private boolean pressed;
            private long shownAt;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    scene.listen(ZeroingStartEvent.class, events::add);
                    scene.listen(ZeroingEvent.class, events::add);
                    scene.listen(RewindAppliedEvent.class, events::add);
                    return false;
                }
                if (!pressed) {
                    // the show is as long, and may be ended only after its first ticks
                    if (uses.begun() && uses.hasRunFor(GerRtzUses.TICKS_TO_A_LASTING_LOCKDOWN)) {
                        pressed = true;
                        GerRtzTimeStatesGameTests.releaseReturnToZero(owner);
                        pressAcrossEntry(scene, owner, events);
                    }
                    return false;
                }
                if (!GerRtzRewindService.hasActivePresentation(owner.user())) {
                    return false;
                }
                if (shownAt == 0L) {
                    shownAt = scene.level.getGameTime();
                }
                if (scene.level.getGameTime() - shownAt < GerRtzRewindService.SHOW_HASTE_TICKS) {
                    return false;
                }
                owner.power().setStamina(0);
                int cooldown = owner.power().getAbilityCooldown(RTZ);
                scene.premise(cooldown > 0 && !GerRtzRewindService.isRunning(owner.user()),
                        "the zero put the skill out and started its cooldown");

                helper.assertTrue(owner.user().getHealth() == 200, "The original mark did not survive entry");
                blockedPresentation(helper, owner);
                boolean accepted = GerRtzTimeStatesGameTests.pressReturnToZero(scene, owner);
                boolean stopSent = owner.received().stream().anyMatch(packet -> packet instanceof StopPayload stop
                        && stop.owner().equals(owner.user().getUUID()));
                helper.assertTrue(accepted && stopSent && !GerRtzRewindService.hasActivePresentation(owner.user())
                                && !GerRtzRewindService.isRunning(owner.user()),
                        "Return to Zero should close its active presentation even with no stamina during cooldown, and"
                                + " do nothing else");
                helper.assertTrue(owner.power().getStamina() == 0 && owner.power().getAbilityCooldown(RTZ) == cooldown,
                        "Closing the presentation should leave stamina and the original cooldown as they were");
                return true;
            }
        }.start();
    }

    /** The end sound comes 200 ticks after the zero of a long mark; not after a show its user has ended before that. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 1000, batch = "ger_rtz_end_sound")
    public static void aShowEndedEarlyHasNoEndSound(GameTestHelper helper) {
        new Sequence(helper, "rtz/end-sound", 950) {
            private static final int SOUND_AFTER = GerRtzRewindService.END_SOUND_MIN_DURATION_TICKS;
            private Actor owner;
            private GerRtzUses uses;
            private boolean endsEarly;
            private long zeroedAt;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                }
                if (uses == null) {
                    owner.power().setStamina(owner.power().getMaxStamina());
                    owner.power().resetAbilityCooldowns();
                    scene.positionedSounds.clear();
                    uses = new GerRtzUses(scene, owner);
                }
                if (zeroedAt == 0) {
                    if (!uses.begun() || !uses.hasRunFor(SOUND_AFTER + 5) || !uses.zeroed()) {
                        return false;
                    }
                    zeroedAt = scene.level.getGameTime();
                    return false;
                }
                if (endsEarly && scene.level.getGameTime() == zeroedAt + GerRtzRewindService.SHOW_HASTE_TICKS) {
                    GerRtzTimeStatesGameTests.releaseReturnToZero(owner);
                    helper.assertTrue(GerRtzTimeStatesGameTests.pressReturnToZero(scene, owner)
                                    && !GerRtzRewindService.hasActivePresentation(owner.user()),
                            "The press did not end the show");
                }
                if (scene.level.getGameTime() < zeroedAt + SOUND_AFTER + 5) {
                    return false;
                }
                boolean heard = scene.heard(GoldExperienceRequiemAddon.RTZ_END_SOUND);
                helper.assertTrue(heard != endsEarly, "After a show " + (endsEarly ? "ended early" : "that ran out")
                        + " the end sound " + (heard ? "came" : "did not come"));
                if (endsEarly) {
                    return true;
                }
                GerRtzTimeStatesGameTests.releaseReturnToZero(owner);
                endsEarly = true;
                uses = null;
                zeroedAt = 0;
                return false;
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_rtz_payment_refusal")
    public static void theMarkIsFreeAndTheZeroAsksForAMarkAndForStamina(GameTestHelper helper) {
        new Sequence(helper, "rtz/payment-refusal", 60) {
            private static final float TOO_LITTLE = 75;
            private final List<Object> begun = new ArrayList<>();
            private Actor owner;
            private GerRtzUses uses;
            private float staminaBefore;
            private float staminaAfter = -1;
            private int cooldownAfter;
            private boolean lit;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                    scene.listen(ZeroingStartEvent.class, begun::add);
                    refused("jojo.message.action_condition.ger_rtz_no_mark");
                    owner.power().setStamina(TOO_LITTLE);
                    uses = new GerRtzUses(scene, owner);
                    uses.beforeZeroed(() -> staminaBefore = owner.power().getStamina());
                    uses.whenZeroed(() -> {
                        staminaAfter = owner.power().getStamina();
                        cooldownAfter = owner.power().getAbilityCooldown(RTZ);
                    });
                    return false;
                }
                if (!lit) {
                    lit = uses.begun();
                    if (lit) {
                        helper.assertTrue(owner.power().getStamina() >= TOO_LITTLE,
                                "Setting the mark took stamina: " + owner.power().getStamina());
                        GerRtzTimeStatesGameTests.releaseReturnToZero(owner);
                        owner.power().setStamina(TOO_LITTLE);
                        refused("jojo.message.action_condition.no_stamina");
                        helper.assertTrue(GerRtzRewindService.isRunning(owner.user()), "The refused zero took the mark");
                        owner.power().setStamina(owner.power().getMaxStamina());
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                helper.assertTrue(staminaAfter == staminaBefore - STAMINA_COST
                                && cooldownAfter == GerReturnToZeroAbility.COOLDOWN_TICKS,
                        "The zero left " + staminaAfter + " of " + staminaBefore + " stamina and " + cooldownAfter
                                + " ticks of cooldown");
                return true;
            }

            private void refused(String expected) {
                String answer = GerRtzTimeStatesGameTests.keyAnswer(scene, owner, RTZ);
                helper.assertTrue(expected.equals(answer) && !GerRtzTimeStatesGameTests.pressReturnToZero(scene, owner)
                                && owner.power().getAbilityCooldown(RTZ) == 0 && begun.isEmpty(),
                        "The zero is answered with " + answer + ", not " + expected);
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_rtz_press")
    public static void theUsersSideStaysAndTheOthersGoBackToTheirPlaces(GameTestHelper helper) {
        new Sequence(helper, "rtz/press", 250) {
            private final List<String> wrong = new ArrayList<>();
            private Actor owner;
            private GerRtzUses uses;
            private ObservedCow friend;
            private Husk enemy;
            private Client other;
            private UUID fallenId;
            private UUID slainId;
            private Vec3 friendMark;
            private Vec3 fallenMark;
            private Vec3 enemyMark;
            private Vec3 otherMark;
            private Vec3 ownerNow;
            private Vec3 friendNow;
            private float stamina;
            private float otherHealth;
            private boolean lookedAt;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        Vec3 at = scene.origin;
                        owner = scene.listedActor();
                        uses = new GerRtzUses(scene, owner);
                        uses.beforeZeroed(() -> {
                            // A burn any earlier could be answered by the user's own Requiem.
                            owner.user().setRemainingFireTicks(200);
                            otherHealth = other.player().getHealth();
                            stamina = Math.max(stamina, owner.power().getStamina());
                            if (owner.user().getHealth() > 170 || otherHealth >= 20) {
                                wrong.add("the user and the other player must still be wounded at the press");
                            }
                        });
                        uses.whenZeroed(this::look);
                        // an effect he has at the first use stays his
                        owner.user().addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 4000, 0));
                        friendMark = at.add(3, 0, 0);
                        fallenMark = at.add(3, 0, 3);
                        enemyMark = at.add(-3, 0, 0);
                        otherMark = at.add(0, 0, 3);
                        friend = scene.cow(friendMark);
                        fallenId = scene.cow(fallenMark).getUUID();
                        enemy = husk(scene, enemyMark);
                        slainId = husk(scene, at.add(-3, 0, 3)).getUUID();
                        other = scene.listedClient(otherMark);
                        stage = 1;
                    }
                    case 1 -> {
                        // past the frames a joining player has
                        if (GerMeleeGameTestScene.pastSpawnGrace(other.player())
                                && GerMeleeGameTestScene.pastSpawnGrace(owner.user()) && uses.begun()) {
                            since();
                            stage = 2;
                        }
                    }
                    case 2 -> {
                        // the dead are gone from the level before the press
                        if (tick > 110 && scene.level.getEntity(fallenId) == null && scene.level.getEntity(slainId) == null) {
                            stage = 3;
                        }
                    }
                    default -> {
                        if (uses.zeroed()) {
                            helper.assertTrue(lookedAt && wrong.isEmpty(),
                                    scene.id + ": " + (lookedAt ? String.join("; ", wrong) : "nobody heard of the zero"));
                            return true;
                        }
                    }
                }
                return false;
            }

            private void since() {
                // The user: three small hits, poison, a helpful effect, a step aside.
                stamina = owner.power().getStamina();
                for (int i = 0; i < 3; i++) {
                    hurt(owner.user(), 10);
                }
                poison(owner.user());
                owner.user().addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2000, 0));
                ownerNow = scene.origin.add(1, 0, 1);
                owner.user().teleportTo(ownerNow.x, ownerNow.y, ownerNow.z);
                // The user's side: a wounded cow that walked off with a helpful effect, and one that died.
                hurt(friend, 50);
                poison(friend);
                friend.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2000, 0));
                friendNow = friendMark.add(1, 0, 1);
                friend.teleportTo(friendNow.x, friendNow.y, friendNow.z);
                LivingEntity fallen = (LivingEntity) scene.level.getEntity(fallenId);
                hurt(fallen, 1000);
                // The enemies: one wounded, weakened and moved, and one killed.
                hurt(enemy, 5);
                weaken(enemy);
                enemy.teleportTo(enemyMark.x + 1, enemyMark.y, enemyMark.z + 1);
                LivingEntity slain = (LivingEntity) scene.level.getEntity(slainId);
                hurt(slain, 1000);
                // Another player: wounded, weakened, moved, with something picked up.
                hurt(other.player(), 5);
                weaken(other.player());
                other.player().teleportTo(otherMark.x + 1, otherMark.y, otherMark.z + 1);
                other.player().getInventory().add(new ItemStack(Items.DIRT, 3));
                scene.premise(owner.user().getHealth() == 170 && owner.user().hasEffect(MobEffects.POISON)
                                && friend.getHealth() == 150 && friend.hasEffect(MobEffects.POISON)
                                && !fallen.isAlive() && !slain.isAlive()
                                && enemy.getHealth() == 15 && enemy.hasEffect(MobEffects.WEAKNESS)
                                && other.player().getHealth() == 15 && other.player().hasEffect(MobEffects.WEAKNESS),
                        "everyone was hurt after the first use: user " + owner.user().getHealth() + ", friend "
                                + friend.getHealth() + ", enemy " + enemy.getHealth() + ", player "
                                + other.player().getHealth());
            }

            private void look() {
                lookedAt = true;
                Entity risen = scene.level.getEntity(fallenId);
                LivingEntity enemyNow = (LivingEntity) scene.bodyOf(enemy);
                ServerPlayer otherNow = scene.bodyOf(other);
                if (risen != null) {
                    scene.owned.add(risen);
                }
                if (owner.user().getHealth() != 200 || owner.user().hasEffect(MobEffects.POISON)
                        || owner.user().getRemainingFireTicks() > 0 || !near(owner.user(), ownerNow)
                        || owner.user().isRemoved()) {
                    wrong.add("the user did not keep their place with their health back and their poison and fire gone");
                }
                if (!owner.user().hasEffect(MobEffects.MOVEMENT_SPEED) || !friend.hasEffect(MobEffects.MOVEMENT_SPEED)
                        || !owner.user().hasEffect(MobEffects.NIGHT_VISION)) {
                    wrong.add("a helpful effect gained since went from the user ("
                            + !owner.user().hasEffect(MobEffects.MOVEMENT_SPEED) + ") or the friendly cow ("
                            + !friend.hasEffect(MobEffects.MOVEMENT_SPEED) + "), or the one the user had before went ("
                            + !owner.user().hasEffect(MobEffects.NIGHT_VISION) + ")");
                }
                if (owner.power().getStamina() != stamina - STAMINA_COST) {
                    wrong.add("the zero took " + (stamina - owner.power().getStamina()) + " stamina");
                }
                if (friend.isRemoved() || !near(friend, friendNow) || friend.getHealth() != 200
                        || friend.hasEffect(MobEffects.POISON)) {
                    wrong.add("the friendly cow did not keep its place with its health back and its poison gone: " + friend);
                }
                if (!(risen instanceof LivingEntity back) || !back.isAlive() || back.getHealth() != 200
                        || !near(risen, fallenMark)) {
                    wrong.add("the friendly cow that died since did not come back: " + risen);
                }
                if (enemyNow == null || !near(enemyNow, enemyMark) || enemyNow.getHealth() != 15
                        || !enemyNow.hasEffect(MobEffects.WEAKNESS)) {
                    wrong.add("the enemy did not go back to " + enemyMark + " with its wound and weakness: " + enemyNow);
                }
                if (scene.level.getEntity(slainId) != null) {
                    wrong.add("the enemy killed since came back");
                }
                if (otherNow.getHealth() != otherHealth || !otherNow.hasEffect(MobEffects.WEAKNESS)
                        || !near(otherNow, otherMark) || otherNow.getInventory().contains(new ItemStack(Items.DIRT))) {
                    wrong.add("the other player did not go back to " + otherMark + " with their wound of "
                            + otherHealth + ", weakness and old inventory: " + otherNow);
                }
                if (enemyNow != null && !state(enemyNow).returnToZeroDisabled()
                        || !state(otherNow).returnToZeroDisabled() || state(owner.stand()).returnToZeroDisabled()
                        || state(owner.user()).returnToZeroDisabled()) {
                    wrong.add("the lockdown does not hold the enemy and the other player, or holds the user or their"
                            + " Stand");
                }
                // only the enemies' AI stops, for half a second from the return
                int enemyPause = enemyNow != null ? MobAiPause.remainingTicks((Husk) enemyNow) : -1;
                if (enemyPause != GerRtzRewindService.ENEMY_AI_PAUSE_TICKS
                        || GerRtzRewindService.ENEMY_AI_PAUSE_TICKS != 10
                        || MobAiPause.remainingTicks(friend) != 0) {
                    wrong.add("the enemy's thinking is stopped for " + enemyPause + " ticks and the friendly cow's for "
                            + MobAiPause.remainingTicks(friend) + ", not 10 and 0");
                }
            }
        }.start();
    }

    private static void releaseStaleLockdown(GameTestHelper helper, LivingEntity target) {
        Vec3 arrival = target.position().add(1, 0, 1);
        target.teleportTo(arrival.x, arrival.y, arrival.z);
        try (var ignored = GerBlockedDimension.block(helper.getLevel())) {
            GoldExperienceRequiemGameEvents.onEntityTick(new EntityTickEvent.Post(target));
            helper.assertTrue(!state(target).returnToZeroDisabled() && near(target, arrival),
                    "An old rewind held the entrant or pulled it to its previous coordinates");
        }
    }

    /** An enemy is who is after him at the press: a creature that took him as its target is one, whatever its kind. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_rtz_press_sides")
    public static void aCreatureAfterTheUserIsHisEnemyAtThePress(GameTestHelper helper) {
        new Sequence(helper, "rtz/press-sides", 150) {
            private Actor owner;
            private Actor immunePlayer;
            private GerRtzUses uses;
            private IronGolem golem;
            private Vec3 golemAtTheZero;
            private ObservedCow immuneCow;
            private ItemEntity bornSince;
            private ItemEntity discardedSince;
            private Vec3 mark;
            private Vec3 immunePosition;
            private Vec3 immuneCowNow;
            private float full;
            private boolean changed;
            private RewindAppliedEvent applied;

            @Override
            boolean step() {
                if (owner == null) {
                    prepare();
                    return false;
                }
                if (!changed) {
                    if (uses.begun()) {
                        changed = true;
                        change();
                    }
                    return false;
                }
                if (!uses.hasRunFor(GerRtzUses.TICKS_TO_A_LASTING_LOCKDOWN) || !uses.zeroed()) {
                    return false;
                }
                LivingEntity golemNow = (LivingEntity) scene.bodyOf(golem);
                helper.assertTrue(golemNow != null && golemNow.getHealth() == full - 30 && golemAtTheZero.distanceTo(mark) < 0.01D,
                        scene.id + ": a golem that was after the user was treated as their side: " + golemNow
                                + ", at the zero " + golemAtTheZero);
                helper.assertTrue(!owner.user().hasEffect(MobEffects.POISON),
                        "C5 GerSelf: an exemption prevented the owner from undoing their own poison");
                helper.assertTrue(!immuneCow.isRemoved() && near(immuneCow, immuneCowNow) && immuneCow.getHealth() == 150
                                && !bornSince.isRemoved(),
                        "C5 GerLive: Return to Zero put back an exempt mob or removed an exempt item that came since");
                helper.assertTrue(scene.bodyOf(immunePlayer.user()) == immunePlayer.user()
                                && near(immunePlayer.user(), immunePosition) && near(immunePlayer.stand(), immunePosition),
                        "C5 GerPlayerStand: Return to Zero moved an exempt player or Stand");
                helper.assertTrue(scene.level.getEntity(discardedSince.getUUID()) == null,
                        "C5 GerAbsent: Return to Zero recreated an exempt absent item");
                helper.assertTrue(!state(immuneCow).returnToZeroDisabled()
                                && !state(immunePlayer.user()).returnToZeroDisabled()
                                && !state(immunePlayer.stand()).returnToZeroDisabled()
                                && state(golemNow).returnToZeroDisabled(),
                        "C5 GerLockdown: Return to Zero did not distinguish exempt living entities from its control");
                helper.assertTrue(applied != null && applied.getRewindPoint() == protectedEntities.point()
                                && applied.isExcluded(immuneCow) && applied.isExcluded(bornSince)
                                && applied.isExcluded(discardedSince) && applied.isExcluded(immunePlayer.user())
                                && applied.isExcluded(immunePlayer.stand()) && applied.isExcluded(owner.user())
                                && !applied.isExcluded(golem),
                        "C5 GerEvent: RewindAppliedEvent did not report exactly who stayed");
                releaseStaleLockdown(helper, golemNow);
                return true;
            }

            private void prepare() {
                owner = scene.listedActor();
                uses = new GerRtzUses(scene, owner);
                // from the next tick on it is led there
                uses.whenZeroed(() -> golemAtTheZero = scene.bodyOf(golem).position());
                mark = scene.origin.add(3, 0, 0);
                golem = EntityType.IRON_GOLEM.create(scene.level);
                golem.setNoAi(true);
                scene.add(golem, mark);
                immuneCow = scene.cow(scene.origin.add(2, 0, 3));
                immunePlayer = scene.listedStandUser(scene.origin.add(0, 0, 3), ModStands.THE_WORLD.get());
                discardedSince = item(scene.origin.add(0, 0, -2));
                scene.onClose(() -> protectedEntities = null);
                if (!entityRulesRegistered) {
                    var ruleId = GoldExperienceRequiemAddon.id("gametest_press_sides");
                    TimeImmunities.register(ruleId, (entity, question, point, rewinder) -> protectedEntities != null
                            && question == TimeImmunities.Question.EXEMPT_FROM_REWIND
                            && rewinder.equals(protectedEntities.rewinder())
                            && entity.level() == protectedEntities.level() && point == protectedEntities.point()
                            && protectedEntities.live().contains(entity));
                    TimeImmunities.registerRewindEntities(ruleId, (level, uuid, point, rewinder) ->
                            protectedEntities != null && rewinder.equals(protectedEntities.rewinder())
                            && protectedEntities.matches(level, point) && protectedEntities.absent().equals(uuid));
                    entityRulesRegistered = true;
                }
                scene.listen(RewindAppliedEvent.class, event -> {
                    if (event.getRewinder() == owner.user()) {
                        applied = event;
                    }
                });
            }

            private void change() {
                bornSince = item(scene.origin.add(0, 0, -3));
                discardedSince.discard();
                scene.premise(scene.level.getEntity(discardedSince.getUUID()) == null, "the item of then is absent");
                // the chunks were noted at the end of the last tick
                protectedEntities = new EntityImmunity(scene.level, scene.level.getGameTime() - 1L,
                        Set.of(owner.user(), immunePlayer.user(), immunePlayer.stand(), immuneCow, bornSince),
                        discardedSince.getUUID(),
                        new TimeImmunities.Rewinder(GerRtzRewindService.RETURN_TO_ZERO_SOURCE, owner.user().getUUID()));
                immunePosition = scene.origin.add(1, 0, 4);
                immunePlayer.user().moveTo(immunePosition.x, immunePosition.y, immunePosition.z);
                immunePlayer.stand().setCanFollowUser(false);
                immunePlayer.stand().moveTo(immunePosition.x, immunePosition.y, immunePosition.z);
                full = golem.getHealth();
                hurt(golem, 30);
                golem.teleportTo(mark.x + 1, mark.y, mark.z + 1);
                golem.setTarget(owner.user());
                // after the user as well: only the immunity keeps it where it is
                hurt(immuneCow, 50);
                immuneCowNow = immuneCow.position().add(1, 0, 0);
                immuneCow.teleportTo(immuneCowNow.x, immuneCowNow.y, immuneCowNow.z);
                immuneCow.setTarget(owner.user());
                poison(owner.user());
                scene.premise(golem.getTarget() == owner.user() && immuneCow.getTarget() == owner.user()
                                && golem.getHealth() == full - 30 && immuneCow.getHealth() == 150
                                && owner.user().hasEffect(MobEffects.POISON),
                        "the wounded golem and exempt cow are after the poisoned user");
            }

            private ItemEntity item(Vec3 at) {
                ItemEntity item = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(Items.STICK));
                item.setNeverPickUp();
                return scene.add(item, at);
            }
        }.start();
    }

    /**
     * The zero is all or nothing: when a step fails after others were done, everybody is again as they were at the press,
     * and nothing is taken for it. The skill is out all the same. The core logs the failure as an error, which the test
     * task lets through for {@link GerReturnBlocker}'s message and nothing else.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_rtz_press_rollback")
    public static void aFailedZeroPutsEverythingBackAndTakesNothing(GameTestHelper helper) {
        new Sequence(helper, "rtz/rollback", 250) {
            private static final long HALF_A_DAY = 12_000L;
            private Actor owner;
            private GerRtzUses uses;
            private ObservedCow friend;
            private ObservedCow fallen;
            private Husk enemy;
            private Client other;
            private Vec3 ownerNow;
            private Vec3 friendNow;
            private Vec3 enemyNow;
            private Vec3 otherNow;
            private long dayAtThePress = Long.MAX_VALUE;
            private float healthAtThePress;
            private GerReturnBlocker blocker;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        owner = scene.listedActor();
                        uses = new GerRtzUses(scene, owner);
                        friend = scene.cow(scene.origin.add(3, 0, 0));
                        enemy = husk(scene, scene.origin.add(-3, 0, 0));
                        fallen = scene.cow(scene.origin.add(3, 0, 3));
                        other = scene.listedClient(scene.origin.add(0, 0, 3));
                        blocker = new GerReturnBlocker(scene, other.player().getUUID());
                        uses.beforeZeroed(() -> {
                            dayAtThePress = scene.level.getDayTime();
                            healthAtThePress = owner.user().getHealth();
                        });
                        long dayBefore = scene.level.getDayTime();
                        scene.onClose(() -> scene.level.setDayTime(dayBefore));
                        stage = 1;
                    }
                    case 1 -> {
                        if (GerMeleeGameTestScene.pastSpawnGrace(owner.user()) && uses.begun()) {
                            since();
                            stage = 2;
                        }
                    }
                    case 2 -> {
                        if (scene.bodyOf(fallen) == null) {
                            blocker.arm();
                            stage = 3;
                        }
                    }
                    default -> {
                        if (uses.hasRunFor(GerRtzUses.TICKS_TO_A_LASTING_LOCKDOWN) && uses.over()) {
                            verify();
                            return true;
                        }
                    }
                }
                return false;
            }

            private void since() {
                hurt(owner.user(), 10);
                // no hit for their Requiem to answer
                GerHitAnswerService.applyingOwnEffects(() -> weaken(owner.user()));
                ownerNow = moved(owner.user());
                hurt(friend, 50);
                weaken(friend);
                friendNow = moved(friend);
                hurt(enemy, 5);
                weaken(enemy);
                enemyNow = moved(enemy);
                hurt(fallen, 1000);
                weaken(other.player());
                otherNow = moved(other.player());
                other.player().getInventory().add(new ItemStack(Items.DIRT, 3));
                scene.level.setDayTime(scene.level.getDayTime() + HALF_A_DAY);
            }

            private Vec3 moved(LivingEntity entity) {
                Vec3 to = entity.position().add(1, 0, 1);
                entity.teleportTo(to.x, to.y, to.z);
                return to;
            }

            private void verify() {
                Husk enemyBody = (Husk) scene.bodyOf(enemy);
                ServerPlayer otherBody = scene.bodyOf(other);
                List<String> wrong = new ArrayList<>();
                scene.premise(blocker.hasFailedAReturn(), "the zero failed as the other player was put back: "
                        + GerRtzRewindService.lastRefusalForTests());
                if (GerRtzRewindService.lastRefusalForTests().isEmpty()) {
                    wrong.add("a zero that failed passes for one that happened");
                }
                if (owner.user().getHealth() != healthAtThePress || !owner.user().hasEffect(MobEffects.WEAKNESS)
                        || !near(owner.user(), ownerNow)) {
                    wrong.add("the user is not as before: " + owner.user().getHealth() + " at " + owner.user().position());
                }
                if (friend.getHealth() != 150 || !friend.hasEffect(MobEffects.WEAKNESS) || !near(friend, friendNow)
                        || scene.bodyOf(fallen) != null) {
                    wrong.add("the friendly cows are not as before: " + friend + ", the dead one " + scene.bodyOf(fallen));
                }
                if (enemyBody == null || enemyBody.getHealth() != 15 || !enemyBody.hasEffect(MobEffects.WEAKNESS)
                        || !near(enemyBody, enemyNow)) {
                    wrong.add("the enemy is not as before: " + enemyBody);
                }
                if (!otherBody.hasEffect(MobEffects.WEAKNESS) || !near(otherBody, otherNow)
                        || otherBody.getInventory().countItem(Items.DIRT) != 3) {
                    wrong.add("the other player is not as before: " + otherBody + " with "
                            + otherBody.getInventory().countItem(Items.DIRT) + " dirt");
                }
                if (scene.level.getDayTime() < dayAtThePress) {
                    wrong.add("the day time went back to " + scene.level.getDayTime());
                }
                if (owner.power().getStamina() != owner.power().getMaxStamina()
                        || owner.power().getAbilityCooldown(RTZ) != 0) {
                    wrong.add("it left " + owner.power().getStamina() + " stamina and a cooldown of "
                            + owner.power().getAbilityCooldown(RTZ));
                }
                if (!GerRtzRewindService.isRunning(owner.user())
                        || GerRtzRewindService.hasActivePresentation(owner.user())
                        || enemyBody != null && (state(enemyBody).returnToZeroDisabled()
                                || MobAiPause.remainingTicks(enemyBody) != 0)
                        || state(otherBody).returnToZeroDisabled()) {
                    wrong.add("its mark is gone, or it locked someone down or paused the enemy");
                }
                long told = owner.received().stream()
                        .filter(packet -> packet instanceof ClientboundSystemChatPacket chat && chat.overlay()
                                && chat.content().getContents() instanceof TranslatableContents message
                                && message.getKey().equals("geraddon.return_to_zero.commit_failed"))
                        .count();
                if (told != 1) {
                    wrong.add("the user was told " + told + " times that it failed");
                }
                helper.assertTrue(wrong.isEmpty(), scene.id + ": " + String.join("; ", wrong));
            }
        }.start();
    }

    /** The user keeps helpful effects and loses harmful ones, even those present at the first use. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_rtz_press_own_effects")
    public static void theUserKeepsWhatHelpsThemAndWhatTheyHadBefore(GameTestHelper helper) {
        new Sequence(helper, "rtz/own-effects", 150) {
            private ServerPlayer user;
            private GerRtzUses uses;
            private boolean gained;

            @Override
            boolean step() {
                if (user == null) {
                    Actor owner = scene.listedActor();
                    user = owner.user();
                    uses = new GerRtzUses(scene, owner);
                    user.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 4000, 0));
                    GerHitAnswerService.applyingOwnEffects(() ->
                            user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 4000, 0)));
                    return false;
                }
                if (!gained) {
                    if (uses.begun()) {
                        gained = true;
                        user.removeEffect(MobEffects.NIGHT_VISION);
                        poison(user);
                        user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2000, 0));
                        user.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 2000, 0));
                        scene.premise(user.hasEffect(MobEffects.MOVEMENT_SPEED) && user.hasEffect(ModStatusEffects.RESOLVE)
                                        && user.hasEffect(MobEffects.WEAKNESS) && user.hasEffect(MobEffects.POISON)
                                        && !user.hasEffect(MobEffects.NIGHT_VISION),
                                "the effects are on the user before the press");
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                helper.assertTrue(user.hasEffect(MobEffects.MOVEMENT_SPEED) && user.hasEffect(ModStatusEffects.RESOLVE)
                                && user.hasEffect(MobEffects.NIGHT_VISION)
                                && user.getEffect(MobEffects.NIGHT_VISION).getDuration() < 4000
                                && !user.hasEffect(MobEffects.WEAKNESS)
                                && !user.hasEffect(MobEffects.POISON),
                        scene.id + ": after the zero the user has poison " + user.hasEffect(MobEffects.POISON)
                                + " (gained, harmful), speed " + user.hasEffect(MobEffects.MOVEMENT_SPEED)
                                + " and Resolve " + user.hasEffect(ModStatusEffects.RESOLVE)
                                + " (gained, helpful), night vision " + user.hasEffect(MobEffects.NIGHT_VISION)
                                + " and weakness " + user.hasEffect(MobEffects.WEAKNESS) + " (of before)");
                return true;
            }
        }.start();
    }

    /**
     * Core 3821a37c, the mode without cooldowns: Return to Zero counts in the fatigue and is no practical skill (the
     * owner). A zero reaches setCooldownOnUse, so it records a use; a second one while the fatigue of the first runs pays
     * the repeat fee on top of its own price. The first use pays nothing and is no use in that count.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_rtz_press_fatigue")
    public static void inTheModeWithoutCooldownsARepeatedReturnToZeroPaysTheRepeatFee(GameTestHelper helper) {
        new Sequence(helper, "rtz/fatigue", 250) {
            private Actor owner;
            private GerRtzUses uses;
            private int cooldown;
            private float staminaBefore;
            private float fatigueBefore;
            private float paid;
            private float fatigueAfter;
            private int repeatsAfter;
            private int stage;

            private void use() {
                owner.power().setStamina(owner.power().getMaxStamina());
                uses = new GerRtzUses(scene, owner);
            }

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        owner = scene.actor();
                        owner.user().getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get())
                                .noStandAbilityCooldown = true;
                        var rtz = (GerReturnToZeroAbility) owner.power().getMoveset().getAbility(RTZ);
                        scene.premise(StandAbilityFatigue.applies(owner.power()) && !rtz.isPracticalSkill(owner.power()),
                                "the user plays without cooldowns, and Return to Zero is no practical skill");
                        cooldown = owner.power().getAbilityCooldownShare(GerReturnToZeroAbility.COOLDOWN_TICKS);
                        use();
                        uses.beforeZeroed(() -> {
                            staminaBefore = owner.power().getStamina();
                            fatigueBefore = StandAbilityFatigue.getFatigueTicks(owner.power(), RTZ);
                        });
                        uses.whenZeroed(() -> {
                            paid = staminaBefore - owner.power().getStamina();
                            fatigueAfter = StandAbilityFatigue.getFatigueTicks(owner.power(), RTZ);
                            repeatsAfter = StandAbilityFatigue.getRepeats(owner.power(), RTZ);
                        });
                        stage = 1;
                    }
                    case 1 -> {
                        if (!uses.zeroed()) {
                            return false;
                        }
                        helper.assertTrue(Math.abs(paid - owner.power().getStaminaCostShare(STAMINA_COST)) < 0.01F
                                        && fatigueBefore == 0 && fatigueAfter == cooldown && repeatsAfter == 0,
                                scene.id + ": the first answer cost " + paid + " and left " + fatigueAfter
                                        + " ticks of fatigue, not " + cooldown + "; before it there were "
                                        + fatigueBefore);
                        stage = 2;
                    }
                    case 2 -> {
                        if (!GerRtzRewindService.hasActivePresentation(owner.user())) {
                            use();
                            stage = 3;
                        }
                    }
                    default -> {
                        if (!uses.zeroed()) {
                            return false;
                        }
                        float fee = StandAbilityFatigue.repeatCost(fatigueBefore, cooldown, 1, false);
                        float expected = owner.power().getStaminaCostShare(STAMINA_COST)
                                + owner.power().getStaminaCostShare(fee);
                        scene.log("fatigue " + fatigueBefore + ", fee " + fee + ", paid " + paid);
                        helper.assertTrue(fatigueBefore > 0 && fee > 0 && Math.abs(paid - expected) < 0.01F
                                        && repeatsAfter == 1,
                                scene.id + ": the repeated answer with " + fatigueBefore + " ticks of fatigue left cost "
                                        + paid + ", not " + expected + " (its price and the first repeat's fee " + fee
                                        + "); repeats " + repeatsAfter);
                        return true;
                    }
                }
                return false;
            }
        }.start();
    }
}
