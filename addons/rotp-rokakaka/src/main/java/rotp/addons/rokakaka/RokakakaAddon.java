package rotp.addons.rokakaka;

import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.entity.LivingRevivalBlocker;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;

@Mod(RokakakaAddon.MOD_ID)
public final class RokakakaAddon {
    public static final String MOD_ID = "rotp_rokakaka";

    public RokakakaAddon(IEventBus bus, ModContainer container) {
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_GOLD_EXPERIENCE_LIVING_HEAL_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_LIVING_REVIVAL_BLOCKERS_V1)) {
            throw new IllegalStateException("Rokakaka requires the R775 living heal and revival hooks");
        }
        var builder = new ModConfigSpec.Builder();
        Plants.configure(builder);
        Sites.configure(builder);
        MapTrade.configure(builder);
        Penalties.configure(builder);
        Exchange.configure(builder);
        Pairings.configure(builder);
        Shrine.configure(builder);
        container.registerConfig(ModConfig.Type.COMMON, builder.build());
        Content.register(bus);
        RokakakaParticles.register(bus);
        RokakakaState.register(bus);
        Plants.register(bus);
        Sites.register(bus);
        MapTrade.register(bus);
        Penalties.register(bus);
        Exchange.register(bus);
        Pairings.register(bus);
        Shrine.register(bus);
        RokakakaHistoryParticipant.register();
        LivingRevivalBlockers.register(id("fusion"), new LivingRevivalBlocker() {
            @Override
            public boolean isBlocked(LivingEntity entity, LivingRevivalKind kind) {
                var state = RokakakaState.peek(entity);
                return state != null && state.fusionDeathMarked;
            }

            @Override
            public boolean isBlocked(MinecraftServer server, UUID identity, EntityType<?> type, LivingRevivalKind kind) {
                return RokakakaWorldData.get(server).sacrifices.containsKey(identity);
            }
        });
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    static DamageSource damage(LivingEntity target, String path, @Nullable LivingEntity attacker) {
        var key = ResourceKey.create(Registries.DAMAGE_TYPE, id(path));
        return new DamageSource(target.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(key), attacker);
    }
}
