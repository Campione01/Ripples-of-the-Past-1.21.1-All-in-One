package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.net.MorphAbilityPayload.Cue;
import rotp.addons.twoh.net.MorphAbilityPayload.Effect;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphCombatAbilityGameTests {
    private static final Vec3 CAST_POSITION = new Vec3(0.5, 1, 0.5);
    private static final Vec3 TARGET_POSITION = new Vec3(4.5, 1, 0.5);

    private MorphCombatAbilityGameTests() {}

    @GameTest(template = "empty", batch = "m4Beam", timeoutTicks = 120)
    public static void guardianBeamLocksForEightyTicksAndDealsBothHits(GameTestHelper helper) {
        ServerPlayer guardian = guardianAtStart(helper);
        Cow target = cowAt(helper, TARGET_POSITION);
        MorphAbilityFixtures.aim(guardian, target.getEyePosition());
        helper.assertTrue(guardian.hasLineOfSight(target), "Guardian beam fixture began with an obstructed target");
        var packets = recordEffects(helper, guardian);
        helper.assertTrue(MorphAbilityService.cast(guardian, 0), "Guardian beam did not start on the aimed target");
        MorphAbilityFixtures.aim(guardian, guardian.getEyePosition().add(-1, 0, 0));
        helper.runAfterDelay(79, () -> helper.assertTrue(target.getHealth() == 30,
                "Guardian beam damaged the target before the 80-tick lock expired"));
        helper.runAfterDelay(81, () -> {
            helper.assertTrue(target.getHealth() == 18, "Guardian beam did not deal 6 magic plus 6 native attack damage");
            var end = packets.getLast();
            helper.assertTrue(end.cue() == Cue.BEAM_END && end.durationTicks() == 0 && !end.isBeamCancelled(),
                    "Guardian beam did not send a normal ending after completing the lock");
            var damage = target.getLastDamageSource();
            helper.assertTrue(damage != null && damage.is(DamageTypes.PLAYER_ATTACK) && damage.getEntity() == guardian,
                    "Guardian beam lost the original caster or the native attack component");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4BeamDragonHead", timeoutTicks = 120)
    public static void guardianBeamTracksAimedDragonHeadAndDealsBothHits(GameTestHelper helper) {
        ServerPlayer guardian = morphAtStart(helper, EntityType.GUARDIAN);
        var dragon = aimAtDragonHead(helper, guardian);
        var packets = recordEffects(helper, guardian);
        float before = dragon.getHealth();
        Vec3 start = dragon.head.getBoundingBox().getCenter();
        helper.assertTrue(MorphAbilityService.cast(guardian, 0), "Guardian beam ignored the exposed dragon head");
        helper.assertValueEqual(packets.getFirst(), new Effect(Cue.BEAM_START, guardian.getId(), -1,
                guardian.getEyePosition(), start, 80), "Guardian beam start must send the head position without a target id");

        MorphAbilityFixtures.aim(guardian, guardian.getEyePosition().add(-1, 0, 0));
        dragon.head.setPos(dragon.head.position().add(0, 0, 2));
        Vec3 progress = dragon.head.getBoundingBox().getCenter();
        helper.runAfterDelay(78, () -> {
            helper.assertTrue(dragon.hits.isEmpty(), "Guardian beam hit the head before the lock expired");
            helper.assertValueEqual(packets.size(), 16, "Guardian beam start and progress packet count");
            for (int i = 1; i < packets.size(); i++) {
                helper.assertValueEqual(packets.get(i), new Effect(Cue.BEAM_PROGRESS, guardian.getId(), -1,
                        guardian.getEyePosition(), progress, 80 - 5 * i), "Guardian beam progress at step " + i);
            }
            dragon.head.setPos(dragon.head.position().add(0, 1, 0));
        });
        helper.runAfterDelay(81, () -> {
            helper.assertValueEqual(packets.size(), 17, "Guardian beam must send exactly one terminal cue");
            helper.assertValueEqual(packets.getLast(), new Effect(Cue.BEAM_END, guardian.getId(), -1,
                    guardian.getEyePosition(), dragon.head.getBoundingBox().getCenter(), 0),
                    "Guardian beam end must follow the head without a target id");
            helper.assertTrue(dragon.hits.size() == 2 && dragon.hits.getFirst().part() == dragon.head
                            && dragon.hits.getLast().part() == dragon.head && before - dragon.getHealth() == 12,
                    "Guardian beam must land both full hits on the locked head");
            var magic = dragon.hits.getFirst().source();
            var attack = dragon.hits.getLast().source();
            helper.assertTrue(magic.is(DamageTypes.INDIRECT_MAGIC) && magic.getEntity() == guardian
                            && attack.is(DamageTypes.PLAYER_ATTACK) && attack.getEntity() == guardian,
                    "Guardian beam lost its magic or attack source on the dragon head");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4BeamCancelled", timeoutTicks = 120)
    public static void guardianBeamSyncCancelsWhenTheFormIsCleared(GameTestHelper helper) {
        ServerPlayer guardian = guardianAtStart(helper);
        Cow target = cowAt(helper, TARGET_POSITION);
        MorphAbilityFixtures.aim(guardian, target.getEyePosition());
        var packets = recordEffects(helper, guardian);
        helper.assertTrue(MorphAbilityService.cast(guardian, 0), "Guardian cancel fixture could not start the lock");

        helper.runAfterDelay(12, () -> {
            helper.assertValueEqual(packets.stream().map(Effect::cue).toList(),
                    List.of(Cue.BEAM_START, Cue.BEAM_PROGRESS, Cue.BEAM_PROGRESS), "Guardian beam start and progress cues");
            helper.assertValueEqual(packets.stream().map(Effect::durationTicks).toList(),
                    List.of(80, 75, 70), "Guardian beam remaining lock ticks");
            helper.assertTrue(ConversionMorphs.clear(guardian), "Guardian cancel fixture could not clear the form");
        });
        helper.runAfterDelay(14, () -> {
            helper.assertValueEqual(packets.size(), 4, "Guardian beam did not send exactly one terminal cue");
            var end = packets.getLast();
            helper.assertTrue(end.isBeamCancelled() && end.casterEntityId() == guardian.getId(),
                    "Guardian beam cancellation did not send the stop cue for its caster");
        });
        helper.runAfterDelay(81, () -> {
            helper.assertValueEqual(packets.size(), 4, "Guardian beam sent more cues after cancellation");
            helper.assertValueEqual(target.getHealth(), 30.0F, "Cancelled guardian beam damaged its target");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4BeamNewWall", timeoutTicks = 120)
    public static void guardianBeamRechecksWallAtImpact(GameTestHelper helper) {
        ServerPlayer guardian = guardianAtStart(helper);
        guardian.setPos(guardian.position().add(0, 8, 0));
        Cow target = cowAt(helper, TARGET_POSITION.add(0, 8, 0));
        MorphAbilityFixtures.aim(guardian, target.getEyePosition());
        helper.assertTrue(guardian.hasLineOfSight(target), "Guardian beam fixture began with an obstructed target");
        helper.assertTrue(MorphAbilityService.cast(guardian, 0), "Guardian could not start the lock before the wall appeared");
        helper.runAfterDelay(20, () -> {
            var level = helper.getLevel();
            var wall = BlockPos.containing(guardian.getEyePosition().lerp(target.getEyePosition(), 0.5));
            var previous = level.getBlockState(wall);
            MorphAbilityGameTests.cleanup(helper, () -> level.setBlockAndUpdate(wall, previous));
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            helper.assertTrue(!guardian.hasLineOfSight(target), "The wall fixture did not obstruct the beam");
        });
        helper.runAfterDelay(79, () -> helper.assertTrue(!guardian.hasLineOfSight(target), "Guardian wall lost occlusion before impact"));
        helper.runAfterDelay(81, () -> {
            helper.assertTrue(target.getHealth() == 30, "Guardian beam damaged its locked target through a new wall");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4BeamExistingFrames", timeoutTicks = 120)
    public static void guardianBeamPreservesExistingHurtCooldown(GameTestHelper helper) {
        ServerPlayer guardian = guardianAtStart(helper);
        Cow target = cowAt(helper, TARGET_POSITION);
        MorphAbilityFixtures.aim(guardian, target.getEyePosition());
        helper.assertTrue(guardian.hasLineOfSight(target), "Guardian beam fixture began with an obstructed target");
        helper.assertTrue(MorphAbilityService.cast(guardian, 0), "Guardian beam did not start");
        helper.runAfterDelay(78, () -> helper.assertTrue(target.hurt(target.damageSources().generic(), 8)
                        && target.getHealth() == 22 && target.invulnerableTime > 10,
                "The unrelated hit did not start the target's existing hurt cooldown"));
        helper.runAfterDelay(81, () -> {
            helper.assertTrue(target.getHealth() == 22 && target.invulnerableTime > 10,
                    "Guardian beam bypassed an unrelated hit's active hurt cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4Sonic")
    public static void wardenSonicBoomPiercesWallAndAppliesDarkness(GameTestHelper helper) {
        ServerPlayer warden = morphAtStart(helper, EntityType.WARDEN);
        Cow target = cowAt(helper, TARGET_POSITION);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.5);
        placeWall(helper);
        MorphAbilityFixtures.aim(warden, target.getEyePosition());
        helper.assertTrue(!warden.hasLineOfSight(target), "The wall fixture did not obstruct line of sight");

        ServerPlayer observer = new TwohMockPlayer(helper);
        observer.setPos(helper.absoluteVec(new Vec3(0.5, 1, 3.5)));
        helper.getLevel().addNewPlayer(observer);
        var server = helper.getLevel().getServer();
        boolean previousPvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            helper.assertTrue(MorphAbilityService.cast(warden, 0), "Warden sonic boom did not cast");
            helper.assertTrue(target.getHealth() == 20, "Warden sonic boom did not deal 10 damage through the wall");
            var source = target.getLastDamageSource();
            helper.assertTrue(source != null && source.is(DamageTypes.SONIC_BOOM) && source.getEntity() == warden,
                    "Warden sonic boom used the wrong damage type or lost the caster");
            Vec3 direction = target.getEyePosition().subtract(warden.position().add(0, 1.6, 0)).normalize();
            Vec3 expected = new Vec3(0.4F * 0.5 + direction.x * 1.25, direction.y * 0.25, direction.z * 1.25);
            helper.assertTrue(target.getDeltaMovement().distanceTo(expected) < 1.0e-6,
                    "Warden sonic boom did not apply the native resistance-scaled knockback");
            if (MorphAbilityService.snapshot(warden).secondary() != null) {
                helper.assertTrue(!observer.hasEffect(MobEffects.DARKNESS),
                        "M4 Warden sonic boom duplicated the separate darkness ability");
                helper.assertTrue(MorphAbilityService.cast(warden, 1), "M4 Warden darkness slot refused its valid cast");
            }
            var darkness = observer.getEffect(MobEffects.DARKNESS);
            helper.assertTrue(darkness != null && darkness.getDuration() == 260 && darkness.getAmplifier() == 0,
                    "Warden sonic boom did not apply the 260-tick darkness pulse to a nearby player");
        } finally {
            server.setPvpAllowed(previousPvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4SonicDragonHead")
    public static void wardenSonicBoomHitsAimedDragonHead(GameTestHelper helper) {
        ServerPlayer warden = morphAtStart(helper, EntityType.WARDEN);
        var dragon = aimAtDragonHead(helper, warden);
        var packets = recordEffects(helper, warden);
        float before = dragon.getHealth();
        helper.assertTrue(MorphAbilityService.cast(warden, 0), "Warden sonic boom did not cast");
        helper.assertTrue(dragon.hits.size() == 1 && dragon.hits.getFirst().part() == dragon.head
                        && before - dragon.getHealth() == 10,
                "Warden sonic boom must land once at full damage on the aimed head");
        var source = dragon.hits.getFirst().source();
        helper.assertTrue(source.is(DamageTypes.SONIC_BOOM) && source.getEntity() == warden,
                "Warden sonic boom lost its native damage type or caster on the dragon head");
        helper.assertTrue(packets.size() == 1 && packets.getFirst().cue() == Cue.SONIC_BOOM
                        && packets.getFirst().targetEntityId() >= 0
                        && packets.getFirst().to().equals(dragon.head.getBoundingBox().getCenter()),
                "Sonic boom must signal a hit at the exposed head");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4SonicCanceled")
    public static void wardenSonicBoomDoesNotPushAfterCanceledDamage(GameTestHelper helper) {
        ServerPlayer warden = morphAtStart(helper, EntityType.WARDEN);
        Cow target = cowAt(helper, TARGET_POSITION);
        MorphAbilityFixtures.aim(warden, target.getEyePosition());
        AtomicBoolean canceled = new AtomicBoolean();
        Consumer<LivingIncomingDamageEvent> deny = event -> {
            if (event.getEntity() == target && event.getSource().is(DamageTypes.SONIC_BOOM)) {
                canceled.set(true);
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            helper.assertTrue(MorphAbilityService.cast(warden, 0) && canceled.get(),
                    "Warden sonic boom did not reach the native damage protection");
            helper.assertTrue(target.getHealth() == 30 && target.getDeltaMovement().equals(Vec3.ZERO),
                    "Warden sonic boom displaced its target after damage was canceled");
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4Roar")
    public static void ravagerRoarDamagesAndPushesOnlyInRangeNonIllagers(GameTestHelper helper) {
        ServerPlayer ravager = morphAtStart(helper, EntityType.RAVAGER);
        Cow target = cowAt(helper, new Vec3(2.5, 1, 0.5));
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        Cow outside = cowAt(helper, new Vec3(3.5, 1, 3.5));
        var illager = helper.spawnWithNoFreeWill(EntityType.PILLAGER, new Vec3(0.5, 1, 2.5));
        MorphAbilityGameTests.cleanup(helper, illager::discard);
        float illagerHealth = illager.getHealth();

        helper.assertTrue(MorphAbilityService.cast(ravager, 0), "Ravager roar did not cast");
        helper.assertTrue(target.getHealth() == 24, "Ravager roar did not deal 6 damage to a nearby target");
        var source = target.getLastDamageSource();
        helper.assertTrue(source != null && source.is(DamageTypes.MOB_ATTACK) && source.getEntity() == ravager,
                "Ravager roar lost its native damage type or player ownership");
        helper.assertTrue(target.getDeltaMovement().distanceTo(new Vec3(2, 0.2, 0)) < 1.0e-6,
                "Ravager roar did not apply the native distance-scaled strong knockback");
        helper.assertTrue(outside.getHealth() == 30 && outside.getDeltaMovement().equals(Vec3.ZERO),
                "Ravager roar hit a target outside the four-block radius");
        helper.assertTrue(illager.getHealth() == illagerHealth && illager.getDeltaMovement().equals(Vec3.ZERO),
                "Ravager roar affected an excluded illager");
        helper.succeed();
    }

    private static ObservedDragon aimAtDragonHead(GameTestHelper helper, ServerPlayer caster) {
        var level = helper.getLevel();
        caster.setPos(caster.position().add(0, 8, 0));
        var dragon = new ObservedDragon(level);
        dragon.removeFreeWill();
        dragon.setPos(caster.position().add(0, 12, 0));
        helper.assertTrue(level.addFreshEntity(dragon), "Could not register the dragon and its parts");
        MorphAbilityGameTests.cleanup(helper, dragon::discard);
        // Parts have no separate level-join event. Keep them in this fixture for the entire lock.
        var isolation = TwohTestIsolation.of(helper).allow(dragon);
        for (var part : dragon.getSubEntities()) {
            isolation.allow(part);
            part.setPos(dragon.position());
        }
        dragon.head.setPos(caster.getEyePosition().add(4, -0.5, 0));
        MorphAbilityFixtures.aim(caster, dragon.head.getBoundingBox().getCenter());
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
            codec.encode(wire, new ActionTarget(dragon.head));
            LivingComponentAction.getComponent(caster).entityAim.setTargetFromClient(codec.decode(wire), level);
        } finally {
            wire.release();
        }
        return dragon;
    }

    private record DragonHit(EnderDragonPart part, DamageSource source) {}

    private static final class ObservedDragon extends EnderDragon {
        private final List<DragonHit> hits = new ArrayList<>();

        ObservedDragon(ServerLevel level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        @Override
        public void aiStep() {
            // Only the test moves the head during the 80-tick lock.
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
            hits.add(new DragonHit(part, source));
            return super.hurt(part, source, damage);
        }
    }

    private static List<Effect> recordEffects(GameTestHelper helper, ServerPlayer caster) {
        List<Effect> packets = new ArrayList<>();
        var restore = MorphAbilityService.observeEffects((viewer, effect) -> {
            if (viewer == caster && effect.casterEntityId() == caster.getId()) {
                packets.add(effect);
            }
        });
        MorphAbilityGameTests.cleanup(helper, restore);
        return packets;
    }

    private static ServerPlayer guardianAtStart(GameTestHelper helper) {
        // GameTest encloses the one-block empty template in barriers. Open the beam's path.
        helper.setBlock(0, 2, 0, Blocks.AIR);
        helper.setBlock(1, 1, 0, Blocks.AIR);
        helper.setBlock(1, 2, 0, Blocks.AIR);
        return morphAtStart(helper, EntityType.GUARDIAN);
    }

    private static ServerPlayer morphAtStart(GameTestHelper helper, EntityType<?> species) {
        ServerPlayer player = MorphAbilityFixtures.morph(helper, species);
        player.setPos(helper.absoluteVec(CAST_POSITION));
        player.setNoGravity(true);
        return player;
    }

    private static Cow cowAt(GameTestHelper helper, Vec3 position) {
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, position);
        MorphAbilityGameTests.cleanup(helper, cow::discard);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
        cow.setHealth(30);
        return cow;
    }

    private static void placeWall(GameTestHelper helper) {
        helper.setBlock(2, 1, 0, Blocks.STONE);
        helper.setBlock(2, 2, 0, Blocks.STONE);
        helper.setBlock(2, 3, 0, Blocks.STONE);
    }
}
