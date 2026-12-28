package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.UUID;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohOnlinePlayer;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwritesPayload;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RealmBoundOverwriteGameTests {
    private RealmBoundOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohRealmBound")
    public static void realmStateExpiryReexposesTheOriginalPermanentWrite(GameTestHelper helper) {
        var target = helper.spawn(EntityType.COW, 0, 1, 0);
        var author = new TwohMockPlayer(helper);
        var id = TheWorldOverHeavenAddon.id("attr/movement_speed");
        var session = UUID.randomUUID();
        try {
            double base = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
            helper.assertTrue(write(author, target, id, 0.1, null), "The permanent write could not be applied");
            var original = OverwriteStates.records(target).getFirst();
            var oldNbt = OverwriteStates.StateRecord.CODEC.encodeStart(NbtOps.INSTANCE, original).getOrThrow();
            helper.assertValueEqual(OverwriteStates.StateRecord.CODEC.parse(NbtOps.INSTANCE, oldNbt).getOrThrow(), original,
                    "Unbound older state round trip");

            helper.assertTrue(write(author, target, id, 0.2, session) && write(author, target, id, 0.3, session),
                    "The two realm writes could not be applied");
            var active = OverwriteStates.records(target).getFirst();
            helper.assertTrue(!active.id().equals(original.id()) && active.realm() != null
                            && session.equals(active.realm().session()) && original.equals(active.realm().previous()),
                    "The realm state did not keep the original permanent record");
            var nbt = OverwriteStates.StateRecord.CODEC.encodeStart(NbtOps.INSTANCE, active).getOrThrow();
            helper.assertValueEqual(OverwriteStates.StateRecord.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow(),
                    active, "Bound state and prior permanent state round trip");
            helper.assertTrue(Math.abs(target.getAttributeValue(Attributes.MOVEMENT_SPEED) - base - 0.3) < 1e-6,
                    "The active realm attribute did not replace the permanent modifier");

            OverwriteStates.expireRealmStates(target);
            helper.assertValueEqual(OverwriteStates.records(target), List.of(original),
                    "An invalid realm session did not uncover the original permanent state");
            helper.assertTrue(Math.abs(target.getAttributeValue(Attributes.MOVEMENT_SPEED) - base - 0.1) < 1e-6,
                    "The original permanent modifier did not resume after realm expiry");
        } finally {
            for (var record : OverwriteStates.records(target)) {
                OverwriteStates.restore(target, record.id());
            }
            target.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRealmBound")
    public static void clearingTakesTheRealmWriteAndTheOneUnderIt(GameTestHelper helper) throws CommandSyntaxException {
        var target = helper.spawn(EntityType.COW, 0, 1, 0);
        var author = new TwohMockPlayer(helper);
        var id = TheWorldOverHeavenAddon.id("attr/movement_speed");
        try {
            double base = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
            helper.assertTrue(write(author, target, id, 0.1, null) && write(author, target, id, 0.2, UUID.randomUUID()),
                    "The permanent write and the realm write over it could not be applied");
            int cleared = helper.getLevel().getServer().getCommands().getDispatcher().execute("twoh overwrites clear @s",
                    author.createCommandSourceStack().withPermission(2).withSuppressedOutput());
            helper.assertValueEqual(cleared, 2, "Overwrites taken back, the covered one included");
            helper.assertTrue(OverwriteStates.records(target).isEmpty() && target.getAttributeValue(Attributes.MOVEMENT_SPEED) == base,
                    "The creature must have its own speed again");
        } finally {
            target.discard();
        }
        helper.succeed();
    }

    /** The icons at the upper right are what he has been sent last. */
    @GameTest(template = "empty", batch = "twohRealmBound")
    public static void whatIsWrittenOnHimIsSentAsItEndsAndAsHeComesBack(GameTestHelper helper) {
        var online = new TwohOnlinePlayer(helper, new BlockPos(1, 1, 1));
        var author = new TwohMockPlayer(helper);
        var id = TheWorldOverHeavenAddon.id("attr/movement_speed");
        helper.assertTrue(write(author, online.player(), id, 0.1, null), "The write on him could not be applied");
        helper.runAfterDelay(2, () -> {
            helper.assertValueEqual(sentLast(helper, online), List.of(id), "What he was sent after the write");
            online.logout();
            online.login();
        });
        helper.runAfterDelay(4, () -> {
            helper.assertValueEqual(sentLast(helper, online), List.of(id), "What he was sent as he came back");
            helper.getLevel().getServer().getCommands().performPrefixedCommand(
                    author.createCommandSourceStack().withPermission(2).withSuppressedOutput(), "twoh overwrites clear @s");
            helper.assertTrue(OverwriteStates.records(online.player()).isEmpty(), "The command left the write on him");
        });
        helper.runAfterDelay(6, () -> {
            helper.assertValueEqual(sentLast(helper, online), List.of(), "What he was sent after the command");
            helper.succeed();
        });
    }

    private static List<ResourceLocation> sentLast(GameTestHelper helper, TwohOnlinePlayer online) {
        var sent = online.drain(OverwritesPayload.class);
        helper.assertTrue(!sent.isEmpty(), "He was sent nothing");
        return sent.getLast().onSelf().stream().map(OverwriteWire.StateOnSelf::operation).toList();
    }

    private static boolean write(TwohMockPlayer author, net.minecraft.world.entity.LivingEntity target,
            ResourceLocation id, double amount, UUID session) {
        var attribute = ResourceLocation.withDefaultNamespace("generic.movement_speed");
        var modifier = new OverwriteStates.ModifierSpec(attribute, "add_value", amount);
        return OverwriteStates.write(author, target, id, Handler.ATTRIBUTE, "", amount, 30, false,
                List.of(modifier), 0, 0, session);
    }
}
