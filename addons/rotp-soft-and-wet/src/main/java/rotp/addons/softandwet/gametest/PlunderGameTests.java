package rotp.addons.softandwet.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetPayloads;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity.Phase;
import rotp.addons.softandwet.gametest.SoftAndWetGameTests.User;
import rotp.addons.softandwet.plunder.PlunderCloudAccess;
import rotp.addons.softandwet.plunder.PlunderContents;
import rotp.addons.softandwet.plunder.PlunderContents.Liquid;
import rotp.addons.softandwet.plunder.PlunderEvents;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.addons.softandwet.plunder.PlunderedState;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModGamerules;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder("rotp_sw")
@PrefixGameTestTemplate(false)
public final class PlunderGameTests {
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    private static final Vec3 SOUTH = new Vec3(0, 0, 1);

    private PlunderGameTests() {}

    @GameTest(template = "empty")
    public static void plunderRespectsDragonBodyRules(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            var dragon = scene.spawn(EntityType.ENDER_DRAGON, user.player.position().add(12, 0, 3));
            for (var part : dragon.getSubEntities()) {
                part.setPos(dragon.position());
            }
            dragon.head.setPos(user.player.position().add(0, 3, 3));
            var sight = scene.hitEntity(user, PlunderKind.SIGHT, dragon.head);
            test.assertTrue(sight.isRemoved() && !PlunderedState.get(dragon).has(PlunderKind.SIGHT),
                    "Plunder must pop on a protected boss part without stealing sight");
            var sound = scene.hitEntity(user, PlunderKind.SOUND, dragon.head);
            test.assertTrue(sound.controlsTarget(dragon) && PlunderedState.get(dragon).has(PlunderKind.SOUND),
                    "Plunder did not attach the exposed head's sound to its owner");
            sound.pop();
            test.assertTrue(!PlunderedState.get(dragon).has(PlunderKind.SOUND),
                    "Plunder left sound on the dragon after release");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void plunderRedirectReleasesAtStandingZombie(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            var stand = user.summon(test);
            stand.setPos(user.player.position().add(2, 0, 0));
            user.power.setStamina(user.power.getMaxStamina());
            var donor = scene.spawn(EntityType.PIG, user.player.position().add(3, 0, 3));
            var heat = scene.hitEntity(user, PlunderKind.HEAT, donor);
            test.assertTrue(heat.isCarrying() && heat.controlsTarget(donor), "Could not collect the pig's heat");
            var target = scene.spawn(EntityType.ZOMBIE, user.player.position().add(0, 0, 5));
            // The aim ray's 0.3 margin stops outside the bubble's 0.2 contact radius.
            heat.setPos(target.position().add(0, 0.1, -0.65));
            user.aim(SOUTH);
            var held = user.press("plunder_redirect", InputMethod.HOLD);
            test.assertTrue(held != null, "Could not hold plunder redirect");
            try {
                var action = LivingComponentAction.getComponent(stand);
                for (int tick = 0; tick < 8 && !heat.isRemoved(); tick++) {
                    action.tick();
                    heat.tick();
                }
            } finally {
                AbilityInput.keyReleaseFromNetwork(held.keyId, user.player, held.generation);
            }
            test.assertTrue(heat.isRemoved() && target.getRemainingFireTicks() == 80 && donor.getTicksFrozen() == 0,
                    "Redirected heat stopped at " + heat.position() + " without reaching and igniting the zombie");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t04PlunderFlight(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            Vec3 origin = user.player.position().add(0, 3, 0);
            user.aim(SOUTH);
            var steering = scene.launch(user, PlunderKind.SIGHT, origin, EAST, false);
            steering.tick();
            Vec3 expected = EAST.lerp(SOUTH, 0.25).normalize().scale(0.20);
            test.assertTrue(steering.position().distanceTo(origin.add(expected)) < 1.0E-5,
                    "T4: flight must steer 25 percent toward the owner's new look");

            user.aim(UP);
            var ranged = scene.launch(user, PlunderKind.SIGHT, user.player.position().add(0, 63.95, 0), UP, false);
            ranged.tick();
            test.assertTrue(ranged.isRemoved() && ranged.distanceTo(user.player) <= 64.00001,
                    "T4: flying bubble crossed the 64-block cap");

            var lifetime = scene.launch(user, PlunderKind.SIGHT, origin.add(0, 2, 0), Vec3.ZERO, true);
            tick(lifetime, 399);
            test.assertTrue(lifetime.isFlying() && !lifetime.isRemoved(), "T4: flight ended before tick 400");
            lifetime.tick();
            test.assertTrue(lifetime.isRemoved(), "T4: flying bubble survived tick 400");

            var creature = scene.spawn(EntityType.PIG, scene.point(4.5, 5, 2.5));
            float health = creature.getHealth();
            var contact = scene.hitEntity(user, PlunderKind.SOUND, creature);
            test.assertTrue(contact.isCarrying() && contact.controlsTarget(creature) && creature.getHealth() == health,
                    "T4: a successful plunder collision dealt direct damage");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t05SightDurationsTargetingAndReturn(GameTestHelper test) {
        try (User user = new User(test); User victim = new User(test); Scene scene = new Scene(test)) {
            victim.player.moveTo(scene.point(4.5, 5, 2.5));
            var mob = scene.spawn(EntityType.ZOMBIE, scene.point(7.5, 5, 2.5));
            mob.setTarget(victim.player);
            test.assertTrue(mob.getTarget() == victim.player, "T5: zombie target fixture");

            long began = scene.level.getGameTime();
            var playerBubble = scene.hitEntity(user, PlunderKind.SIGHT, victim.player);
            var blind = victim.player.getEffect(MobEffects.BLINDNESS);
            test.assertTrue(playerBubble.getRemainingTicks() == 130 && blind != null && blind.getDuration() == 130
                            && blind.getAmplifier() == 0 && PerceptionBlockers.isBlocked(victim.player, mob),
                    "T5/X3: player sight must last 130 ticks and block aim");
            test.assertTrue(!victim.player.hasEffect(MobEffects.CONFUSION), "T5/X4: sight caused Nausea");

            var mobBubble = scene.hitEntity(user, PlunderKind.SIGHT, mob);
            test.assertTrue(mobBubble.getRemainingTicks() == 200 && mob.getTarget() == null
                            && !mob.hasEffect(MobEffects.CONFUSION),
                    "T5: creature sight must last 200 ticks and clear its target");
            mob.setTarget(victim.player);
            test.assertTrue(mob.getTarget() == null, "T5: a sight-plundered creature retargeted");

            playerBubble.hurt(scene.level.damageSources().generic(), 1);
            test.assertTrue(playerBubble.isRemoved() && !victim.player.hasEffect(MobEffects.BLINDNESS)
                            && !PerceptionBlockers.isBlocked(victim.player, mob),
                    "T5: breaking the bubble must immediately return player sight");
            test.assertTrue(PlunderedState.get(victim.player).sightCooldownUntil() == began + 300
                            && scene.hitEntity(user, PlunderKind.SIGHT, victim.player).isRemoved(),
                    "T5: breaking the bubble bypassed the 300-tick re-steal lock");

            tick(mobBubble, 200);
            mob.setTarget(victim.player);
            test.assertTrue(mobBubble.isRemoved() && !PlunderedState.get(mob).has(PlunderKind.SIGHT)
                            && mob.getTarget() == victim.player,
                    "T5: creature vision did not resume on expiry");
            var boss = scene.spawn(EntityType.WARDEN, scene.point(9.5, 5, 2.5));
            test.assertTrue(scene.hitEntity(user, PlunderKind.SIGHT, boss).isRemoved()
                            && !PlunderedState.get(boss).has(PlunderKind.SIGHT),
                    "T5: plunder removed a boss's sight");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "sw_friction")
    public static void t06FrictionMovementJumpAndExpiry(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            BlockPos ground = scene.put(5, 4, 4, Blocks.STONE);
            var zone = scene.hitBlock(user, PlunderKind.FRICTION, ground, 0.9);
            Vec3 standing = Vec3.atBottomCenterOf(ground.above());
            var creature = scene.spawn(EntityType.PIG, standing);
            user.player.moveTo(standing.add(-2, 0, 0));
            test.assertTrue(zone.getZone() != null && zone.getRemainingTicks() == 200
                            && !PlunderEvents.hasFriction(user.player), "T6: friction zone or owner exemption");
            assertDrag(test, creature, standing, 0.98F);

            creature.moveTo(standing.x, standing.y, standing.z, 0, 0);
            creature.setOnGround(true);
            creature.setDeltaMovement(Vec3.ZERO);
            creature.setSpeed(0.1F);
            creature.travel(EAST);
            double expected = 0.1 * 0.21600002 / Math.pow(0.98, 3) * 0.2 * 0.98 * 0.91;
            test.assertTrue(Math.abs(creature.getDeltaMovement().x - expected) < 1.0E-5,
                    "T6: expected horizontal speed " + expected + ", found " + creature.getDeltaMovement().x);

            var direct = scene.spawn(EntityType.PIG, scene.point(9.5, 5, 5.5));
            var plunder = scene.hitEntity(user, PlunderKind.FRICTION, direct);
            direct.jumpFromGround();
            test.assertTrue(plunder.controlsTarget(direct) && direct.getDeltaMovement().y == 0
                            && !direct.hasEffect(ModStatusEffects.STUN),
                    "T6/X5: direct friction must prevent jumping without applying Stun");
            tick(plunder, 200);
            direct.jumpFromGround();
            test.assertTrue(plunder.isRemoved() && direct.getDeltaMovement().y > 0,
                    "T6: direct friction stopped jumping after expiry");

            tick(zone, 200);
            test.assertTrue(zone.isRemoved(), "T6: friction zone outlived its timer");
            assertDrag(test, creature, standing, 0.6F);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void theVictimsOwnClientHearsOfATheftThatIsTurnedBack(GameTestHelper test) {
        try (User user = new User(test); User victim = new User(test); Scene scene = new Scene(test)) {
            victim.player.moveTo(scene.point(4.5, 5, 2.5));
            var before = EntityStateRestore.capture(victim.player);
            var bubble = scene.hitEntity(user, PlunderKind.FRICTION, victim.player);
            test.assertTrue(bubble.controlsTarget(victim.player) && toldLast(victim).has(PlunderKind.FRICTION),
                    "The theft fixture took no friction, or the victim's own client does not know it");
            var during = EntityStateRestore.capture(victim.player);

            EntityStateRestore.restore(victim.player, before, ProofItems.STAY);
            test.assertTrue(PlunderedState.get(victim.player).isEmpty(), "The theft outlived the moment before it");
            test.assertTrue(toldLast(victim).isEmpty(), "The victim's own client still believes its friction stolen");
            bubble.tick();
            test.assertTrue(bubble.isRemoved(), "The bubble goes on without its theft");

            EntityStateRestore.restore(victim.player, during, ProofItems.STAY);
            test.assertTrue(PlunderedState.get(victim.player).has(PlunderKind.FRICTION), "The theft of then did not come back");
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(victim.player));
            test.assertTrue(PlunderedState.get(victim.player).isEmpty() && toldLast(victim).isEmpty(),
                    "A theft that came back without its bubble does not end");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "rotp_sw_mandom", timeoutTicks = 200)
    public static void theVictimsOwnClientHearsOfATheftThatMandomBringsBack(GameTestHelper test) {
        User user = new User(test);
        User victim = new User(test);
        User rewinder = new User(test);
        Scene scene = new Scene(test);
        Runnable close = () -> {
            scene.close();
            rewinder.close();
            victim.close();
            user.close();
        };
        guard(close, () -> {
            rewinder.power.setStand(JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.parse("rotp_mandom:mandom")));
            test.assertTrue(rewinder.power.hasPower(), "The fixture has no Mandom");
            victim.player.moveTo(scene.point(4.5, 5, 2.5));
            var bubble = scene.hitEntity(user, PlunderKind.FRICTION, victim.player);
            test.assertTrue(bubble.controlsTarget(victim.player), "The theft fixture took no friction");
            // Mandom goes back to the sample of 120 ticks ago, and takes one every 20
            long sample = 20 - scene.level.getGameTime() % 20;
            test.runAfterDelay(sample + 30, () -> guard(close, () -> {
                bubble.pop();
                test.assertTrue(toldLast(victim).isEmpty(), "The theft fixture did not end");
            }));
            test.runAfterDelay(sample + 120, () -> guard(close, () -> {
                try {
                    var result = Class.forName("rotp.addons.mandom.state.MandomRewindService")
                            .getMethod("rewind", ServerLevel.class, LivingEntity.class, LivingEntity.class)
                            .invoke(null, scene.level, rewinder.player, null);
                    test.assertTrue("SUCCESS".equals(result.toString()), "Mandom failed: " + result);
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Mandom's rewind could not run", failure);
                }
                test.assertTrue(PlunderedState.get(victim.player).has(PlunderKind.FRICTION)
                                && scene.level.getEntity(bubble.getUUID()) instanceof PlunderBubbleEntity back
                                && back.controlsTarget(victim.player), "Mandom did not bring the bubble back with its theft");
                test.assertTrue(toldLast(victim).has(PlunderKind.FRICTION),
                        "The victim's own client does not know that its friction is stolen again");
                ((PlunderBubbleEntity) scene.level.getEntity(bubble.getUUID())).pop();
                test.assertTrue(PlunderedState.get(victim.player).isEmpty() && toldLast(victim).isEmpty(),
                        "The theft that came back does not end with its bubble");
                close.run();
                test.succeed();
            }));
        });
    }

    private static void guard(Runnable close, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
    }

    private static PlunderedState toldLast(User victim) {
        return victim.plundered.stream().filter(told -> told.entityId() == victim.player.getId())
                .reduce((earlier, later) -> later).map(SoftAndWetPayloads.Plundered::state).orElse(PlunderedState.EMPTY);
    }

    @GameTest(template = "empty")
    public static void t07SoundSuppressionCapAndOrderedReplay(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            ServerLevel level = scene.level;
            BlockPos anchor = scene.put(4, 4, 4, Blocks.STONE);
            Vec3 inside = Vec3.atCenterOf(anchor).add(0, 4.9, 0);
            var zone = scene.hitBlock(user, PlunderKind.SOUND, anchor, 0.9);
            test.assertTrue(zone.getZone() != null && zone.getRemainingTicks() == 400, "T7: sound zone was not created");
            var source = scene.spawn(EntityType.PIG, inside.add(0, 0.2, 0));
            List<PlayLevelSoundEvent.AtPosition> positions = new ArrayList<>();
            List<PlayLevelSoundEvent.AtEntity> entities = new ArrayList<>();
            List<VanillaGameEvent> steps = new ArrayList<>();
            Consumer<PlayLevelSoundEvent.AtPosition> byPosition = event -> {
                if (event.getLevel() == level && event.getSound() != null && event.getSound().value() == SoundEvents.STONE_HIT) {
                    positions.add(event);
                }
            };
            Consumer<PlayLevelSoundEvent.AtEntity> byEntity = event -> {
                if (event.getEntity() == source) {
                    entities.add(event);
                }
            };
            Consumer<VanillaGameEvent> onStep = event -> {
                if (event.getLevel() == level && event.getVanillaEvent().equals(GameEvent.STEP)) {
                    steps.add(event);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, PlayLevelSoundEvent.AtPosition.class, byPosition);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, PlayLevelSoundEvent.AtEntity.class, byEntity);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, VanillaGameEvent.class, onStep);
            try {
                for (int i = 0; i < 67; i++) {
                    level.playSound(null, inside.x, inside.y, inside.z, SoundEvents.STONE_HIT,
                            SoundSource.BLOCKS, 1, pitch(i));
                }
                level.gameEvent(GameEvent.STEP, inside, GameEvent.Context.of(source));
                level.gameEvent(GameEvent.STEP, source.position(), GameEvent.Context.of(source));
                test.assertTrue(positions.size() == 67 && positions.stream().allMatch(PlayLevelSoundEvent::isCanceled),
                        "T7: a sound escaped the zone or the full buffer");
                test.assertTrue(steps.size() == 2 && steps.get(0).isCanceled() && !steps.get(1).isCanceled(),
                        "T7: vibration suppression must stay inside the zone");

                positions.clear();
                Vec3 releasePoint = zone.position();
                zone.pop();
                test.assertTrue(positions.size() == 64, "T7: the zone must replay only its first 64 sounds");
                for (int i = 0; i < positions.size(); i++) {
                    var played = positions.get(i);
                    test.assertTrue(!played.isCanceled() && played.getNewPitch() == pitch(i)
                                    && played.getPosition().equals(releasePoint),
                            "T7: captured sounds did not replay in order at the bubble");
                }

                positions.clear();
                steps.clear();
                var direct = scene.hitEntity(user, PlunderKind.SOUND, source);
                source.playSound(SoundEvents.STONE_HIT, 1, 0.5F);
                level.playSeededSound(null, source, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.STONE_HIT),
                        SoundSource.NEUTRAL, 1, 0.75F, 9L);
                level.gameEvent(GameEvent.STEP, source.position(), GameEvent.Context.of(source));
                test.assertTrue(positions.size() == 1 && positions.getFirst().isCanceled() && entities.size() == 1
                                && entities.getFirst().isCanceled() && steps.size() == 1 && steps.getFirst().isCanceled(),
                        "T7: direct plunder must swallow the creature's own sounds and vibrations");
                positions.clear();
                direct.pop();
                test.assertTrue(positions.size() == 2 && !positions.get(0).isCanceled() && !positions.get(1).isCanceled()
                                && positions.get(0).getNewPitch() == 0.5F && positions.get(1).getNewPitch() == 0.75F,
                        "T7: direct sounds were lost or reordered during replay");
            } finally {
                NeoForge.EVENT_BUS.unregister(byPosition);
                NeoForge.EVENT_BUS.unregister(byEntity);
                NeoForge.EVENT_BUS.unregister(onStep);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "sw_plunder_cues")
    public static void plunderCuesPlayOnCaptureAndRelease(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            var take = SoftAndWetAddon.PLUNDER_TAKE_SOUND.get();
            var release = SoftAndWetAddon.PLUNDER_RELEASE_SOUND.get();
            var cues = new ArrayList<PlayLevelSoundEvent.AtPosition>();
            Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
                if (event.getLevel() == scene.level && event.getSound() != null
                        && (event.getSound().value() == take || event.getSound().value() == release)) {
                    cues.add(event);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, PlayLevelSoundEvent.AtPosition.class, listener);
            try {
                BlockPos anchor = scene.put(4, 4, 4, Blocks.STONE);
                var zone = scene.hitBlock(user, PlunderKind.SOUND, anchor, 0.9);
                test.assertTrue(zone.isCarrying() && zone.getZone() != null, "Plunder cue fixture did not capture sound");
                test.assertTrue(cues.size() == 1 && cues.getFirst().getSound().value() == take
                                && !cues.getFirst().isCanceled() && cues.getFirst().getPosition().equals(zone.position()),
                        "SW-CUE-TAKE: capture must play one take sound at the bubble");
                zone.pop();
                test.assertTrue(zone.isRemoved() && cues.size() == 2 && cues.getLast().getSound().value() == release
                                && !cues.getLast().isCanceled() && cues.getLast().getPosition().equals(zone.position()),
                        "SW-CUE-RELEASE: release must play one uncanceled release sound at the bubble");

                zone.pop();
                var empty = scene.hitBlock(user, PlunderKind.ITEMS, anchor, 0.9);
                test.assertTrue(empty.isRemoved() && cues.size() == 2,
                        "Empty or already released bubbles must stay silent");
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t08ItemsReturnOverflowAndAllowedTargets(GameTestHelper test) {
        try (User user = new User(test); User victim = new User(test); Scene scene = new Scene(test)) {
            victim.player.moveTo(scene.point(5.5, 5, 4.5));
            victim.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            test.assertTrue(scene.hitEntity(user, PlunderKind.ITEMS, victim.player).isRemoved()
                            && victim.player.getMainHandItem().is(Items.DIAMOND_SWORD),
                    "T8: plunder took a player's held item");

            Vec3 stackPosition = scene.point(4.5, 5, 2.5);
            var pile = scene.drop(stackPosition, Items.IRON_NUGGET, 17);
            pile.setPickUpDelay(20);
            test.assertTrue(scene.hitEntity(user, PlunderKind.ITEMS, pile).isRemoved() && !pile.isRemoved(),
                    "T8: plunder ignored an item pickup delay");
            pile.setNoPickUpDelay();
            pile.setTarget(victim.player.getUUID());
            test.assertTrue(scene.hitEntity(user, PlunderKind.ITEMS, pile).isRemoved() && !pile.isRemoved(),
                    "T8: plunder ignored a stack's designated recipient");
            pile.setTarget(user.player.getUUID());
            var returning = scene.hitEntity(user, PlunderKind.ITEMS, pile);
            double before = returning.distanceTo(user.player);
            returning.tick();
            test.assertTrue(pile.isRemoved() && returning.getPhase() == Phase.RETURNING
                            && returning.getCarriedItem().getCount() == 17 && returning.distanceTo(user.player) < before,
                    "T8: the full stack must travel back toward the user");
            tick(returning, 50);
            test.assertTrue(returning.isRemoved() && user.player.getInventory().countItem(Items.IRON_NUGGET) == 17,
                    "T8: carried stack did not arrive in the player's inventory");

            var arrow = scene.add(new Arrow(scene.level, stackPosition.x, stackPosition.y, stackPosition.z,
                    new ItemStack(Items.ARROW), null));
            arrow.inGround = true;
            test.assertTrue(scene.hitEntity(user, PlunderKind.ITEMS, arrow).isRemoved() && !arrow.isRemoved(),
                    "T8: plunder recovered an unpickable arrow");
            arrow.pickup = AbstractArrow.Pickup.ALLOWED;
            var pickedArrow = scene.hitEntity(user, PlunderKind.ITEMS, arrow);
            test.assertTrue(arrow.isRemoved() && pickedArrow.getCarriedItem().is(Items.ARROW),
                    "T8: a pickable arrow in ground should travel back as an arrow item");
            tick(pickedArrow, 50);

            for (int slot = 0; slot < user.player.getInventory().items.size(); slot++) {
                user.player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            var overflow = scene.hitEntity(user, PlunderKind.ITEMS,
                    scene.drop(scene.point(4.5, 5, 2.5), Items.GOLD_NUGGET, 11));
            tick(overflow, 50);
            test.assertTrue(overflow.isRemoved() && scene.droppedCount(user.player.position(), Items.GOLD_NUGGET) == 11,
                    "T8: a full inventory must drop the remaining stack at the user's feet");

            var mob = scene.spawn(EntityType.ZOMBIE, scene.point(7.5, 5, 4.5));
            mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SHOVEL));
            var held = scene.hitEntity(user, PlunderKind.ITEMS, mob);
            test.assertTrue(mob.getMainHandItem().isEmpty() && held.getCarriedItem().is(Items.IRON_SHOVEL),
                    "T8: plunder did not carry away the creature's main-hand item");

            var sheep = scene.spawn(EntityType.SHEEP, scene.point(9.5, 5, 4.5));
            var wool = scene.hitEntity(user, PlunderKind.ITEMS, sheep);
            test.assertTrue(sheep.isSheared() && wool.getCarriedItem().is(Items.WHITE_WOOL)
                            && wool.getCarriedItem().getCount() >= 1 && wool.getCarriedItem().getCount() <= 3,
                    "T8: plunder did not shear the sheep into the returning bubble");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t09MoisturePermissionPlacementSplashAndDehydration(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            scene.allowEdits(false);
            BlockPos source = scene.put(4, 5, 3, Blocks.WATER);
            var denied = scene.hitBlock(user, PlunderKind.MOISTURE, source, 0.9);
            test.assertTrue(denied.isRemoved() && denied.getCarriedLiquid() == Liquid.NONE
                            && scene.level.getFluidState(source).isSource(),
                    "T9/X6: denied moisture capture must leave the sole source in the world");

            scene.allowEdits(true);
            var water = scene.hitBlock(user, PlunderKind.MOISTURE, source, 0.9);
            test.assertTrue(water.getCarriedLiquid() == Liquid.WATER && scene.level.getBlockState(source).isAir(),
                    "T9: allowed capture must move the source into the bubble");
            BlockPos support = scene.put(7, 4, 3, Blocks.STONE);
            water.setPos(Vec3.atBottomCenterOf(support.above()));
            water.pop();
            test.assertTrue(water.isRemoved() && scene.level.getFluidState(support.above()).is(FluidTags.WATER)
                            && scene.level.getFluidState(support.above()).isSource(),
                    "T9: releasing against a face did not place a source on that face");

            var splash = scene.hitBlock(user, PlunderKind.MOISTURE, support.above(), 0.9);
            Vec3 inAir = scene.point(7.5, 7.5, 3.5);
            var drying = scene.spawn(EntityType.PIG, inAir.add(0.5, 0, 0));
            drying.igniteForTicks(160);
            splash.setPos(inAir);
            splash.pop();
            test.assertTrue(scene.level.getFluidState(BlockPos.containing(inAir)).isEmpty() && !drying.isOnFire()
                            && scene.level.getFluidState(support.above()).isEmpty(),
                    "T9: an airborne water release must splash and extinguish without placing a source");

            float health = drying.getHealth();
            var dehydration = scene.hitEntity(user, PlunderKind.MOISTURE, drying);
            test.assertTrue(dehydration.getRemainingTicks() == 100 && drying.getHealth() == health - 2
                            && drying.hasEffect(MobEffects.WEAKNESS) && drying.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "T9: creature dehydration must deal two damage and apply Weakness and Slowness");
            dehydration.pop();
            test.assertTrue(!drying.hasEffect(MobEffects.WEAKNESS) && !drying.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "T9: moisture effects survived their bubble");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t10OxygenDrowningFireAndAirDelivery(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            var creature = scene.spawn(EntityType.PIG, scene.point(4.5, 5, 4.5));
            creature.setAirSupply(241);
            float health = creature.getHealth();
            var oxygen = scene.hitEntity(user, PlunderKind.OXYGEN, creature);
            test.assertTrue(oxygen.getRemainingTicks() == 80 && creature.getAirSupply() == 0,
                    "T10: oxygen plunder did not empty a breathing creature's air");
            creature.baseTick();
            test.assertTrue(creature.getAirSupply() < 0, "T10: oxygen recovered from breathable air");
            for (int i = 1; i < 20; i++) {
                creature.baseTick();
            }
            test.assertTrue(creature.getHealth() == health - 2 && creature.getAirSupply() == 0,
                    "T10: oxygen theft did not use vanilla drowning cadence");
            tick(oxygen, 80);
            test.assertTrue(oxygen.isRemoved() && creature.getAirSupply() == 241,
                    "T10: oxygen did not return on expiry");

            scene.allowEdits(true);
            scene.put(7, 4, 4, Blocks.NETHERRACK);
            BlockPos fire = scene.put(7, 5, 4, Blocks.FIRE);
            var flame = scene.hitBlock(user, PlunderKind.OXYGEN, fire, -0.1);
            test.assertTrue(flame.carriesFire() && scene.level.getBlockState(fire).isAir(),
                    "T10: oxygen bubble failed to remove and carry the flame");
            flame.setPos(creature.position());
            flame.pop();
            test.assertTrue(creature.getRemainingFireTicks() == 160, "T10: stored fire did not ignite the recipient");

            BlockPos feet = scene.put(5, 5, 7, Blocks.WATER);
            scene.put(5, 6, 7, Blocks.WATER);
            user.player.moveTo(Vec3.atBottomCenterOf(feet));
            user.player.baseTick();
            test.assertTrue(user.player.isEyeInFluid(FluidTags.WATER), "T10: owner isn't submerged in the fixture");
            user.player.setAirSupply(20);
            var air = scene.launch(user, PlunderKind.OXYGEN, user.player.position().add(0, 3, 0), UP, false);
            air.tick();
            test.assertTrue(air.getPhase() == Phase.RETURNING, "T10: oxygen bubble did not collect breathable air");
            tick(air, 30);
            test.assertTrue(air.isRemoved() && user.player.getAirSupply() == user.player.getMaxAirSupply(),
                    "T10: returning oxygen did not refill the submerged user's air");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t11HeatFreezingPermissionAndIgnition(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            BlockPos water = scene.put(4, 5, 3, Blocks.WATER);
            scene.allowEdits(false);
            test.assertTrue(scene.hitBlock(user, PlunderKind.HEAT, water, 0.9).isRemoved()
                            && scene.level.getBlockState(water).is(Blocks.WATER),
                    "T11: heat plunder froze water without permission");
            scene.allowEdits(true);
            var waterHeat = scene.hitBlock(user, PlunderKind.HEAT, water, 0.9);
            BlockPos lava = scene.put(7, 5, 3, Blocks.LAVA);
            var lavaHeat = scene.hitBlock(user, PlunderKind.HEAT, lava, 0.9);
            test.assertTrue(waterHeat.isCarrying() && scene.level.getBlockState(water).is(Blocks.ICE)
                            && lavaHeat.isCarrying() && scene.level.getBlockState(lava).is(Blocks.OBSIDIAN),
                    "T11: heat plunder failed to convert permitted water and lava sources");

            var cold = scene.spawn(EntityType.PIG, scene.point(4.5, 5, 6.5));
            cold.setTicksFrozen(7);
            var heat = scene.hitEntity(user, PlunderKind.HEAT, cold);
            test.assertTrue(heat.getRemainingTicks() == 100 && cold.getTicksFrozen() == cold.getTicksRequiredToFreeze(),
                    "T11: a creature hit did not apply full freeze for 100 ticks");
            var warm = scene.spawn(EntityType.PIG, scene.point(8.5, 5, 6.5));
            heat.setPos(warm.position());
            heat.pop();
            test.assertTrue(cold.getTicksFrozen() == 7 && warm.getRemainingFireTicks() == 80,
                    "T11: released heat failed to restore freezing and ignite the contacted recipient");

            tick(lavaHeat, 599);
            test.assertTrue(!lavaHeat.isRemoved(), "T4: full-duration cargo popped before tick 600");
            lavaHeat.tick();
            test.assertTrue(lavaHeat.isRemoved(), "T4: full-duration cargo survived tick 600");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t12GasTransferCloudAndExcludedEffects(GameTestHelper test) {
        try (User user = new User(test); Scene scene = new Scene(test)) {
            var donor = scene.spawn(EntityType.PIG, scene.point(4.5, 5, 2.5));
            donor.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 150, 1));
            donor.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1));
            donor.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 90));
            test.assertTrue(donor.hasEffect(ModStatusEffects.BLEEDING), "T12: core status fixture");
            var gas = scene.hitEntity(user, PlunderKind.GAS, donor);
            test.assertTrue(gas.isCarrying() && gas.getGasColor() != 0 && !donor.hasEffect(MobEffects.MOVEMENT_SPEED)
                            && donor.hasEffect(MobEffects.NIGHT_VISION) && donor.hasEffect(ModStatusEffects.BLEEDING),
                    "T12: gas must take finite ordinary effects while preserving infinite and core effects");

            var recipient = scene.spawn(EntityType.PIG, scene.point(7.5, 5, 2.5));
            gas.setPos(recipient.position());
            gas.pop();
            var speed = recipient.getEffect(MobEffects.MOVEMENT_SPEED);
            test.assertTrue(speed != null && speed.getDuration() == 150 && speed.getAmplifier() == 1,
                    "T12: contact release did not transfer the original effect");

            Vec3 cloudOrigin = scene.point(4.5, 8, 5.5);
            var cloud = scene.add(new AreaEffectCloud(scene.level, cloudOrigin.x, cloudOrigin.y, cloudOrigin.z));
            cloud.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60));
            cloud.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1));
            var collected = scene.hitEntity(user, PlunderKind.GAS, cloud);
            var leftover = ((PlunderCloudAccess) cloud).softAndWet$getPotionContents().customEffects();
            test.assertTrue(collected.isCarrying() && !cloud.isRemoved() && leftover.size() == 1
                            && leftover.getFirst().getEffect().equals(MobEffects.NIGHT_VISION),
                    "T12: plunder did not extract the cloud's finite effect while preserving its infinite effect");
            Vec3 release = scene.point(8.5, 8, 5.5);
            collected.setPos(release);
            collected.pop();
            var clouds = scene.level.getEntitiesOfClass(AreaEffectCloud.class, new AABB(release, release).inflate(0.5),
                    PlunderContents::isPlunderedGas);
            test.assertTrue(clouds.size() == 1 && clouds.getFirst().getRadius() == 2.0F
                            && clouds.getFirst().getDuration() == 100,
                    "T12: the airborne pop must release a two-block effect cloud for 100 ticks");
            var released = clouds.getFirst();
            scene.entities.add(released);
            var cloudTarget = scene.spawn(EntityType.PIG, release.add(0, 0, 0.5));
            user.player.moveTo(release.add(0, 0, -0.5));
            for (int i = 0; i < 5; i++) {
                scene.level.tickNonPassenger(released);
            }
            test.assertTrue(cloudTarget.hasEffect(MobEffects.SLOW_FALLING)
                            && !user.player.hasEffect(MobEffects.SLOW_FALLING),
                    "T12: the released cloud did not transfer gas with the owner exclusion");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void t22PlunderNbtRoundTripAndOwnerlessRelease(GameTestHelper test) {
        try (Scene scene = new Scene(test)) {
            CompoundTag savedItem;
            CompoundTag savedLiquid;
            Vec3 itemPosition;
            try (User user = new User(test)) {
                var dropped = scene.drop(scene.point(5.5, 5, 4.5), Items.COPPER_INGOT, 19);
                var item = scene.hitEntity(user, PlunderKind.ITEMS, dropped);
                BlockPos source = scene.put(8, 5, 4, Blocks.WATER);
                scene.allowEdits(true);
                var liquid = scene.hitBlock(user, PlunderKind.MOISTURE, source, 0.9);
                var loadedItem = scene.load(scene.saveAndUnload(item));
                var loadedLiquid = scene.load(scene.saveAndUnload(liquid));
                test.assertTrue(dropped.isRemoved() && loadedItem.getCarriedItem().is(Items.COPPER_INGOT)
                                && loadedItem.getCarriedItem().getCount() == 19 && loadedItem.getPhase() == Phase.RETURNING
                                && loadedItem.getOwner() == user.player && loadedLiquid.getOwner() == user.player
                                && loadedLiquid.getCarriedLiquid() == Liquid.WATER && loadedLiquid.isCarrying()
                                && scene.level.getFluidState(source).isEmpty(),
                        "T22: owning-player reload failed to preserve the item and liquid cargo");
                itemPosition = loadedItem.position();
                test.assertTrue(scene.droppedCount(itemPosition, Items.COPPER_INGOT) == 0,
                        "T22: save/load duplicated the carried stack before release");
                savedItem = scene.saveAndUnload(loadedItem);
                savedLiquid = scene.saveAndUnload(loadedLiquid);
            }
            var orphanItem = scene.load(savedItem);
            var orphanLiquid = scene.load(savedLiquid);
            test.assertTrue(orphanItem.getOwner() == null && orphanLiquid.getOwner() == null,
                    "T22: players should be absent when the saved bubbles reload");
            orphanItem.tick();
            orphanLiquid.tick();
            orphanItem.pop();
            test.assertTrue(orphanItem.isRemoved() && orphanLiquid.isRemoved()
                            && scene.droppedCount(itemPosition, Items.COPPER_INGOT) == 19,
                    "T22/X7: the saved stack must drop in place exactly once with its owner absent");
        }
        test.succeed();
    }

    private static void assertDrag(GameTestHelper test, LivingEntity entity, Vec3 standing, float friction) {
        entity.moveTo(standing);
        entity.setOnGround(true);
        entity.setDeltaMovement(0.3, 0, 0);
        entity.travel(Vec3.ZERO);
        test.assertTrue(Math.abs(entity.getDeltaMovement().x - 0.3 * friction * 0.91) < 1.0E-5,
                "T6: expected surface friction " + friction + ", velocity is " + entity.getDeltaMovement().x);
    }

    private static float pitch(int order) {
        return (order + 1) / 100.0F;
    }

    private static void tick(PlunderBubbleEntity bubble, int count) {
        for (int i = 0; i < count && !bubble.isRemoved(); i++) {
            bubble.tick();
        }
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper test;
        private final ServerLevel level;
        private final List<Entity> entities = new ArrayList<>();
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        private final GameRules.BooleanValue edits;
        private final boolean oldEdits;

        private Scene(GameTestHelper test) {
            this.test = test;
            level = test.getLevel();
            edits = level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
            oldEdits = edits.get();
        }

        private Vec3 point(double x, double y, double z) {
            return test.absoluteVec(new Vec3(x, y, z));
        }

        private void allowEdits(boolean on) {
            edits.set(on, level.getServer());
        }

        private BlockPos put(int x, int y, int z, Block block) {
            BlockPos pos = test.absolutePos(new BlockPos(x, y, z));
            blocks.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            return pos;
        }

        private <T extends Entity> T add(T entity) {
            test.assertTrue(level.addFreshEntity(entity), "Could not add plunder fixture: " + entity.getType());
            entities.add(entity);
            return entity;
        }

        private <T extends Entity> T spawn(EntityType<T> type, Vec3 position) {
            T entity = type.create(level);
            if (entity == null) {
                throw new IllegalStateException("Could not create " + type);
            }
            entity.moveTo(position);
            entity.setNoGravity(true);
            return add(entity);
        }

        private ItemEntity drop(Vec3 position, Item item, int count) {
            var stack = new ItemEntity(level, position.x, position.y, position.z, new ItemStack(item, count));
            stack.setNoPickUpDelay();
            return add(stack);
        }

        private int droppedCount(Vec3 position, Item item) {
            var nearby = level.getEntitiesOfClass(ItemEntity.class, new AABB(position, position).inflate(0.4),
                    entity -> entity.getItem().is(item));
            entities.addAll(nearby);
            return nearby.stream().mapToInt(entity -> entity.getItem().getCount()).sum();
        }

        private PlunderBubbleEntity launch(User user, PlunderKind kind, Vec3 origin, Vec3 direction, boolean spread) {
            return add(PlunderBubbleEntity.launch(user.player, origin, direction, kind, spread));
        }

        private PlunderBubbleEntity hitEntity(User user, PlunderKind kind, Entity target) {
            Vec3 origin = target.position().add(0, target.getBbHeight() / 2.0 - 0.2, 0);
            user.aim(EAST);
            var bubble = launch(user, kind, origin, EAST, false);
            bubble.tick();
            return bubble;
        }

        private PlunderBubbleEntity hitBlock(User user, PlunderKind kind, BlockPos pos, double yOffset) {
            user.aim(DOWN);
            var bubble = launch(user, kind, Vec3.atBottomCenterOf(pos).add(0, yOffset, 0), DOWN, false);
            bubble.tick();
            return bubble;
        }

        private CompoundTag saveAndUnload(PlunderBubbleEntity bubble) {
            var tagged = new CompoundTag();
            test.assertTrue(bubble.save(tagged), "Could not save the carrying bubble with its entity type");
            bubble.discard();
            return tagged;
        }

        private PlunderBubbleEntity load(CompoundTag tagged) {
            Entity loaded = EntityType.create(tagged, level).orElseThrow();
            return add((PlunderBubbleEntity) loaded);
        }

        @Override
        public void close() {
            entities.forEach(Entity::discard);
            blocks.forEach(level::setBlockAndUpdate);
            allowEdits(oldEdits);
        }
    }
}
