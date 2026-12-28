package rotp.addons.twoh;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverHeavenTuningGameTests {
    private TwohOverHeavenTuningGameTests() {}

    @GameTest(template = "empty", batch = "twoh_over_heaven_tuning")
    public static void c11OverHeavenUsesScaledDatapackChargeTicks(GameTestHelper helper) {
        var resources = helper.getLevel().getServer().getResourceManager();
        var original = OverwriteDefinitions.current();
        int baseTicks = 100;
        var tuningJson = original.tuning().toJson();
        tuningJson.addProperty("over_heaven_charge_ticks", baseTicks);

        var starts = new ArrayList<OverwriteChargeV2Payload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload charge && charge.phase() == ChargePhase.START) {
                starts.add(charge);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                        && stand.summon(player, power), "C11 fixture could not summon TWOH");
        var wolf = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2)));
        try {
            reloadTuning(resources, tuningJson);
            helper.assertTrue(new TwohOverwriteRuntime().startOverHeaven(player), "C11 Over Heaven did not start");
            helper.assertTrue(starts.size() == 1 && starts.getFirst().entries().stream()
                            .anyMatch(entry -> entry.target().entityId() == wolf.getId()),
                    "C11 Over Heaven did not send the charge start for the fixture target");
            helper.assertValueEqual(starts.getFirst().requiredTicks(), TwohOverwriteCharges.scaledChargeTicks(player, baseTicks),
                    "C11_OVER_HEAVEN_REQUIRED_TICKS");
        } finally {
            reloadTuning(resources, original.tuning().toJson());
            wolf.discard();
        }
        helper.assertTrue(original.toJson().equals(OverwriteDefinitions.current().toJson()),
                "C11 fixture did not restore the original overwrite definitions");
        helper.succeed();
    }

    private static void reloadTuning(ResourceManager base, JsonObject tuning) {
        readTuning(base, tuning);
        // This isolated loader has no OnDatapackSyncEvent to publish its completed catalogue.
        OverwriteDefinitions.commitReload();
    }

    /** The part of a /reload before its OnDatapackSyncEvent. */
    static void readTuning(ResourceManager base, JsonObject tuning) {
        ResourceLocation file = TheWorldOverHeavenAddon.id("rotp_twoh/overwrite_tuning.json");
        byte[] contents = tuning.toString().getBytes(StandardCharsets.UTF_8);
        var source = base.getResource(file).orElseThrow().source();
        var resource = new Resource(source, () -> new ByteArrayInputStream(contents));
        var overlay = new ResourceManager() {
            @Override public Set<String> getNamespaces() { return base.getNamespaces(); }
            @Override public Optional<Resource> getResource(ResourceLocation key) {
                return file.equals(key) ? Optional.of(resource) : base.getResource(key);
            }
            @Override public List<Resource> getResourceStack(ResourceLocation key) {
                return file.equals(key) ? List.of(resource) : base.getResourceStack(key);
            }
            @Override public Stream<PackResources> listPacks() { return base.listPacks(); }
            @Override
            public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
                return base.listResources(path, filter);
            }
            @Override
            public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
                return base.listResourceStacks(path, filter);
            }
        };
        var barrier = new PreparableReloadListener.PreparationBarrier() {
            @Override public <T> CompletableFuture<T> wait(T prepared) {
                return CompletableFuture.completedFuture(prepared);
            }
        };
        new OverwriteDefinitions.Loader().reload(barrier, overlay, InactiveProfiler.INSTANCE, InactiveProfiler.INSTANCE,
                Runnable::run, Runnable::run).join();
    }
}
