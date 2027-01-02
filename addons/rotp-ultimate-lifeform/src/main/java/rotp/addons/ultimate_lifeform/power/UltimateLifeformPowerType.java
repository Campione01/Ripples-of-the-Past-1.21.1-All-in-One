package rotp.addons.ultimate_lifeform.power;

import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.addons.ultimate_lifeform.UltimateLifeformWeaknesses;
import com.illusivesoulworks.caelus.api.CaelusApi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;

public final class UltimateLifeformPowerType
        extends PlayerPowerType<UltimateLifeformData> {
    public static final int COLOR = 0x756B43;
    public static final double HIGH_ALTITUDE_LIMIT = 256.0D;
    public static final ResourceLocation FLIGHT_MODIFIER_ID =
            UltimateLifeformAddon.id("ultimate_flight");
    private static final AttributeModifier FLIGHT_MODIFIER =
            new AttributeModifier(
                    FLIGHT_MODIFIER_ID,
                    1.0D,
                    AttributeModifier.Operation.ADD_VALUE);

    public UltimateLifeformPowerType(
            ResourceLocation id, MovesetBuilder moveset) {
        super(id, moveset);
    }

    @Override
    public UltimateLifeformData newDataInstance() {
        return new UltimateLifeformData();
    }

    // 1.16 keepOnDeath compared two registry names by reference (never
    // equal), so the dimension never mattered. Unlike 1.16 the one whom a
    // blast threw up there keeps the power.
    @Override
    public boolean keepOnDeath(PlayerPower power) {
        var user = power.getUser();
        boolean thrown = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                .map(UltimateLifeformData::isBlownSkyward).orElse(false);
        return (!user.isInLava() && (thrown || user.getY() <= HIGH_ALTITUDE_LIMIT))
                || UltimateLifeformWeaknesses.isSuppressed(user, UltimateLifeformWeaknesses.ENVIRONMENTAL_POWER_LOSS);
    }

    // A Pillar Man's or vampire's body held beside this one no longer fears
    // the sun, nor the user's own Hamon.
    @Override
    public boolean liftsUndeadBody(PlayerPower power) {
        return true;
    }

    // Hamon learned while this body lasts comes to its end at once, as the
    // Hamon given with it.
    @Override
    public void onOtherPowerGiven(
            PlayerPower power, PlayerPowerType<?> given) {
        if (given == ModPlayerPowers.HAMON.get()) {
            PlayerPower.getPowerData(power.getUser(), ModPlayerPowers.HAMON)
                    .ifPresent(hamon -> hamon.raiseToFull(power.getUser()));
        }
    }

    @Override
    public boolean isLeapUnlocked(PlayerPower power) {
        return true;
    }

    @Override
    public float getLeapStrength(PlayerPower power) {
        return 2.0F;
    }

    @Override
    public int getLeapCooldownPeriod(PlayerPower power) {
        return 20;
    }

    @Override
    public float getLeapEnergyCost(PlayerPower power) {
        return 1200.0F;
    }

    // 1.16 NonStandPower.canLeap / onLeap went through hasEnergy and
    // consumeEnergy, which passed and took nothing for a creative user.
    @Override
    public boolean hasLeapEnergy(
            PlayerPower power, float energyCost) {
        return power.getCurTypeData(
                        UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                .map(data -> isCreative(power)
                        || data.hasEnergy(energyCost))
                .orElse(false);
    }

    @Override
    public boolean consumeLeapEnergy(
            PlayerPower power, float energyCost) {
        return power.getCurTypeData(
                        UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                .map(data -> isCreative(power)
                        || data.consumeEnergy(
                                power.getUser(), energyCost))
                .orElse(false);
    }

    private static boolean isCreative(PlayerPower power) {
        return power.getUser() instanceof Player player
                && player.getAbilities().instabuild;
    }

    @Override
    public void onLeap(PlayerPower power) {
        if (!(power.getUser() instanceof Player player)) {
            return;
        }
        UltimateLifeformData data = power.getCurTypeData(
                        UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                .orElse(null);
        // 1.16 onLeap asked whether an armor is on, which fire could take off
        // while the armor type stayed
        if (data == null || data.isArmorOn()) {
            return;
        }
        enableFlight(player);
        player.startFallFlying();
        data.setFlying(player, true);
    }

    @Override
    public float getStandMaxStaminaFactor(
            PlayerPower power, StandPower standPower) {
        return 1.0F;
    }

    @Override
    public float getStandStaminaRegenFactor(
            PlayerPower power, StandPower standPower) {
        return 1.0F;
    }

    public static void enableFlight(Player player) {
        AttributeInstance instance = player.getAttribute(
                CaelusApi.getInstance()
                        .getFallFlyingAttribute());
        if (instance != null
                && !instance.hasModifier(FLIGHT_MODIFIER_ID)) {
            instance.addTransientModifier(FLIGHT_MODIFIER);
        }
    }

    public static void disableFlight(Player player) {
        AttributeInstance instance = player.getAttribute(
                CaelusApi.getInstance()
                        .getFallFlyingAttribute());
        if (instance != null) {
            instance.removeModifier(FLIGHT_MODIFIER_ID);
        }
    }
}
