package rotp.addons.twoh;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.SubjectRef;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeldItemOfferGameTests {
    private HeldItemOfferGameTests() {}

    @GameTest(template = "empty", batch = "twoh_external_wire")
    public static void plateDetailRequiresSingleHeldNumberPlate(GameTestHelper helper) {
        var writer = new TwohMockPlayer(helper);
        withPlate(plate -> {
            writer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            writer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(plate));
            helper.assertValueEqual(permission(writer, false, operation(true)), Code.WRONG_TARGET,
                    "Plate detail accepted a diamond sword before the provider preview");
            helper.assertValueEqual(permission(writer, false, operation(false)), Code.OK,
                    "A different held-item operation inherited the plate restriction");
            helper.assertValueEqual(permission(writer, true, operation(true)), Code.OK,
                    "Plate detail refused a single offhand plate");
            writer.getOffhandItem().setCount(2);
            helper.assertValueEqual(permission(writer, true, operation(true)), Code.WRONG_TARGET,
                    "Plate detail accepted two plates after the stack changed");
        });
        helper.succeed();
    }

    private static Code permission(TwohMockPlayer writer, boolean offhand, OverwriteOperationDefinition op) {
        var stack = offhand ? writer.getOffhandItem() : writer.getMainHandItem();
        var subject = new SubjectRef.Item(SubjectRef.Kind.HELD_ITEM, writer.level().dimension().location(),
                writer.getUUID(), offhand ? "offhand" : "mainhand", BuiltInRegistries.ITEM.getKey(stack.getItem()),
                Optional.empty());
        return ExternalOverwriteTargets.permission(writer, op, OverwriteAvailability.Rules.DEFAULT, subject,
                writer, OperationSchema.Intent.NEUTRAL);
    }

    public static void withPlate(Consumer<Item> test) {
        var plate = BuiltInRegistries.ITEM.getHolder(ResourceLocation.parse("rotp_sbr_extras:number_plate"));
        if (plate.isPresent()) {
            test.accept(plate.get().value());
            return;
        }
        if (Boolean.getBoolean("rotp.twoh.gametest.requireIntegrationHosts")) {
            throw new IllegalStateException("The TWOH test server needs the SBR Extras number plate");
        }
        // The standalone TWOH GameTest classpath omits SBR Extras.
        var tag = TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("overwrite_single/rotp_sbr_extras/sbr/plate_detail"));
        StandProofGameTests.withItemTag(tag, Items.PAPER, () -> test.accept(Items.PAPER));
    }

    public static OverwriteOperationDefinition operation(boolean plate) {
        var id = ResourceLocation.parse(plate ? "rotp_sbr_extras:sbr/plate_detail" : "rotp_twoh_gametest:any_item");
        var schema = OperationSchema.simple(id, OperationSchema.Kind.EVENT, SubjectRef.Kind.HELD_ITEM,
                OperationSchema.Intent.NEUTRAL);
        var params = new JsonObject();
        params.addProperty("external_handler", plate ? "rotp_sbr_extras:plate_detail" : id.toString());
        return new OverwriteOperationDefinition(id, true, "item", OverwriteOperationDefinition.Handler.EXTERNAL,
                OverwriteOperationDefinition.Kind.EVENT, 2, List.of(OverwriteOperationDefinition.Target.HELD_ITEM),
                OverwriteOperationDefinition.Beneficial.NO, 3, null, List.of(), List.of(), params,
                OverwriteOperationDefinition.Voice.RELEASE, OverwriteOperationDefinition.Category.ITEM,
                OverwriteOperationDefinition.RealmPrice.NONE, 0, 0, false, schema);
    }
}
