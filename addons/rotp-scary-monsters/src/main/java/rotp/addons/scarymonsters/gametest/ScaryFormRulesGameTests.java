package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryBosses;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersEvents;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.vision.MotionSight;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Owner, 2026-11-24/25: the Dragon Form's roar (震懾) spares bosses, a dinosaur hunts as its kind does and takes its
 * owner's fight, the full Dinosaur Form hurts nothing around it by itself (the 1.16 author's aura), and a sight line
 * of the form's motion vision crosses glass but not stone. One boss definition (ScaryBosses) serves roar and virus.
 */
@GameTestHolder("scary_monsters_owner_death")
@PrefixGameTestTemplate(false)
public final class ScaryFormRulesGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 140;
    /** Hunting 80, then the owner's fight unordered 40 and under a Defensive stance 50. */
    private static final int ORDER_TICKS = 220;
    // speed, jump, resistance; the levels of 1.16's effects
    private static final List<Integer> DRAGON_GIFTS = List.of(3, 3, 3);
    private static final List<Integer> DINOSAUR_GIFTS = List.of(3, 3, 1);
    private static final List<Integer> NO_GIFTS = List.of(0, 0, 0);
    private static final double EPSILON = 1.0E-5D;

    private ScaryFormRulesGameTests() {}

    @GameTest(template = "empty", batch = "scary_r774_roar", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void dragonRoarFreezesCreaturesButNotBosses(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R774Roar", false);
            List<? extends String> previous = ScaryMonstersConfig.BOSS_ENTITIES.get();
            try {
                ScaryMonstersConfig.BOSS_ENTITIES.set(List.of("minecraft:iron_golem", "#minecraft:skeletons"));
                Map<String, LivingEntity> frozen = new LinkedHashMap<>();
                frozen.put("player", f.player("R774RoarB", f.at(2.0D, 0.0D, 0.0D)));
                frozen.put("cow", f.mob(EntityType.COW, f.at(3.0D, 0.0D, 0.0D)));
                frozen.put("zombie", f.mob(EntityType.ZOMBIE, f.at(-3.0D, 0.0D, 0.0D)));
                Map<String, LivingEntity> spared = new LinkedHashMap<>();
                // The Ender Dragon is left to the type checks: a loose one swings its wings at what stands near it.
                spared.put("wither", f.mob(EntityType.WITHER, f.at(0.0D, 0.0D, 5.0D)));
                spared.put("warden", f.mob(EntityType.WARDEN, f.at(5.0D, 0.0D, 0.0D)));
                spared.put("elder_guardian", f.mob(EntityType.ELDER_GUARDIAN, f.at(-5.0D, 0.0D, 2.0D)));
                spared.put("iron_golem (config id)", f.mob(EntityType.IRON_GOLEM, f.at(4.0D, 0.0D, 4.0D)));
                spared.put("skeleton (config tag)", f.mob(EntityType.SKELETON, f.at(-4.0D, 0.0D, -4.0D)));
                spared.put("own dinosaur", f.ownDinosaur(f.at(4.0D, 0.0D, -4.0D)));
                for (Map.Entry<String, LivingEntity> entry : spared.entrySet()) {
                    h.assertTrue(entry.getValue().distanceTo(f.owner) < 8.0D,
                            "fixture: the " + entry.getKey() + " is out of the roar's reach");
                }

                ScaryMonstersService.enableDragonForm(f.owner);
                h.assertTrue(ScaryMonstersAddon.state(f.owner).dragonForm(), "fixture: Dragon Form did not start");
                for (Map.Entry<String, LivingEntity> entry : frozen.entrySet()) {
                    h.assertTrue(frozen(entry.getValue()),
                            "The roar did not freeze the " + entry.getKey() + ": " + effects(entry.getValue()));
                }
                for (Map.Entry<String, LivingEntity> entry : spared.entrySet()) {
                    h.assertTrue(!touched(entry.getValue()),
                            "The roar froze the " + entry.getKey() + ": " + effects(entry.getValue()));
                }
                h.assertTrue(!touched(f.owner), "The roar froze its own user: " + effects(f.owner));
                LOGGER.info("R774_SCARY_ROAR_PASS frozen={} spared={}", frozen.keySet(), spared.keySet());
            }
            finally {
                ScaryMonstersConfig.BOSS_ENTITIES.set(previous);
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_r774_bosses", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void bossesAreTheCommonTagTheVanillaFourAndTheConfigList(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R774Boss", false);
            List<? extends String> previous = ScaryMonstersConfig.BOSS_ENTITIES.get();
            try {
                h.assertTrue(EntityType.WITHER.is(Tags.EntityTypes.BOSSES)
                                && !EntityType.WARDEN.is(Tags.EntityTypes.BOSSES)
                                && !EntityType.ELDER_GUARDIAN.is(Tags.EntityTypes.BOSSES),
                        "fixture: c:bosses no longer holds the Wither alone among the four");
                for (EntityType<?> boss : List.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN,
                        EntityType.ELDER_GUARDIAN)) {
                    h.assertTrue(ScaryBosses.isBoss(boss), "Not a boss: " + EntityType.getKey(boss));
                }
                for (EntityType<?> plain : List.of(EntityType.COW, EntityType.ZOMBIE, EntityType.GUARDIAN,
                        EntityType.IRON_GOLEM, EntityType.SKELETON, EntityType.PLAYER)) {
                    h.assertTrue(!ScaryBosses.isBoss(plain), "A boss with an empty list: " + EntityType.getKey(plain));
                }
                ScaryMonstersConfig.BOSS_ENTITIES.set(List.of("minecraft:iron_golem", "#minecraft:skeletons",
                        "not an id!", "#"));
                h.assertTrue(ScaryBosses.isBoss(EntityType.IRON_GOLEM) && ScaryBosses.isBoss(EntityType.SKELETON)
                                && ScaryBosses.isBoss(EntityType.STRAY) && !ScaryBosses.isBoss(EntityType.ZOMBIE),
                        "The config list's id and #tag were not bosses, or another type was");
                ScaryMonstersConfig.BOSS_ENTITIES.set(List.of());
                h.assertTrue(!ScaryBosses.isBoss(EntityType.IRON_GOLEM),
                        "An entry still counted after it left the config list");

                // The virus refuses what the roar spares: the Warden and the Elder Guardian were convertible before.
                for (EntityType<? extends Mob> type : List.of(EntityType.WARDEN, EntityType.ELDER_GUARDIAN)) {
                    Mob boss = f.mob(type, f.at(3.0D, 0.0D, 0.0D));
                    ScaryMonstersService.convert(f.owner.getUUID(), boss);
                    h.assertTrue(!boss.isRemoved() && f.ownDinosaurs().isEmpty(),
                            "The virus converted the " + EntityType.getKey(type));
                }
                Cow cow = f.mob(EntityType.COW, f.at(-3.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), cow);
                h.assertTrue(cow.isRemoved() && f.ownDinosaurs().size() == 1,
                        "fixture: the control cow did not convert");
                LOGGER.info("R774_SCARY_BOSSES_PASS");
            }
            finally {
                ScaryMonstersConfig.BOSS_ENTITIES.set(previous);
                f.close();
            }
            h.succeed();
        });
    }

    /**
     * Owner 2026-11-25 (「保留物種本能」, replacing part 1's blanket "no hunting"): a converted dinosaur hunts as its kind
     * does, a carnivore a nearby animal and a herbivore nothing. It takes its owner's side only under an order (「超出
     * 相應指令時間後不再維持保護玩家的本能」): without one both leave his fight alone, under a Defensive stance both take it.
     */
    @GameTest(template = "empty", batch = "scary_r774_no_hunt", timeoutTicks = ORDER_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void convertedDinosaursHuntByTheirKindAndTakeTheirOwnersFight(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R774Hunt", false);
            try {
                ScaryDinosaurEntity carnivore = f.converted(EntityType.COW, "utahraptor", f.at(1.5D, 0.0D, 0.0D));
                ScaryDinosaurEntity herbivore = f.converted(EntityType.COW, "triceratops", f.at(-1.5D, 0.0D, 0.0D));
                Cow prey = f.mob(EntityType.COW, f.at(4.0D, 0.0D, 0.0D));
                Set<Entity> hunted = new LinkedHashSet<>();
                Set<Entity> grazed = new LinkedHashSet<>();
                // the owner's fight: large, so neither kind hunts it by instinct, and too sturdy to fall in the test
                IronGolem[] fight = new IronGolem[1];
                boolean[] unordered = new boolean[1];
                boolean[] defensive = new boolean[1];
                boolean[] took = new boolean[2];
                h.onEachTick(() -> {
                    if (fight[0] == null) {
                        if (carnivore.getTarget() != null) hunted.add(carnivore.getTarget());
                        if (herbivore.getTarget() != null) grazed.add(herbivore.getTarget());
                    }
                    else if (!defensive[0]) {
                        if (carnivore.getTarget() == fight[0] || herbivore.getTarget() == fight[0]) unordered[0] = false;
                    }
                    else {
                        if (carnivore.getTarget() == fight[0]) took[0] = true;
                        if (herbivore.getTarget() == fight[0]) took[1] = true;
                    }
                });
                h.startSequence().thenIdle(80).thenExecute(() -> {
                    h.assertTrue(carnivore.tickCount >= 60 && herbivore.tickCount >= 60,
                            "fixture: the dinosaurs' AI did not run");
                    h.assertTrue(hunted.contains(prey), "The carnivore did not hunt the nearby animal: " + hunted);
                    h.assertTrue(grazed.isEmpty(), "The herbivore hunted: " + grazed);
                    fight[0] = f.mob(EntityType.IRON_GOLEM, f.at(0.0D, 0.0D, 3.0D));
                    h.assertTrue(fight[0].hurt(f.owner.damageSources().playerAttack(f.owner), 1.0F),
                            "fixture: the owner's hit did not land");
                    unordered[0] = true;
                }).thenIdle(40).thenExecute(() -> {
                    h.assertTrue(unordered[0], "A dinosaur took its owner's fight without an order");
                    for (ScaryDinosaurEntity dinosaur : List.of(carnivore, herbivore)) {
                        h.assertTrue(CreatureOrders.impose(dinosaur, CoreOrders.STANCE.get(), OrderParam.mode("defensive"),
                                        f.owner.getUUID(), ScaryMonstersAddon.id("dinosaurs"), 600, false, false) != null,
                                "fixture: the Defensive stance did not begin");
                    }
                    defensive[0] = true;
                }).thenIdle(50).thenExecute(() -> {
                    h.assertTrue(took[0] && took[1], "Under a Defensive stance a dinosaur did not take its owner's fight: "
                            + "carnivore " + took[0] + ", herbivore " + took[1] + " (now " + carnivore.getTarget() + ", "
                            + herbivore.getTarget() + ")");
                    LOGGER.info("R774_SCARY_NO_HUNT_PASS hunted={}", hunted);
                }).thenExecute(f::close).thenSucceed();
            }
            catch (RuntimeException | Error failure) {
                f.close();
                throw failure;
            }
        });
    }

    /**
     * Owner 2026-11-25: the full form must not hurt what stands around it, as the 1.16 author's player-controlled
     * dinosaur did (DinosaurEntity.livingTick: every 15 ticks, 2 damage and a push to every living thing within 3.5
     * blocks). The mock players have no ticked connection, so the test ticks the user itself, as the server would.
     */
    @GameTest(template = "empty", batch = "scary_r774_form_idle", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theFullDinosaurFormStrikesNothingByItself(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R774Form", true);
            try {
                ScaryMonstersService.enableDinosaurForm(f.owner);
                h.assertTrue(ScaryMonstersAddon.state(f.owner).dinosaurForm() && f.stand != null,
                        "fixture: the form or the Stand is missing");
                Bystanders near = f.bystanders("R774FormB");
                h.onEachTick(() -> {
                    if (!f.closed) f.owner.doTick();
                });
                h.startSequence().thenIdle(60).thenExecute(() -> {
                    near.assertUntouched(h, "The full Dinosaur Form",
                            ", standAction=" + LivingComponentAction.getCurEntityAction(f.stand));
                    h.assertTrue(LivingComponentAction.getCurEntityAction(f.stand) == null,
                            "The full Dinosaur Form's Stand acted by itself");
                    h.assertTrue(f.owner.tickCount >= 60, "fixture: the user did not tick: " + f.owner.tickCount);
                    LOGGER.info("R774_SCARY_FORM_IDLE_PASS {}", near.describe());
                }).thenExecute(f::close).thenSucceed();
            }
            catch (RuntimeException | Error failure) {
                f.close();
                throw failure;
            }
        });
    }

    @GameTest(template = "empty", batch = "scary_player_form", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theFullDinosaurFormKeepsPlayerGeometryAndRespectsOtherForms(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ScaryCoreForm", false)) {
                var owner = f.owner;
                var standing = owner.getDimensions(Pose.STANDING);
                var crouching = owner.getDimensions(Pose.CROUCHING);
                float width = owner.getBbWidth();
                float height = owner.getBbHeight();
                float eyeHeight = owner.getEyeHeight();
                var foreign = new PlayerForms.Form(ScaryMonstersAddon.id("fixture_foreign_form"),
                        EntityType.COW, false, false);
                h.assertTrue(PlayerForms.set(owner, foreign), "fixture: could not install a form from another source");
                ScaryMonstersService.enableDragonForm(owner);
                ScaryMonstersService.enableDinosaurForm(owner);
                h.assertTrue(PlayerForms.form(owner).filter(foreign::equals).isPresent()
                                && ScaryMonstersAddon.state(owner).dragonForm()
                                && !ScaryMonstersAddon.state(owner).dinosaurForm() && gifts(owner).equals(DRAGON_GIFTS)
                                && owner.getMaxHealth() == 30.0F,
                        "A competing form was overwritten or blocked activation changed what the Dragon Form gives: "
                                + gifts(owner) + ", " + owner.getMaxHealth() + " health");
                ScaryMonstersService.disableDinosaurForm(owner, true);
                h.assertTrue(PlayerForms.clear(owner, foreign.source()),
                        "Dinosaur Form reversion cleared a different source's form");

                ScaryMonstersService.enableDinosaurForm(owner);
                var expected = new PlayerForms.Form(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE,
                        ScaryMonstersAddon.DINOSAUR.get(), false, false);
                h.assertTrue(PlayerForms.form(owner).filter(expected::equals).isPresent()
                                && ScaryMonstersAddon.state(owner).dinosaurForm()
                                && !ScaryMonstersAddon.state(owner).dragonForm() && owner.getVehicle() == null,
                        "Dinosaur Form did not replace Dragon Form with a temporary core appearance");
                h.assertTrue(gifts(owner).equals(DINOSAUR_GIFTS) && owner.getMaxHealth() == 50.0F
                                && owner.getHealth() == 50.0F && owner.getActiveEffects().isEmpty(),
                        "Dinosaur Form gives " + gifts(owner) + " and " + owner.getHealth() + " of " + owner.getMaxHealth()
                                + " health, with the effects " + effects(owner));
                h.assertTrue(standing.equals(owner.getDimensions(Pose.STANDING))
                                && crouching.equals(owner.getDimensions(Pose.CROUCHING))
                                && owner.getBbWidth() == width && owner.getBbHeight() == height
                                && owner.getEyeHeight() == eyeHeight,
                        "Dinosaur Form changed the player's body or eye height");

                ScaryMonstersService.disableDinosaurForm(owner, true);
                h.assertTrue(PlayerForms.form(owner).isEmpty() && !ScaryMonstersAddon.state(owner).dinosaurForm()
                                && gifts(owner).equals(NO_GIFTS) && owner.getMaxHealth() == 20.0F && owner.getHealth() == 20.0F,
                        "Dinosaur Form reversion left its appearance or what it gives: " + gifts(owner) + ", "
                                + owner.getHealth() + " of " + owner.getMaxHealth() + " health");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_player_form", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void legacyDinosaurFormSaveReattachesOnLoginWithoutReplacingAnotherForm(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ScaryOldForm", false)) {
                var owner = f.owner;
                var state = ScaryMonstersAddon.state(owner);
                owner.addEffect(new MobEffectInstance(MobEffects.JUMP, 6000, 0));
                oldFormSave(f);
                h.assertTrue(PlayerForms.form(owner).isEmpty() && owner.getActiveEffects().size() == 4,
                        "fixture: legacy save already has a core form, or not the old form's effects: " + effects(owner));

                ScaryMonstersEvents.onLogin(new PlayerEvent.PlayerLoggedInEvent(owner));
                var expected = new PlayerForms.Form(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE,
                        ScaryMonstersAddon.DINOSAUR.get(), false, false);
                h.assertTrue(PlayerForms.form(owner).filter(expected::equals).isPresent() && owner.getVehicle() == null,
                        "Logging in from a legacy save did not restore only the expected appearance");
                h.assertTrue(gifts(owner).equals(DINOSAUR_GIFTS) && owner.getMaxHealth() == 50.0F,
                        "The form of a legacy save gives " + gifts(owner) + " and " + owner.getMaxHealth() + " health");
                h.assertTrue(owner.getActiveEffects().size() == 1 && strength(owner.getEffect(MobEffects.JUMP)) == 0,
                        "Of a legacy save's effects only the player's own potion was to stay: " + effects(owner));

                ScaryMonstersService.disableDinosaurForm(owner, true);
                var foreign = new PlayerForms.Form(ScaryMonstersAddon.id("fixture_foreign_form"),
                        EntityType.COW, false, false);
                h.assertTrue(PlayerForms.set(owner, foreign), "fixture: could not install a form from another source");
                oldFormSave(f);
                ScaryMonstersEvents.onLogin(new PlayerEvent.PlayerLoggedInEvent(owner));
                h.assertTrue(PlayerForms.form(owner).filter(foreign::equals).isPresent()
                                && !state.dinosaurForm() && gifts(owner).equals(NO_GIFTS) && owner.getMaxHealth() == 20.0F
                                && owner.getActiveEffects().size() == 1,
                        "A stale legacy form changed another source's appearance or left something of its own: "
                                + gifts(owner) + ", " + owner.getMaxHealth() + " health, " + effects(owner));
                PlayerForms.clear(owner, foreign.source());
            }
            h.succeed();
        });
    }

    /** The same for a dinosaur the user rides as his form (saves of builds that mounted the form on a dinosaur). */
    @GameTest(template = "empty", batch = "scary_r774_form_ridden", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aRiddenFormDinosaurHurtsNothingAroundIt(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R774Ridden", false);
            try {
                ScaryDinosaurEntity form = f.ownDinosaur(f.at(0.0D, 0.0D, 0.0D));
                form.setNoAi(false);
                form.setPlayerControlled(true);
                h.assertTrue(f.owner.startRiding(form, true) && form.getControllingPassenger() == f.owner,
                        "fixture: the user does not ride and control the form dinosaur");
                Bystanders near = f.bystanders("R774RiddenB");
                int start = form.tickCount;
                h.startSequence().thenIdle(60).thenExecute(() -> {
                    h.assertTrue(form.tickCount - start >= 60 && form.isAlive(),
                            "fixture: the ridden dinosaur did not tick: " + (form.tickCount - start));
                    near.assertUntouched(h, "A ridden form dinosaur", "");
                    LOGGER.info("R774_SCARY_FORM_RIDDEN_PASS {}", near.describe());
                }).thenExecute(f::close).thenSucceed();
            }
            catch (RuntimeException | Error failure) {
                f.close();
                throw failure;
            }
        });
    }

    /** A cow, a husk (a zombie burns in the test level's daylight) and a player, all within 2.5 blocks of the user. */
    private record Bystanders(List<LivingEntity> all, Map<LivingEntity, Float> health, Map<LivingEntity, Vec3> place) {
        void assertUntouched(GameTestHelper h, String what, String extra) {
            for (LivingEntity entity : all) {
                h.assertTrue(entity.isAlive() && entity.getHealth() == health.get(entity)
                                && entity.getLastHurtByMob() == null
                                && entity.position().distanceToSqr(place.get(entity)) < 1.0E-6D
                                && entity.getDeltaMovement().horizontalDistanceSqr() < 1.0E-6D,
                        what + " hurt or pushed a nearby " + entity.getType().getDescriptionId() + ": " + describe()
                                + extra);
            }
        }

        String describe() {
            StringBuilder text = new StringBuilder();
            for (LivingEntity entity : all) {
                text.append(EntityType.getKey(entity.getType()).getPath()).append('=').append(entity.getHealth())
                        .append('/').append(health.get(entity)).append(" moved=")
                        .append(String.format("%.3f", entity.position().distanceTo(place.get(entity)))).append("; ");
            }
            return text.toString();
        }
    }

    @GameTest(template = "empty", batch = "scary_r774_sight", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aSightLineCrossesGlassButNotStone(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R774Sight", false);
            try {
                Cow cow = f.mob(EntityType.COW, f.at(6.0D, 0.0D, 0.0D));
                Vec3 eyes = f.owner.getEyePosition();
                // The wall stands one block short of the cow: the sight lines to its eyes, middle and feet cross it at
                // different heights, the eye line above the lower block, the other two in it.
                BlockPos lower = BlockPos.containing(f.at(5.0D, 0.0D, 0.0D));
                BlockPos upper = lower.above();
                h.assertTrue(MotionSight.unobstructed(f.level, eyes, cow, f.owner), "Open air hid the creature");
                f.block(lower, Blocks.STONE.defaultBlockState());
                f.block(upper, Blocks.STONE.defaultBlockState());
                h.assertTrue(!MotionSight.unobstructed(f.level, eyes, cow, f.owner), "A stone wall did not hide it");
                f.block(lower, Blocks.GLASS.defaultBlockState());
                f.block(upper, Blocks.GLASS.defaultBlockState());
                h.assertTrue(MotionSight.unobstructed(f.level, eyes, cow, f.owner), "A glass wall hid it");
                f.block(lower, Blocks.STONE.defaultBlockState());
                f.block(upper, Blocks.AIR.defaultBlockState());
                h.assertTrue(MotionSight.unobstructed(f.level, eyes, cow, f.owner),
                        "A wall below its eyes hid it, though the line to its eyes is clear");
                f.block(lower, Blocks.AIR.defaultBlockState());
                f.block(upper, Blocks.STONE.defaultBlockState());
                h.assertTrue(MotionSight.unobstructed(f.level, eyes, cow, f.owner),
                        "A wall at eye height hid it, though the lines to its middle and feet are clear");
                LOGGER.info("R774_SCARY_SIGHT_PASS");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    /** The Dinosaur Form as a save up to R777 has it: four effects on the body, three of them owned by the form. */
    private static void oldFormSave(Fixture f) {
        var state = ScaryMonstersAddon.state(f.owner);
        f.owner.addEffect(new MobEffectInstance(ScaryMonstersAddon.DINOSAUR_FORM, Integer.MAX_VALUE, 0, false, false, true));
        state.applyOwnedEffect("dinosaur_form", f.owner,
                new MobEffectInstance(MobEffects.MOVEMENT_SPEED, Integer.MAX_VALUE, 2, false, false, true));
        state.applyOwnedEffect("dinosaur_form", f.owner,
                new MobEffectInstance(MobEffects.JUMP, Integer.MAX_VALUE, 2, false, false, true));
        state.applyOwnedEffect("dinosaur_form", f.owner,
                new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, Integer.MAX_VALUE, 0, false, false, true));
        CompoundTag saved = state.serializeNBT(f.level.registryAccess());
        saved.putBoolean("DinosaurForm", true);
        state.deserializeNBT(f.level.registryAccess(), saved);
    }

    // Who leaves the End for the first time is a new player to the game, which puts every effect on them: what a form or
    // the vision gave ends with it, and what they had drunk before stays as it was.
    @GameTest(template = "empty", batch = "scary_r778_new_player", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theNewPlayerIsFreeOfWhatTheFormsGave(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R778FormEnd", false);
            try {
                f.owner.addEffect(new MobEffectInstance(MobEffects.JUMP, 6000, 0));
                for (boolean dragon : new boolean[] {true, false}) {
                    ScaryMonstersService.enableDynamicVision(f.owner);
                    if (dragon) ScaryMonstersService.enableDragonForm(f.owner);
                    else ScaryMonstersService.enableDinosaurForm(f.owner);
                    String form = dragon ? "Dragon Form" : "Dinosaur Form";
                    // the vision's Speed VI is stronger than a form's III and counts alone
                    h.assertTrue(gifts(f.owner).equals(List.of(6, 3, dragon ? 3 : 1))
                                    && Math.abs(value(f.owner, Attributes.MOVEMENT_SPEED) - 0.1D * 2.2D) < EPSILON
                                    && Math.abs(value(f.owner, Attributes.JUMP_STRENGTH) - (0.42D + 0.3D)) < EPSILON
                                    && f.owner.getMaxHealth() == (dragon ? 30.0F : 50.0F),
                            form + " and the vision give " + gifts(f.owner) + ", speed "
                                    + value(f.owner, Attributes.MOVEMENT_SPEED) + ", jump "
                                    + value(f.owner, Attributes.JUMP_STRENGTH) + ", " + f.owner.getMaxHealth() + " health");
                    h.assertTrue(f.owner.getActiveEffects().size() == 1
                                    && strength(f.owner.getEffect(MobEffects.JUMP)) == 0,
                            form + " and the vision give potion effects or touched the player's own: " + effects(f.owner));

                    FakePlayer now = new FakePlayer(f.level, f.owner.getGameProfile());
                    now.restoreFrom(f.owner, true);
                    h.assertTrue(gifts(now).equals(NO_GIFTS) && now.getMaxHealth() == 20.0F && now.getHealth() <= 20.0F
                                    && Math.abs(value(now, Attributes.MOVEMENT_SPEED) - 0.1D) < EPSILON,
                            form + " and the vision left something on the new player: " + gifts(now) + ", "
                                    + now.getHealth() + " of " + now.getMaxHealth() + " health");
                    h.assertTrue(now.getActiveEffects().size() == 1 && strength(now.getEffect(MobEffects.JUMP)) == 0,
                            "The new player has not just their own potion after " + form + ": " + effects(now));
                    h.assertTrue(!ScaryMonstersAddon.state(now).dragonForm() && !ScaryMonstersAddon.state(now).dinosaurForm()
                                    && !ScaryMonstersAddon.state(now).dynamicVision() && PlayerForms.form(now).isEmpty(),
                            form + " or the vision is still on for the new player");
                }
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    // Of a vampire's own speed and jump and a form's the stronger count. The vampire's are the vampirism's: gone with
    // it, and as strong as its blood is by then, whatever the form had found (R778).
    @GameTest(template = "empty", batch = "scary_r778_vampire", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aFormGivesBackOnlyWhatTheVampirismGivesByThen(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "R778Vampire", false);
            try {
                PlayerPower vampirism = PowerClass.PLAYER_POWER.attachGet(f.owner);
                for (boolean dragon : new boolean[] {true, false}) {
                    String form = dragon ? "Dragon Form" : "Dinosaur Form";
                    vampirism.givePower(ModPlayerPowers.VAMPIRISM.get());
                    blood(f.owner, vampirism, 0.5F);
                    int speedAtHalf = NativeGifts.level(f.owner, NativeGift.SPEED);
                    int jumpAtHalf = NativeGifts.level(f.owner, NativeGift.JUMP);
                    blood(f.owner, vampirism, 1.0F);
                    h.assertTrue(NativeGifts.level(f.owner, NativeGift.SPEED) > speedAtHalf
                                    && NativeGifts.level(f.owner, NativeGift.JUMP) > jumpAtHalf,
                            "fixture: the vampire's speed and jump do not follow its blood: " + gifts(f.owner));

                    enable(f.owner, dragon);
                    blood(f.owner, vampirism, 0.5F);
                    h.assertTrue(gifts(f.owner).equals(dragon ? DRAGON_GIFTS : DINOSAUR_GIFTS),
                            "The vampire's falling blood took what " + form + " gives: " + gifts(f.owner));
                    disable(f.owner, dragon);
                    h.assertTrue(gifts(f.owner).equals(List.of(speedAtHalf, jumpAtHalf, 0)),
                            "After " + form + " the vampire with half its blood has " + gifts(f.owner)
                                    + ", not speed " + speedAtHalf + " and jump " + jumpAtHalf);

                    blood(f.owner, vampirism, 1.0F);
                    enable(f.owner, dragon);
                    vampirism.takePower(ModPlayerPowers.VAMPIRISM.get());
                    h.assertTrue(gifts(f.owner).equals(dragon ? DRAGON_GIFTS : DINOSAUR_GIFTS),
                            "With the vampirism went what " + form + " gives: " + gifts(f.owner));
                    disable(f.owner, dragon);
                    h.assertTrue(gifts(f.owner).equals(NO_GIFTS) && f.owner.getActiveEffects().isEmpty(),
                            form + " gave back what the lost vampirism had given: " + gifts(f.owner) + ", "
                                    + effects(f.owner));
                }
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    private static void blood(OnlinePlayer vampire, PlayerPower power, float share) {
        VampirismState.get(vampire).blood().setCurrent(VampirismState.get(vampire).blood().max() * share);
        power.tick();
    }

    private static void enable(OnlinePlayer player, boolean dragon) {
        if (dragon) ScaryMonstersService.enableDragonForm(player);
        else ScaryMonstersService.enableDinosaurForm(player);
    }

    private static void disable(OnlinePlayer player, boolean dragon) {
        if (dragon) ScaryMonstersService.disableDragonForm(player);
        else ScaryMonstersService.disableDinosaurForm(player, true);
    }

    private static boolean frozen(LivingEntity entity) {
        return strength(entity.getEffect(MobEffects.MOVEMENT_SLOWDOWN)) == 255
                && strength(entity.getEffect(MobEffects.WEAKNESS)) == 255
                && strength(entity.getEffect(MobEffects.DIG_SLOWDOWN)) == 255;
    }

    private static boolean touched(LivingEntity entity) {
        return strength(entity.getEffect(MobEffects.MOVEMENT_SLOWDOWN)) == 255
                || strength(entity.getEffect(MobEffects.WEAKNESS)) == 255
                || strength(entity.getEffect(MobEffects.DIG_SLOWDOWN)) == 255;
    }

    private static int strength(MobEffectInstance effect) {
        return effect != null ? effect.getAmplifier() : -1;
    }

    /** The levels of speed, jump and resistance that the being has by nature. */
    private static List<Integer> gifts(LivingEntity entity) {
        return List.of(NativeGifts.level(entity, NativeGift.SPEED), NativeGifts.level(entity, NativeGift.JUMP),
                NativeGifts.level(entity, NativeGift.RESISTANCE));
    }

    private static double value(LivingEntity entity, Holder<Attribute> attribute) {
        return entity.getAttributeValue(attribute);
    }

    private static String effects(LivingEntity entity) {
        return entity.getActiveEffects().toString();
    }

    private static final class Fixture implements GameTestListener, AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final Vec3 origin;
        private final List<OnlinePlayer> players = new ArrayList<>();
        private final List<Entity> spawned = new ArrayList<>();
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        private OnlinePlayer owner;
        private StandPower power;
        private ScaryMonstersStandEntity stand;
        private boolean closed;

        private Fixture(GameTestHelper helper, String name, boolean summon) {
            this.helper = helper;
            level = helper.getLevel();
            origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 4, 0)));
            helper.testInfo.addListener(this);
            owner = player(name, origin);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power,
                    new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                    == StandPowerTransitions.Status.APPLIED, "Could not grant Scary Monsters");
            if (summon) {
                helper.assertTrue(ScaryMonstersAddon.SCARY_MONSTERS.get().summon(owner, power),
                        "Could not summon Scary Monsters");
                stand = ScaryMonstersService.activeStand(owner);
            }
        }

        private Vec3 at(double x, double y, double z) {
            return origin.add(x, y, z);
        }

        private OnlinePlayer player(String name, Vec3 position) {
            OnlinePlayer player = ScaryOwnerDeathGameTests.onlinePlayer(helper, name, position, GameType.SURVIVAL);
            players.add(player);
            player.setNoGravity(true);
            return player;
        }

        private <T extends Mob> T mob(EntityType<T> type, Vec3 position) {
            T mob = type.create(level);
            helper.assertTrue(mob != null, "Could not create " + type);
            mob.moveTo(position);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(mob), "Could not add " + type);
            spawned.add(mob);
            return mob;
        }

        private ScaryDinosaurEntity ownDinosaur(Vec3 position) {
            ScaryDinosaurEntity dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(level);
            helper.assertTrue(dinosaur != null, "Could not create a dinosaur");
            dinosaur.setOwnerUuid(owner.getUUID());
            dinosaur.moveTo(position);
            dinosaur.setNoAi(true);
            dinosaur.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(dinosaur), "Could not add the dinosaur");
            spawned.add(dinosaur);
            return dinosaur;
        }

        /** A creature of this type made into a dinosaur of this kind, with its AI on and kept in the air. */
        private ScaryDinosaurEntity converted(EntityType<? extends Mob> source, String kind, Vec3 position) {
            Mob mob = mob(source, position);
            ScaryMonstersService.convert(owner.getUUID(), mob, DinosaurKinds.get(false, DinosaurKinds.id(kind)));
            helper.assertTrue(mob.isRemoved(), "fixture: the " + kind + " was not made");
            ScaryDinosaurEntity made = ownDinosaurs().stream()
                    .filter(dinosaur -> mob.getUUID().equals(dinosaur.getSourceEntityNbt().getUUID("UUID")))
                    .findFirst().orElseThrow();
            made.setNoGravity(true);
            spawned.add(made);
            return made;
        }

        private Bystanders bystanders(String playerName) {
            List<LivingEntity> all = new ArrayList<>();
            all.add(mob(EntityType.COW, at(1.5D, 0.0D, 0.0D)));
            all.add(mob(EntityType.HUSK, at(-1.5D, 0.0D, 0.0D)));
            all.add(player(playerName, at(0.0D, 0.0D, 2.5D)));
            Map<LivingEntity, Float> health = new LinkedHashMap<>();
            Map<LivingEntity, Vec3> place = new LinkedHashMap<>();
            for (LivingEntity entity : all) {
                health.put(entity, entity.getHealth());
                place.put(entity, entity.position());
            }
            return new Bystanders(all, health, place);
        }

        private List<ScaryDinosaurEntity> ownDinosaurs() {
            return level.getEntitiesOfClass(ScaryDinosaurEntity.class, owner.getBoundingBox().inflate(16.0D),
                    dinosaur -> owner.getUUID().equals(dinosaur.getOwnerUuid()));
        }

        private void block(BlockPos pos, BlockState state) {
            blocks.putIfAbsent(pos.immutable(), level.getBlockState(pos));
            level.setBlock(pos, state, 3);
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
                level.setBlock(entry.getKey(), entry.getValue(), 3);
            }
            if (owner != null) {
                for (ScaryDinosaurEntity dinosaur : ownDinosaurs()) {
                    dinosaur.discard();
                }
            }
            for (Entity entity : spawned) {
                entity.discard();
            }
            for (OnlinePlayer player : players) {
                ScaryMonstersService.cleanupAll(player);
            }
            if (owner != null && power != null && power.isSummoned()) {
                ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(owner, power);
            }
            for (int index = players.size() - 1; index >= 0; index--) {
                players.get(index).close();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
    }
}
