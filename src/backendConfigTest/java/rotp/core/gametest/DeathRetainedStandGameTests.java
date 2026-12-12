package rotp.core.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
@GameTestHolder(DeathRetainedStandGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class DeathRetainedStandGameTests {
    static final String NAMESPACE = "rotp_backend_config";
    private static final String BATCH = "stand_death_retention";
    private static final ResourceLocation STAND = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "death_retained_stand");
    private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "death_retained_skin");

    private DeathRetainedStandGameTests() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        if (NAMESPACE.equals(System.getProperty("neoforge.enabledGameTestNamespaces"))
                && event.getRegistryKey().equals(JojoRegistries.DEFAULT_STANDS_REG_KEY)) {
            event.register(JojoRegistries.DEFAULT_STANDS_REG_KEY, STAND, () -> new NoSummonStandType(null, new MovesetBuilder(), STAND) {
                @Override
                public boolean keepOnDeath(StandPower power) {
                    return power.getUser() instanceof Player player && player.isDeadOrDying()
                            && StandPower.get(player) == power && power.getPowerType() == this
                            && power.getStandInstance().orElseThrow().getSelectedSkin().equals(Optional.of(SKIN));
                }
            });
        }
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH)
    public static void retainedStandDoesNotDropADisc(GameTestHelper helper) {
        Player player = retainingPlayer(helper);
        var area = player.getBoundingBox().inflate(2.0D);
        try (var ignored = new DeathSettings(true)) {
            player.kill();
            helper.assertTrue(player.isDeadOrDying() && StandPower.get(player).getPowerType() != null,
                    "The retained Stand's owner must be dead");
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, area,
                    item -> item.getItem().getItem() instanceof StandDiscItem).isEmpty(),
                    "A retained Stand dropped a disc even though its death rule keeps it");
        }
        finally {
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, area,
                    item -> item.getItem().getItem() instanceof StandDiscItem).forEach(ItemEntity::discard);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = BATCH)
    public static void deadOfflinePlayerKeepsStandClaim(GameTestHelper helper) throws IOException {
        Player player = retainingPlayer(helper);
        var level = helper.getLevel();
        var server = level.getServer();
        var registry = PlayerStandRegistry.get(server);
        CompoundTag previous = registry.save(new CompoundTag(), level.registryAccess());
        Path playerFile = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getUUID() + ".dat");
        try (var ignored = new DeathSettings(false)) {
            player.kill();
            helper.assertTrue(player.isDeadOrDying(), "The offline fixture must be saved on the death screen");
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            saved.putString("Dimension", level.dimension().location().toString());
            saved.putInt("playerGameType", GameType.SURVIVAL.getId());
            NbtIo.writeCompressed(saved, playerFile);
            StandUniquenessApi.resyncFromPlayerData(server);
            var holding = registry.holding(player.getUUID());
            helper.assertTrue(holding != null && STAND.equals(holding.equipped()),
                    "Rebuilding from an offline dead player released the Stand kept by its death rule");
        }
        finally {
            registry.readFrom(previous);
            player.discard();
            Files.deleteIfExists(playerFile);
        }
        helper.succeed();
    }

    private static Player retainingPlayer(GameTestHelper helper) {
        Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(0.5D, 1.0D, 0.5D)));
        var type = JojoRegistries.DEFAULT_STANDS_REG.get(STAND);
        helper.assertTrue(type != null, "Missing the registered death-retention fixture Stand");
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        power.getStandInstance().orElseThrow().setCustomSkin(Optional.of(SKIN));
        return player;
    }

    private static ModConfigSpec.BooleanValue deathSetting(String name) {
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Keep Powers After Death", name));
    }

    private static final class DeathSettings implements AutoCloseable {
        private final ModConfigSpec.BooleanValue keep = deathSetting("keepStandOnDeath");
        private final ModConfigSpec.BooleanValue drop = deathSetting("dropStandDisc");
        private final boolean previousKeep = keep.get();
        private final boolean previousDrop = drop.get();

        private DeathSettings(boolean dropDiscs) {
            keep.set(false);
            drop.set(dropDiscs);
        }

        @Override
        public void close() {
            keep.set(previousKeep);
            drop.set(previousDrop);
        }
    }
}
