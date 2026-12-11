package rotp.addons.tusk.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.TrSetStandEntityPacket;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskPass4bGameTests {
    private TuskPass4bGameTests() {}

    @GameTest(template = "empty", batch = "tusk_4b_link", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void idleActsOnlySendRealLinkTransitions(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixtures = new TuskFixture[4];
            for (int act = 0; act < fixtures.length; act++) {
                var fixture = new TuskFixture(helper, "Tusk4bLink" + act);
                fixtures[act] = fixture;
                fixture.giveTusk(3);
                if (act == TuskAddon.ACT_3) {
                    fixture.restoreAct3Unlock();
                }
                helper.assertTrue(TuskAddon.state(fixture.owner).selectAct(act), "Could not select ACT " + (act + 1));
                drainLinks(fixture);
                fixture.summon();
                helper.assertTrue(drainLinks(fixture).sets() == 1, "The initial summon must send one positive link");
            }

            helper.runAfterDelay(100, () -> {
                for (var fixture : fixtures) {
                    helper.assertTrue(fixture.power().isSummoned(), "The idle Stand did not remain summoned");
                    var links = drainLinks(fixture);
                    helper.assertTrue(links.clears() == 0 && links.sets() == 0,
                            "A summoned idle Tusk resent its unchanged link");
                    fixture.owner.setGameMode(GameType.SPECTATOR);
                }
            });
            helper.runAfterDelay(200, () -> {
                var counts = new java.util.ArrayList<String>();
                boolean correct = true;
                for (int act = 0; act < fixtures.length; act++) {
                    var fixture = fixtures[act];
                    var links = drainLinks(fixture);
                    correct &= !fixture.power().isSummoned() && links.clears() == 1 && links.sets() == 0;
                    counts.add("ACT" + (act + 1) + " clear=" + links.clears() + " set=" + links.sets());
                }
                helper.assertTrue(correct, "Expected only the real clear over 100 spectator ticks: " + counts);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_4b_resolve", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void combatResolveEntryRetainsMaxLevelAndAct4(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "Tusk4bResolve");
            var power = fixture.power();
            power.setResolveLevel(power.getMaxResolveLevel());
            enterResolveThroughCombat(fixture);
            var effect = fixture.owner.getEffect(ModStatusEffects.RESOLVE);
            helper.assertTrue(effect != null && effect.getAmplifier() == power.getMaxResolveLevel(),
                    "The damage command did not trigger natural Resolve at the stored level");
            helper.assertTrue(power.getResolveLevel() == power.getMaxResolveLevel()
                            && TuskAddon.act(fixture.owner) == TuskAddon.ACT_4
                            && TuskAddon.state(fixture.owner).evolution().hasUnlock(TuskAddon.ACT_4),
                    "A natural Resolve entry lowered the earned level or ACT4");
            fixture.owner.removeEffect(ModStatusEffects.RESOLVE);
            command(fixture, "effect give @s jojo_ripples:resolve 15");
            helper.assertTrue(power.getResolveLevel() == 1
                            && TuskAddon.state(fixture.owner).evolution().hasUnlock(TuskAddon.ACT_4),
                    "An amplifier-zero command should set core Resolve to 1 without erasing the earned unlock");
            command(fixture, "effect clear @s jojo_ripples:resolve");
            helper.assertTrue(TuskAddon.state(fixture.owner).selectAct(TuskAddon.ACT_2),
                    "ACT2 must remain selectable at Resolve 1");
            enterResolveThroughCombat(fixture);
            var entry = fixture.owner.getEffect(ModStatusEffects.RESOLVE);
            helper.assertTrue(entry != null && entry.getAmplifier() == 1 && power.getResolveLevel() == 2,
                    "The pass 4c command recipe must enter Resolve and advance ACT2's user from 1 to 2");
            helper.succeed();
        });
    }

    private static void enterResolveThroughCombat(TuskFixture fixture) {
        command(fixture, "summon minecraft:husk ~4 ~ ~ {NoAI:1b,Silent:1b,Tags:[\"tusk_4c_resolve\"]}");
        command(fixture, "damage @e[type=minecraft:husk,tag=tusk_4c_resolve,sort=nearest,limit=1]"
                + " 200000 minecraft:mob_attack by @s");
    }

    private static void command(TuskFixture fixture, String input) {
        var source = fixture.owner.createCommandSourceStack().withPermission(4);
        fixture.owner.server.getCommands().performPrefixedCommand(source, input);
    }

    private static LinkCounts drainLinks(TuskFixture fixture) {
        fixture.channel.flushOutbound();
        int clears = 0;
        int sets = 0;
        for (Object message = fixture.channel.readOutbound(); message != null; message = fixture.channel.readOutbound()) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof TrSetStandEntityPacket link
                    && link.userId() == fixture.owner.getId()) {
                if (link.standEntityId() == 0) {
                    clears++;
                } else {
                    sets++;
                }
            }
        }
        return new LinkCounts(clears, sets);
    }

    private record LinkCounts(int clears, int sets) {}
}
