package rotp.addons.twoh.overwrite.conversion.interop;

import java.util.Optional;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpecies;
import rotp.addons.twoh.overwrite.conversion.species.SpeciesProfile;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.impl.powers.hamon.abilities.HamonBreathAbility;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.playerpower.PlayerPower;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class MorphPowerInterop {
    private MorphPowerInterop() {}

    @SubscribeEvent
    public static void registerBreathRefusal(FMLCommonSetupEvent event) {
        var owner = ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "morph/hamon_breath");
        AbilityRefusals.register(owner, (ability, power, user) ->
                ability instanceof HamonBreathAbility && isUndeadMorph(user) ? ConditionCheck.NEGATIVE : null);
    }

    public static boolean isUndeadMorph(LivingEntity entity) {
        return activeProfile(entity).filter(profile -> profile.trait("undead").isPresent()).isPresent();
    }

    private static boolean hasMorphSunlightWeakness(LivingEntity entity) {
        return activeProfile(entity).filter(profile -> profile.weakness("sun_burn").isPresent()).isPresent();
    }

    /** Call from the species sun_burn path before applying the form's fire ticks. */
    public static boolean permitsMorphSunBurn(ServerPlayer player) {
        return !JojoDefinitions.isUndeadOrVampiric(player)
                && !CoreWeaknesses.isRemoved(player, CoreWeaknesses.SUNLIGHT);
    }

    /** Called only when the core has admitted an exposed entity to the native sunlight hit. */
    public static boolean petrifySunExposedMorph(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player) || !player.isAlive() || player.getAbilities().invulnerable) {
            return false;
        }
        var pillar = PlayerPower.getPowerData(player, ModPlayerPowers.PILLAR_MAN).orElse(null);
        if (pillar == null || !hasMorphSunlightWeakness(player)) {
            return false;
        }
        pillar.setStoneFormEnabled(true);
        pillar.setStoneFormPose(player.getRandom().nextInt(3));
        pillar.setBladesVisible(false);
        pillar.syncOnUpdate(player);
        return true;
    }

    private static Optional<SpeciesProfile> activeProfile(LivingEntity entity) {
        return entity instanceof ServerPlayer player
                ? MorphSpecies.active(player).map(form -> form.profile()) : Optional.empty();
    }
}
