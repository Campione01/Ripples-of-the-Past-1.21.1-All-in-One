package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBossCommandGameTests {
    private static final String BATCH = "twoh_boss_commands";
    private static final long SOULS = 20_000;

    private TwohBossCommandGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void bossesCanBeCalmedOrderedAndSlowedAtTheirPrice(GameTestHelper helper) {
        var writer = writer(helper);
        // 80 health: eight for a boss, two for its mass
        command(helper, writer, "will_pacify", "", 0, 400);
        command(helper, writer, "will_stop", "", 0, 800);
        command(helper, writer, "will_enrage", "", 0, 160);
        command(helper, writer, "will_forbid", "attack", 0, 400);
        command(helper, writer, "will_ally", "", 0, 1_200);
        command(helper, writer, "individual_time", "", 0.5, -1);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void oneServerSwitchKeepsBossesFromBecomingAlliesInEveryWay(GameTestHelper helper) {
        var ordered = new ArrayList<Integer>();
        var writer = writer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload charge && charge.phase() == ChargePhase.START) {
                charge.entries().forEach(entry -> ordered.add(entry.target().entityId()));
            }
        });
        var wolf = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.WOLF, new BlockPos(1, 1, 2)));
        var boss = boss(helper);
        try {
            TwohConfig.ALLOW_BOSS_ALLIES.set(false);
            helper.assertTrue(new TwohOverwriteRuntime().startOverHeaven(writer), "Over Heaven did not start");
            helper.assertTrue(ordered.contains(wolf.getId()) && !ordered.contains(boss.getId()),
                    "Over Heaven orders " + ordered + ", the boss is " + boss.getId());
            helper.assertTrue(!LivingOverwriteHandlers.bondRevived(writer, boss)
                    && LivingOverwriteHandlers.bondRevived(writer, wolf), "A revived boss became an ally");
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, boss.getUUID(), false);
            helper.assertValueEqual(TwohOverwriteChecks.check(writer, bound, new TwohOverwriteOrder(
                    TheWorldOverHeavenAddon.id("will_ally"), TargetMode.CROSSHAIR, 0, "", "", false, null)).code(),
                    Code.DISABLED, "The direct write");
            helper.assertValueEqual(TwohOverwriteChecks.check(writer, bound, new TwohOverwriteOrder(
                    TheWorldOverHeavenAddon.id("will_pacify"), TargetMode.CROSSHAIR, 0, "", "", false, null)).code(),
                    Code.OK, "Calming has its own switch");
            TwohOverwriteRuntime.clear(writer);
            TwohConfig.ALLOW_BOSS_ALLIES.set(TwohConfig.ALLOW_BOSS_ALLIES.getDefault());
            helper.assertTrue(new TwohOverwriteRuntime().startOverHeaven(writer) && ordered.contains(boss.getId())
                    && LivingOverwriteHandlers.bondRevived(writer, boss), "The default leaves the boss out: " + ordered);
        } finally {
            TwohConfig.ALLOW_BOSS_ALLIES.set(TwohConfig.ALLOW_BOSS_ALLIES.getDefault());
            TwohOverwriteRuntime.clear(writer);
            wolf.discard();
            boss.discard();
        }
        helper.succeed();
    }

    private static void command(GameTestHelper helper, TwohMockPlayer writer, String operation, String option,
            double magnitude, long price) {
        var boss = boss(helper);
        try {
            var id = TheWorldOverHeavenAddon.id(operation);
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, boss.getUUID(), false);
            var order = new TwohOverwriteOrder(id, TargetMode.CROSSHAIR, magnitude, "", option, false, null);
            var check = TwohOverwriteChecks.check(writer, bound, order);
            helper.assertValueEqual(check.code(), Code.OK, operation + " on a boss");
            if (price >= 0) helper.assertValueEqual(check.cost(), price, "The price of " + operation + " on a boss");
            TwohSoulEnergy.set(writer, SOULS);
            var result = TwohOverwriteWrites.write(writer, bound, new TargetRef(TargetKind.CROSSHAIR, -1), order);
            helper.assertTrue(result.code() == ResultCode.SUCCESS && TwohSoulEnergy.get(writer) == SOULS - check.cost()
                            && OverwriteStates.records(boss).stream().anyMatch(state -> state.operation().equals(id)),
                    operation + " did not reach the boss: " + result);
        } finally {
            boss.discard();
        }
    }

    private static Mob boss(GameTestHelper helper) {
        var boss = TwohCreatureTestFixtures.spawnWithoutChanceStand(
                () -> helper.spawn(EntityType.ELDER_GUARDIAN, new BlockPos(3, 1, 3)));
        boss.setNoGravity(true);
        return boss;
    }

    private static TwohMockPlayer writer(GameTestHelper helper) {
        return writer(helper, packet -> {});
    }

    private static TwohMockPlayer writer(GameTestHelper helper, Consumer<Packet<?>> sent) {
        var writer = new TwohMockPlayer(helper, sent);
        NetworkRegistry.configureMockConnection(writer.connection.getConnection());
        helper.getLevel().addNewPlayer(writer);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(writer);
        power.setStand(stand);
        helper.assertTrue(stand.summon(writer, power), "Could not summon the Stand");
        return writer;
    }
}
