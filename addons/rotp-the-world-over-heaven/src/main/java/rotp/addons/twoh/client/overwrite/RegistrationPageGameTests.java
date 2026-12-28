package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.page.MarkSelection;
import rotp.addons.twoh.client.overwrite.page.TraceRows;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegistrationPageGameTests {
    private static final SessionNonce NONCE = SessionNonce.from(new UUID(12, 31));
    private static final ResourceLocation ZOMBIE = ResourceLocation.withDefaultNamespace("zombie");
    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");

    private RegistrationPageGameTests() {}

    @GameTest(template = "empty")
    public static void overwriteClientSeparatesRegisteredDeathsAndRestores(GameTestHelper helper) {
        var name = Component.translatable("entity.minecraft.zombie");
        var mark = new OwModel.MarkRow(3, 10, name, ZOMBIE, false, 2, OwModel.Truth.NONE, null, false, false);
        var erased = new OwModel.MarkRow(4, -1, name, ZOMBIE, false, 0, OwModel.Truth.NONE, null, false, false,
                null, true, OwCodes.StateCode.NO_PERMISSION);
        var vessel = new OwModel.RestorableRow(5, name, ZOMBIE, OVERWORLD, BlockPos.ZERO, 0, OwCodes.StateCode.OK, null);
        var death = clientDeath(6, 20L, OwCodes.StateCode.OK);
        var offline = clientDeath(7, 40L, OwCodes.StateCode.OFFLINE);
        var unlinked = clientDeath(8, 50L, OwCodes.StateCode.OK);
        var blocked = clientDeath(9, 30L, OwCodes.StateCode.OK);
        var earlier = clientDeath(10, 10L, OwCodes.StateCode.OK);
        var registered = List.of(
                new RegisteredRow(0, name, ZOMBIE, RegistrationState.FALLEN, true, death.row()),
                new RegisteredRow(1, name, ZOMBIE, RegistrationState.FALLEN, true, offline.row()),
                new RegisteredRow(2, name, ZOMBIE, RegistrationState.FALLEN, false, blocked.row()),
                new RegisteredRow(3, name, ZOMBIE, RegistrationState.ERASED, false),
                new RegisteredRow(4, name, ZOMBIE, RegistrationState.FALLEN, true, earlier.row()));
        var marked = OwCodes.TargetKind.MARK;
        var record = OwCodes.TargetKind.DEAD;
        var page = new OwModel.Page(NONCE, 500, marked, mark.row(), List.of(mark, erased),
                List.of(unlinked, offline, blocked, earlier, death), null, false, name, OwModel.Truth.NONE,
                List.of(), List.of(), List.of(), -1, 50, List.of(), registered, List.of(vessel));
        helper.assertValueEqual(page.latestRevivable().orElseThrow(), death,
                "Only a linked, revivable registration with an available death can feed the wheel");
        helper.assertTrue(page.allowsOperation(marked, mark.row(), Handler.HARM)
                        && !page.allowsOperation(marked, erased.row(), Handler.HARM)
                        && page.allowsOperation(marked, erased.row(), Handler.RESTORE_TRUTH)
                        && page.restoreStatus(marked, erased.row()).orElseThrow() == OwCodes.StateCode.NO_PERMISSION,
                "Erased marks must keep their restore refusal and reject ordinary operations");
        helper.assertTrue(page.deadRow(vessel.row()).isEmpty() && page.restorableRow(death.row()).isEmpty()
                        && page.allowsOperation(record, death.row(), Handler.REVIVE)
                        && !page.allowsOperation(record, death.row(), Handler.RESTORE_TRUTH)
                        && page.allowsOperation(vessel.target(), vessel.row(), Handler.RESTORE_TRUTH)
                        && !page.allowsOperation(record, vessel.row(), Handler.REVIVE),
                "A vessel must allow Restore Truth alone and stay out of the death list");
        var selected = new MarkSelection();
        selected.toggle(erased.row());
        selected.keepListed(page.marks());
        helper.assertTrue(selected.isEmpty() && TraceRows.living(page.marks()).equals(List.of(mark)),
                "A mark retained its batch selection after erasure");
        var facts = new TargetFacts(new Facts(Target.MOB));
        var snapshot = new LivingSnapshot(name, ZOMBIE, 0, 0, 0, 0, 0, List.of(), null, null, List.of(), 0);
        int subject = Integer.MAX_VALUE;
        try {
            OwRows.mark(new MarkRow(subject, 10, 0, Vec3.ZERO, facts, snapshot, null));
            helper.assertTrue(OwRows.subject(marked, subject) != null, "Living subject missing before erasure");
            OwRows.mark(new MarkRow(subject, -1, 0, Vec3.ZERO, facts, snapshot, null, false,
                    java.util.Optional.empty(), 0, -1, true, Code.OK));
            helper.assertTrue(OwRows.subject(marked, subject) == null, "Erasure left a provider's living subject behind");
        } finally {
            OwRows.remove(marked, subject);
        }
        helper.succeed();
    }

    private static OwModel.DeadRow clientDeath(int row, long gameTime, OwCodes.StateCode status) {
        return new OwModel.DeadRow(row, Component.literal("Fallen " + row), ZOMBIE, OwCodes.DeadCategory.OTHER,
                0, 0, OVERWORLD, BlockPos.ZERO, OwModel.Truth.NONE, 100, status, null, gameTime);
    }
}
