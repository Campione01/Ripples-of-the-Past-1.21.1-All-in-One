package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.attack.AttackBorn;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.impl.stands.magiciansred.MRFireballEntity;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.powersystem.standpower.entity.StandUserGuard;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryProjectileInputGameTests {
    private static final int TIMEOUT = 100 + GameTestChunkTickets.WAIT_TICKS;
    private static final int LANE_TIMEOUT = 140 + GameTestChunkTickets.WAIT_TICKS;
    // a full draw (20 ticks) and the nock: the pace of a played volley
    private static final int VOLLEY = 5, VOLLEY_PACE = 24;
    private static final double RAPTOR_AHEAD = 1.3D, RAPTOR_ASIDE = 2.0D, RAPTOR_BEFORE_WALL = 2.3D;
    // ScaryMonstersService.DYNAMIC_VISION_COUNTER_STAMINA
    private static final float COUNTER_STAMINA = 50.0F, SHORT_STAMINA = 30.0F;
    private static final int VOLLEY_TIMEOUT = 65 + (VOLLEY + 1) * VOLLEY_PACE + 40 + GameTestChunkTickets.WAIT_TICKS;
    private static final short GUARD_KEY = 91;
    // r773f5 L3: the slot keys as played (form, vision, Dinosaurify); a shot every 1.2 to 1.8 seconds
    private static final short[] PLAYED_KEYS = {92, 93, 94};
    private static final int PLAYED_DRAW = 24, PLAYED_PACE = 36;
    // r773f6 L4: a shot every 22 ticks; the raptor on its owner, newborn, running back or idle, and where
    private static final int PACED = 22;
    private static final int PACED_TIMEOUT = 65 + 176 + (VOLLEY - 1) * PACED + 12 + 40 + GameTestChunkTickets.WAIT_TICKS;
    private static final String[] ON_HIM_STATES = {"newborn", "running back", "idle"};
    private static final double[][] ON_HIM_AT = {{0.0D, 0.0D}, {0.0D, 0.3D}, {0.0D, -0.3D}, {0.3D, 0.0D}};
    private static final int ON_HIM_TIMEOUT = 65 + 12 * 10 + 40 + GameTestChunkTickets.WAIT_TICKS;
    private static final int CROWD_TIMEOUT = 65 + VOLLEY * (PACED + 2) + 40 + GameTestChunkTickets.WAIT_TICKS;
    private static final int PLAYED_TIMEOUT = 65 + 176 + (VOLLEY - 1) * PLAYED_PACE + 12 + 40
            + GameTestChunkTickets.WAIT_TICKS;

    private ScaryProjectileInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_p2_projectile_tools", timeoutTicks = TIMEOUT)
    public static void markedBowAndTridentBoostLandedProjectileDamage(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "ProjTools");
            var shots = new Shots(f);
            ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(f.owner, f.power);
            ItemStack markedBow = shots.mark(new ItemStack(Items.BOW));
            ItemStack markedTrident = shots.mark(new ItemStack(Items.TRIDENT));
            f.owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 2));

            Shot plainBow = shots.release(new ItemStack(Items.BOW), Arrow.class, 4, 0, 3.0F);
            Shot boostedBow = shots.release(markedBow, Arrow.class, -4, 0, 3.75F);
            Shot plainTrident = shots.release(new ItemStack(Items.TRIDENT), ThrownTrident.class, 0, 4, 8.0F);
            Shot boostedTrident = shots.release(markedTrident, ThrownTrident.class, 0, -4, 10.0F);
            List<Shot> launched = List.of(plainBow, boostedBow, plainTrident, boostedTrident);

            h.runAfterDelay(8, () -> {
                for (Shot shot : launched) {
                    var source = shot.target().getLastDamageSource();
                    h.assertTrue(shot.projectile().tickCount >= 2 && source != null
                                    && source.getDirectEntity() == shot.projectile() && source.getEntity() == f.owner,
                            shot.label() + " did not fly to and damage its own target");
                }
                List<String> incorrect = launched.stream()
                        .filter(shot -> shot.damage() != shot.expectedDamage())
                        .map(shot -> shot.label() + " dealt " + shot.damage() + ", expected " + shot.expectedDamage())
                        .toList();
                h.assertTrue(incorrect.isEmpty(), "Wrong landed projectile damage " + incorrect);
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_projectile_guard", timeoutTicks = TIMEOUT)
    public static void dinosaurFormGuardTakesFrontalArrowBeforeRangedCounter(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "ProjGuard");
            var shots = new Shots(f);
            h.startSequence().thenIdle(65).thenExecute(() -> {
                f.power.setStamina(f.power.getMaxStamina());
                f.arm();
                ScaryMonstersService.enableDinosaurForm(f.owner);
                ScaryMonstersService.enableDynamicVision(f.owner);
                h.assertTrue(ScaryMonstersAddon.state(f.owner).dinosaurForm(), "Dinosaur Form did not activate");
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                holdGuard(f);

                var frontShooter = f.mob(EntityType.HUSK, f.at(0, 0, 6));
                var rearShooter = f.mob(EntityType.HUSK, f.at(0, 0, -6));
                float health = f.owner.getHealth();
                Arrow front = shots.fireAtOwner(frontShooter);
                h.runAfterDelay(5, () -> {
                    ObservedImpact hit = shots.assertOwnerImpact(front, true);
                    h.assertTrue(f.dinosaurs().isEmpty() && !hit.event().isCanceled()
                                    && f.owner.getHealth() == health,
                            "The frontal arrow did not yield to the held guard before ranged conversion");
                    front.discard();
                });
                h.runAfterDelay(6, () -> shots.fireAtOwner(rearShooter));
                h.runAfterDelay(11, () -> {
                    Arrow rear = (Arrow) shots.projectiles.getLast();
                    ObservedImpact hit = shots.assertOwnerImpact(rear, false);
                    var dinosaurs = f.dinosaurs();
                    h.assertTrue(hit.event().isCanceled() && rear.isRemoved() && f.owner.getHealth() == health
                                    && dinosaurs.size() == 1,
                            "The rear arrow did not convert before dealing damage");
                    var dinosaur = dinosaurs.getFirst();
                    h.assertTrue(dinosaur.isAttackBorn() && dinosaur.getKind().id().equals(ScaryMonstersAddon.id("dart_raptor"))
                                    && dinosaur.getTarget() == rearShooter
                                    && dinosaur.position().distanceTo(hit.event().getRayTraceResult().getLocation()) < 0.5D,
                            "The converted arrow did not become the owner's dart raptor at its actual impact");
                    h.succeed();
                });
            });
        });
    }

    // R773 f4 SRI-8-M, as played: a player's full bow draw from 6 blocks, Scary Monsters idle where 1.16 kept it (on
    // its user, invisible, in a box a little larger than the user's), so the shot meets the Stand before the user.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane", timeoutTicks = LANE_TIMEOUT)
    public static void arrowThatMeetsTheIdleStandIsCounteredFromFrontAndBehind(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneIdle");
            var shots = new Shots(f);
            var front = f.player("LaneFront", f.at(0, 0, 6));
            var rear = f.player("LaneRear", f.at(0, 0, -6));
            float[] health = new float[1];
            AbstractArrow[] arrows = new AbstractArrow[2];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                h.assertTrue(f.stand.isFollowingUser() && !f.stand.isStandBlocking()
                                && f.stand.position().distanceTo(f.owner.position()) < 1.0E-3D,
                        "Scary Monsters is not idle on its user");
                health[0] = f.owner.getHealth();
                arrows[0] = shots.loose(front);
            }).thenIdle(8).thenExecute(() -> {
                assertCountered(f, shots, arrows[0], front, health[0], f.stand, "frontal");
                f.dinosaurs().forEach(Entity::discard);
                arrows[1] = shots.loose(rear);
            }).thenIdle(8).thenExecute(() -> {
                assertCountered(f, shots, arrows[1], rear, health[0], f.stand, "rear");
                h.succeed();
            });
        });
    }

    /*
     * r773f5 SRI-8-M c: a played volley, five full-draw arrows from 6 in front at a bow's pace, the guard not held. A
     * counter's raptor stands where it was born, in front, and the next shot meets it before the Stand: each is countered
     * all the same while the counter's stamina lasts. Past it a shot is the core's: it hits the raptor, nothing is born.
     */
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_volley", timeoutTicks = VOLLEY_TIMEOUT)
    public static void armedVolleyIsCounteredArrowByArrowUntilTheStaminaRunsOut(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneVolley");
            var shots = new Shots(f);
            var front = f.player("VolleyShooter", f.at(0, 0, 6));
            // ground under the lane, as played: the dart raptors run on it, in the line of fire
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 9; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            float[] health = new float[1];
            AbstractArrow[] arrows = new AbstractArrow[VOLLEY + 1];
            List<String> seen = new ArrayList<>();
            String[] pastStamina = new String[1];
            var sequence = h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                // the played window (100 ticks and 40 a resolve level) lasts the volley; the test's owner has no resolve
                CompoundTag window = f.owner.getPersistentData().getCompound("ScaryMonstersDinosaurify");
                window.putLong("ClosesAt", f.level.getServer().overworld().getGameTime() + VOLLEY_TIMEOUT);
                f.owner.getPersistentData().put("ScaryMonstersDinosaurify", window);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, front.getEyePosition());
                health[0] = f.owner.getHealth();
            });
            for (int i = 0; i <= VOLLEY; i++) {
                int shot = i;
                sequence = sequence.thenExecute(() -> {
                    if (shot == VOLLEY) {
                        // short of the counter's 50, still above the vision's 5 a tick (below it the vision ends)
                        f.power.setStamina(SHORT_STAMINA);
                        // at its impact: short of the counter's 50 stamina, every other condition of the counter holds
                        shots.listen(EventPriority.HIGHEST, ProjectileImpactEvent.class, event -> {
                            if (event.getProjectile() != arrows[VOLLEY] || pastStamina[0] != null) return;
                            boolean vision = ScaryMonstersAddon.state(f.owner).dynamicVision();
                            boolean armed = armedWindowOpen(f);
                            boolean out = ScaryMonstersService.activeStand(f.owner) == f.stand && !f.stand.isStandBlocking();
                            pastStamina[0] = (f.power.getStamina() < COUNTER_STAMINA && vision && armed && out ? "" : "NOT ")
                                    + "short of stamina only: stamina " + f.power.getStamina() + ", vision " + vision
                                    + ", armed " + armed + ", Stand out unguarded " + out;
                        });
                    }
                    f.owner.invulnerableTime = 0;
                    // as played: the last counter's raptor still stands where it was born, in the line of this shot
                    for (var raptor : f.dinosaurs()) {
                        raptor.setNoAi(true);
                        raptor.moveTo(f.owner.getX(), f.owner.getY(), f.owner.getZ() + RAPTOR_AHEAD, 180.0F, 0.0F);
                    }
                    arrows[shot] = shots.loose(front);
                }).thenIdle(VOLLEY_PACE).thenExecute(() -> {
                    var arrow = arrows[shot];
                    ObservedImpact hit = shots.firstImpact(arrow);
                    Entity met = hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null;
                    seen.add("#" + (shot + 1) + " met " + (met == null ? null : met.getType().getDescriptionId())
                            + " canceled " + hit.event().isCanceled() + " removed " + arrow.isRemoved()
                            + String.format(" at %+.2f", arrow.getZ() - f.owner.getZ())
                            + String.format(" Stand %+.2f", f.stand.getZ() - f.owner.getZ())
                            + " away " + StandMeleeReach.isAwayToStrike(f.stand) + " born " + shots.born()
                            + " stamina " + f.power.getStamina() + " health " + f.owner.getHealth());
                    boolean countered = hit.event().isCanceled() && arrow.isRemoved();
                    if (shot == VOLLEY) seen.add(String.valueOf(pastStamina[0]));
                    boolean expected = shot < VOLLEY
                            ? countered && shots.born() == shot + 1 && (shot == 0 || met instanceof ScaryDinosaurEntity)
                            : !hit.event().isCanceled() && met instanceof ScaryDinosaurEntity && shots.born() == VOLLEY
                                    && pastStamina[0] != null && pastStamina[0].startsWith("short");
                    h.assertTrue(expected && f.owner.getHealth() == health[0],
                            (shot < VOLLEY ? "Volley arrow " + (shot + 1) + " was not countered: "
                                    : "The arrow past the counter's stamina was not left to the core (it meets the raptor): ")
                                    + seen);
                });
            }
            sequence.thenExecute(h::succeed);
        });
    }

    /*
     * Review of round 7: a counter's raptor beside its owner, shot from the side for itself, is no shield of his. The
     * arrow would miss him and his Stand; it hits the raptor as ever, nothing is countered, no stamina goes, none is born.
     */
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_aside", timeoutTicks = LANE_TIMEOUT)
    public static void arrowAtTheOwnersRaptorBesideHimIsNotCountered(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneAside");
            var shots = new Shots(f);
            var shooter = f.player("AsideShooter", f.at(RAPTOR_ASIDE, 0, 6));
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 9; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            ScaryDinosaurEntity[] raptor = new ScaryDinosaurEntity[1];
            float[] before = new float[3];
            AbstractArrow[] arrow = new AbstractArrow[1];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                Vec3 aside = f.owner.position().add(RAPTOR_ASIDE, 0, RAPTOR_AHEAD);
                shots.allowPvp();
                h.assertTrue(AttackBorn.spawn(f.owner, shooter, aside, "dart_raptor", "", 2.0F, PotionContents.EMPTY)
                        && f.dinosaurs().size() == 1, "Could not bear the owner's raptor");
                raptor[0] = f.dinosaurs().getFirst();
                raptor[0].setNoAi(true);
                raptor[0].moveTo(aside.x, aside.y, aside.z, 180.0F, 0.0F);
            }).thenIdle(2).thenExecute(() -> {
                h.assertTrue(raptor[0].isAttackBorn() && raptor[0].distanceTo(f.owner) <= StandMeleeReach.AWAY_DISTANCE
                                && ScaryMonstersService.rangedCounterReady(f.owner, shooter),
                        "The raptor is not the owner's, at his side, with his counter ready");
                before[0] = f.power.getStamina();
                before[1] = raptor[0].getHealth();
                before[2] = f.owner.getHealth();
                arrow[0] = shots.loose(shooter, raptor[0].getBoundingBox().getCenter());
            }).thenIdle(8).thenExecute(() -> {
                ObservedImpact hit = shots.firstImpact(arrow[0]);
                Entity met = hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null;
                h.assertTrue(met == raptor[0] && !hit.event().isCanceled() && shots.born() == 0
                                && f.power.getStamina() == before[0] && f.owner.getHealth() == before[2]
                                && (!raptor[0].isAlive() || raptor[0].getHealth() < before[1]),
                        "The arrow at the raptor beside its owner was not left to hit it: met " + met + ", canceled "
                                + hit.event().isCanceled() + ", born " + shots.born() + ", stamina " + before[0] + " -> "
                                + f.power.getStamina() + ", raptor " + before[1] + " -> " + raptor[0].getHealth()
                                + ", owner " + before[2] + " -> " + f.owner.getHealth());
                h.succeed();
            });
        });
    }

    /*
     * Review of round 8: the owner stands behind a wall a block thick, his raptor before it, within 3 of him. An arrow
     * at the raptor would have met the wall past it, as the shot's own block rule has it: it is the raptor's, not his.
     */
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_walled", timeoutTicks = LANE_TIMEOUT)
    public static void arrowAtTheOwnersRaptorBeforeHisWallIsNotCountered(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneWalled");
            var shots = new Shots(f);
            var shooter = f.player("WalledShooter", f.at(0, 0, 6));
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 9; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            for (int x = -2; x <= 2; x++) for (int y = 4; y <= 6; y++) h.setBlock(new BlockPos(x, y, 1), Blocks.STONE);
            ScaryDinosaurEntity[] raptor = new ScaryDinosaurEntity[1];
            float[] before = new float[3];
            AbstractArrow[] arrow = new AbstractArrow[1];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                Vec3 beforeWall = f.owner.position().add(0, 0, RAPTOR_BEFORE_WALL);
                shots.allowPvp();
                h.assertTrue(AttackBorn.spawn(f.owner, shooter, beforeWall, "dart_raptor", "", 2.0F, PotionContents.EMPTY)
                        && f.dinosaurs().size() == 1, "Could not bear the owner's raptor");
                raptor[0] = f.dinosaurs().getFirst();
                raptor[0].setNoAi(true);
                raptor[0].moveTo(beforeWall.x, beforeWall.y, beforeWall.z, 180.0F, 0.0F);
            }).thenIdle(2).thenExecute(() -> {
                Vec3 aim = raptor[0].getBoundingBox().getCenter();
                Vec3 eye = shooter.getEyePosition();
                Vec3 past = eye.add(aim.subtract(eye).normalize().scale(eye.distanceTo(f.owner.position()) + 2.0D));
                h.assertTrue(raptor[0].distanceTo(f.owner) <= StandMeleeReach.AWAY_DISTANCE
                                && ScaryMonstersService.rangedCounterReady(f.owner, shooter)
                                && f.owner.getBoundingBox().inflate(0.3D).clip(eye, past).isPresent()
                                && !f.level.getBlockState(BlockPos.containing(f.owner.position().add(0, 0.5D, 1.0D))).isAir(),
                        "The raptor is not the owner's within 3 before his wall, the line on through it not at him");
                before[0] = f.power.getStamina();
                before[1] = raptor[0].getHealth();
                before[2] = f.owner.getHealth();
                arrow[0] = shots.loose(shooter, aim);
            }).thenIdle(8).thenExecute(() -> {
                ObservedImpact hit = shots.firstImpact(arrow[0]);
                Entity met = hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null;
                h.assertTrue(met == raptor[0] && !hit.event().isCanceled() && shots.born() == 0
                                && f.power.getStamina() == before[0] && f.owner.getHealth() == before[2]
                                && (!raptor[0].isAlive() || raptor[0].getHealth() < before[1]),
                        "The arrow at the raptor before its owner's wall was not left to hit it: met " + met
                                + ", canceled " + hit.event().isCanceled() + ", born " + shots.born() + ", stamina "
                                + before[0] + " -> " + f.power.getStamina() + ", raptor " + before[1] + " -> "
                                + raptor[0].getHealth() + ", owner " + before[2] + " -> " + f.owner.getHealth());
                h.succeed();
            });
        });
    }

    private static boolean armedWindowOpen(Fixture f) {
        CompoundTag window = f.owner.getPersistentData().getCompound("ScaryMonstersDinosaurify");
        return window.contains("ClosesAt") && f.level.getServer().overworld().getGameTime() < window.getLong("ClosesAt");
    }

    /*
     * r773f5 L3 SRI-8-M c, from the keys as played: the form held, Dynamic Vision clicked, Dinosaurify held 92 ticks and
     * let go, then five full-draw arrows from 6.5 in front at a played pace. Both players tick as online ones do and the
     * counters' raptors run and bite as they will; a raptor on its way to the shooter, past 3 blocks out, takes a shot
     * meant for its owner (L3: 5.4 out). Every arrow in the window is countered.
     */
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_played", timeoutTicks = PLAYED_TIMEOUT)
    public static void playedVolleyFromTheKeysIsCounteredArrowByArrow(GameTestHelper helper) {
        playedVolley(helper, "LanePlayed", 6.5D, 0.0D, 0);
    }

    /*
     * r773f6 L4 SRI-8-M c: the same from 6 in front at a shot every 22 ticks, the last counter's raptor still on its
     * owner when the next shot comes. No arrow in the window goes through him: each is countered. Three stances.
     */
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_paced", timeoutTicks = PACED_TIMEOUT)
    public static void pacedVolleyIsCounteredWithNoArrowThroughItsOwner(GameTestHelper helper) {
        playedVolley(helper, "LanePaced", 6.0D, 0.0D, PACED);
    }

    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_paced_left", timeoutTicks = PACED_TIMEOUT)
    public static void pacedVolleyFromHisLeftIsCounteredWithNoArrowThroughItsOwner(GameTestHelper helper) {
        playedVolley(helper, "LaneLeft", 6.0D, 0.3D, PACED);
    }

    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_paced_right", timeoutTicks = PACED_TIMEOUT)
    public static void pacedVolleyFromHisRightIsCounteredWithNoArrowThroughItsOwner(GameTestHelper helper) {
        playedVolley(helper, "LaneRight", 6.0D, -0.3D, PACED);
    }

    /** pace 0: the shooter looses as the last raptor runs past 3 blocks out (L3); else every {@code pace} ticks. */
    private static void playedVolley(GameTestHelper helper, String name, double ahead, double aside, int pace) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, name);
            var shots = new Shots(f);
            Vec3 stance = f.at(aside, 0, ahead);
            var front = f.player(name + "Shooter", stance);
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 10; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            f.power.setResolveLevel(4);
            f.power.setStamina(f.power.getMaxStamina());
            f.stand.summonLockTicks = 0;
            h.onEachTick(() -> {
                f.owner.doTick();
                front.doTick();
            });
            AbstractArrow[] arrows = new AbstractArrow[VOLLEY];
            String[] atImpact = new String[VOLLEY];
            int[] farRaptor = {0};
            shots.listen(EventPriority.HIGHEST, ProjectileImpactEvent.class, event -> {
                for (int i = 0; i < VOLLEY; i++) {
                    if (event.getProjectile() != arrows[i]) continue;
                    Entity met = event.getRayTraceResult() instanceof EntityHitResult hit ? hit.getEntity() : null;
                    if (atImpact[i] == null && met instanceof ScaryDinosaurEntity raptor
                            && raptor.distanceTo(f.owner) > StandMeleeReach.AWAY_DISTANCE) {
                        farRaptor[0]++;
                    }
                    var stand = ScaryMonstersService.activeStand(f.owner);
                    String seen = "met " + (met == null ? "nothing" : met.getType().toShortString()
                            + (met instanceof ScaryDinosaurEntity born ? " " + born.getKind().id().getPath()
                                    + " at " + offset(f, born) + (born.getCrumbleTick() >= 0 ? " crumbling" : "")
                                    + (born.getTarget() == null ? " untargeted" : "") : ""))
                            + " from " + offset(f, event.getProjectile())
                            + ", vision " + ScaryMonstersAddon.state(f.owner).dynamicVision()
                            + ", armed " + armedWindowOpen(f) + ", stamina " + f.power.getStamina()
                            + ", Stand " + (stand == null ? "none" : String.format("%.2f", stand.position()
                                    .distanceTo(f.owner.position())) + " off, following " + stand.isFollowingUser()
                                    + ", away " + StandMeleeReach.isAwayToStrike(stand) + ", action "
                                    + LivingComponentAction.getComponent(stand).getAction());
                    atImpact[i] = atImpact[i] == null ? seen : atImpact[i] + " / then " + seen;
                }
            });
            List<String> missed = new ArrayList<>();
            int formAt = 65, visionAt = formAt + 60, holdAt = visionAt + 20, letGo = holdAt + 92;
            h.runAfterDelay(formAt, () -> {
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, front.getEyePosition());
                press(f, PLAYED_KEYS[0], "dinosaur_form", InputEventType.PRESS_HOLD);
            });
            h.runAfterDelay(formAt + 30, () -> ScaryInfectionInputGameTests.send(f,
                    ClAbilityInputPacket.releaseHold(PLAYED_KEYS[0], 1)));
            h.runAfterDelay(visionAt, () -> {
                h.assertTrue(ScaryMonstersAddon.state(f.owner).dinosaurForm(), "The held key did not take the full form");
                press(f, PLAYED_KEYS[1], "dynamic_vision", InputEventType.PRESS_CLICK);
            });
            h.runAfterDelay(holdAt, () -> {
                h.assertTrue(ScaryMonstersAddon.state(f.owner).dynamicVision(), "The clicked key did not open Dynamic Vision");
                press(f, PLAYED_KEYS[2], "dinosaurify", InputEventType.PRESS_HOLD);
            });
            h.runAfterDelay(letGo, () -> {
                ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.releaseHold(PLAYED_KEYS[2], 1));
                h.assertTrue(armedWindowOpen(f), "The held Dinosaurify did not open its window");
            });
            // he stands still as played (a test player never spends a bite's knockback, which a shot adds)
            int[] clock = {0, -1, 0};
            h.onEachTick(() -> {
                // Keep both ends of the 6.5-block lane fixed through the windup and chase. The raptor
                // check uses the owner's live X, but the shooter returns to a world-space stance.
                if (pace == 0) {
                    f.owner.setDeltaMovement(Vec3.ZERO);
                    f.owner.moveTo(f.origin);
                    front.setDeltaMovement(Vec3.ZERO);
                    front.moveTo(stance);
                }
                int now = ++clock[0], next = clock[2];
                if (next >= VOLLEY || now < letGo + 4) return;
                int since = now - clock[1];
                if (pace > 0) {
                    if (next > 0 && since < pace) return;
                } else {
                    boolean raptorOut = f.dinosaurs().stream().anyMatch(raptor -> raptor.isAttackBorn() && raptor.isAlive()
                            && raptor.getCrumbleTick() < 0 && Math.abs(raptor.getX() - f.owner.getX()) < 0.5D
                            && raptor.distanceTo(f.owner) > StandMeleeReach.AWAY_DISTANCE + 0.5D
                            && raptor.distanceTo(front) > 1.5D);
                    if (next > 0 && since < PLAYED_DRAW || next > 0 && since < PLAYED_PACE && !raptorOut) return;
                }
                front.setHealth(front.getMaxHealth());
                front.setDeltaMovement(Vec3.ZERO);
                front.moveTo(stance);
                arrows[next] = shots.loose(front);
                clock[1] = now;
                clock[2] = next + 1;
                h.runAfterDelay(12, () -> {
                    var arrow = arrows[next];
                    boolean countered = shots.impacts.stream().anyMatch(hit -> hit.event().getProjectile() == arrow
                            && hit.event().isCanceled()) && arrow.isRemoved();
                    boolean through = !arrow.isRemoved() && arrow.getZ() < f.owner.getZ() - 0.5D;
                    String line = "arrow " + (next + 1) + (countered ? " countered" : " NOT countered")
                            + (through ? " (THROUGH its owner)" : "") + ": " + atImpact[next] + ", lies "
                            + (arrow.isRemoved() ? "removed" : offset(f, arrow));
                    LogUtils.getLogger().info("R773_SCARY_PLAYED_VOLLEY {} {}", name, line);
                    if (!countered) missed.add(line);
                    if (next < VOLLEY - 1) return;
                    h.assertTrue(missed.isEmpty(), "Arrows of the played volley were not countered: " + missed);
                    h.assertTrue(pace > 0 || farRaptor[0] > 0, "No arrow of the volley met a counter's raptor more than "
                            + StandMeleeReach.AWAY_DISTANCE + " out, on its way to the shooter");
                    h.succeed();
                });
            });
        });
    }

    private static String offset(Fixture f, Entity entity) {
        Vec3 off = entity.position().subtract(f.owner.position());
        return String.format("(%.2f, %.2f, %.2f)", off.x, off.y, off.z);
    }

    /*
     * r773f6 L4 SRI-8-M c: the last counter's raptor stands on its owner (z 0.4 played) when the next arrow comes. Born
     * that moment, running at the shooter or back at him, or idle; on him, 0.3 in front, behind or aside. The arrow at
     * him is countered and none goes through him.
     */
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_on_him", timeoutTicks = ON_HIM_TIMEOUT)
    public static void arrowAtAnOwnerWithHisRaptorOnHimIsCounteredNotLetThrough(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneOnHim");
            var shots = new Shots(f);
            var front = f.player("OnHimShooter", f.at(0, 0, 6));
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 9; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            h.onEachTick(() -> {
                f.owner.doTick();
                front.doTick();
            });
            List<String> missed = new ArrayList<>();
            var sequence = h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                CompoundTag window = f.owner.getPersistentData().getCompound("ScaryMonstersDinosaurify");
                window.putLong("ClosesAt", f.level.getServer().overworld().getGameTime() + ON_HIM_TIMEOUT);
                f.owner.getPersistentData().put("ScaryMonstersDinosaurify", window);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, front.getEyePosition());
                shots.allowPvp();
            });
            for (String state : ON_HIM_STATES) {
                for (double[] at : ON_HIM_AT) {
                    String label = state + " at (" + at[0] + ", " + at[1] + ")";
                    AbstractArrow[] arrow = new AbstractArrow[1];
                    int[] born = new int[1];
                    sequence = sequence.thenExecute(() -> {
                        f.dinosaurs().forEach(Entity::discard);
                        f.power.setStamina(f.power.getMaxStamina());
                        f.owner.invulnerableTime = 0;
                        front.setDeltaMovement(Vec3.ZERO);
                        front.moveTo(f.at(0, 0, 6));
                        Vec3 place = f.owner.position().add(at[0], 0.0D, at[1]);
                        h.assertTrue(AttackBorn.spawn(f.owner, front, place, "dart_raptor", "", 4.0F, PotionContents.EMPTY),
                                "Could not bear a counter's raptor " + label);
                        var raptor = f.dinosaurs().getFirst();
                        switch (state) {
                            case "running back" -> {
                                raptor.setTarget(null);
                                raptor.getNavigation().moveTo(f.owner, 1.15D);
                            }
                            case "idle" -> {
                                raptor.setTarget(null);
                                raptor.getNavigation().stop();
                                raptor.setNoAi(true);
                            }
                            default -> {}
                        }
                        if (!state.equals("newborn")) {
                            raptor.moveTo(place.x, place.y, place.z, 180.0F, 0.0F);
                        }
                        born[0] = shots.born();
                        arrow[0] = shots.loose(front);
                    }).thenIdle(8).thenExecute(() -> {
                        var shot = arrow[0];
                        var hits = shots.impacts.stream().filter(hit -> hit.event().getProjectile() == shot).toList();
                        boolean countered = hits.stream().anyMatch(hit -> hit.event().isCanceled()) && shot.isRemoved()
                                && shots.born() > born[0];
                        boolean through = !shot.isRemoved() && shot.getZ() < f.owner.getZ() - 0.5D;
                        String line = label + (countered ? " countered" : " NOT countered")
                                + (through ? " (THROUGH its owner)" : "") + ": met " + hits.stream().map(hit ->
                                        (hit.event().getRayTraceResult() instanceof EntityHitResult e
                                                ? e.getEntity().getType().toShortString() + " " + offset(f, e.getEntity())
                                                : "block") + (hit.event().isCanceled() ? " canceled" : "")).toList()
                                + ", lies " + (shot.isRemoved() ? "removed" : offset(f, shot));
                        LogUtils.getLogger().info("R773_SCARY_ON_HIM {}", line);
                        if (!countered || through) missed.add(line);
                    });
                }
            }
            sequence.thenExecute(() -> {
                h.assertTrue(missed.isEmpty(), "Arrows at an owner with his raptor on him were not countered: " + missed);
                h.succeed();
            });
        });
    }

    /*
     * r773f6 L4 SRI-8-M c: the owner's counters' raptors stay with him (idle here) until they fill the cap of 8, and a
     * volley at a shot every 22 ticks goes on. Every arrow is countered and none goes through him: at the cap the oldest
     * raptor crumbles for the newest, so no more than 8 stand.
     */
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_crowd", timeoutTicks = CROWD_TIMEOUT)
    public static void volleyAtAnOwnerWithHisRaptorsAtTheCapIsCounteredNotLetThrough(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneCrowd");
            var shots = new Shots(f);
            var front = f.player("CrowdShooter", f.at(0, 0, 6));
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 9; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            h.onEachTick(() -> {
                f.owner.doTick();
                front.doTick();
                for (var raptor : f.dinosaurs()) if (!raptor.isNoAi()) raptor.setNoAi(true);
            });
            Vec3 home = f.at(0, 0, 0);
            List<UUID> first = new ArrayList<>();
            List<String> missed = new ArrayList<>();
            var sequence = h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                CompoundTag window = f.owner.getPersistentData().getCompound("ScaryMonstersDinosaurify");
                window.putLong("ClosesAt", f.level.getServer().overworld().getGameTime() + CROWD_TIMEOUT);
                f.owner.getPersistentData().put("ScaryMonstersDinosaurify", window);
                shots.allowPvp();
                for (double[] at : ON_HIM_AT) {
                    Vec3 place = f.owner.position().add(at[0], 0.0D, at[1]);
                    h.assertTrue(AttackBorn.spawn(f.owner, front, place, "dart_raptor", "", 4.0F, PotionContents.EMPTY),
                            "Could not bear a counter's raptor on its owner");
                }
                f.dinosaurs().forEach(raptor -> first.add(raptor.getUUID()));
            });
            for (int i = 0; i < VOLLEY; i++) {
                int shot = i;
                AbstractArrow[] arrow = new AbstractArrow[1];
                int[] born = new int[1];
                sequence = sequence.thenExecute(() -> {
                    f.power.setStamina(f.power.getMaxStamina());
                    f.owner.setDeltaMovement(Vec3.ZERO);
                    f.owner.moveTo(home.x, home.y, home.z, 0.0F, 0.0F);
                    front.setDeltaMovement(Vec3.ZERO);
                    front.moveTo(home.x, home.y, home.z + 6.0D, 180.0F, 0.0F);
                    f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, front.getEyePosition());
                    born[0] = shots.born();
                    arrow[0] = shots.loose(front);
                }).thenIdle(PACED).thenExecute(() -> {
                    var shotArrow = arrow[0];
                    var hits = shots.impacts.stream().filter(hit -> hit.event().getProjectile() == shotArrow).toList();
                    boolean countered = hits.stream().anyMatch(hit -> hit.event().isCanceled()) && shotArrow.isRemoved()
                            && shots.born() > born[0];
                    boolean through = !shotArrow.isRemoved() && shotArrow.getZ() < f.owner.getZ() - 0.5D;
                    var standing = f.dinosaurs().stream().filter(raptor -> raptor.getCrumbleTick() < 0).toList();
                    long retired = first.stream().filter(id -> standing.stream().noneMatch(r -> r.getUUID().equals(id))).count();
                    long newerRetired = f.dinosaurs().stream()
                            .filter(raptor -> raptor.getCrumbleTick() >= 0 && !first.contains(raptor.getUUID())).count();
                    String line = "arrow " + (shot + 1) + (countered ? " countered" : " NOT countered")
                            + (through ? " (THROUGH its owner)" : "") + ", " + standing.size() + " raptors standing, "
                            + retired + " of the first 4 crumbled, " + newerRetired + " newer crumbled: met "
                            + hits.stream().map(hit -> (hit.event().getRayTraceResult() instanceof EntityHitResult e
                                    ? e.getEntity().getType().toShortString() + " " + offset(f, e.getEntity()) : "block")
                                    + (hit.event().isCanceled() ? " canceled" : "")).toList()
                            + ", lies " + (shotArrow.isRemoved() ? "removed" : offset(f, shotArrow));
                    LogUtils.getLogger().info("R773_SCARY_CROWD {}", line);
                    boolean capKept = standing.size() <= 8 && newerRetired == 0 && retired == Math.max(0, shot - 3);
                    if (!countered || through || !capKept) missed.add(line);
                });
            }
            sequence.thenExecute(() -> {
                f.dinosaurs().forEach(Entity::discard);
                h.assertTrue(missed.isEmpty(), "Arrows at an owner with his raptors at the cap were not countered: " + missed);
                h.succeed();
            });
        });
    }

    private static void press(Fixture f, short key, String ability, InputEventType type) {
        var held = f.power.getAbility(ability);
        f.helper.assertTrue(held != null && held.checkConditions(f.power).isPositive(), ability + " was unavailable");
        ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.keyPress(key, 1, f.owner, held, type, 0));
    }

    // 1.16 kept: without the armed window a shot that meets the idle Stand glances off it, and its user is untouched.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_unarmed", timeoutTicks = LANE_TIMEOUT)
    public static void unarmedArrowStillGlancesOffTheIdleStand(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneUnarmed");
            var shots = new Shots(f);
            var front = f.player("UnarmedFront", f.at(0, 0, 6));
            float[] health = new float[1];
            AbstractArrow[] arrow = new AbstractArrow[1];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                f.power.setStamina(f.power.getMaxStamina());
                ScaryMonstersService.enableDinosaurForm(f.owner);
                ScaryMonstersService.enableDynamicVision(f.owner);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                health[0] = f.owner.getHealth();
                arrow[0] = shots.loose(front);
            }).thenIdle(8).thenExecute(() -> {
                assertGlancedOff(f, shots, arrow[0], health[0], "unarmed");
                h.succeed();
            });
        });
    }

    // Review ae4a5f6a: a Stand off its user (away to strike, or under its user's control) is no shield of his; a shot that
    // meets it is the Stand's, which only a Stand's damage hurts, so it glances off and nothing is countered.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_away", timeoutTicks = LANE_TIMEOUT + 40)
    public static void arrowThatMeetsTheStandAwayFromItsUserIsNotCountered(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneAway");
            var shots = new Shots(f);
            float[] health = new float[1];
            AbstractArrow[] arrows = new AbstractArrow[2];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                f.stand.offsetFromUser.setOffset(new Vec3(4.0D, 0.0D, 0.0D), StandOffsetFromUser.Rotations.BODY);
            }).thenIdle(12).thenExecute(() -> {
                h.assertTrue(f.stand.isFollowingUser() && StandMeleeReach.isAwayToStrike(f.stand),
                        "Scary Monsters is not away from its user to strike: "
                                + f.stand.position().distanceTo(f.owner.position()));
                health[0] = f.owner.getHealth();
                var shooter = f.player("AwayShooter", f.stand.position().add(0, 0, 6));
                arrows[0] = shots.loose(shooter, f.stand.getBoundingBox().getCenter());
            }).thenIdle(8).thenExecute(() -> {
                assertGlancedOff(f, shots, arrows[0], health[0], "away to strike");
                f.stand.offsetFromUser.resetToIdle();
                f.stand.setManuallyControlled(true);
                f.stand.moveTo(f.owner.position().add(3.0D, 0.0D, 0.0D));
            }).thenIdle(2).thenExecute(() -> {
                h.assertTrue(f.stand.isManuallyControlled() && !f.stand.isFollowingUser()
                                && f.stand.position().distanceTo(f.owner.position()) > 2.0D,
                        "Scary Monsters is not under its user's control away from him");
                var shooter = f.player("RemoteShooter", f.stand.position().add(0, 0, 6));
                arrows[1] = shots.loose(shooter, f.stand.getBoundingBox().getCenter());
            }).thenIdle(8).thenExecute(() -> {
                assertGlancedOff(f, shots, arrows[1], health[0], "under control");
                f.stand.setManuallyControlled(false);
                h.succeed();
            });
        });
    }

    // The guard as played: held by its key, the Stand 0.3 in front (core StandEntityBlockAbility), its user looking
    // down at the shooter as the f4 host did (pitch 25). A frontal arrow stops on the guard; one from behind converts.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_guard", timeoutTicks = LANE_TIMEOUT)
    public static void heldGuardStopsAFrontalArrowAndLetsARearOneConvert(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneGuard");
            var shots = new Shots(f);
            var front = f.player("GuardFront", f.at(0, 0, 4.5D));
            var rear = f.player("GuardRear", f.at(0, 0, -6));
            var side = f.player("GuardSide", f.at(6, 0, 0));
            float[] health = new float[1];
            AbstractArrow[] arrows = new AbstractArrow[3];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                f.owner.setXRot(25.0F);
                ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.keyPress(GUARD_KEY, 1, f.owner,
                        f.power.getAbility("example_stand_block"), InputEventType.PRESS_HOLD, 0));
            }).thenIdle(4).thenExecute(() -> {
                h.assertTrue(f.stand.isFollowingUser() && f.stand.isStandBlocking()
                                && f.stand.getZ() > f.owner.getZ() + 0.2D,
                        "The held guard did not put Scary Monsters in front of its user");
                health[0] = f.owner.getHealth();
                arrows[0] = shots.loose(front);
            }).thenIdle(8).thenExecute(() -> {
                ObservedImpact hit = shots.firstImpact(arrows[0]);
                h.assertTrue(hit.event().getRayTraceResult() instanceof EntityHitResult entityHit
                                && entityHit.getEntity() == f.stand,
                        "The frontal arrow did not meet the guarding Stand: " + hit);
                h.assertTrue(!hit.event().isCanceled() && f.dinosaurs().isEmpty() && f.owner.getHealth() == health[0],
                        "The held guard did not stop the frontal arrow before the ranged counter: canceled "
                                + hit.event().isCanceled() + ", dinosaurs " + f.dinosaurs().size()
                                + ", health " + health[0] + " -> " + f.owner.getHealth());
                arrows[1] = shots.loose(rear);
            }).thenIdle(8).thenExecute(() -> {
                assertCountered(f, shots, arrows[1], rear, health[0], f.owner, "rear (guard held)");
                f.dinosaurs().forEach(Entity::discard);
                arrows[2] = shots.loose(side);
            }).thenIdle(8).thenExecute(() -> {
                // square from the side, 90 degrees off the guard's facing: past its 60
                assertCountered(f, shots, arrows[2], side, health[0], null, "side (guard held)");
                ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.releaseHold(GUARD_KEY, 1));
                h.succeed();
            });
        });
    }

    // Review ae4a5f6a, the f4 host's g3: the guard held, its user looking down at a shooter right in front of him. The
    // full draw leaves the bow inside the Stand's hit box (a hit from inside a box does not count) and meets the body.
    // The core's guard asks where the arrow is (high and close: not in front); Scary Monsters' held guard goes by where it
    // comes from (owner's ruling after review), so the core's frontal guard settles it, once.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_point_blank", timeoutTicks = LANE_TIMEOUT)
    public static void heldGuardSettlesAPointBlankFrontalArrowOnTheBodyAsFrontal(GameTestHelper helper) {
        pointBlank(helper, "LaneBlank", 25.0F, false, Armed.IN_FORM, true);
    }

    // The same out of the dinosaur form: armed with Dynamic Vision, the guard that keeps the counter off settles it too.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_point_blank_plain", timeoutTicks = LANE_TIMEOUT)
    public static void heldGuardSettlesAPointBlankFrontalArrowAsFrontalOutOfTheDinosaurForm(GameTestHelper helper) {
        pointBlank(helper, "LanePlain", 25.0F, false, Armed.OUT_OF_FORM, false);
    }

    // Looking up at the same shooter, the core's own rule already has the arrow in front: one settlement, not two.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_point_blank_up", timeoutTicks = LANE_TIMEOUT)
    public static void pointBlankArrowTheCoreGuardAlsoFacesIsSettledOnce(GameTestHelper helper) {
        pointBlank(helper, "LaneBlankUp", -30.0F, true, Armed.IN_FORM, false);
    }

    // Without the armed window there is no counter to forgo: the guard is any Stand's, by the core's position rule.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_point_blank_unarmed", timeoutTicks = LANE_TIMEOUT)
    public static void unarmedHeldGuardSettlesAPointBlankArrowByTheCoreRule(GameTestHelper helper) {
        pointBlank(helper, "LaneBare", 25.0F, false, Armed.NOT, false);
    }

    private enum Armed { IN_FORM, OUT_OF_FORM, NOT }

    /*
     * followUp (review ae4a5f6a F2): the faced shot is that one shot, in its tick, where it is. Later, from behind, an
     * arrow is countered; one the counter cannot take (Dynamic Vision off) and the guard does not face lands whole.
     */
    private static void pointBlank(GameTestHelper helper, String name, float pitch, boolean coreFaces, Armed armed,
            boolean followUp) {
        boolean dinosaurForm = armed != Armed.OUT_OF_FORM;
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, name);
            var shots = new Shots(f);
            var front = f.player(name.replace("Lane", "Shot"), f.at(0, 0, 0.75D));
            var rear = followUp ? f.player(name.replace("Lane", "Rear"), f.at(0, 0, -6)) : null;
            float[] health = new float[1];
            AbstractArrow[] arrow = new AbstractArrow[3];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                if (armed == Armed.IN_FORM) {
                    armAsPlayed(f);
                } else if (armed == Armed.NOT) {
                    f.power.setStamina(f.power.getMaxStamina());
                    ScaryMonstersService.enableDinosaurForm(f.owner);
                    ScaryMonstersService.enableDynamicVision(f.owner);
                } else {
                    armOutOfForm(f);
                }
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                f.owner.setXRot(pitch);
                ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.keyPress(GUARD_KEY, 1, f.owner,
                        f.power.getAbility("example_stand_block"), InputEventType.PRESS_HOLD, 0));
            }).thenIdle(4).thenExecute(() -> {
                h.assertTrue(f.stand.isFollowingUser() && f.stand.isStandBlocking(), "The held guard is not up");
                health[0] = f.owner.getHealth();
                shots.watchHurts();
                // the hit stays above what a frontal guard takes off (half of 14), so one cut and two differ; Power III
                // out of the form, whose 20 health a Power V hit not cut could end
                arrow[0] = shots.loose(front, f.owner.getEyePosition(), dinosaurForm ? 5 : 3);
                h.assertTrue(arrow[0].isCritArrow() && f.stand.getBoundingBox().inflate(0.3D).contains(arrow[0].position()),
                        "The point-blank full draw is not a critical arrow inside the Stand's hit box");
            }).thenIdle(6).thenExecute(() -> {
                ObservedImpact hit = shots.firstImpact(arrow[0]);
                h.assertTrue(hit.event().getRayTraceResult() instanceof EntityHitResult entityHit
                                && entityHit.getEntity() == f.owner && hit.holdingGuard(),
                        "The point-blank arrow did not meet the guarding user's body: " + hit.event().getRayTraceResult());
                ObservedHurt hurt = shots.hurt(f.owner);
                h.assertTrue(hurt.positionFrontal() == coreFaces,
                        "The core's position rule " + (coreFaces ? "does not face" : "already faces") + " the arrow: " + hurt);
                // armed, the guard that keeps the counter off settles it as frontal; unarmed, the core's rule alone
                boolean frontal = armed != Armed.NOT || hurt.positionFrontal();
                float expected = frontal
                        ? StandUserGuard.userHitAfterGuard(hurt.incoming(), hurt.durability()) : hurt.incoming();
                h.assertTrue(!hit.event().isCanceled() && f.dinosaurs().isEmpty() && expected > 0.0F
                                && hurt.afterGuard() == expected
                                && Math.abs(health[0] - f.owner.getHealth() - hurt.dealt()) < 1.0E-3F,
                        "The point-blank arrow was not settled once "
                                + (frontal ? "as a frontal guard" : "by the core's rule") + ": canceled "
                                + hit.event().isCanceled() + ", dinosaurs " + f.dinosaurs().size() + ", " + hurt
                                + ", expected " + expected + ", health " + health[0] + " -> " + f.owner.getHealth());
                if (!followUp) {
                    ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.releaseHold(GUARD_KEY, 1));
                    h.succeed();
                }
            }).thenIdle(4).thenExecute(() -> {
                if (!followUp) return;
                // the test's player does not tick its hurt cooldown down; a played one is long out of it by now
                f.owner.invulnerableTime = 0;
                health[0] = f.owner.getHealth();
                arrow[1] = shots.loose(rear);
            }).thenIdle(8).thenExecute(() -> {
                if (!followUp) return;
                assertCountered(f, shots, arrow[1], rear, health[0], f.owner, "rear (after the faced shot)");
                f.dinosaurs().forEach(Entity::discard);
                ScaryMonstersService.disableDynamicVision(f.owner);
                f.owner.invulnerableTime = 0;
                arrow[2] = shots.loose(rear);
            }).thenIdle(8).thenExecute(() -> {
                if (!followUp) return;
                ObservedHurt later = shots.hurts().getLast();
                h.assertTrue(shots.hurts().size() == 2 && !later.positionFrontal() && f.dinosaurs().isEmpty()
                                && later.afterGuard() == later.incoming(),
                        "A later arrow from behind, past the counter, was taken as the faced shot: " + shots.hurts()
                                + ", dinosaurs " + f.dinosaurs().size());
                ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.releaseHold(GUARD_KEY, 1));
                h.succeed();
            });
        });
    }

    /** Armed with Dynamic Vision and Dinosaurify's window, out of the dinosaur form. */
    private static void armOutOfForm(Fixture f) {
        f.power.setStamina(f.power.getMaxStamina());
        ScaryMonstersService.enableDynamicVision(f.owner);
        ScaryMonstersService.armDinosaurify(f.owner);
        f.helper.assertTrue(!ScaryMonstersAddon.state(f.owner).dinosaurForm()
                        && ScaryMonstersAddon.state(f.owner).dynamicVision(),
                "The owner is not armed with Dynamic Vision out of the dinosaur form");
    }

    // Review ae4a5f6a F1: a Stand's projectile (core DamagingEntity, stand damage) meets the guarding Stand itself, close
    // and high while its user looks down. The guard keeps the counter off, so it takes the hit as frontal: the core's
    // Stand block (StandEntity.standDamageResistance), whose cut its user gets through the health link.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_stand_shot", timeoutTicks = LANE_TIMEOUT)
    public static void heldGuardSettlesAStandProjectileOnTheGuardingStandAsFrontal(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneFire");
            var shots = new Shots(f);
            var shooter = f.player("FireShooter", f.at(0, 0, 6));
            MRFireballEntity[] fireball = new MRFireballEntity[1];
            float[] standHit = {Float.NaN};
            float[] linked = {Float.NaN};
            boolean[] blocked = new boolean[1];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                armOutOfForm(f);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                f.owner.setXRot(25.0F);
                ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.keyPress(GUARD_KEY, 1, f.owner,
                        f.power.getAbility("example_stand_block"), InputEventType.PRESS_HOLD, 0));
            }).thenIdle(4).thenExecute(() -> {
                h.assertTrue(f.stand.isFollowingUser() && f.stand.isStandBlocking(), "The held guard is not up");
                shots.allowPvp();
                shots.listen(EventPriority.LOWEST, LivingIncomingDamageEvent.class, event -> {
                    if (event.getEntity() == f.stand && event.getSource().getDirectEntity() == fireball[0]) {
                        standHit[0] = event.getAmount();
                    }
                });
                shots.listen(EventPriority.LOWEST, LivingDamageEvent.Post.class, event -> {
                    if (event.getEntity() == f.owner && event.getSource() instanceof StandLinkDamageSource link
                            && link.actualSource.getDirectEntity() == fireball[0]) {
                        linked[0] = event.getNewDamage();
                        blocked[0] = f.stand.isCurrentAttackBlocked();
                    }
                });
                // a tick short of the guard's hit box, so the next one meets it 0.8 in front of the Stand, 1.4 up
                var ball = shots.track(new MRFireballEntity(shooter, f.level));
                ball.setPos(f.owner.getX(), f.owner.getY() + 1.4D, f.owner.getZ() + 1.6D);
                ball.shoot(0.0D, 0.0D, -1.0D, 0.5F, 0.0F);
                fireball[0] = ball;
                h.assertTrue(f.level.addFreshEntity(ball), "Could not add the Stand's fireball");
            }).thenIdle(6).thenExecute(() -> {
                ObservedImpact hit = shots.firstImpact(fireball[0]);
                Entity met = hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null;
                h.assertTrue(met == f.stand && hit.holdingGuard() && !hit.frontal(),
                        "The fireball did not meet the guarding Stand where the core's rule faces it not: met " + met
                                + ", guarding " + hit.holdingGuard() + ", core faces " + hit.frontal());
                float expected = standHit[0] * (1.0F - StandStatFormulas.getPhysicalResistance(f.stand.getDurability(),
                        f.stand.getAttackDamage(), 1.0F, standHit[0]));
                h.assertTrue(f.dinosaurs().isEmpty() && blocked[0] && expected > 0.0F
                                && Math.abs(linked[0] - expected) < 1.0E-5F,
                        "The Stand's projectile on the guard was neither countered nor blocked as frontal: dinosaurs "
                                + f.dinosaurs().size() + ", Stand blocked " + blocked[0] + ", Stand hit " + standHit[0]
                                + ", its user took " + linked[0] + ", a frontal block leaves " + expected);
                ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.releaseHold(GUARD_KEY, 1));
                h.succeed();
            });
        });
    }

    // Review ae4a5f6a: a Scary Monsters Stand of the owner's that is not the one he has out (here a stray copy beside
    // him) is no shield of his: a shot on it is that Stand's and glances off, nothing is countered.
    @GameTest(template = "empty", batch = "scary_p2_projectile_lane_stray", timeoutTicks = LANE_TIMEOUT)
    public static void arrowThatMeetsAStandItsUserDoesNotHaveOutIsNotCountered(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var f = new Fixture(h, "LaneStray");
            var shots = new Shots(f);
            ScaryMonstersStandEntity[] stray = new ScaryMonstersStandEntity[1];
            float[] health = new float[1];
            AbstractArrow[] arrow = new AbstractArrow[1];
            h.startSequence().thenIdle(65).thenExecute(() -> {
                armAsPlayed(f);
                f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, f.owner.getEyePosition().add(0, 0, 1));
                var copy = ScaryMonstersAddon.STAND_ENTITY.get().create(f.level);
                h.assertTrue(copy != null, "Could not make a Scary Monsters Stand");
                copy.withStandType(ScaryMonstersAddon.SCARY_MONSTERS.get());
                copy.setUserAndPower(f.owner, f.power);
                copy.moveTo(f.owner.position().add(2.0D, 0.0D, 0.0D));
                copy.offsetFromUser.setOffset(new Vec3(2.0D, 0.0D, 0.0D), StandOffsetFromUser.Rotations.BODY);
                h.assertTrue(f.level.addFreshEntity(copy), "Could not add the stray Stand");
                stray[0] = copy;
            }).thenIdle(4).thenExecute(() -> {
                var copy = stray[0];
                h.assertTrue(copy.isAlive() && copy.isFollowingUser() && copy.getUser() == f.owner
                                && ScaryMonstersService.activeStand(f.owner) == f.stand && copy != f.stand
                                && !StandMeleeReach.isAwayToStrike(copy),
                        "The stray Stand is not its user's, following him, near, and not the one he has out");
                health[0] = f.owner.getHealth();
                var shooter = f.player("StrayShooter", copy.position().add(0, 0, 6));
                arrow[0] = shots.loose(shooter, copy.getBoundingBox().getCenter());
            }).thenIdle(8).thenExecute(() -> {
                ObservedImpact hit = shots.firstImpact(arrow[0]);
                Entity met = hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null;
                h.assertTrue(met == stray[0] && !hit.event().isCanceled() && f.dinosaurs().isEmpty()
                                && f.owner.getHealth() == health[0],
                        "The arrow on the stray Stand did not glance off it: met " + met + ", canceled "
                                + hit.event().isCanceled() + ", dinosaurs " + f.dinosaurs().size() + ", health "
                                + health[0] + " -> " + f.owner.getHealth());
                stray[0].discard();
                h.succeed();
            });
        });
    }

    /** What the f4 host had when it shot: the full form, Dynamic Vision, Dinosaurify's armed window, a free Stand. */
    private static void armAsPlayed(Fixture f) {
        f.power.setStamina(f.power.getMaxStamina());
        ScaryMonstersService.enableDinosaurForm(f.owner);
        ScaryMonstersService.enableDynamicVision(f.owner);
        ScaryMonstersService.armDinosaurify(f.owner);
        f.helper.assertTrue(ScaryMonstersAddon.state(f.owner).dinosaurForm() && ScaryMonstersAddon.state(f.owner).dynamicVision()
                        && LivingComponentAction.getComponent(f.stand).getAction() == null,
                "The owner is not in the played state (form, vision, armed, Stand free)");
    }

    private static void assertCountered(Fixture f, Shots shots, AbstractArrow arrow, LivingEntity shooter, float health,
            @Nullable Entity firstMet, String side) {
        ObservedImpact hit = shots.firstImpact(arrow);
        Entity met = hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null;
        // the geometry is what this proves: a lane that stops meeting the Stand would test the old path again
        f.helper.assertTrue(firstMet == null || met == firstMet,
                "The " + side + " arrow first met " + met + ", not " + firstMet);
        var dinosaurs = f.dinosaurs();
        f.helper.assertTrue(hit.event().isCanceled() && arrow.isRemoved() && f.owner.getHealth() == health
                        && dinosaurs.size() == 1,
                "The " + side + " arrow was not countered: impact " + hit.event().getRayTraceResult().getType() + " on "
                        + (hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null)
                        + ", canceled " + hit.event().isCanceled() + ", removed " + arrow.isRemoved()
                        + ", dinosaurs " + dinosaurs.size() + ", health " + health + " -> " + f.owner.getHealth());
        var dinosaur = dinosaurs.getFirst();
        Vec3 born = shots.birthplace(dinosaur);
        double fromImpact = born == null ? Double.NaN : born.distanceTo(hit.event().getRayTraceResult().getLocation());
        f.helper.assertTrue(dinosaur.isAttackBorn() && dinosaur.getKind().id().equals(ScaryMonstersAddon.id("dart_raptor"))
                        && dinosaur.getTarget() == shooter && fromImpact < 0.5D,
                "The " + side + " arrow did not become the owner's dart raptor at its impact, after its shooter: kind "
                        + dinosaur.getKind().id() + ", target " + dinosaur.getTarget() + ", born " + fromImpact
                        + " from the impact");
    }

    /** The shot met the Stand and glanced off it (1.16): no counter, no dinosaur, its user untouched. */
    private static void assertGlancedOff(Fixture f, Shots shots, AbstractArrow arrow, float health, String side) {
        ObservedImpact hit = shots.firstImpact(arrow);
        Entity met = hit.event().getRayTraceResult() instanceof EntityHitResult e ? e.getEntity() : null;
        f.helper.assertTrue(met == f.stand && !hit.event().isCanceled() && f.dinosaurs().isEmpty()
                        && f.owner.getHealth() == health,
                "The " + side + " arrow on the Stand did not glance off it: met " + met + ", canceled "
                        + hit.event().isCanceled() + ", dinosaurs " + f.dinosaurs().size() + ", health " + health
                        + " -> " + f.owner.getHealth());
    }

    private static void holdGuard(Fixture f) {
        var ability = (EntityActionAbility) f.power.getAbility("example_stand_block");
        var actions = LivingComponentAction.getComponent(f.stand);
        var action = ability.initActionOnAbilityUse(f.level, f.owner, f.stand, null);
        action.phasesLength.put(ActionPhase.PERFORM, 30.0F);
        actions.setAction(action, f.owner, SyncType.NO_SYNC);
        action.setPhase(ActionPhase.PERFORM, 0);
        // Keep the Stand's body clear of the arrow lane while its frontal guard covers the player.
        action.setStandOffset(1.15D, 0.0D, StandOffsetFromUser.Rotations.HEAD, false);
        f.helper.assertTrue(f.stand.isFollowingUser() && f.stand.isStandBlocking(), "The Stand is not guarding");
    }

    private record Shot(String label, AbstractArrow projectile, LivingEntity target, float startHealth, float expectedDamage) {
        float damage() {
            return startHealth - target.getHealth();
        }
    }

    private record ObservedImpact(ProjectileImpactEvent event, boolean holdingGuard, boolean frontal) {}

    /** positionFrontal: the core's position rule alone (StandEntity.canBlockFromAngle's dot), on the shot's place. */
    private record ObservedHurt(float incoming, boolean positionFrontal, double durability, float afterGuard, float dealt) {
        ObservedHurt withAfterGuard(float amount) {
            return new ObservedHurt(incoming, positionFrontal, durability, amount, dealt);
        }

        ObservedHurt withDealt(float amount) {
            return new ObservedHurt(incoming, positionFrontal, durability, afterGuard, amount);
        }
    }

    private static final class Shots implements GameTestListener {
        private final Fixture f;
        private final List<Projectile> projectiles = new ArrayList<>();
        private final List<Runnable> cleanup = new ArrayList<>();
        private final List<ObservedImpact> impacts = new ArrayList<>();
        private final Map<ScaryDinosaurEntity, Vec3> births = new IdentityHashMap<>();
        private final List<ObservedHurt> hurts = new ArrayList<>();
        private boolean watchingBirths;

        Shots(Fixture fixture) {
            f = fixture;
            f.helper.testInfo.addListener(this);
        }

        ItemStack mark(ItemStack stack) {
            f.helper.assertTrue(DinosaurTools.apply(f.owner, stack).isEmpty(), "Could not dinosaurize " + stack);
            var mark = DinosaurTools.get(stack);
            f.helper.assertTrue(mark != null, "Tool was not marked");
            cleanup.add(() -> DinosaurToolData.get(f.level).remove(mark.id()));
            return stack;
        }

        <T extends AbstractArrow> Shot release(ItemStack weapon, Class<T> type, int x, int z, float expectedDamage) {
            var target = f.mob(EntityType.HUSK, f.at(x, 0, z));
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            String label = (DinosaurTools.isDinosaurized(weapon) ? "marked " : "plain ") + weapon.getItem();
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, weapon);
            f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(0, 1.45D, 0));
            // Ten ticks starts a trident throw and fires a noncritical bow arrow.
            weapon.releaseUsing(f.level, f.owner, weapon.getUseDuration(f.owner) - 10);
            var spawned = f.level.getEntitiesOfClass(type, f.owner.getBoundingBox().inflate(3.0D),
                    projectile -> projectile.getOwner() == f.owner && !projectiles.contains(projectile));
            projectiles.addAll(spawned);
            f.helper.assertTrue(spawned.size() == 1, label + " did not release one projectile");
            return new Shot(label, spawned.getFirst(), target, target.getHealth(), expectedDamage);
        }

        Arrow fireAtOwner(LivingEntity shooter) {
            var arrow = new Arrow(f.level, shooter, new ItemStack(Items.ARROW), null);
            arrow.setPos(shooter.position().add(0, 1.0D, 0));
            arrow.shoot(0, 0, Math.signum(f.owner.getZ() - shooter.getZ()), 2.35F, 0);
            projectiles.add(arrow);
            observe(arrow);
            f.helper.assertTrue(f.level.addFreshEntity(arrow), "Could not add the incoming arrow");
            return arrow;
        }

        /** A player's full draw at the owner: vanilla's bow release after 20 ticks, 3.0 and its own spread. */
        AbstractArrow loose(ServerPlayer shooter) {
            return loose(shooter, f.owner.getBoundingBox().getCenter(), 0);
        }

        AbstractArrow loose(ServerPlayer shooter, Vec3 aim) {
            return loose(shooter, aim, 0);
        }

        void allowPvp() {
            var server = f.level.getServer();
            if (!server.isPvpAllowed()) {
                server.setPvpAllowed(true);
                cleanup.add(() -> server.setPvpAllowed(false));
            }
        }

        /** A projectile the test made itself: watched like the bow's, removed with the test. */
        <T extends Projectile> T track(T projectile) {
            watchBirths();
            projectiles.add(projectile);
            observe(projectile);
            return projectile;
        }

        <E extends net.neoforged.bus.api.Event> void listen(EventPriority priority, Class<E> type, Consumer<E> listener) {
            NeoForge.EVENT_BUS.addListener(priority, false, type, listener);
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(listener));
        }

        AbstractArrow loose(ServerPlayer shooter, Vec3 aim, int power) {
            watchBirths();
            allowPvp();
            var bow = new ItemStack(Items.BOW);
            if (power > 0) {
                bow.enchant(f.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.POWER), power);
            }
            shooter.setItemInHand(InteractionHand.MAIN_HAND, bow);
            shooter.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW));
            shooter.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
            bow.releaseUsing(f.level, shooter, bow.getUseDuration(shooter) - 20);
            var spawned = f.level.getEntitiesOfClass(AbstractArrow.class, shooter.getBoundingBox().inflate(3.0D),
                    arrow -> arrow.getOwner() == shooter && !projectiles.contains(arrow));
            f.helper.assertTrue(spawned.size() == 1 && spawned.getFirst().getDeltaMovement().length() > 2.9D,
                    "The full draw did not loose one arrow at full speed: " + spawned);
            var arrow = spawned.getFirst();
            projectiles.add(arrow);
            observe(arrow);
            return arrow;
        }

        private void observe(Projectile arrow) {
            Consumer<ProjectileImpactEvent> observe = event -> {
                if (event.getProjectile() == arrow) {
                    boolean holdingGuard = f.stand.isFollowingUser() && f.stand.isStandBlocking();
                    impacts.add(new ObservedImpact(event, holdingGuard, f.stand.canBlockFromAngle(arrow.position())));
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, ProjectileImpactEvent.class, observe);
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(observe));
        }

        int born() {
            return births.size();
        }

        @Nullable
        Vec3 birthplace(ScaryDinosaurEntity dinosaur) {
            return births.get(dinosaur);
        }

        private void watchBirths() {
            if (watchingBirths) return;
            watchingBirths = true;
            Consumer<EntityJoinLevelEvent> born = event -> {
                if (event.getEntity() instanceof ScaryDinosaurEntity joined) births.put(joined, joined.position());
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityJoinLevelEvent.class, born);
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(born));
        }

        /**
         * The owner's hurts by these shots: the hit as it came (before any handler changed it), whether the core's
         * position rule alone had it in front, the amount after the incoming-damage step and what was dealt.
         */
        void watchHurts() {
            Consumer<LivingIncomingDamageEvent> before = event -> {
                if (event.getEntity() != f.owner || !projectiles.contains(event.getSource().getDirectEntity())) return;
                Vec3 place = event.getSource().getSourcePosition();
                boolean frontal = place != null
                        && place.subtract(f.stand.position()).normalize().dot(f.stand.getViewVector(1.0F)) > 0.5D;
                hurts.add(new ObservedHurt(event.getContainer().getOriginalDamage(), frontal, f.stand.getDurability(),
                        Float.NaN, Float.NaN));
            };
            Consumer<LivingIncomingDamageEvent> after = event -> {
                if (event.getEntity() != f.owner || !projectiles.contains(event.getSource().getDirectEntity())
                        || hurts.isEmpty()) return;
                hurts.set(hurts.size() - 1, hurts.getLast().withAfterGuard(event.getAmount()));
            };
            Consumer<LivingDamageEvent.Post> dealt = event -> {
                if (event.getEntity() != f.owner || !projectiles.contains(event.getSource().getDirectEntity())
                        || hurts.isEmpty()) return;
                hurts.set(hurts.size() - 1, hurts.getLast().withDealt(event.getNewDamage()));
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingIncomingDamageEvent.class, before);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingIncomingDamageEvent.class, after);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.Post.class, dealt);
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(before));
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(after));
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(dealt));
        }

        ObservedHurt hurt(LivingEntity target) {
            f.helper.assertTrue(hurts.size() == 1, target + " was not hurt once by the shots: " + hurts);
            return hurts.getFirst();
        }

        List<ObservedHurt> hurts() {
            return hurts;
        }

        ObservedImpact firstImpact(Projectile arrow) {
            var hits = impacts.stream().filter(hit -> hit.event().getProjectile() == arrow).toList();
            f.helper.assertTrue(!hits.isEmpty(), "The arrow never hit anything: " + arrow);
            return hits.getFirst();
        }

        ObservedImpact assertOwnerImpact(Arrow arrow, boolean frontal) {
            var hits = impacts.stream().filter(hit -> hit.event().getProjectile() == arrow).toList();
            f.helper.assertTrue(arrow.tickCount >= 2 && hits.size() == 1
                            && hits.getFirst().event().getRayTraceResult() instanceof EntityHitResult hit
                            && hit.getEntity() == f.owner && hits.getFirst().holdingGuard()
                            && hits.getFirst().frontal() == frontal,
                    "Arrow missed the expected player collision and guard angle: " + hits);
            return hits.getFirst();
        }

        private void close() {
            projectiles.forEach(Entity::discard);
            cleanup.forEach(Runnable::run);
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }
}
