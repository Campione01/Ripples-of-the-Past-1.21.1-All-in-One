package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.FormKindsPayload;
import rotp.addons.twoh.net.OverwriteDefsPayload;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.entity.LifeClassifier;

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
    /** Bodies that the core uses for a skill of its own. */
    private static final List<ResourceLocation> OF_A_SKILL = List.of(ResourceLocation.parse("jojo_ripples:character"),
            ResourceLocation.parse("jojo_ripples:rps_kid"));
    /** Creatures without an egg or a natural spawn. */
    private static final List<ResourceLocation> UNBORN = List.of(
            ResourceLocation.withDefaultNamespace("giant"), ResourceLocation.withDefaultNamespace("illusioner"));

    private static final List<String> ULTIMATE_LIFE_FORM = List.of("rotp_ul:ultimate_rabbit", "rotp_ul:ultimate_phantom");

    private TwohEntityCatalogueGameTests() {}

    @GameTest(template = "empty", batch = "twoh_entity_catalogue", timeoutTicks = 250)
    public static void definitionsHideStandBodiesAndAbilityOutputs(GameTestHelper helper) {
        var snapshots = new ArrayList<FormKindsPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof FormKindsPayload kinds) {
                snapshots.add(kinds);
            }
        });
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection, Set.of(OverwriteDefsPayload.TYPE.id(), FormKindsPayload.TYPE.id()));
        FormTrials.finish(player.server);
        TwohPayloads.syncDefinitions(new OnDatapackSyncEvent(player.server.getPlayerList(), player));
        helper.assertTrue(snapshots.size() == 1, "Expected one packet with the kinds");
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            FormKindsPayload.STREAM_CODEC.encode(buf, snapshots.getFirst());
            var kinds = FormKindsPayload.STREAM_CODEC.decode(buf);
            var entities = kinds.standProducts();
            helper.assertTrue(entities.containsAll(expectedProducts()), "CATALOGUE_SHOWED_STAND_PRODUCTS missing="
                    + expectedProducts().stream().filter(id -> !entities.contains(id)).toList());
            helper.assertTrue(ORDINARY.stream().noneMatch(entities::contains),
                    "An ordinary creature, object or player was hidden from Time Flow");
            helper.assertTrue(OF_A_SKILL.stream().noneMatch(id -> entities.contains(id) || kinds.creatures().contains(id)),
                    "Left out where he picks a form, and only there: " + OF_A_SKILL);
            helper.assertTrue(kinds.creatures().containsAll(UNBORN) && kinds.creatures().containsAll(ORDINARY.subList(0, 2))
                    && kinds.things().contains(ORDINARY.get(2)), "Not offered: " + kinds);
            var beings = new TreeSet<String>();
            for (var type : BuiltInRegistries.ENTITY_TYPE) {
                var id = EntityType.getKey(type);
                if (LifeClassifier.of(type, helper.getLevel()) == LifeClassifier.Verdict.LIFE && !kinds.creatures().contains(id)
                        && !entities.contains(id) && !OF_A_SKILL.contains(id)) beings.add(id.toString());
            }
            var leftOut = FormTrials.leftOut(player.server);
            beings.removeIf(id -> leftOut.containsKey("entity " + id));
            beings.removeAll(ULTIMATE_LIFE_FORM);
            helper.assertTrue(beings.isEmpty(), "Creatures nobody is offered: " + beings);
            helper.assertTrue(leftOut.keySet().stream().noneMatch(kind -> kind.contains(" minecraft:")), "Left out of the game's own: " + leftOut);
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
        for (var id : OF_A_SKILL) {
            helper.assertTrue(ConversionResult.entity(level, BuiltInRegistries.ENTITY_TYPE.get(id)).isEmpty(), "Nothing is made " + id);
        }
        for (var id : UNBORN) {
            var result = ConversionResult.entity(level, BuiltInRegistries.ENTITY_TYPE.get(id));
            helper.assertTrue(result.filter(form -> form.kind() == ConversionResult.Kind.CREATURE).isPresent(),
                    "Not offered as a creature: " + id);
        }
        var wolf = ConversionResult.entity(level, BuiltInRegistries.ENTITY_TYPE.get(ORDINARY.getFirst())).orElseThrow();
        var cart = ConversionResult.entity(level, BuiltInRegistries.ENTITY_TYPE.get(ORDINARY.get(2))).orElseThrow();
        helper.assertValueEqual(wolf.kind(), ConversionResult.Kind.CREATURE, "Ordinary creature result");
        helper.assertValueEqual(cart.kind(), ConversionResult.Kind.OBJECT, "Ordinary minecart result");
        for (var type : List.of(EntityType.BLOCK_DISPLAY, EntityType.INTERACTION, EntityType.AREA_EFFECT_CLOUD, EntityType.FALLING_BLOCK,
                EntityType.EVOKER_FANGS, EntityType.COMMAND_BLOCK_MINECART, EntityType.LEASH_KNOT)) {
            helper.assertTrue(ConversionResult.entity(level, type).isEmpty(), "Nobody knows this as a thing: " + EntityType.getKey(type));
        }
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
