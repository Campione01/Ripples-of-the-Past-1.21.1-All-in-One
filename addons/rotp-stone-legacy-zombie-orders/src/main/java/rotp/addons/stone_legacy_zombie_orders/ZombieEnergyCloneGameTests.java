package rotp.addons.stone_legacy_zombie_orders;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ZombieOrdersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ZombieEnergyCloneGameTests {
    private ZombieEnergyCloneGameTests() {}

    @GameTest(template = "empty", templateNamespace = "jojo_ripples", timeoutTicks = 20)
    public static void emptyOriginConversionBlocksRaceExchange(GameTestHelper helper) {
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(target);
        var zombie = ModPlayerPowers.ZOMBIE.get();
        var hamon = ModPlayerPowers.HAMON.get();
        power.setPowerType(zombie);
        helper.assertTrue(PlayerPowerTransitions.snapshotCurrent(power).isPresent(),
                "An ordinary Zombie slot should allow a snapshot before conversion ownership");

        var conversion = ZombieOrdersAddon.conversion(target);
        conversion.markConvertedFromNoPower(UUID.randomUUID());
        helper.assertTrue(power.getRetainedTemporaryType() == null
                && PlayerPowerTransitions.snapshotCurrent(power).isEmpty()
                && PlayerPowerTransitions.exchangeFresh(power, zombie.getId(), hamon).isEmpty()
                && power.getPowerType() == zombie,
                "This add-on's empty-origin temporary conversion must block reversible exchanges");

        conversion.clear();
        helper.assertTrue(PlayerPowerTransitions.exchangeFresh(power, zombie.getId(), hamon).isPresent()
                && power.getPowerType() == hamon, "The slot must unlock when the add-on ends its conversion");
        target.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void standHarmReleasesOneConvertedPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        Cow owner = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Converted"));
        FakePlayer other = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "OtherZombie"));
        try {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
            power.setPowerType(ModPlayerPowers.HAMON.get());
            var hamon = power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            hamon.setBreathingLevel(52.375F);
            hamon.setEnergy(0.0F);
            var zombie = ModPlayerPowers.ZOMBIE.get();
            ZombieOwnership.markConverted(player, owner,
                    PlayerPowerTransitions.forceTemporary(power, zombie).orElseThrow());
            PlayerPower otherPower = PowerClass.PLAYER_POWER.attachGet(other);
            otherPower.setPowerType(zombie);
            ZombieOwnership.markConvertedFromNoPower(other, owner);

            var source = ZombieOrdersAddon.internalId("gametest_stand_harm");
            StandNullificationEvent.postStandTarget(player, player, source);
            helper.assertTrue(power.getPowerType() == zombie && ZombieOwnership.isControlled(player),
                    "Ordinary Stand nullification lifted a vampire's conversion");
            StandNullificationEvent.postStandHarm(player, player, source);
            helper.assertTrue(player.isAlive() && power.getPowerType() == ModPlayerPowers.HAMON.get()
                            && power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow().getBreathingLevel() == 52.375F
                            && power.getRetainedTemporaryType() == null && !ZombieOwnership.isControlled(player)
                            && ZombieOwnership.ownerUuid(player).isEmpty(),
                    "The living player did not regain Hamon free of the vampire's control");
            var roster = ZombieOrdersAddon.roster(owner).ownedZombies();
            helper.assertTrue(!roster.contains(player.getUUID()) && roster.contains(other.getUUID())
                            && ZombieOwnership.isControlled(other) && otherPower.getPowerType() == zombie,
                    "Releasing one player changed the other conversion or left the roster stale");

            StandNullificationEvent.postStandHarm(player, other, source);
            helper.assertTrue(other.isAlive() && otherPower.getPowerType() == null
                            && !ZombieOwnership.isControlled(other) && ZombieOwnership.ownerUuid(other).isEmpty()
                            && ZombieOrdersAddon.roster(owner).ownedZombies().isEmpty(),
                    "A conversion from an empty slot did not end on the living player");
            helper.succeed();
        } finally {
            player.discard();
            other.discard();
            owner.discard();
        }
    }

    @GameTest(template = "empty", templateNamespace = "rotp_addon_api_smoke", timeoutTicks = 20)
    public static void restoredAddonEnergyComesFromZombieDeath(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "EnergyClone");
        FakePlayer original = new FakePlayer(level, profile);
        FakePlayer replacement = new FakePlayer(level, profile);
        Cow owner = EntityType.COW.create(level);
        helper.assertTrue(owner != null, "Missing owner fixture");
        try {
            PlayerPowerType<?> speedwagon = JojoRegistries.PLAYER_POWER_TYPES_REG.get(
                    ResourceLocation.fromNamespaceAndPath("rotp_sp", "speedwagon"));
            helper.assertTrue(speedwagon != null, "This focused test requires Speedwagon");
            PlayerPower oldPower = PowerClass.PLAYER_POWER.attachGet(original);
            oldPower.setPowerType(speedwagon);
            ((PlayerPowerData) oldPower.getCurTypeData()).setCommandEnergy(original, 1000.0F);
            helper.assertTrue(((PlayerPowerData) oldPower.getCurTypeData()).getCommandEnergy() == 1000.0F,
                    "Could not prepare original addon energy");
            var snapshot = PlayerPowerTransitions.forceTemporary(
                    oldPower, ModPlayerPowers.ZOMBIE.get()).orElseThrow();
            ZombieOwnership.markConverted(original, owner, snapshot);
            oldPower.getCurTypeData(ModPlayerPowers.ZOMBIE).orElseThrow()
                    .setEnergy(original, 37.0F);

            // Rebuild from serialized state before entering the actual Clone hook.
            var powerNbt = oldPower.serializeNBT(registries).copy();
            var conversionNbt = ZombieOrdersAddon.conversion(original)
                    .serializeNBT(registries).copy();
            oldPower.deserializeNBT(registries, powerNbt);
            ZombieOrdersAddon.conversion(original).deserializeNBT(registries, conversionNbt);
            replacement.restoreFrom(original, false);

            PlayerPower restored = PlayerPower.get(replacement);
            helper.assertTrue(restored != null && restored.getPowerType() == speedwagon,
                    "Death Clone did not restore the addon power");
            helper.assertTrue(((PlayerPowerData) restored.getCurTypeData()).getCommandEnergy() == 37.0F,
                    "Death Clone kept snapshot energy instead of Zombie energy");
            var restoredNbt = restored.serializeNBT(registries).copy();
            helper.assertTrue(restoredNbt.getCompound("powersData")
                            .getCompound("rotp_sp:speedwagon")
                            .getFloat("SpeedwagonEnergy") == 37.0F,
                    "Restored energy was not persisted");
            restored.deserializeNBT(registries, restoredNbt);
            helper.assertTrue(((PlayerPowerData) restored.getCurTypeData()).getCommandEnergy() == 37.0F,
                    "Restored energy changed on NBT reload");
            helper.assertTrue(!ZombieOrdersAddon.conversion(replacement).isConverted(),
                    "Death Clone retained the temporary conversion");
            helper.succeed();
        } finally {
            original.discard();
            replacement.discard();
            if (owner != null) {
                owner.discard();
            }
        }
    }
}
