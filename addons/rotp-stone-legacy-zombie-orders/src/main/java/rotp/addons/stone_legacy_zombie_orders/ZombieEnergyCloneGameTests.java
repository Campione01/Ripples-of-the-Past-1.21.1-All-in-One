package rotp.addons.stone_legacy_zombie_orders;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.type.UsableInHand;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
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

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aSummonAddsTheZombieAndDeathTakesOnlyThat(GameTestHelper helper) {
        var level = helper.getLevel();
        var hamon = ModPlayerPowers.HAMON.get();
        var pillarMan = ModPlayerPowers.PILLAR_MAN.get();
        var vampirism = ModPlayerPowers.VAMPIRISM.get();
        var zombie = ModPlayerPowers.ZOMBIE.get();
        FakePlayer vampire = dying(helper, "Summoner", 0);
        FakePlayer converted = dying(helper, "HamonUser", 1);
        FakePlayer charged = dying(helper, "ChargedHamon", 1);
        FakePlayer reborn = new FakePlayer(level, converted.getGameProfile());
        try {
            PlayerPower owner = PowerClass.PLAYER_POWER.attachGet(vampire);
            owner.setPowerType(vampirism);
            owner.getCurTypeData(ModPlayerPowers.VAMPIRISM).orElseThrow().setVampireFullPower(true, vampire);
            vampire.getAbilities().instabuild = true;

            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(converted);
            power.setPowerType(pillarMan);
            power.setPowerType(hamon);
            var training = power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            training.setBreathingLevel(52.375F);
            training.setEnergy(3.0F);

            // Hamon wards the vampire off, whichever bar its user has open
            PlayerPower chargedPower = PowerClass.PLAYER_POWER.attachGet(charged);
            chargedPower.setPowerType(hamon);
            var charge = chargedPower.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            charge.setBreathingLevel(100.0F);
            charge.setEnergy(5.0F);
            chargedPower.setPowerType(pillarMan);

            AvailableAbilities available = new AvailableAbilities();
            available.update(owner, owner.getMoveset());
            var summon = owner.getAbility("vampirism_zombie_summon");
            var check = available.getContextVariationContainer(summon);
            helper.assertTrue(check != null && AbilityInput.withConditionCheck(check, vampire, InputMethod.CLICK),
                    "Setup: the vampire could not call zombies");
            AbilityInput.keyPress((short) 33, check.ability, vampire, null, InputMethod.CLICK, 0.0F,
                    BufferingState.clickCanBuffer(), summon.getAbilityId());
            LivingComponentAction actions = LivingComponentAction.getComponent(vampire);
            for (int tick = 0; tick < 3; tick++) {
                actions.tick();
            }

            helper.assertTrue(power.heldTypes().equals(List.of(pillarMan, hamon, zombie)) && power.getPowerType() == zombie
                            && ZombieOwnership.isControlled(converted) && converted.deathTime == 0,
                    "The dying Hamon user did not rise as a zombie with all they had: " + power.heldTypes());
            helper.assertTrue(power.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow() == training && training.getEnergy() == 3.0F,
                    "The summon touched the Hamon beside the zombie");
            helper.assertTrue(chargedPower.heldTypes().equals(List.of(hamon, pillarMan)),
                    "Hamon behind another bar did not ward the vampire off: " + chargedPower.heldTypes());

            reborn.restoreFrom(converted, false);
            PlayerPower after = PlayerPower.get(reborn);
            helper.assertTrue(after.heldTypes().equals(List.of(pillarMan, hamon)) && after.getPowerType() == hamon
                            && !ZombieOwnership.isControlled(reborn),
                    "Death took more or less than the zombie: " + after.heldTypes());
            var kept = after.getCurTypeData(ModPlayerPowers.HAMON).orElseThrow();
            helper.assertTrue(kept.getBreathingLevel() == 52.375F && kept.getEnergy() == 3.0F,
                    "The Hamon came back changed: breathing " + kept.getBreathingLevel() + ", energy " + kept.getEnergy());
            helper.succeed();
        } finally {
            LivingComponentAction.getComponent(vampire).setAction(null, SyncType.NO_SYNC);
            level.getEntitiesOfClass(HungryZombieEntity.class, vampire.getBoundingBox().inflate(2.0D),
                    called -> called.getOwner() == vampire).forEach(HungryZombieEntity::discard);
            vampire.discard();
            converted.discard();
            charged.discard();
            reborn.discard();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aConversionEndsWhereTheZombieWasTakenBefore(GameTestHelper helper) {
        Cow owner = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Freed"));
        FakePlayer reborn = new FakePlayer(helper.getLevel(), player.getGameProfile());
        try {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
            power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            ZombieOwnership.markConverted(player, owner,
                    PlayerPowerTransitions.forceTemporary(power, ModPlayerPowers.ZOMBIE.get()).orElseThrow());
            power.takePower(ModPlayerPowers.ZOMBIE.get());
            reborn.restoreFrom(player, false);
            helper.assertTrue(PlayerPower.get(reborn).heldTypes().equals(List.of(ModPlayerPowers.PILLAR_MAN.get()))
                            && !ZombieOwnership.isControlled(reborn)
                            && ZombieOrdersAddon.roster(owner).ownedZombies().isEmpty(),
                    "One freed of the zombie stayed the vampire's after death");
            helper.succeed();
        } finally {
            player.discard();
            reborn.discard();
            owner.discard();
        }
    }

    /** In the arms' mode of a Stand the click that has one's own hungry zombie wait stays the player's. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void onesOwnHungryZombieKeepsTheClickFromTheArms(GameTestHelper helper) {
        FakePlayer vampire = dying(helper, "ZombieOwner", 0);
        FakePlayer other = dying(helper, "SomebodyElse", 0);
        HungryZombieEntity zombie = new HungryZombieEntity(helper.getLevel());
        try {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(vampire);
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            zombie.setNoAi(true);
            zombie.moveTo(vampire.position());
            zombie.setOwner(vampire);
            helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "Could not add the zombie");
            EntityHitResult aim = new EntityHitResult(zombie);
            helper.assertTrue(UsableInHand.takesRightClick(vampire, aim) && !UsableInHand.takesRightClick(other, aim),
                    "The arms strike their user's own zombie, or the click at somebody else's is kept from them");

            other.interactOn(zombie, InteractionHand.MAIN_HAND);
            helper.assertTrue(!ZombieOrdersAddon.state(zombie).orderedToWait(), "Somebody else ordered the zombie to wait");
            vampire.interactOn(zombie, InteractionHand.MAIN_HAND);
            helper.assertTrue(ZombieOrdersAddon.state(zombie).orderedToWait(), "The vampire's click did not have the zombie wait");
            helper.succeed();
        } finally {
            zombie.discard();
            vampire.discard();
            other.discard();
        }
    }

    private static FakePlayer dying(GameTestHelper helper, String name, int deathTime) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        player.deathTime = deathTime;
        helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add " + name);
        return player;
    }

    @GameTest(template = "empty", templateNamespace = "rotp_addon_api_smoke", timeoutTicks = 20)
    public static void addonPowerKeepsItsEnergyThroughZombieDeath(GameTestHelper helper) {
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
            helper.assertTrue(((PlayerPowerData) restored.getCurTypeData()).getCommandEnergy() == 1000.0F,
                    "Death Clone gave the addon power the Zombie's energy instead of its own");
            var restoredNbt = restored.serializeNBT(registries).copy();
            helper.assertTrue(restoredNbt.getCompound("powersData")
                            .getCompound("rotp_sp:speedwagon")
                            .getFloat("SpeedwagonEnergy") == 1000.0F,
                    "Restored energy was not persisted");
            restored.deserializeNBT(registries, restoredNbt);
            helper.assertTrue(((PlayerPowerData) restored.getCurTypeData()).getCommandEnergy() == 1000.0F,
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
