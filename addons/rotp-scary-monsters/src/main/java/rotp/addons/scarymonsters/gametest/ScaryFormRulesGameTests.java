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
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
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
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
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
                                && !owner.hasEffect(ScaryMonstersAddon.DINOSAUR_FORM),
                        "A competing form was overwritten or blocked activation changed the Scary Monsters effects");
                ScaryMonstersService.disableDinosaurForm(owner, true);
                h.assertTrue(PlayerForms.clear(owner, foreign.source()),
                        "Dinosaur Form reversion cleared a different source's form");

                ScaryMonstersService.enableDinosaurForm(owner);
                var expected = new PlayerForms.Form(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE,
                        ScaryMonstersAddon.DINOSAUR.get(), false, false);
                h.assertTrue(PlayerForms.form(owner).filter(expected::equals).isPresent()
                                && owner.hasEffect(ScaryMonstersAddon.DINOSAUR_FORM)
                                && !ScaryMonstersAddon.state(owner).dragonForm() && owner.getVehicle() == null,
                        "Dinosaur Form did not replace Dragon Form with a temporary core appearance");
                h.assertTrue(standing.equals(owner.getDimensions(Pose.STANDING))
                                && crouching.equals(owner.getDimensions(Pose.CROUCHING))
                                && owner.getBbWidth() == width && owner.getBbHeight() == height
                                && owner.getEyeHeight() == eyeHeight,
                        "Dinosaur Form changed the player's body or eye height");

                ScaryMonstersService.disableDinosaurForm(owner, true);
                h.assertTrue(PlayerForms.form(owner).isEmpty() && !owner.hasEffect(ScaryMonstersAddon.DINOSAUR_FORM),
                        "Dinosaur Form reversion left its appearance or marker effect");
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
                var saved = new CompoundTag();
                saved.putBoolean("DinosaurForm", true);
                state.deserializeNBT(f.level.registryAccess(), saved);
                owner.addEffect(new MobEffectInstance(ScaryMonstersAddon.DINOSAUR_FORM, 180, 0));
                h.assertTrue(PlayerForms.form(owner).isEmpty(), "fixture: legacy save already has a core form");

                ScaryMonstersEvents.onLogin(new PlayerEvent.PlayerLoggedInEvent(owner));
                var expected = new PlayerForms.Form(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE,
                        ScaryMonstersAddon.DINOSAUR.get(), false, false);
                var effect = owner.getEffect(ScaryMonstersAddon.DINOSAUR_FORM);
                h.assertTrue(PlayerForms.form(owner).filter(expected::equals).isPresent()
                                && effect != null && effect.getDuration() == 180 && owner.getVehicle() == null,
                        "Logging in from a legacy save did not restore only the expected appearance");

                ScaryMonstersService.disableDinosaurForm(owner, true);
                var foreign = new PlayerForms.Form(ScaryMonstersAddon.id("fixture_foreign_form"),
                        EntityType.COW, false, false);
                h.assertTrue(PlayerForms.set(owner, foreign), "fixture: could not install a form from another source");
                state.deserializeNBT(f.level.registryAccess(), saved);
                owner.addEffect(new MobEffectInstance(ScaryMonstersAddon.DINOSAUR_FORM, 180, 0));
                ScaryMonstersEvents.onLogin(new PlayerEvent.PlayerLoggedInEvent(owner));
                h.assertTrue(PlayerForms.form(owner).filter(foreign::equals).isPresent()
                                && !state.dinosaurForm() && !owner.hasEffect(ScaryMonstersAddon.DINOSAUR_FORM),
                        "A stale legacy form changed another source's appearance or left Scary Monsters effects");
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
