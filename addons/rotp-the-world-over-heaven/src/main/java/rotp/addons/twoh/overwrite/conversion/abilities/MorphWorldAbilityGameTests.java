package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphWorldAbilityGameTests {
    private MorphWorldAbilityGameTests() {}

    @GameTest(template = "empty", batch = "morphWorld", timeoutTicks = 45)
    public static void morphCreeperUsesNativeFuseAndChargedRadius(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer normal = placedMorph(helper, EntityType.CREEPER, origin);
        ServerPlayer charged = placedMorph(helper, EntityType.CREEPER, origin.add(0, 0, 16));
        var lightning = EntityType.LIGHTNING_BOLT.create(level);
        if (lightning == null) {
            helper.fail("Could not create the lightning fixture");
            return;
        }
        NeoForge.EVENT_BUS.post(new EntityStruckByLightningEvent(charged, lightning));

        List<Blast> blasts = new ArrayList<>();
        Consumer<EntityMobGriefingEvent> preventGrief = event -> {
            if (event.getEntity() == normal || event.getEntity() == charged) {
                event.setCanGrief(false);
            }
        };
        Consumer<ExplosionEvent.Detonate> observe = event -> {
            var explosion = event.getExplosion();
            if (explosion.getDirectSourceEntity() == normal || explosion.getDirectSourceEntity() == charged) {
                var actor = explosion.getDirectSourceEntity();
                boolean attributed = explosion.damageSource.getEntity() == actor
                        && explosion.damageSource.getDirectEntity() == actor
                        && explosion.damageSource.is(DamageTypeTags.IS_EXPLOSION);
                blasts.add(new Blast(actor == charged, level.getGameTime(), explosion.radius(),
                        attributed, event.getAffectedEntities().contains(actor), explosion.getBlockInteraction()));
            }
        };
        NeoForge.EVENT_BUS.addListener(preventGrief);
        NeoForge.EVENT_BUS.addListener(observe);
        afterTest(helper, () -> {
            NeoForge.EVENT_BUS.unregister(observe);
            NeoForge.EVENT_BUS.unregister(preventGrief);
        });
        float normalHealth = normal.getHealth();
        float chargedHealth = charged.getHealth();
        long armed = level.getGameTime();
        helper.assertTrue(MorphAbilityService.cast(normal, 0) && MorphAbilityService.cast(charged, 0),
                "Creeper casts did not arm both fuses");
        helper.runAfterDelay(29, () -> helper.assertTrue(blasts.isEmpty(),
                "M4_CREEPER_FUSE: a native blast happened before 30 ticks"));
        helper.runAfterDelay(32, () -> {
            List<Blast> actual = blasts.stream().sorted(Comparator.comparing(Blast::charged)).toList();
            helper.assertValueEqual(actual, List.of(
                    new Blast(false, armed + 30, 3, true, false, Explosion.BlockInteraction.KEEP),
                    new Blast(true, armed + 30, 6, true, false, Explosion.BlockInteraction.KEEP)),
                    "M4_CREEPER_RADIUS: the two blasts need exact timing, radii, player attribution and protected blocks");
            helper.assertTrue(normal.getHealth() == normalHealth && charged.getHealth() == chargedHealth,
                    "Creeper casters lost health during a protected blast");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "morphWorld")
    public static void morphEndermanChecksVetoAndRedirectedLanding(GameTestHelper helper) {
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer enderman = placedMorph(helper, EntityType.ENDERMAN, origin);
        Vec3 landing = origin.add(5, 0, 0);
        Vec3 blocked = origin.add(8, 0, 0);
        var setBlock = blockPlacer(helper);
        setBlock.accept(BlockPos.containing(landing).below(), Blocks.STONE.defaultBlockState());
        setBlock.accept(BlockPos.containing(blocked).below(), Blocks.STONE.defaultBlockState());
        setBlock.accept(BlockPos.containing(blocked).above(), Blocks.BEDROCK.defaultBlockState());
        MorphAbilityFixtures.aim(enderman, landing.add(0, -0.02, 0));

        Consumer<EntityTeleportEvent.EnderEntity> cancel = event -> {
            if (event.getEntity() == enderman) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(cancel);
        try {
            helper.assertTrue(!MorphAbilityService.cast(enderman, 0) && enderman.position().equals(origin),
                    "M4_ENDER_TELEPORT_EVENT: canceled Ender teleport moved the player");
        } finally {
            NeoForge.EVENT_BUS.unregister(cancel);
        }

        Consumer<EntityTeleportEvent.EnderEntity> redirect = event -> {
            if (event.getEntity() == enderman) {
                event.setTargetX(blocked.x);
                event.setTargetY(blocked.y);
                event.setTargetZ(blocked.z);
            }
        };
        NeoForge.EVENT_BUS.addListener(redirect);
        try {
            helper.assertTrue(!MorphAbilityService.cast(enderman, 0) && enderman.position().equals(origin),
                    "M4_ENDER_TELEPORT_LANDING: redirected Ender teleport ignored the blocked headroom");
        } finally {
            NeoForge.EVENT_BUS.unregister(redirect);
        }

        helper.assertTrue(MorphAbilityService.cast(enderman, 0)
                        && enderman.position().distanceToSqr(landing) < 0.01,
                "M4_ENDER_TELEPORT_LOOK: Ender teleport missed the loaded floor under the crosshair");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morphWorld")
    public static void morphEvokerSpawnsOwnedLineAndSneakRings(GameTestHelper helper) {
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer lineCaster = placedMorph(helper, EntityType.EVOKER, origin);
        ServerPlayer ringCaster = placedMorph(helper, EntityType.EVOKER, origin);
        var setBlock = blockPlacer(helper);
        var pos = BlockPos.containing(origin);
        for (int x = -3; x <= 21; x++) {
            for (int z = -3; z <= 3; z++) {
                setBlock.accept(pos.offset(x, -1, z), Blocks.STONE.defaultBlockState());
            }
        }
        setBlock.accept(pos.east(), Blocks.STONE_SLAB.defaultBlockState());
        MorphAbilityFixtures.aim(lineCaster, lineCaster.getEyePosition().add(20, 0, 0));
        MorphAbilityFixtures.aim(ringCaster, ringCaster.getEyePosition().add(20, 0, 0));
        ringCaster.setShiftKeyDown(true);
        helper.assertTrue(MorphAbilityService.cast(lineCaster, 0) && MorphAbilityService.cast(ringCaster, 0),
                "Evoker casts did not spawn fangs");
        var fangs = helper.getLevel().getEntitiesOfClass(EvokerFangs.class, new AABB(origin, origin).inflate(22, 3, 4),
                fang -> fang.getOwner() == lineCaster || fang.getOwner() == ringCaster);
        afterTest(helper, () -> fangs.forEach(EvokerFangs::discard));
        var line = fangs.stream().filter(fang -> fang.getOwner() == lineCaster)
                .sorted(Comparator.comparingDouble(EvokerFangs::getX)).toList();
        var rings = fangs.stream().filter(fang -> fang.getOwner() == ringCaster).toList();
        helper.assertValueEqual(line.size(), 16, "M4_FANG_LINE_COUNT: default owned line count");
        for (int i = 0; i < line.size(); i++) {
            var fang = line.get(i);
            Vec3 expected = origin.add(1.25 * (i + 1), i == 0 ? 0.5 : 0, 0);
            helper.assertTrue(fang.position().distanceToSqr(expected) < 0.0025 && warmup(fang) == i,
                    "M4_FANG_ORDER: line fang " + i + " missed the vanilla landing or stagger");
        }
        helper.assertValueEqual(rings.size(), 13, "M4_FANG_RINGS: default sneak-circle count");
        helper.assertValueEqual(rings.stream().filter(fang -> inRing(fang, origin, 1.5, 0)).count(),
                5L, "M4_FANG_RINGS: inner ring");
        helper.assertValueEqual(rings.stream().filter(fang -> inRing(fang, origin, 2.5, 3)).count(),
                8L, "M4_FANG_RINGS: delayed outer ring");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4WorldEndermite")
    public static void morphEndermiteUsesBoundedChorusAttemptsAndSafeDismount(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 origin = sceneOrigin(helper);
        Vec3 landing = origin.add(4, 0, 0);
        Vec3 wet = origin.add(0, 0, 4);
        Vec3 far = origin.add(9, 0, 0);
        ServerPlayer caster = placedMorph(helper, EntityType.ENDERMITE, origin);
        var setBlock = blockPlacer(helper);
        for (Vec3 point : List.of(landing, wet, far)) {
            setBlock.accept(BlockPos.containing(point).below(), Blocks.STONE.defaultBlockState());
        }
        setBlock.accept(BlockPos.containing(wet), Blocks.WATER.defaultBlockState());
        var boat = EntityType.BOAT.create(level);
        if (boat == null) {
            helper.fail("Could not create the mount fixture");
            return;
        }
        boat.setPos(origin);
        helper.assertTrue(level.addFreshEntity(boat) && caster.startRiding(boat, true),
                "Could not mount the endermite fixture");
        afterTest(helper, boat::discard);
        Vec3 before = caster.position();
        AtomicInteger attempts = new AtomicInteger();

        helper.assertFalse(castWithChorusEvent(caster, event -> {
            attempts.incrementAndGet();
            event.setCanceled(true);
        }), "M4_ENDERMITE_VETO: a canceled ChorusFruit event permitted a teleport");
        helper.assertTrue(attempts.get() == 1 && caster.getVehicle() == boat && caster.position().equals(before),
                "M4_ENDERMITE_VETO: cancellation must abort the first attempt before dismount");

        attempts.set(0);
        helper.assertFalse(castWithChorusEvent(caster, event -> {
            Vec3 raw = event.getTarget().subtract(before);
            helper.assertTrue(Math.abs(raw.x) <= 8 && Math.abs(raw.y) <= 8 && Math.abs(raw.z) <= 8,
                    "M4_ENDERMITE_RADIUS: sampled attempt exceeded the configured eight-block offsets");
            redirect(event, attempts.incrementAndGet() % 2 == 0 ? far : wet);
        }), "M4_ENDERMITE_REWRITE: water or an out-of-range rewrite permitted a teleport");
        helper.assertTrue(attempts.get() == 16 && caster.getVehicle() == boat && caster.position().equals(before),
                "M4_ENDERMITE_ATTEMPTS: rejected landings should use all 16 attempts without dismount");

        Consumer<EntityMountEvent> vetoDismount = event -> {
            if (event.getEntityMounting() == caster && event.isDismounting()) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(vetoDismount);
        try {
            helper.assertFalse(castWithChorusEvent(caster, event -> redirect(event, landing)),
                    "M4_ENDERMITE_DISMOUNT: a canceled dismount still permitted the teleport");
            helper.assertTrue(caster.getVehicle() == boat && caster.position().equals(before),
                    "M4_ENDERMITE_DISMOUNT: a canceled dismount moved the rider");
        } finally {
            NeoForge.EVENT_BUS.unregister(vetoDismount);
        }

        attempts.set(0);
        helper.assertTrue(castWithChorusEvent(caster, event -> redirect(event,
                        attempts.incrementAndGet() == 1 ? wet : landing))
                        && attempts.get() == 2 && !caster.isPassenger() && caster.position().equals(landing)
                        && boat.position().equals(origin),
                "M4_ENDERMITE_LANDING: valid retry did not dismount and move only the endermite");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4WorldSilverfish")
    public static void morphSilverfishWakesOnlyAllowedInfestedBlocks(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 origin = sceneOrigin(helper);
        ServerPlayer caster = placedMorph(helper, EntityType.SILVERFISH, origin);
        BlockPos center = BlockPos.containing(origin);
        BlockPos allowed = center.offset(5, 0, 0);
        BlockPos protectedPos = center.offset(0, 0, 3);
        BlockPos outside = center.offset(6, 0, 0);
        var setBlock = blockPlacer(helper);
        setBlock.accept(allowed, Blocks.INFESTED_STONE.defaultBlockState());
        setBlock.accept(protectedPos, Blocks.INFESTED_CHISELED_STONE_BRICKS.defaultBlockState());
        setBlock.accept(outside, Blocks.INFESTED_COBBLESTONE.defaultBlockState());
        var area = new AABB(center).inflate(7);
        var oldFish = level.getEntitiesOfClass(Silverfish.class, area);
        afterTest(helper, () -> level.getEntitiesOfClass(Silverfish.class, area).stream()
                .filter(fish -> !oldFish.contains(fish)).forEach(Silverfish::discard));

        List<BlockPos> checked = new ArrayList<>();
        Consumer<LivingDestroyBlockEvent> denyProtected = event -> {
            if (event.getEntity() == caster) {
                checked.add(event.getPos().immutable());
                if (event.getPos().equals(protectedPos)) {
                    event.setCanceled(true);
                }
            }
        };
        var mobGriefing = level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        var blockDrops = level.getGameRules().getRule(GameRules.RULE_DOBLOCKDROPS);
        boolean previousGrief = mobGriefing.get();
        boolean previousDrops = blockDrops.get();
        NeoForge.EVENT_BUS.addListener(denyProtected);
        try {
            blockDrops.set(true, level.getServer());
            mobGriefing.set(false, level.getServer());
            helper.assertFalse(MorphAbilityService.cast(caster, 0),
                    "M4_SILVERFISH_GRIEF: ability woke friends with mobGriefing disabled");
            helper.assertTrue(checked.isEmpty() && level.getBlockState(allowed).is(Blocks.INFESTED_STONE),
                    "M4_SILVERFISH_GRIEF: disabled griefing reached or changed the infested block");

            mobGriefing.set(true, level.getServer());
            helper.assertTrue(MorphAbilityService.cast(caster, 0), "Silverfish did not wake an allowed friend");
            helper.assertTrue(checked.size() == 2 && checked.contains(allowed) && checked.contains(protectedPos)
                            && level.getBlockState(protectedPos).is(Blocks.INFESTED_CHISELED_STONE_BRICKS)
                            && level.getBlockState(outside).is(Blocks.INFESTED_COBBLESTONE),
                    "M4_SILVERFISH_PERMISSION: protected or out-of-range infestation was not preserved");
            var spawned = level.getEntitiesOfClass(Silverfish.class, area).stream()
                    .filter(fish -> !oldFish.contains(fish)).toList();
            helper.assertTrue(level.getBlockState(allowed).isAir() && spawned.size() == 1
                            && spawned.getFirst().blockPosition().equals(allowed),
                    "M4_SILVERFISH_NATIVE: allowed infestation did not release exactly one native silverfish");
        } finally {
            NeoForge.EVENT_BUS.unregister(denyProtected);
            mobGriefing.set(previousGrief, level.getServer());
            blockDrops.set(previousDrops, level.getServer());
        }
        helper.succeed();
    }

    private static boolean castWithChorusEvent(ServerPlayer caster, Consumer<EntityTeleportEvent.ChorusFruit> action) {
        Consumer<EntityTeleportEvent.ChorusFruit> listener = event -> {
            if (event.getEntity() == caster) {
                action.accept(event);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            return MorphAbilityService.cast(caster, 0);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    private static void redirect(EntityTeleportEvent.ChorusFruit event, Vec3 point) {
        event.setTargetX(point.x);
        event.setTargetY(point.y);
        event.setTargetZ(point.z);
    }

    private static int warmup(EvokerFangs fang) {
        return fang.saveWithoutId(new CompoundTag()).getInt("Warmup");
    }

    private static boolean inRing(EvokerFangs fang, Vec3 origin, double radius, int delay) {
        Vec3 offset = fang.position().subtract(origin);
        return Math.abs(offset.horizontalDistance() - radius) < 0.05 && warmup(fang) == delay;
    }

    private static ServerPlayer placedMorph(GameTestHelper helper, EntityType<?> type, Vec3 origin) {
        var player = MorphAbilityFixtures.morph(helper, type);
        player.setNoGravity(true);
        player.setPos(origin);
        return player;
    }

    private static Vec3 sceneOrigin(GameTestHelper helper) {
        BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
        var chunk = new ChunkPos(anchor);
        return new Vec3(chunk.getMinBlockX() + 4.5, anchor.getY() + 9, chunk.getMinBlockZ() + 8.5);
    }

    private static BiConsumer<BlockPos, BlockState> blockPlacer(GameTestHelper helper) {
        var level = helper.getLevel();
        var previous = new HashMap<BlockPos, BlockState>();
        afterTest(helper, () -> previous.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS)));
        return (pos, state) -> {
            previous.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        };
    }

    private static void afterTest(GameTestHelper helper, Runnable cleanup) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }

    private record Blast(boolean charged, long tick, float radius, boolean attributed, boolean hitsCaster,
            Explosion.BlockInteraction interaction) {}
}
