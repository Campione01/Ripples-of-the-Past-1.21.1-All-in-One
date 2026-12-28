package rotp.addons.twoh.overwrite.conversion;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.mixin.DataStorageAccessor;
import rotp.core.api.entity.PlayerVessels;

/** The records of beings in another form, as the world saves them. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConversionLedgerGameTests {
    private ConversionLedgerGameTests() {}

    /** The whole server goes on with what was read, so no other test may run beside this one. */
    @GameTest(template = "empty", batch = "twoh_conversion_restart")
    public static void everyStepOutlastsARestart(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var author = new TwohMockPlayer(helper);
        var at = new BlockPos(2, 2, 2);
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, at);
        TwohTestIsolation.of(helper).guard(cow);
        var log = ConversionService.convert(author, cow, ConversionResult.block(Blocks.OAK_LOG.defaultBlockState()), 100, null, () -> true);
        var lying = Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        helper.setBlock(at, lying);
        var stick = ConversionService.reshape(author, log.recordId(), new ConversionResult(ConversionResult.Kind.ITEM,
                BuiltInRegistries.ITEM.getKey(Items.STICK)), FormAnswers.NONE, Vec3.atBottomCenterOf(helper.absolutePos(at)), null);
        helper.assertTrue(stick.success() && helper.getBlockState(at).isAir(), "The log did not become a stick: " + stick);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(4, 2, 4));
        TwohTestIsolation.of(helper).guard(pig);
        var asked = new FormAnswers(300, true, false, true);
        var portal = ConversionService.convert(author, pig, ConversionResult.block(Blocks.NETHER_PORTAL.defaultBlockState()), asked, 100,
                null, () -> true);
        var sheep = helper.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(1, 2, 4));
        TwohTestIsolation.of(helper).guard(sheep);
        var goat = (LivingEntity) ConversionService.convert(author, sheep, creature(EntityType.GOAT), 100, null, () -> true).representation();
        goat.setHealth(3);
        var other = new TwohMockPlayer(helper);
        var hen = ConversionService.convert(other, goat, creature(EntityType.CHICKEN), 100, null, () -> true);

        var saved = ConversionLedger.get(server).save(new CompoundTag(), server.registryAccess());
        server.overworld().getDataStorage().set(ConversionLedger.NAME,
                ConversionLedger.FACTORY.deserializer().apply(saved, server.registryAccess()));
        helper.assertValueEqual(ConversionService.record(server, portal.recordId()).orElseThrow().answers(), asked, "What was asked of the portal");
        helper.assertTrue(ConversionService.restore(author, portal.recordId(), () -> true).success(), "The portal is not undone");
        var goatAgain = ConversionService.restore(other, hen.recordId(), () -> true);
        helper.assertTrue(hen.representation().isRemoved() && goatAgain.representation() instanceof Goat body && body.getHealth() == 3
                && body.getUUID().equals(goat.getUUID()), "The goat must be back as it was: " + goatAgain);
        helper.assertTrue(ConversionService.restore(author, goatAgain.recordId(), () -> true).representation() instanceof Sheep itself
                && itself.getUUID().equals(sheep.getUUID()), "The sheep is not itself again");
        helper.getLevel().getEntity(sheep.getUUID()).discard();
        var back = ConversionService.restore(author, stick.recordId(), () -> true);
        helper.assertTrue(back.success() && helper.getBlockState(at) == lying && stick.representation().isRemoved(),
                "The first undo must give the log back as it lay: " + back + ", " + helper.getBlockState(at));
        helper.assertTrue(ConversionService.restore(author, back.recordId(), () -> true).success() && helper.getBlockState(at).isAir()
                && helper.getLevel().getEntity(cow.getUUID()) instanceof Cow living && living.isAlive(), "The second undo must give the cow back");
        helper.getLevel().getEntity(cow.getUUID()).discard();
        helper.succeed();
    }

    private static ConversionResult creature(EntityType<?> kind) {
        return new ConversionResult(ConversionResult.Kind.CREATURE, EntityType.getKey(kind));
    }

    /** The core keeps the name to itself, so the ledger repeats it. */
    @GameTest(template = "empty")
    public static void theCoreHasTheFileThatIsWrittenAlong(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        PlayerVessels.binding(server, UUID.randomUUID());
        var files = ((DataStorageAccessor) server.overworld().getDataStorage()).rotpTwoh$cache();
        for (String name : ConversionLedger.get(server).writtenAlong()) {
            helper.assertTrue(files.get(name) != null, "The core has no file " + name + " among " + files.keySet());
        }
        helper.succeed();
    }
}
