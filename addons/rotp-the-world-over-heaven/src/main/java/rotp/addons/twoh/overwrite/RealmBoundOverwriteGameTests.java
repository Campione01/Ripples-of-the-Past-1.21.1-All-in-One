package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.UUID;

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

    private static boolean write(TwohMockPlayer author, net.minecraft.world.entity.LivingEntity target,
            ResourceLocation id, double amount, UUID session) {
        var attribute = ResourceLocation.withDefaultNamespace("generic.movement_speed");
        var modifier = new OverwriteStates.ModifierSpec(attribute, "add_value", amount);
        return OverwriteStates.write(author, target, id, Handler.ATTRIBUTE, "", amount, 30, false,
                List.of(modifier), 0, 0, session);
    }
}
