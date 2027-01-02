package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerLifeShotAbility;
import rotp.addons.ger.damage.GerDamageTypes;
import rotp.addons.ger.entity.GerBeamEntity;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.world.FinishedChunks;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandTuning;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerLifeShotGameTests {
    private GerLifeShotGameTests() {}

    /**
     * 1.16 LifeShot hurt every beam target directly with getAttackDamage, so
     * the Stand damage multiplier of the config never scaled the shot.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_life_shot_damage")
    public static void lifeShotDamageIgnoresTheStandDamageMultiplier(GameTestHelper helper) {
        new Sequence(helper, "life-shot/fixed-damage", 150) {
            private Actor actor;
            private ObservedCow cow;
            private EntityActionInstance shot;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        ModConfigSpec.ConfigValue<Double> multiplier = JojoModConfig.COMMON_SPEC.getValues()
                                .get(List.of("Stand settings", "standPowerMultiplier"));
                        double before = multiplier.get();
                        // Spec setters are memory-only; the user's file is never saved.
                        scene.onClose(() -> multiplier.set(before));
                        multiplier.set(2.0D);
                        scene.premise(JojoModConfig.getCommonConfigInstance(false)
                                        .standDamageMultiplier.get() == 2.0D,
                                "the live multiplier is 2");
                        actor = scene.actor();
                        cow = scene.cow(scene.origin.add(0, 0, 4));
                        actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 2));
                        GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
                        lifeforms.learnAllValidLifeforms(scene.level);
                        lifeforms.setSelected(lifeforms.selectedOrFirstMetId(scene.level));
                        scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()),
                                "a lifeform is chosen");
                        stage = 1;
                    }
                    case 1 -> {
                        shot = scene.pressAction(actor, null, "ger_life_shot", "ger_life_shot",
                                InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                        AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                        stage = 2;
                    }
                    case 2 -> {
                        if (!cow.hurts.isEmpty()) {
                            float expected = (float) actor.stand().getAttackDamage();
                            scene.log("expected=" + expected + " hurts=" + cow.hurts
                                    + " health=" + cow.getHealth());
                            scene.premise(expected > 0, "the Stand has attack damage");
                            helper.assertTrue(cow.hurts.size() == 1
                                            && Math.abs(cow.hurts.get(0).amount() - expected)
                                                    < GerMeleeGameTestScene.EPS,
                                    scene.id + ": the shot hit the cow with " + cow.hurts
                                            + " at multiplier 2, 1.16 dealt " + expected);
                            return true;
                        }
                        helper.assertTrue(actor.stand().getCurStandAction() == shot,
                                scene.id + ": the shot ended without hitting the cow");
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /** The beam is 150 blocks long at size 1; the user's body size scales it. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_life_shot_size")
    public static void lifeShotFliesByTheUsersBodySize(GameTestHelper helper) {
        new Sequence(helper, "life-shot/size", 250) {
            private final double[] sizes = {0.5D, 1.0D, 2.0D};
            private Actor actor;
            private ObservedCow near;
            private ObservedCow far;
            private EntityActionInstance shot;
            private int fired;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    near = scene.cow(scene.origin.add(0, 125, 0));
                    far = scene.cow(scene.origin.add(0, 180, 0));
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 8));
                    GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
                    lifeforms.learnAllValidLifeforms(scene.level);
                    lifeforms.setSelected(lifeforms.selectedOrFirstMetId(scene.level));
                    scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()),
                            "a lifeform is chosen");
                    return false;
                }
                if (shot == null) {
                    actor.user().getAttribute(Attributes.SCALE).setBaseValue(sizes[fired]);
                    actor.user().setXRot(-90.0F);
                    actor.power().resetAbilityCooldowns();
                    actor.power().setStamina(actor.power().getMaxStamina());
                    shot = scene.pressAction(actor, null, "ger_life_shot", "ger_life_shot",
                            InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                    return false;
                }
                if (actor.stand().getCurStandAction() == shot) {
                    return false;
                }
                double size = sizes[fired];
                boolean nearHit = !near.hurts.isEmpty();
                boolean farHit = !far.hurts.isEmpty();
                helper.assertTrue(nearHit == (size >= 1.0D) && farHit == (size > 1.0D), scene.id + ": at size " + size
                        + " the shot hit the cow 125 blocks up: " + nearHit + ", 180 blocks up: " + farHit);
                near.hurts.clear();
                far.hurts.clear();
                shot = null;
                return ++fired == sizes.length;
            }
        }.start();
    }

    /** The add-on's 1.2.3 (GerActions): no windup. The beam is there a tick after the press, the arm stays up for 10 and sinks for 5. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_life_shot_at_once")
    public static void theLifeShotAndTheDisablerTakeEffectAtOnce(GameTestHelper helper) {
        new Sequence(helper, "life-shot/at-once", 60) {
            private Actor actor;
            private ObservedCow cow;
            private EntityActionInstance action;
            private int pressedAt;
            private boolean disabler;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    cow = scene.cow(scene.origin.add(0, 0, 4));
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT));
                    return false;
                }
                if (action == null) {
                    String name = disabler ? "ger_disabler" : "ger_life_shot";
                    action = scene.pressAction(actor, null, name, name, InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                    pressedAt = tick;
                    return false;
                }
                boolean done = disabler ? GoldExperienceRequiemAddon.livingState(cow).disablerActive() : !cow.hurts.isEmpty();
                helper.assertTrue(done, scene.id + ": " + action.ability + " has done nothing "
                        + (tick - pressedAt) + " ticks after the press");
                if (actor.stand().getCurStandAction() == action) {
                    return false;
                }
                int busy = tick - pressedAt;
                int expected = disabler ? 2 : 15;
                helper.assertTrue(Math.abs(busy - expected) <= 1,
                        scene.id + ": " + action.ability + " kept the Stand for " + busy + " ticks, not " + expected);
                if (disabler) {
                    return true;
                }
                disabler = true;
                action = null;
                actor.power().setStamina(actor.power().getMaxStamina());
                return false;
            }
        }.start();
    }

    /** 1.16 laid the item at the beam's end and let it turn as Create Lifeform does. It counts from the start, and hunts who was hit. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_life_shot_forming")
    public static void aLifeShotsItemTakesShapeAtTheBeamsEnd(GameTestHelper helper) {
        new Sequence(helper, "life-shot/forming", 150) {
            private Actor actor;
            private ObservedCow cow;
            private GETransformationEntity forming;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    cow = scene.cow(scene.origin.add(0, 0, 4));
                    scene.wallBefore(scene.origin);
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
                    GoldExperienceLifeformState.get(actor.user()).setSelected("minecraft:wolf");
                    scene.pressAction(actor, null, "ger_life_shot", "ger_life_shot",
                            InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                    return false;
                }
                GECreatedLifeformEffect made = actor.power().userStandEffects
                        .getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get()).findFirst().orElse(null);
                if (forming == null) {
                    if (cow.hurts.isEmpty()) {
                        return false;
                    }
                    helper.assertTrue(made != null && made.getTarget() instanceof GETransformationEntity,
                            scene.id + ": nothing takes shape as the beam ends: " + made);
                    forming = (GETransformationEntity) made.getTarget();
                    scene.onClose(forming::discard);
                    int points = LifeformPoints.of(EntitySubtype.base(EntityType.WOLF), scene.level);
                    helper.assertTrue(forming.getSourceItemView().is(Items.STICK)
                                    && forming.getTransformationTarget() instanceof Wolf
                                    && cow.getUUID().equals(forming.getFollowTarget())
                                    && LifeformBudgets.of(actor.power()).used() == points,
                            scene.id + ": " + forming.getSourceItemView() + " becomes " + forming.getTransformationTarget()
                                    + ", hunts " + forming.getFollowTarget() + ", counts "
                                    + LifeformBudgets.of(actor.power()).used() + " of " + points + " points");
                    return false;
                }
                if (forming.isAlive()) {
                    return false;
                }
                helper.assertTrue(made != null && made.getTarget() instanceof Wolf wolf && wolf.isAlive(),
                        scene.id + ": no wolf came of it: " + (made != null ? made.getTarget() : null));
                scene.onClose(made.getTarget()::discard);
                return true;
            }
        }.start();
    }

    /** Land ahead that is not there yet ends the beam: the server does not wait until it is made. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_life_shot_unfinished_land")
    public static void aLifeShotEndsBeforeLandThatIsNotThereYet(GameTestHelper helper) {
        new Sequence(helper, "life-shot/unfinished-land", 60) {
            private Actor actor;
            private ChunkPos unfinished;
            private Vec3 end;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT));
                    scene.listen(EntityJoinLevelEvent.class, event -> {
                        if (event.getEntity() instanceof GerBeamEntity beam
                                && actor.user().getUUID().equals(beam.getOwnerUuid())) {
                            end = beam.getEnd();
                        }
                    });
                    ChunkPos here = actor.user().chunkPosition();
                    int ahead = 1;
                    while (FinishedChunks.isReady(scene.level, here.x, here.z + ahead)) {
                        ahead++;
                    }
                    unfinished = new ChunkPos(here.x, here.z + ahead);
                    scene.premise(unfinished.getMinBlockZ() < scene.origin.z + GerLifeShotAbility.LEGACY_RANGE,
                            "the beam would reach land that is not there: " + unfinished);
                    scene.pressAction(actor, null, "ger_life_shot", "ger_life_shot",
                            InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                    return false;
                }
                if (end == null) {
                    return false;
                }
                double left = unfinished.getMinBlockZ() - end.z;
                // the beam keeps its end as floats, and the scenes stand millions of blocks out
                double rounding = Math.ulp((float) end.z);
                helper.assertTrue(!FinishedChunks.isReady(scene.level, unfinished.x, unfinished.z)
                                && left >= -rounding && left < 0.1D + rounding,
                        scene.id + ": the beam ends " + left + " blocks before the land that is not there, which is there now: "
                                + FinishedChunks.isReady(scene.level, unfinished.x, unfinished.z));
                return true;
            }
        }.start();
    }

    /** The add-on's 1.2.3 lets a server set these three (LifeShot, Disabler); here they are on the Stands page. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_own_settings")
    public static void theServersNumbersForLifeShotAndDisablerHold(GameTestHelper helper) {
        new Sequence(helper, "life-shot/settings", 120) {
            private final Vec3 farPosition = scene.origin.add(0, 0, 10);
            private Actor actor;
            private ObservedCow near;
            private ObservedCow far;
            private EntityActionInstance disabler;
            private int heldTicks;
            {
                scene.force(farPosition);
            }

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    near = scene.cow(scene.origin.add(0, 0, 4));
                    far = scene.cow(farPosition);
                    StandTuning tuning = actor.type().getTuning();
                    scene.onClose(tuning::restoreDefaults);
                    JsonObject numbers = new JsonObject();
                    numbers.addProperty("lifeShotTargets", 1);
                    numbers.addProperty("disablerSeconds", 1.0D);
                    numbers.addProperty("disablerRadius", 6.0D);
                    JsonObject input = new JsonObject();
                    input.add(StandTuning.SPECIAL, numbers);
                    tuning.applyConfig(input);
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT));
                    press("ger_life_shot");
                    return false;
                }
                if (disabler == null) {
                    if (actor.stand().getCurStandAction() != null) {
                        return false;
                    }
                    helper.assertTrue(near.hurts.size() == 1 && far.hurts.isEmpty(),
                            scene.id + ": a beam for one body hurt the near cow " + near.hurts + " and the far one " + far.hurts);
                    disabler = press("ger_disabler");
                    return false;
                }
                helper.assertTrue(!GoldExperienceRequiemAddon.livingState(far).disablerActive(),
                        scene.id + ": the Disabler reached past its 6 blocks");
                if (GoldExperienceRequiemAddon.livingState(near).disablerActive()) {
                    heldTicks++;
                    return false;
                }
                helper.assertTrue(Math.abs(heldTicks - 20) <= 2,
                        scene.id + ": a Disabler of one second held the cow for " + heldTicks + " ticks");
                return true;
            }

            private EntityActionInstance press(String name) {
                EntityActionInstance action = scene.pressAction(actor, null, name, name,
                        InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                return action;
            }
        }.start();
    }

    /**
     * 1.16 shot whether a lifeform could come of it or not: with none chosen the beam only hurts and the item is gone. With one
     * chosen and its points used up the item lies at the beam's end, and the user is told as at Create Lifeform, once a shot.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_life_shot_no_lifeform")
    public static void aLifeShotThatCanMakeNothingStillHurts(GameTestHelper helper) {
        new Sequence(helper, "life-shot/no-lifeform", 250) {
            private static final String SINGLE = GoldExperienceRequiemAddon.GER_LIFE_SHOT_NAME;
            private static final String TRIPLE = GoldExperienceRequiemAddon.GER_LIFE_SHOT_MULTI_NAME;
            private static final int MATERIAL = 4;
            /** As each is laid down: those that lie close become one stack at once. */
            private final List<Laid> lying = new ArrayList<>();
            private Actor actor;
            private ObservedCow cow;
            private EntityActionInstance shot;
            private Shot now = Shot.NONE_CHOSEN;
            private boolean released;

            private enum Shot { NONE_CHOSEN, NO_POINTS, NO_POINTS_TRIPLE, NO_POINTS_CREATIVE }

            private record Laid(int count, Vec3 place) {}

            @Override
            boolean step() {
                if (actor == null) {
                    // a skipped progression would have taught them every lifeform
                    actor = scene.actor(scene.origin, 0, null, false);
                    cow = scene.cow(scene.origin.add(0, 0, 4));
                    scene.wallBefore(scene.origin);
                    scene.listen(EntityJoinLevelEvent.class, event -> {
                        if (event.getLevel() == scene.level && event.getEntity() instanceof ItemEntity item
                                && item.getItem().is(Items.DIRT) && item.position().distanceTo(scene.origin) < 16.0D) {
                            scene.owned.add(item);
                            lying.add(new Laid(item.getItem().getCount(), item.position()));
                        }
                    });
                    scene.premise(!GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()),
                            "no lifeform is chosen");
                    return false;
                }
                if (shot == null) {
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, MATERIAL));
                    actor.power().resetAbilityCooldowns();
                    actor.power().setStamina(actor.power().getMaxStamina());
                    actor.received().clear();
                    String name = now == Shot.NO_POINTS_TRIPLE ? TRIPLE : SINGLE;
                    shot = scene.pressAction(actor, null, name, name,
                            now == Shot.NO_POINTS_TRIPLE ? InputMethod.HOLD : InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    released = false;
                    return false;
                }
                if (!released && (now != Shot.NO_POINTS_TRIPLE || shot.getPhaseTick() >= shot.getCurPhaseLength())) {
                    AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                    released = true;
                }
                if (actor.stand().getCurStandAction() == shot) {
                    return false;
                }
                verify();
                if (now == Shot.NO_POINTS_CREATIVE) {
                    return true;
                }
                if (now == Shot.NONE_CHOSEN) {
                    // the triple shot is learned later than the single one
                    actor.power().skipProgression();
                    useUpThePoints();
                }
                now = Shot.values()[now.ordinal() + 1];
                if (now == Shot.NO_POINTS_CREATIVE) {
                    actor.user().gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                }
                cow.hurts.clear();
                lying.clear();
                shot = null;
                return false;
            }

            private void verify() {
                int beams = now == Shot.NO_POINTS_TRIPLE ? 3 : 1;
                boolean pays = now != Shot.NO_POINTS_CREATIVE;
                boolean isChosen = now != Shot.NONE_CHOSEN;
                long creatures = actor.power().userStandEffects
                        .getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get()).count();
                helper.assertTrue(cow.hurts.size() == beams
                                && actor.user().getOffhandItem().getCount() == MATERIAL - (pays ? beams : 0)
                                && creatures == (isChosen ? 1 : 0),
                        scene.id + ": " + now + " hurt the cow with " + cow.hurts + ", left " + actor.user().getOffhandItem()
                                + " and the user has " + creatures + " lifeforms");
                double wall = Math.floor(scene.origin.z) + GerMeleeGameTestScene.WALL_BLOCKS_AWAY;
                long told = actor.received().stream().filter(packet -> packet instanceof ClientboundSystemChatPacket chat
                        && chat.content().getContents() instanceof TranslatableContents text
                        && text.getKey().equals("jojo.message.action_condition.ge_points_insufficient")).count();
                helper.assertTrue(lying.size() == (isChosen && pays ? beams : 0) && told == (isChosen ? 1 : 0)
                                && lying.stream().allMatch(item -> item.count() == 1 && item.place().z > wall - 1.0D),
                        scene.id + ": after " + now + " there lie " + lying + " before the wall at z " + wall
                                + ", and the user was told " + told + " times");
            }

            private void useUpThePoints() {
                GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
                lifeforms.learnLifeformId("minecraft:pig");
                lifeforms.setSelected("minecraft:pig");
                Pig pig = scene.add(new Pig(EntityType.PIG, scene.level), scene.origin.add(3, 0, -3));
                pig.setNoAi(true);
                GECreatedLifeformEffect held = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
                held.setSourceItem(new ItemStack(Items.STICK));
                held.setLifeformPoints("minecraft:pig", LifeformBudgets.of(actor.power()).cap());
                held.withTarget(pig);
                actor.power().userStandEffects.addEffect(held);
                scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user())
                                && LifeformBudgets.of(actor.power()).remaining() == 0,
                        "a lifeform is chosen and there are no points for it");
            }
        }.start();
    }

    /** The add-on's 1.2.3: in creative nothing is used up, so one item will do for the triple shot. Survival needs three. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_life_shot_creative")
    public static void inCreativeOneItemWillDoForTheTripleLifeShot(GameTestHelper helper) {
        new Sequence(helper, "life-shot/creative-triple", 120) {
            private static final String TRIPLE = GoldExperienceRequiemAddon.GER_LIFE_SHOT_MULTI_NAME;
            private Actor actor;
            private EntityActionInstance shot;
            private boolean released;
            private int beams;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT));
                    String survival = GerStaminaGameTests.warningKey(
                            actor.power().getAbility(TRIPLE).checkSpecificConditions(actor.power()));
                    helper.assertTrue("jojo.message.action_condition.life_shot_material".equals(survival),
                            scene.id + ": in survival one item is answered with " + survival);
                    actor.user().gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                    scene.listen(EntityJoinLevelEvent.class, event -> {
                        if (event.getLevel() == scene.level && event.getEntity() instanceof GerBeamEntity beam
                                && actor.user().getUUID().equals(beam.getOwnerUuid())) {
                            scene.owned.add(beam);
                            beams++;
                        }
                    });
                    shot = scene.pressAction(actor, null, TRIPLE, TRIPLE, InputMethod.HOLD, GerMeleeGameTestScene.SPECIAL);
                    return false;
                }
                if (actor.stand().getCurStandAction() == shot) {
                    if (!released && shot.getPhaseTick() >= shot.getCurPhaseLength()) {
                        AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                        released = true;
                    }
                    return false;
                }
                helper.assertTrue(released && beams == 3 && actor.user().getOffhandItem().getCount() == 1,
                        scene.id + ": the triple shot with one item: released " + released + ", " + beams
                                + " beams, left " + actor.user().getOffhandItem());
                return true;
            }
        }.start();
    }

    /**
     * 1.16 LifeShot.onHit hurt each target with
     * DamageSource.indirectMagic(stand, user): armour did not reduce it, the
     * Stand was the direct entity and the user the attacker, who got the kill
     * credit (and half the Resolve of a Stand hit).
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_life_shot_armour")
    public static void lifeShotPiercesArmourAsTheUsersIndirectMagic(GameTestHelper helper) {
        new Sequence(helper, "life-shot/armour", 150) {
            private final float health = 200.0F;
            private Actor actor;
            private ObservedCow cow;
            private EntityActionInstance shot;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        actor = scene.actor();
                        cow = scene.cow(scene.origin.add(0, 0, 4));
                        cow.getAttribute(Attributes.ARMOR).setBaseValue(20.0D);
                        cow.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(8.0D);
                        scene.premise(cow.getArmorValue() == 20 && cow.getHealth() == health,
                                "the cow wears 20 armour at full health");
                        actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 2));
                        GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
                        lifeforms.learnAllValidLifeforms(scene.level);
                        lifeforms.setSelected(lifeforms.selectedOrFirstMetId(scene.level));
                        scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()),
                                "a lifeform is chosen");
                        stage = 1;
                    }
                    case 1 -> {
                        shot = scene.pressAction(actor, null, "ger_life_shot", "ger_life_shot",
                                InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                        AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                        stage = 2;
                    }
                    case 2 -> {
                        if (!cow.hurts.isEmpty()) {
                            float expected = (float) actor.stand().getAttackDamage();
                            float lost = health - cow.getHealth();
                            DamageSource source = cow.sources.get(0);
                            scene.log("expected=" + expected + " lost=" + lost + " hurts=" + cow.hurts
                                    + " type=" + source.typeHolder().getRegisteredName()
                                    + " direct=" + source.getDirectEntity() + " cause=" + source.getEntity()
                                    + " credit=" + cow.getKillCredit());
                            scene.premise(expected > 0, "the Stand has attack damage");
                            // Requiem's own type since 2026-11-08, with indirect magic's rules and no way round it
                            helper.assertTrue(cow.hurts.size() == 1 && source.is(GerDamageTypes.REQUIEM_LIFE_SHOT)
                                            && source.is(DamageTypeTags.BYPASSES_ARMOR)
                                            && source.is(DamageTypeTags.WITCH_RESISTANT_TO)
                                            && source.getDirectEntity() == actor.stand()
                                            && source.getEntity() == actor.user(),
                                    scene.id + ": 1.16 hurt with indirectMagic(stand, user), the port hurt with "
                                            + source.typeHolder().getRegisteredName() + " from "
                                            + source.getDirectEntity() + " caused by " + source.getEntity());
                            helper.assertTrue(Math.abs(lost - expected) < GerMeleeGameTestScene.EPS,
                                    scene.id + ": 1.16 indirectMagic bypassed armour and took " + expected
                                            + " from the armoured cow, the port took " + lost);
                            helper.assertTrue(cow.getKillCredit() == actor.user(),
                                    scene.id + ": 1.16 credited the user with the hit, the port credits "
                                            + cow.getKillCredit());
                            return true;
                        }
                        helper.assertTrue(actor.stand().getCurStandAction() == shot,
                                scene.id + ": the shot ended without hitting the cow");
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }
}
