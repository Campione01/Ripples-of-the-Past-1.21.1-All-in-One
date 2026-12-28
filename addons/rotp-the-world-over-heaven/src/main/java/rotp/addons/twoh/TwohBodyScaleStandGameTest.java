package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import virtuoel.pehkui.api.ScaleTypes;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;
import static rotp.addons.twoh.TwohBodyScaleGameTests.author;
import static rotp.addons.twoh.TwohBodyScaleGameTests.hold;
import static rotp.addons.twoh.TwohBodyScaleGameTests.write;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBodyScaleStandGameTest {
    private TwohBodyScaleStandGameTest() {}

    @GameTest(template = "empty", batch = "twoh_size_stand")
    public static void onlyTheWritersOwnShrinkPreservesStandAndBodyStats(GameTestHelper helper) {
        var writer = author(helper);
        hold(writer, CorpsePower.allPartIds());
        ServerPlayer target;
        try (var ignored = StandUniqueness.override()) {
            target = author(helper);
        }
        hold(target, CorpsePower.allPartIds());
        // Keep the full 16x hitbox inside one loaded chunk and clear of the test structures.
        var origin = helper.absolutePos(BlockPos.ZERO);
        var chunk = new ChunkPos(origin);
        target.setPos(chunk.getMiddleBlockX() + 0.5, origin.getY() + 12, chunk.getMiddleBlockZ() + 0.5);
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            checkWrite(helper, writer, target, 1500, 16, 2);
            checkWrite(helper, writer, target, 60, 1.6, 1.6);
            checkWrite(helper, writer, target, -93.75, 0.0625, 0.2);
            checkWrite(helper, target, target, -75, 0.25, 1);
            checkWrite(helper, target, target, 100, 2, 1.852848);
            restore(helper, target);
            checkStats(helper, target, 1, 1);
        } finally {
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_size_layers")
    public static void aSelfOverwriteExemptsOnlyItsOwnLiveFactorThroughEitherEntry(GameTestHelper helper) {
        var user = author(helper);
        var base = ScaleTypes.BASE.getScaleData(user);
        base.setScale(0.5F);
        var scale = user.getAttribute(Attributes.SCALE);
        scale.setBaseValue(0.8);
        checkWrite(helper, user, user, -50, 0.2, 0.4);
        var percent = OverwriteDefinitions.current().operation(id("attr_percent"));
        helper.assertTrue(LivingOverwriteHandlers.apply(user, user, percent, "minecraft:generic.scale", -25, null, 0),
                "The native scale write was refused");
        // It took the place of the first write. It is an additive -0.2, so a later base change alters its effective ratio.
        checkStats(helper, user, 0.3, 0.4);
        scale.setBaseValue(1);
        checkStats(helper, user, 0.4, 0.5);
        helper.assertTrue(!StandUserSize.stepTowardNaturalSize(user, 0.005F), "Native write lost its recovery lock");
        restore(helper, user);
        checkStats(helper, user, 0.5, 0.5);
        helper.assertTrue(StandUserSize.stepTowardNaturalSize(user, 0.005F), "The lock survived restoration");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_size_recovery")
    public static void ultimateLifeformPaysOnlyAfterTheLastOverwriteEnds(GameTestHelper helper) {
        var user = author(helper);
        var power = PowerClass.PLAYER_POWER.attachGet(user);
        var ultimate = PlayerPowerType.fromId(ResourceLocation.parse("rotp_ul:ultimate_lifeform"));
        helper.assertTrue(ultimate != null, "The Ultimate Lifeform GameTest host is missing");
        try {
            user.getAbilities().instabuild = false;
            power.setPowerType(ultimate);
            var data = (PlayerPowerData) power.getCurTypeData();
            // Normal armor suppresses sky regeneration independently of the test world's lighting.
            var saved = data.serializeNBT(user.registryAccess());
            saved.putString("ArmorType", "NORMAL");
            data.deserializeNBT(user.registryAccess(), saved);
            data.setCommandEnergy(user, 100);
            var base = ScaleTypes.BASE.getScaleData(user);
            base.setScale(0.5F);
            for (int percent : new int[] {-50, 100}) {
                helper.assertTrue(write(user, user, percent), "Size overwrite refused at " + percent);
                for (int i = 0; i < 4; i++) data.tick(power);
                near(helper, base.getBaseScale(), 0.5, "Locked base at " + percent);
                near(helper, data.getCommandEnergy(), 100, "Locked energy at " + percent);
            }
            var absolute = OverwriteDefinitions.current().operation(id("attr_set"));
            helper.assertTrue(LivingOverwriteHandlers.apply(user, user, absolute, "minecraft:generic.scale", 0.5, null, 0),
                    "The absolute scale write was refused");
            for (int i = 0; i < 4; i++) data.tick(power);
            near(helper, base.getBaseScale(), 0.5, "The native write in its place must lock recovery");
            near(helper, data.getCommandEnergy(), 100, "No payment while the native write remains");
            restore(helper, user);
            for (int i = 0; i < 4; i++) data.tick(power);
            near(helper, base.getBaseScale(), 0.505, "Recovery after restoration");
            near(helper, data.getCommandEnergy(), 92, "Exactly one paid recovery step");
        } finally {
            power.setPowerType(null);
        }
        helper.succeed();
    }

    private static void checkWrite(GameTestHelper helper, ServerPlayer writer, ServerPlayer target,
            double percent, double size, double stats) {
        helper.assertTrue(write(writer, target, percent), "Size overwrite refused at " + percent);
        checkStats(helper, target, size, stats);
    }

    private static void checkStats(GameTestHelper helper, ServerPlayer target, double size, double stats) {
        target.refreshDimensions();
        var stand = PowerClass.STAND.attachGet(target).getSummonedStandEntity();
        helper.assertTrue(stand != null && stand.getUser() == target, "Expected the target's summoned Stand");
        stand.tick();
        var snapshot = StandUserSize.of(stand);
        near(helper, target.getScale() * ScaleTypes.BASE.getScaleData(target).getScale(), size, "Physical scale");
        near(helper, stand.getScale(), Math.clamp(size, 0.15, 4), "Stand visual scale");
        near(helper, snapshot.statScale(), stats, "Stand stats");
        near(helper, snapshot.bodyScale(), stats, "Body stats");
        near(helper, snapshot.bodyHealthScale(), stats, "Body health");
        var damage = stand.getAttribute(Attributes.ATTACK_DAMAGE);
        helper.assertTrue(damage.getBaseValue() > 0, "The Stand must have nonzero damage");
        near(helper, damage.getValue() / damage.getBaseValue(), stats, "Summoned Stand damage");
    }

    private static void restore(GameTestHelper helper, ServerPlayer user) {
        helper.assertTrue(OverwriteStates.restore(user, OverwriteStates.records(user).getFirst().id()),
                "Could not restore the first size write");
    }

    private static void near(GameTestHelper helper, double actual, double expected, String label) {
        helper.assertTrue(Math.abs(actual - expected) < 0.0001, label + " expected " + expected + ", got " + actual);
    }
}
