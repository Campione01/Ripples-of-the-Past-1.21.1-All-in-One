package rotp.addons.twoh.overwrite;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.impl.powers.hamon.entity.HamonZoomPunchEntity;
import rotp.core.impl.powers.pillarman.abilities.PillarmanAbsorptionAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.playerpower.PlayerPower;

final class TouchAbilities {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation FILE = TheWorldOverHeavenAddon.id("rotp_twoh/touch_abilities.json");
    private static volatile Map<ResourceLocation, Set<String>> abilities = Map.of();

    private TouchAbilities() {}

    @Nullable
    static ServerPlayer attacker(DamageSource source) {
        if (!TwohConfig.playerFistsMark() || source.is(DamageTypeTags.IS_EXPLOSION)) {
            return null;
        }
        if (source.getDirectEntity() instanceof HamonZoomPunchEntity fist) {
            // The extended arm can land after its action has finished ticking.
            if (fist.getOwner() instanceof ServerPlayer player && source.getEntity() == player
                    && owns(player, ModPlayerPowers.HAMON.get().getId(), "zoom_punch")) {
                return player;
            }
            return null;
        }
        if (source.is(DamageTypeTags.IS_PROJECTILE)) {
            return null;
        }
        EntityActionInstance action = EntityActionInstance._runningOwnTick();
        if (action != null) {
            if (!(action.getPowerUser() instanceof ServerPlayer player) || !(action.ability instanceof Ability ability)) {
                return null;
            }
            var id = ability.getAbilityId();
            if (id.powerClass() != PowerClass.PLAYER_POWER || !owns(player, id.powerTypeId(), id.nameInMoveset())) {
                return null;
            }
            boolean direct = source.getDirectEntity() == player && source.getEntity() == player;
            // Core intentionally keeps the actual absorption damage sourceless. The executing action identifies it.
            boolean absorption = ability instanceof PillarmanAbsorptionAbility && source.getDirectEntity() == null
                    && source.getEntity() == null && source.is(ModDamageTypes.PILLAR_MAN_ABSORPTION);
            return direct || absorption ? player : null;
        }
        return source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof ServerPlayer player
                && source.getEntity() == player && player.getMainHandItem().isEmpty() ? player : null;
    }

    private static boolean owns(ServerPlayer player, ResourceLocation powerId, String ability) {
        PlayerPower power = PlayerPower.get(player);
        return powerId != null && power != null && power.hasPower() && powerId.equals(power.getPowerType().getId())
                && abilities.getOrDefault(powerId, Set.of()).contains(ability);
    }

    static final class Loader extends SimplePreparableReloadListener<Map<ResourceLocation, Set<String>>> {
        @Override
        protected Map<ResourceLocation, Set<String>> prepare(ResourceManager manager, ProfilerFiller profiler) {
            try (Reader reader = manager.getResourceOrThrow(FILE).openAsReader()) {
                var decoded = Codec.unboundedMap(ResourceLocation.CODEC, Codec.STRING.listOf())
                        .parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow();
                Map<ResourceLocation, Set<String>> result = new HashMap<>();
                decoded.forEach((power, list) -> result.put(power, Set.copyOf(list)));
                return Map.copyOf(result);
            } catch (IOException | RuntimeException error) {
                LOGGER.error("Cannot load {}: {}", FILE, error.getMessage());
                return Map.of();
            }
        }

        @Override
        protected void apply(Map<ResourceLocation, Set<String>> loaded, ResourceManager manager, ProfilerFiller profiler) {
            abilities = loaded;
        }
    }
}
