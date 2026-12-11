package rotp.addons.scarymonsters.gametest;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.entity.goal.InstinctHuntGoal;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryMorphGameTests {
    private static final int TIMEOUT = 120 + GameTestChunkTickets.WAIT_TICKS;
    private ScaryMorphGameTests() {}

    @GameTest(template = "empty", batch = "scary_w_biome", timeoutTicks = TIMEOUT)
    public static void aVelociraptorTakesItsSourceBiomeOrKeepsTheBase(GameTestHelper helper) {
        run(helper, "Velo", f -> {
            Vec3 origin = f.at(2, 0, 0);
            var source = f.mob(EntityType.COW, origin);
            var original = f.level.getBiome(source.blockPosition());
            try {
                assertMorph(f, source, "velociraptor", Biomes.DESERT, "arid");
                assertMorph(f, source, "velociraptor", Biomes.SNOWY_PLAINS, "frost");
                assertMorph(f, source, "velociraptor", Biomes.PLAINS, "");
            } finally {
                fill(f, source.blockPosition(), original);
            }
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_w_biome", timeoutTicks = TIMEOUT)
    public static void theOtherBiomePalettesUseTheirOwnTags(GameTestHelper helper) {
        run(helper, "Tags", f -> {
            var source = f.mob(EntityType.COW, f.at(2, 0, 0));
            var original = f.level.getBiome(source.blockPosition());
            try {
                assertMorph(f, source, "triceratops", Biomes.BADLANDS, "styraco");
                assertMorph(f, source, "parasaurolophus", Biomes.SWAMP, "marsh");
                assertMorph(f, source, "pteranodon", Biomes.WINDSWEPT_HILLS, "storm");
                assertMorph(f, source, "spinosaurus", Biomes.RIVER, "river");
                assertMorph(f, source, "ankylosaurus", Biomes.BASALT_DELTAS, "volcanic");
            } finally {
                fill(f, source.blockPosition(), original);
            }
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_w", timeoutTicks = TIMEOUT)
    public static void onlyMediumBrachiosaurusIsJuvenile(GameTestHelper helper) {
        run(helper, "Size", f -> {
            var medium = convert(f, f.mob(EntityType.CAMEL, f.at(2, 0, 0)), "brachiosaurus");
            var large = convert(f, f.mob(EntityType.IRON_GOLEM, f.at(5, 0, 0)), "brachiosaurus");
            f.helper.assertTrue(medium.getDinosaurType() == ScaryDinosaurType.MEDIUM && medium.getVariant().equals("juvenile")
                            && large.getDinosaurType() == ScaryDinosaurType.LARGE && large.getVariant().isEmpty(),
                    "The juvenile palette did not follow only the medium size");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_w", timeoutTicks = TIMEOUT)
    public static void theFixedOneInEightAlphaRollAddsFifteenPercentHealth(GameTestHelper helper) {
        run(helper, "Alpha", f -> {
            var source = f.mob(EntityType.COW, f.at(3, 0, 0));
            float ordinary = -1F;
            int alphaCount = 0;
            for (int roll = 1; roll <= 8; roll++) {
                long seed = seedSelecting(roll % 8);
                source.getRandom().setSeed(seed);
                var dino = convert(f, source, "deinonychus");
                if (roll < 8) {
                    f.helper.assertTrue(dino.getVariant().isEmpty(), "A nonzero roll chose the alpha");
                    ordinary = dino.getMaxHealth();
                } else {
                    f.helper.assertTrue(dino.getVariant().equals("alpha"), "The zero roll of eight did not choose the alpha");
                    alphaCount++;
                    f.helper.assertTrue(Math.abs(dino.getMaxHealth() - ordinary * 1.15F) < 0.001F
                                    && dino.getHealth() == dino.getMaxHealth(),
                            "The alpha's maximum or starting health missed the fifteen percent increase");
                }
            }
            f.helper.assertTrue(alphaCount == 1, "The fixed eight rolls did not yield one alpha");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_w", timeoutTicks = TIMEOUT)
    public static void aConvertedMorphAndItsHealthSurviveSaveAndLoad(GameTestHelper helper) {
        run(helper, "Save", f -> {
            var source = f.mob(EntityType.COW, f.at(3, 0, 0));
            source.getRandom().setSeed(seedSelecting(0));
            var original = convert(f, source, "deinonychus");
            f.helper.assertTrue(original.getVariant().equals("alpha"), "The saved dinosaur never received its morph");
            original.setHealth(original.getMaxHealth() - 3.0F);
            var saved = new CompoundTag();
            original.saveWithoutId(saved);
            var restored = ScaryMonstersService.dinosaurType(original.getKind().body()).create(f.level);
            restored.load(saved);
            f.helper.assertTrue(restored.getVariant().equals("alpha") && restored.getMaxHealth() == original.getMaxHealth()
                            && restored.getHealth() == original.getHealth(), "The morph or its health changed in the save round trip");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_w_pack", timeoutTicks = TIMEOUT)
    public static void aLocalAlphaLeadsThePackHunt(GameTestHelper helper) {
        run(helper, "Pack", f -> {
            var source = f.mob(EntityType.COW, f.at(2, 0, 0));
            var ordinary = spawn(f, source, f.at(2, 0, 0), "");
            var alpha = spawn(f, source, f.at(4, 0, 0), "alpha");
            var follower = spawn(f, source, f.at(5, 0, 1), "");
            f.mob(EntityType.CHICKEN, f.at(4, 0, 4));
            startHunt(f, ordinary);
            f.helper.assertTrue(ordinary.getTarget() != null && follower.getTarget() == null,
                    "A follower recruited the pack despite the local alpha");
            startHunt(f, alpha);
            f.helper.assertTrue(alpha.getTarget() != null && follower.getTarget() == alpha.getTarget(),
                    "The alpha did not lead its idle pack mate onto the prey");
            f.helper.succeed();
        });
    }

    private static void run(GameTestHelper helper, String name, Consumer<Fixture> body) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> body.accept(new Fixture(h, "W" + name)));
    }

    private static void fill(Fixture f, BlockPos at, Holder<Biome> biome) {
        var result = FillBiomeCommand.fill(f.level, at.offset(-4, -4, -4), at.offset(4, 4, 4), biome);
        f.helper.assertTrue(result.left().isPresent(), "Could not fill the fixture biome: " + result.right());
    }

    private static void assertMorph(Fixture f, LivingEntity source, String kind, ResourceKey<Biome> key, String expected) {
        fill(f, source.blockPosition(), f.level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(key));
        f.helper.assertTrue(f.level.getBiome(source.blockPosition()).is(key), "The fixture did not place biome " + key);
        var dino = convert(f, source, kind);
        f.helper.assertTrue(dino.getVariant().equals(expected), kind + " in " + key.location() + " should wear "
                + (expected.isEmpty() ? "the base" : expected) + ", got " + dino.getVariant());
    }

    private static ScaryDinosaurEntity convert(Fixture f, LivingEntity source, String id) {
        var kind = DinosaurKinds.get(false, DinosaurKinds.id(id));
        var dino = ScaryMonstersService.dinosaurType(kind.body()).create(f.level);
        dino.initializeFromSource(source, kind);
        return dino;
    }

    private static long seedSelecting(int desired) {
        for (long seed = 0; seed < 100_000; seed++) {
            if (RandomSource.create(seed).nextInt(8) == desired) return seed;
        }
        throw new IllegalStateException("No fixture seed rolled " + desired);
    }

    private static ScaryDinosaurEntity spawn(Fixture f, LivingEntity source, Vec3 position, String morph) {
        var dino = convert(f, source, "deinonychus");
        dino.setPos(position);
        dino.setNoAi(true);
        dino.setOwnerUuid(f.owner.getUUID());
        dino.setVariant(morph);
        f.helper.assertTrue(f.level.addFreshEntity(dino), "Could not put the pack into the fixture world");
        return dino;
    }

    private static void startHunt(Fixture f, ScaryDinosaurEntity dinosaur) {
        var goal = new InstinctHuntGoal(dinosaur);
        for (int i = 0; i < 100; i++) {
            if (goal.canUse()) {
                goal.start();
                return;
            }
        }
        f.helper.fail("The test dinosaur could not find its prey");
    }
}
