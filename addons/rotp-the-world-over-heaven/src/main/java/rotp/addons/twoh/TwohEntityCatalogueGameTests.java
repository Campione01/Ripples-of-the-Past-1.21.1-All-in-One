package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteDefsPayload;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohEntityCatalogueGameTests {
    private static final ResourceLocation CORE_STAND = ResourceLocation.parse("jojo_ripples:humanoid_stand");
    private static final Map<String, List<String>> EXAMPLES = Map.of(
            "rotp_harvest", List.of("rotp_harvest:harvest", "rotp_harvest:harvest_stand"),
            "rotp_zhp", List.of("rotp_zhp:hermito_purple"),
            "highwaystar", List.of("highwaystar:highway_star_sole", "highwaystar:highway_star_room"));
    private static final List<ResourceLocation> ORDINARY = List.of(
            ResourceLocation.withDefaultNamespace("wolf"), ResourceLocation.withDefaultNamespace("villager"),
            ResourceLocation.withDefaultNamespace("minecart"), ResourceLocation.withDefaultNamespace("player"));

    private TwohEntityCatalogueGameTests() {}

    @GameTest(template = "empty", batch = "twoh_entity_catalogue", timeoutTicks = 250)
    public static void definitionsHideStandBodiesAndAbilityOutputs(GameTestHelper helper) {
        var snapshots = new ArrayList<OverwriteDefsPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteDefsPayload defs) {
                snapshots.add(defs);
            }
        });
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection, Set.of(OverwriteDefsPayload.TYPE.id()));
        TwohPayloads.syncDefinitions(new OnDatapackSyncEvent(player.server.getPlayerList(), player));
        helper.assertTrue(snapshots.size() == 1, "Expected the existing definitions packet");
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OverwriteDefsPayload.STREAM_CODEC.encode(buf, snapshots.getFirst());
            var entities = OverwriteDefsPayload.STREAM_CODEC.decode(buf).forbidden().entities();
            helper.assertTrue(entities.containsAll(expectedProducts()), "CATALOGUE_SHOWED_STAND_PRODUCTS missing="
                    + expectedProducts().stream().filter(id -> !entities.contains(id)).toList());
            helper.assertTrue(ORDINARY.stream().noneMatch(entities::contains),
                    "An ordinary creature, object or player was hidden from Time Flow");
            helper.assertValueEqual(Set.copyOf(entities).size(), entities.size(), "Unique excluded registry IDs");
        } finally {
            buf.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_entity_catalogue", timeoutTicks = 250)
    public static void newTimeFlowWritesRejectExcludedKinds(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        helper.assertTrue(quote(player, ORDINARY.getFirst()) == Code.OK, "Wolf control could not be selected");
        for (var id : expectedProducts()) {
            helper.assertTrue(quote(player, id) == Code.WRONG_TARGET, "CATALOGUE_ACCEPTED_TIME_FLOW_STAND_TYPE " + id);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_entity_catalogue", timeoutTicks = 250)
    public static void formResultsRejectStandProductsAndKeepOrdinaryForms(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var id : expectedProducts()) {
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElseThrow();
            helper.assertTrue(ConversionResult.entity(level, type).isEmpty(), "CATALOGUE_ACCEPTED_FORM_STAND_TYPE " + id);
        }
        var wolf = ConversionResult.entity(level, BuiltInRegistries.ENTITY_TYPE.get(ORDINARY.getFirst())).orElseThrow();
        var cart = ConversionResult.entity(level, BuiltInRegistries.ENTITY_TYPE.get(ORDINARY.get(2))).orElseThrow();
        helper.assertValueEqual(wolf.kind(), ConversionResult.Kind.CREATURE, "Ordinary creature result");
        helper.assertValueEqual(cart.kind(), ConversionResult.Kind.OBJECT, "Ordinary minecart result");
        helper.succeed();
    }

    private static Code quote(TwohMockPlayer player, ResourceLocation type) {
        var spec = new TimeFlowSpec(Scope.AREA, 1, 2, TimeFlowSpec.Thought.DEFAULT, Map.of(), Map.of(type, false));
        return TwohTimeFlow.quote(player, TwohTimeFlow.select(player, spec)).code();
    }

    private static List<ResourceLocation> expectedProducts() {
        List<ResourceLocation> ids = new ArrayList<>();
        ids.add(CORE_STAND);
        EXAMPLES.entrySet().stream().sorted(Map.Entry.comparingByKey()).filter(e -> ModList.get().isLoaded(e.getKey()))
                .flatMap(e -> e.getValue().stream()).map(ResourceLocation::parse).forEach(ids::add);
        if (ModList.get().isLoaded("rotp_sex_pistols")) {
            BuiltInRegistries.ENTITY_TYPE.keySet().stream().filter(id -> id.getNamespace().equals("rotp_sex_pistols"))
                    .filter(id -> id.getPath().matches("sex_pistols_[123567]")).sorted().forEach(ids::add);
        }
        return ids;
    }
}
