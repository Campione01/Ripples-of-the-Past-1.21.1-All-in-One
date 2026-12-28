package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import java.util.stream.Collectors;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.net.AttributeEditorPayloads;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.core.powersystem.PowerClass;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohAttributeRegistryGameTests {
    private TwohAttributeRegistryGameTests() {}

    @GameTest(template = "empty", batch = "twohR36Registry")
    public static void registryCatalogueCoversEverySupportedAttribute(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var pig = helper.spawn(EntityType.PIG, new BlockPos(0, 1, 0));
        var selected = new AttributeEditorPayloads.Query(new SessionNonce(1, 2), 3, new TargetRef(TargetKind.SELF, -1));
        var view = AttributeEditor.view(player, player, selected);
        var entityView = AttributeEditor.view(player, pig, selected);
        var rows = view.attributes();
        var ids = rows.stream().map(AttributeEditorPayloads.AttributeRow::id).collect(Collectors.toUnmodifiableSet());
        helper.assertTrue(rows.size() == ids.size() && ids.equals(BuiltInRegistries.ATTRIBUTE.keySet()),
                "Editor catalogue must equal the entire runtime attribute registry");
        helper.assertTrue(ids.containsAll(Set.of(ResourceLocation.parse("neoforge:swim_speed"),
                ResourceLocation.parse("neoforge:nametag_distance"), ResourceLocation.parse("neoforge:creative_flight"))),
                "NeoForge attributes are missing from the catalogue");
        for (String mod : List.of("puffish_attributes", "apothic_attributes")) {
            boolean required = Boolean.getBoolean("rotp.twoh.gametest.requireAttributeFixtures")
                    || mod.equals("puffish_attributes") && Boolean.getBoolean("rotp.twoh.gametest.requireIntegrationHosts");
            if (required || ModList.get().isLoaded(mod)) {
                helper.assertTrue(ModList.get().isLoaded(mod)
                                && ids.stream().anyMatch(value -> value.getNamespace().equals(mod)),
                        "Missing attribute fixture or registry entries for " + mod);
            }
        }
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            var attribute = row.id();
            var testMob = entityView.attributes().get(index);
            var instance = RegistryAttributes.instance(player, attribute);
            helper.assertTrue((instance != null) == (row.current() != null)
                            && (RegistryAttributes.instance(pig, attribute) != null) == (testMob.current() != null),
                    "Availability must match the actual AttributeMap: " + attribute);
            LogUtils.getLogger().info("TWOH_R36_CATALOGUE\t{}\t{}\t{}\t{}\t{}", attribute.getNamespace(),
                    attribute, row.toggle(), instance != null, testMob.current() != null);
        }
        for (var row : rows) {
            var absolute = row.current() == null ? null : row.current().absolute();
            helper.assertTrue(Double.isFinite(row.percent().min()) && Double.isFinite(row.percent().max())
                            && (absolute == null || Double.isFinite(absolute.min()) && Double.isFinite(absolute.max())),
                    "Non-finite write bounds for " + row.id() + ": " + row);
        }
        var packed = new FriendlyByteBuf(Unpooled.buffer());
        try {
            AttributeEditorPayloads.Catalogue.STREAM_CODEC.encode(packed, view);
            helper.assertValueEqual(AttributeEditorPayloads.Catalogue.STREAM_CODEC.decode(packed), view, "Catalogue round trip");
        } finally {
            packed.release();
        }
        var failures = new ArrayList<String>();
        for (var row : rows) {
            if (row.current() == null) continue;
            double existing = row.current().value();
            if (row.toggle()) {
                checkWrite(helper, player, row, "attr_toggle", List.of(existing == 0 ? 1D : 0D), failures);
            } else {
                var bounds = row.current().absolute();
                checkWrite(helper, player, row, "attr_set", List.of(existing / 2 + bounds.min() / 2,
                        existing / 2 + bounds.max() / 2, bounds.min(), bounds.max()), failures);
                checkWrite(helper, player, row, "attr_percent",
                        List.of(-20D, 20D, row.percent().max(), row.percent().min()), failures);
            }
        }
        helper.assertTrue(failures.isEmpty(), String.join("; ", failures));
        helper.succeed();
    }

    private static void checkWrite(GameTestHelper helper, TwohMockPlayer player, AttributeEditorPayloads.AttributeRow row,
            String operation, List<Double> candidates, List<String> failures) {
        try {
            writeAndRestore(helper, player, row, operation, candidates);
        } catch (GameTestAssertException e) {
            failures.add(e.getMessage());
        }
    }

    private static void writeAndRestore(GameTestHelper helper, TwohMockPlayer player, AttributeEditorPayloads.AttributeRow row,
            String operation, List<Double> candidates) {
        var definition = OverwriteDefinitions.current().operation(id(operation));
        String option = row.id().toString();
        var instance = RegistryAttributes.instance(player, row.id());
        double previous = nativeValue(player, instance, row.contextual());
        for (double candidate : candidates) {
            double accepted = LivingOverwriteHandlers.normalizedMagnitude(player, player, definition, option, candidate);
            if (!Double.isFinite(accepted)) continue;
            double desired = RegistryAttributes.desired(RegistryAttributes.baseline(instance), definition.attributeInput(), accepted);
            if (desired == previous) continue;
            helper.assertTrue(LivingOverwriteHandlers.apply(player, player, definition, option, accepted, null, 0),
                    "Write refused for " + row.id() + " via " + operation + " at " + accepted + " from " + previous);
            var record = OverwriteStates.records(player).getFirst();
            try {
                double actual = nativeValue(player, instance, row.contextual());
                helper.assertTrue(Math.abs(actual - desired) <= Math.max(1e-12, Math.ulp(desired) * 4),
                        "Written value did not match " + row.id() + " via " + operation + ": " + actual + " != " + desired);
            } finally {
                helper.assertTrue(OverwriteStates.restore(player, record.id()), "Restore refused for " + row.id());
            }
            helper.assertValueEqual(nativeValue(player, instance, row.contextual()), previous,
                    "Restore must preserve the original value of " + row.id());
            return;
        }
        helper.fail("No reachable changed value for " + row.id() + " via " + operation + " in " + candidates);
    }

    private static double nativeValue(LivingEntity target, AttributeInstance instance, boolean contextual) {
        if (!contextual) return instance.getValue();
        try {
            var api = Class.forName("net.puffish.attributesmod.api.DynamicModification");
            var dynamic = api.getMethod("create").invoke(null);
            api.getMethod("withPositive", Holder.class, LivingEntity.class).invoke(dynamic, instance.getAttribute(), target);
            return (double) api.getMethod("applyTo", double.class).invoke(dynamic, 0D);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not verify the Puffish dynamic attribute API", e);
        }
    }
}
