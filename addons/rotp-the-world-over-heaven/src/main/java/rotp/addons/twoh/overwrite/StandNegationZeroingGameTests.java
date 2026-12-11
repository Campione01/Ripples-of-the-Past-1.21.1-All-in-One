package rotp.addons.twoh.overwrite;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.timestop.TimeStopLearning;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandNegationZeroingGameTests {
    @GameTest(template = "empty", batch = "twoh_zeroing")
    public static void o78NativeSealKeyBlocksTheSameZeroingMove(GameTestHelper test) {
        var writer = new TwohMockPlayer(test);
        var target = new TwohMockPlayer(test);
        var power = PowerClass.STAND.attachGet(target);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        String move = TimeStopLearning.TIME_STOP;
        var id = type.getId();
        var operation = TheWorldOverHeavenAddon.id("seal_ability");
        ZeroingAbilities.register(id, move);
        try {
            var ability = power.getAbility(move);
            var key = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "/" + move);
            test.assertTrue(StandNegation.sealableAbilities(target).contains(key), "Registered zeroing ability was not selectable");
            test.assertTrue(!StandNegation.sealsZeroing(target, move), "Unsealed move was blocked");
            test.assertTrue(OverwriteStates.write(writer, target, operation, Handler.SEAL_ABILITY,
                    key.toString(), 0, 0, true, List.of()), "Canonical seal row did not write");
            test.assertTrue(StandNegation.sealsZeroing(target, move)
                    && StandNegation.refusal(ability, power, target) != null, "Canonical seal did not block manual and automatic zeroing");
            var idToRestore = OverwriteStates.records(target).getFirst().id();
            test.assertTrue(OverwriteStates.restore(target, idToRestore) && !StandNegation.sealsZeroing(target, move),
                    "Restored seal row still blocked zeroing");
        } finally {
            ZeroingAbilities.unregister(id, move);
            for (var record : OverwriteStates.records(target)) {
                OverwriteStates.restore(target, record.id());
            }
            target.discard();
            writer.discard();
        }
        test.succeed();
    }
}
