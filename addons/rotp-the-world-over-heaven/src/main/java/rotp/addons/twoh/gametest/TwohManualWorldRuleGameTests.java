package rotp.addons.twoh.gametest;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.TwohWorldRules.Limits;
import rotp.addons.twoh.worldrules.TwohWorldRules.Request;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class TwohManualWorldRuleGameTests {
    private static final String BATCH = "twoh_manual_world_rules";
    private static final int RADIUS = 16;

    private TwohManualWorldRuleGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void drowningDamageUsesVictimPosition(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            f.area("no_drowning");
            DamageSource drown = f.level.damageSources().drown();
            test.assertTrue(!f.cow(f.center).hurt(drown, 4), "Drowning damage should be denied inside");
            test.assertTrue(f.cow(f.outside).hurt(drown, 4), "Drowning damage should apply outside");
            test.assertTrue(f.cow(f.center).hurt(f.level.damageSources().freeze(), 4),
                    "The drowning tag should leave freezing damage intact");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void freezingDamageUsesVictimPosition(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            f.area("no_freezing");
            DamageSource freeze = f.level.damageSources().freeze();
            test.assertTrue(!f.cow(f.center).hurt(freeze, 4), "Freezing damage should be denied inside");
            test.assertTrue(f.cow(f.outside).hurt(freeze, 4), "Freezing damage should apply outside");
            test.assertTrue(f.cow(f.center).hurt(f.level.damageSources().drown(), 4),
                    "The freezing tag should leave drowning damage intact");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void cropGrowthUsesSlowerOverlapAndPreservesBoneMeal(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            CropBlock wheat = (CropBlock) Blocks.WHEAT;
            f.set(f.center.below(), Blocks.FARMLAND.defaultBlockState());
            f.set(f.outside.below(), Blocks.FARMLAND.defaultBlockState());
            WorldRuleZone half = f.cast("crop_slowdown", "half_growth", Scope.AREA, Form.HELD);
            assertCropGrowth(f, wheat, f.center, 2, "Half-speed natural growth");
            assertCropGrowth(f, wheat, f.outside, 1, "Outside natural growth");
            WorldRuleZone quarter = f.cast("crop_slowdown", "quarter_growth", Scope.AREA, Form.HELD);
            assertCropGrowth(f, wheat, f.center, 4, "Overlapping half and quarter rules");
            f.set(f.center, wheat.defaultBlockState());
            tickWheat(f, f.center, 4_096L, false);
            test.assertTrue(wheat.getAge(f.level.getBlockState(f.center)) == 0,
                    "The slowdown should leave vanilla's failed growth roll intact");
            f.level.setBlockAndUpdate(f.center, wheat.defaultBlockState());
            wheat.performBonemeal(f.level, RandomSource.create(12), f.center, f.level.getBlockState(f.center));
            test.assertTrue(wheat.getAge(f.level.getBlockState(f.center)) > 0, "Bone meal should still grow wheat");
            test.assertTrue(TwohWorldRules.stop(f.owner, quarter.id()), "The owner should stop the quarter-speed hold");
            assertCropGrowth(f, wheat, f.center, 2, "Half-speed natural growth after ending the quarter hold");
            test.assertTrue(TwohWorldRules.stop(f.owner, half.id()), "The owner should stop the half-speed hold");
            assertCropGrowth(f, wheat, f.center, 1, "Natural growth after ending both holds");
        }
        test.succeed();
    }

    private static void tickWheat(Fixture f, BlockPos pos, long slowdownSeed, boolean vanillaPasses) {
        // Ecliptic Seasons checks the world RNG before CropBlock runs. Its nextInt(1000) rolls zero here.
        f.level.getRandom().setSeed(2_082L);
        var vanilla = new LegacyRandomSource(0) {
            private boolean rolled;

            @Override
            public int nextInt(int bound) {
                rolled = true;
                // CropBlock posts the growth event immediately after its own roll.
                f.level.getRandom().setSeed(slowdownSeed);
                return vanillaPasses ? 0 : bound - 1;
            }
        };
        f.level.getBlockState(pos).randomTick(f.level, pos, vanilla);
        f.test.assertTrue(vanilla.rolled, "Wheat must reach its vanilla growth roll, seed " + slowdownSeed);
    }

    // These seeds cover all four results of the slowdown roll.
    private static void assertCropGrowth(Fixture f, CropBlock crop, BlockPos pos, int divisor, String context) {
        long[] seeds = {0L, 4_096L, 6_144L, 8_192L};
        for (long seed : seeds) {
            f.set(pos, crop.defaultBlockState());
            tickWheat(f, pos, seed, true);
            boolean grew = crop.getAge(f.level.getBlockState(pos)) == 1;
            f.test.assertTrue(grew == (RandomSource.create(seed).nextInt(divisor) == 0), context + ", seed " + seed);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void monsterLootBlocksItemsAndPreservesExperience(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            f.area("no_monster_loot");
            List<Entity> inside = f.deathRewards(f.track(new RewardZombie(f.level), f.center));
            List<Entity> outside = f.deathRewards(f.track(new RewardZombie(f.level), f.outside));
            test.assertTrue(!hasDiamond(inside) && hasExperience(inside),
                    "Only monster items should be suppressed at an inside death");
            test.assertTrue(hasDiamond(outside) && hasExperience(outside), "Outside death should produce both rewards");
            List<Entity> animal = f.deathRewards(f.cow(f.center));
            test.assertTrue(hasDiamond(animal), "A passive animal should retain its items inside");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void monsterExperienceBlocksOrbsAndPreservesItems(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            f.area("no_monster_experience");
            List<Entity> inside = f.deathRewards(f.track(new RewardZombie(f.level), f.center));
            List<Entity> outside = f.deathRewards(f.track(new RewardZombie(f.level), f.outside));
            test.assertTrue(hasDiamond(inside) && !hasExperience(inside),
                    "Only monster experience should be suppressed at an inside death");
            test.assertTrue(hasDiamond(outside) && hasExperience(outside), "Outside death should produce both rewards");
        }
        test.succeed();
    }

    private static boolean hasDiamond(List<Entity> arrivals) {
        return arrivals.stream().anyMatch(entity -> entity instanceof ItemEntity item && item.getItem().is(Items.DIAMOND));
    }

    private static boolean hasExperience(List<Entity> arrivals) {
        return arrivals.stream().anyMatch(ExperienceOrb.class::isInstance);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void farmlandTramplingUsesFarmlandPosition(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            WorldRuleZone held = f.area("no_farmland_trampling");
            Cow cow = f.cow(f.outside);
            BlockState farmland = Blocks.FARMLAND.defaultBlockState();
            f.set(f.center, farmland);
            f.set(f.outside, farmland);
            Blocks.FARMLAND.fallOn(f.level, farmland, f.center, cow, 2);
            Blocks.FARMLAND.fallOn(f.level, farmland, f.outside, cow, 2);
            test.assertTrue(f.level.getBlockState(f.center).is(Blocks.FARMLAND), "Inside farmland should survive");
            test.assertTrue(f.level.getBlockState(f.outside).is(Blocks.DIRT), "Outside farmland should turn to dirt");
            test.assertTrue(TwohWorldRules.stop(f.owner, held.id()), "The owner should stop the farmland hold");
            Blocks.FARMLAND.fallOn(f.level, farmland, f.center, cow, 2);
            test.assertTrue(f.level.getBlockState(f.center).is(Blocks.DIRT), "Trampling should resume after the hold");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void animalBreedingUsesCallerPositionAndNativeCooldown(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            f.area("no_animal_breeding");
            BlockPos edge = f.center.east(RADIUS);
            Cow inside = f.cow(edge);
            Cow outside = f.cow(f.outside);
            inside.setInLoveTime(1);
            outside.setInLoveTime(1);
            List<Entity> denied = f.arrivals(edge, () -> inside.spawnChildFromBreeding(f.level, outside));
            test.assertTrue(denied.stream().noneMatch(Cow.class::isInstance),
                    "The inside calling parent should produce no calf even with an outside mate");
            test.assertTrue(inside.getAge() == 6_000 && outside.getAge() == 6_000
                            && !inside.isInLove() && !outside.isInLove(),
                    "The NeoForge cancellation should reset both parents and apply their normal cooldown");
            inside.setAge(0);
            outside.setAge(0);
            inside.setInLoveTime(1);
            outside.setInLoveTime(1);
            List<Entity> allowed = f.arrivals(f.outside, () -> outside.spawnChildFromBreeding(f.level, inside));
            test.assertTrue(allowed.stream().anyMatch(entity -> entity instanceof Cow calf && calf.isBaby()
                            && calf.blockPosition().equals(f.outside)),
                    "The outside calling parent should spawn its calf at the outside birth position");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fishingLootUsesBobberPositionAndKeepsRodWear(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            f.area("no_fishing_loot");
            BlockPos edge = f.center.east(RADIUS);
            BlockPos insideWater = edge.above(4);
            BlockPos outsideWater = f.outside.above(4);
            TwohMockPlayer angler = f.track(new TwohMockPlayer(test), f.outside);
            ItemStack rod = new ItemStack(Items.FISHING_ROD);
            angler.setItemInHand(InteractionHand.MAIN_HAND, rod);
            FishingHook inside = awaitFishingBite(f, angler, insideWater);
            List<Entity> denied = f.arrivals(insideWater, f.outside,
                    () -> Items.FISHING_ROD.use(f.level, angler, InteractionHand.MAIN_HAND));
            test.assertTrue(denied.stream().noneMatch(ItemEntity.class::isInstance) && inside.isRemoved()
                            && rod.getDamageValue() == 1,
                    "Reeling in an inside bite should yield no loot and charge normal rod wear");
            angler.setPos(edge.getCenter());
            FishingHook outside = awaitFishingBite(f, angler, outsideWater);
            List<Entity> allowed = f.arrivals(outsideWater, edge,
                    () -> Items.FISHING_ROD.use(f.level, angler, InteractionHand.MAIN_HAND));
            test.assertTrue(allowed.stream().anyMatch(ItemEntity.class::isInstance) && outside.isRemoved()
                            && rod.getDamageValue() == 2,
                    "Reeling in an outside bite should yield loot even with the angler inside");
            angler.setPos(f.outside.getCenter());
            BlockPos cowPos = edge.above(6);
            Cow cow = f.cow(cowPos);
            test.assertTrue(f.level.addFreshEntity(cow), "The fixture should spawn the cow for projectile collision");
            FishingHook entityHook = f.track(new FishingHook(angler, f.level, 0, 0), cowPos.west(2));
            entityHook.setDeltaMovement(2, 0, 0);
            entityHook.tick();
            test.assertTrue(entityHook.getHookedIn() == cow, "The flying bobber should hook the cow on collision");
            Items.FISHING_ROD.use(f.level, angler, InteractionHand.MAIN_HAND);
            test.assertTrue(cow.getDeltaMovement().x > 0 && rod.getDamageValue() == 7,
                    "An inside hooked entity should still be pulled and charge the vanilla wear for entities");
        }
        test.succeed();
    }

    private static FishingHook awaitFishingBite(Fixture f, ServerPlayer angler, BlockPos water) {
        f.set(water, Blocks.WATER.defaultBlockState());
        BiteWitnessHook hook = f.track(new BiteWitnessHook(angler, f.level), water);
        hook.getRandom().setSeed(31);
        for (int tick = 0; tick < 1_500 && !hook.biteHeard; tick++) {
            // Keep the bobber in the source block while the native fishing clock advances.
            hook.setPos(water.getCenter());
            hook.setDeltaMovement(Vec3.ZERO);
            hook.tick();
        }
        f.test.assertTrue(hook.biteHeard && hook.blockPosition().equals(water),
                "The bobber should finish its native wait and get a bite in its source block");
        return hook;
    }

    private static final class BiteWitnessHook extends FishingHook {
        private boolean biteHeard;

        private BiteWitnessHook(ServerPlayer angler, ServerLevel level) {
            super(angler, level, 0, 0);
        }

        @Override
        public void playSound(SoundEvent sound, float volume, float pitch) {
            super.playSound(sound, volume, pitch);
            if (sound == SoundEvents.FISHING_BOBBER_SPLASH) {
                biteHeard = true;
            }
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void monsterTargetingClearsExistingTargetsAndDeniesReacquisition(GameTestHelper test) {
        Fixture f = new Fixture(test);
        try {
            // Put both sides of the rule boundary in the GameTest's loaded chunk.
            BlockPos insidePos = new ChunkPos(test.absolutePos(BlockPos.ZERO)).getMiddleBlockPosition(f.center.getY());
            BlockPos outsidePos = insidePos.east();
            f.owner.setPos(insidePos.west(RADIUS).getCenter());
            var inside = f.track(new TwohMockPlayer(test), insidePos);
            var outside = f.track(new TwohMockPlayer(test), outsidePos);
            var zombie = f.loadMonster(new Zombie(EntityType.ZOMBIE, f.level), insidePos);
            var enteringZombie = f.loadMonster(new Zombie(EntityType.ZOMBIE, f.level), outsidePos);
            var warden = f.loadMonster(new Warden(EntityType.WARDEN, f.level), insidePos.above(4));
            var enteringZoglin = f.loadMonster(new Zoglin(EntityType.ZOGLIN, f.level), outsidePos.above(4));
            var walker = f.track(new TwohMockPlayer(test), outsidePos);
            var chaser = f.loadMonster(new Zombie(EntityType.ZOMBIE, f.level), outsidePos.above(6));
            chaser.setTarget(walker);
            zombie.setTarget(outside);
            enteringZombie.setTarget(outside);
            warden.setAttackTarget(inside);
            enteringZoglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ATTACK_TARGET, outside, 200);
            test.assertTrue(zombie.getTarget() == outside && warden.getTarget() == inside
                            && enteringZombie.getTarget() == outside && enteringZoglin.getTarget() == outside,
                    "The loaded monsters should hold their player targets before activation");

            f.area("no_monster_target_players");
            test.assertTrue(zombie.getTarget() == null,
                    "Activation must immediately clear the loaded monster's player target even if the player is outside");
            test.assertTrue(warden.getTarget() == null, "Activation must immediately erase the Warden's player attack memory");
            test.assertTrue(enteringZombie.getTarget() == outside && enteringZoglin.getTarget() == outside
                            && chaser.getTarget() == walker,
                    "Activation must preserve the targets of monsters outside the area");

            enteringZombie.setTarget(inside);
            enteringZoglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ATTACK_TARGET, inside, 200);
            test.assertTrue(enteringZombie.getTarget() == outside && enteringZoglin.getTarget() == outside,
                    "Monsters outside should keep their targets when acquisition of the inside player is denied");
            zombie.setTarget(outside);
            warden.setAttackTarget(outside);
            test.assertTrue(zombie.getTarget() == null && warden.getTarget() == null,
                    "Monsters inside must be unable to reacquire a player outside");

            Cow cow = f.cow(insidePos);
            zombie.setTarget(cow);
            warden.setAttackTarget(cow);
            enteringZombie.setPos(insidePos.above(8).getCenter());
            enteringZoglin.setPos(insidePos.above(12).getCenter());
            walker.setPos(insidePos.above(2).getCenter());
            int previousTick = enteringZombie.tickCount;
            int previousBrainTick = enteringZoglin.tickCount;
            test.runAfterDelay(2, () -> {
                try (f) {
                    test.assertTrue(enteringZombie.tickCount > previousTick && enteringZoglin.tickCount > previousBrainTick
                                    && enteringZombie.getTarget() == null && enteringZoglin.getTarget() == null,
                            "Both loaded monsters must clear their player targets after entering and ticking in the area");
                    test.assertTrue(chaser.getTarget() != walker,
                            "A monster outside kept chasing a player who stepped into the area");
                    enteringZombie.setTarget(outside);
                    enteringZoglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ATTACK_TARGET, outside, 200);
                    test.assertTrue(enteringZombie.getTarget() == null && enteringZoglin.getTarget() == null,
                            "The entering monsters must be unable to reacquire their outside player");
                    test.assertTrue(zombie.getTarget() == cow && warden.getTarget() == cow,
                            "The rule should preserve non-player targets");
                }
                test.succeed();
            });
        } catch (RuntimeException | Error failure) {
            f.close();
            throw failure;
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void harmfulEffectsUseRecipientPositionAndPreserveExistingEffects(GameTestHelper test) {
        try (Fixture f = new Fixture(test)) {
            Cow inside = f.cow(f.center);
            test.assertTrue(inside.addEffect(new MobEffectInstance(MobEffects.POISON, 100)), "Fixture should apply poison");
            f.area("no_harmful_status");
            test.assertTrue(!inside.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100))
                            && !inside.hasEffect(MobEffects.WEAKNESS) && inside.hasEffect(MobEffects.POISON),
                    "An inside harmful application should be denied while existing effects remain");
            test.assertTrue(inside.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100)),
                    "Beneficial effects should still apply inside");
            test.assertTrue(f.cow(f.outside).addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100)),
                    "Harmful effects should still apply outside");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void manualRulesFollowDimensionAndRealmLifetimes(GameTestHelper test) throws IOException {
        try (Fixture f = new Fixture(test)) {
            ServerLevel other = Objects.requireNonNull(f.level.getServer().getLevel(
                    f.level.dimension().equals(Level.NETHER) ? Level.OVERWORLD : Level.NETHER));
            WorldRuleZone dimension = f.cast("no_freezing", "", Scope.DIMENSION, Form.HELD);
            Cow sameCoordinates = f.track(Objects.requireNonNull(EntityType.COW.create(other)), f.outside);
            test.assertTrue(!f.cow(f.outside).hurt(f.level.damageSources().freeze(), 4)
                            && sameCoordinates.hurt(other.damageSources().freeze(), 4),
                    "Dimension scope should protect beyond the AREA radius only in the casting dimension");
            test.assertTrue(TwohWorldRules.stop(f.owner, dimension.id()), "The owner should stop the dimension hold");

            ServerLevel heaven = TwohRealmGameTests.heavenLevel(f.level);
            f.level.addNewPlayer(f.owner);
            try {
                test.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(f.owner), 45), "The fixture should open the first Heaven session");
                var first = TwohRealm.ownSessionId(f.owner).orElseThrow();
                var geometry = TwohRealm.ruleGeometry(heaven, first).orElseThrow();
                BlockPos inside = f.owner.blockPosition();
                BlockPos outside = BlockPos.containing(geometry.centre()).east((int) Math.ceil(geometry.radius()) + 2);
                test.assertTrue(TwohRealm.containsRulePosition(heaven, inside, first)
                                && !TwohRealm.containsRulePosition(heaven, outside, first),
                        "The fixture should have positions spanning the live arena boundary");
                WorldRuleZone held = f.cast("no_drowning", "", Scope.REALM, Form.HELD);
                WorldRuleZone inscribed = f.cast("no_freezing", "", Scope.REALM, Form.INSCRIBED);
                test.assertTrue(first.equals(held.realm()) && first.equals(inscribed.realm())
                                && !f.cow(heaven, inside).hurt(heaven.damageSources().drown(), 4)
                                && !f.cow(heaven, inside).hurt(heaven.damageSources().freeze(), 4)
                                && f.cow(heaven, outside).hurt(heaven.damageSources().freeze(), 4),
                        "Only the active realm's bounds should receive both rules");
                test.assertTrue(RealmService.back(f.owner), "The fixture should close the first Heaven session");
                test.assertTrue(TwohWorldRules.zones(heaven).stream()
                                .noneMatch(zone -> zone.id() == held.id() || zone.id() == inscribed.id())
                                && f.cow(heaven, inside).hurt(heaven.damageSources().drown(), 4)
                                && f.cow(heaven, inside).hurt(heaven.damageSources().freeze(), 4),
                        "Both rules should end when their realm session closes");
                test.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(f.owner), 45), "The fixture should open a new Heaven session");
                BlockPos newInside = f.owner.blockPosition();
                test.assertTrue(!TwohRealm.ownSessionId(f.owner).orElseThrow().equals(first)
                                && f.cow(heaven, newInside).hurt(heaven.damageSources().drown(), 4)
                                && f.cow(heaven, newInside).hurt(heaven.damageSources().freeze(), 4),
                        "The next realm session should begin without the prior manual rules");
                WorldRuleZone undone = f.cast("no_freezing", "", Scope.REALM, Form.INSCRIBED);
                test.assertTrue(TwohWorldRules.restore(f.owner, undone.id()) == Code.OK
                                && f.cow(heaven, newInside).hurt(heaven.damageSources().freeze(), 4),
                        "The author should undo an inscription of a running session before it ends");
            } finally {
                RealmService.back(f.owner);
            }
        }
        test.succeed();
    }

    private static final class RewardZombie extends Zombie {
        private RewardZombie(ServerLevel level) {
            super(EntityType.ZOMBIE, level);
        }

        @Override protected boolean isAlwaysExperienceDropper() { return true; }

        @Override protected int getBaseExperienceReward() { return 5; }
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper test;
        private final ServerLevel level;
        private final BlockPos center;
        private final BlockPos outside;
        private final TwohMockPlayer owner;
        private final Function<ServerPlayer, Limits> previousLimits;
        private final List<Long> zones = new ArrayList<>();
        private final List<Entity> entities = new ArrayList<>();
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

        private Fixture(GameTestHelper test) {
            this.test = test;
            level = test.getLevel();
            center = test.absolutePos(new BlockPos(1, 3, 1));
            outside = center.east(RADIUS + 1);
            owner = new TwohMockPlayer(test);
            owner.setPos(center.getCenter());
            PowerClass.STAND.attachGet(owner).setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            TwohSoulEnergy.set(owner, 1_000_000);
            previousLimits = TwohWorldRules.configureLimits(player -> player == owner ? Limits.UNRESTRICTED : priorLimits(player));
        }

        private Limits priorLimits(ServerPlayer player) {
            return previousLimits.apply(player);
        }

        private WorldRuleZone area(String name) {
            return cast(name, "", Scope.AREA, Form.HELD);
        }

        private WorldRuleZone cast(String name, String option, Scope scope, Form form) {
            var result = TwohWorldRules.cast(owner, new Request(ResourceLocation.fromNamespaceAndPath("rotp_twoh", name),
                    option, scope, form, scope == Scope.AREA ? RADIUS : 0));
            test.assertTrue(result.success() && result.zone() != null,
                    "Expected " + name + " to cast, got " + result.code() + "/" + result.failure());
            zones.add(result.zone().id());
            return result.zone();
        }

        private Cow cow(BlockPos pos) {
            return cow(level, pos);
        }

        private Cow cow(ServerLevel at, BlockPos pos) {
            return track(Objects.requireNonNull(EntityType.COW.create(at)), pos);
        }

        private <T extends Entity> T track(T entity, BlockPos pos) {
            entities.add(entity);
            entity.setPos(pos.getCenter());
            return entity;
        }

        private <T extends Mob> T loadMonster(T monster, BlockPos pos) {
            track(monster, pos);
            monster.removeFreeWill();
            monster.setNoGravity(true);
            monster.setPersistenceRequired();
            test.assertTrue(level.addFreshEntity(monster) && level.getEntity(monster.getId()) == monster,
                    "The fixture should load " + monster.getType());
            TwohTestIsolation.of(test).allow(monster);
            return monster;
        }

        private void set(BlockPos pos, BlockState state) {
            blocks.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, state);
        }

        private List<Entity> deathRewards(Mob mob) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND));
            mob.setDropChance(EquipmentSlot.MAINHAND, 2);
            return arrivals(mob.blockPosition(), () -> mob.hurt(level.damageSources().generic(), 1_000));
        }

        private List<Entity> arrivals(BlockPos pos, Runnable action) {
            return arrivals(pos, pos, action);
        }

        private List<Entity> arrivals(BlockPos pos, BlockPos second, Runnable action) {
            AABB region = new AABB(pos).minmax(new AABB(second)).inflate(1.5);
            var before = new HashSet<>(level.getEntities(null, region));
            action.run();
            List<Entity> spawned = level.getEntitiesOfClass(Entity.class, region, entity -> !before.contains(entity));
            entities.addAll(spawned);
            return spawned;
        }

        @Override
        public void close() {
            zones.forEach(zone -> TwohWorldRules.remove(level.getServer(), zone));
            TwohWorldRules.configureLimits(previousLimits);
            entities.forEach(Entity::discard);
            blocks.forEach(level::setBlockAndUpdate);
        }
    }
}
