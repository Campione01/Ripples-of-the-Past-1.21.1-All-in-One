package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.Frame;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Scary Monsters' answers to Stand nullification (R773 SM1, SM2, and Addendum 58). Each test runs in its own batch
 * because the core's range sweep clears the effects of every player in its box.
 */
@GameTestHolder("scary_monsters_owner_death")
@PrefixGameTestTemplate(false)
public final class ScaryNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final ResourceLocation NEGATE_TARGET =
            ResourceLocation.fromNamespaceAndPath("rotp_twoh", "negate_target");

    private ScaryNullificationGameTests() {}

    @GameTest(template = "empty", batch = "scary_nullification_help", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void clearingHarmLeavesAFriendlyDinosaurAndItsDisguise(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Frame frame = ScaryOwnerDeathGameTests.frame(h);
            ServerLevel level = h.getLevel();
            BlockPos hiding = BlockPos.containing(frame.at(2, 0, 1));
            BlockState old = level.getBlockState(hiding);
            OnlinePlayer owner = ScaryOwnerDeathGameTests.onlinePlayer(h, "ScaryHelpOwner", frame.origin, GameType.SURVIVAL);
            StandPower power = grantScaryMonsters(h, owner);
            Zombie caster = spawnCaster(h, frame.at(4, 0, 1));
            ScaryDinosaurEntity pet = plainDinosaur(h, owner.getUUID(), Vec3.atCenterOf(hiding));
            try {
                level.setBlockAndUpdate(hiding, Blocks.STONE.defaultBlockState());
                h.assertTrue(CreatureOrders.issue(owner, pet, CoreOrders.DISGUISE.get(),
                        OrderParam.block(level.dimension(), hiding)).isOrdered() && CreatureDisguise.isHeld(pet),
                        "The dinosaur did not hide");
                StandNullificationEvent.postStandHarm(caster, pet, DISABLER);
                h.assertTrue(pet.isAlive() && CreatureDisguise.isHeld(pet) && !CreatureOrders.active(pet).isEmpty(),
                        "Clearing harm ended the dinosaur's disguise or its order");
            } finally {
                CreatureDisguise.reveal(pet);
                pet.discard();
                level.setBlockAndUpdate(hiding, old);
                caster.discard();
                ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(owner, power);
                owner.close();
            }
            h.succeed();
        });
    }

    // R773 SM1: maintained conversions in range end, releasing the player and restoring the creature.
    @GameTest(template = "empty", batch = "scary_nullification_dinosaurs", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersDinosaursTurnBackInRangeAndTheRestStays(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> anotherUsersDinosaursTurnBackInRangeAndTheRestStaysBody(h));
    }

    private static void anotherUsersDinosaursTurnBackInRangeAndTheRestStaysBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Frame frame = ScaryOwnerDeathGameTests.frame(helper);
        Vec3 captiveSpot = frame.at(6.0D, 0.0D, 5.0D);
        BlockPos floor = BlockPos.containing(captiveSpot).below();
        BlockState previousFloor = level.getBlockState(floor);
        OnlinePlayer owner = null;
        OnlinePlayer target = null;
        StandPower power = null;
        List<UUID> sourceUuids = new ArrayList<>();
        List<ScaryDinosaurEntity> dinosaurs = new ArrayList<>();
        try {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            owner = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryNullOwner", frame.at(0.0D, 0.0D, 0.0D), GameType.SURVIVAL);
            target = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryNullCaptive", frame.at(6.0D, 0.0D, 0.0D), GameType.ADVENTURE);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                            == StandPowerTransitions.Status.APPLIED,
                    "Could not grant the registered Scary Monsters Stand");
            helper.assertTrue(ScaryMonstersAddon.SCARY_MONSTERS.get().summon(owner, power)
                            && ScaryMonstersService.activeStand(owner) != null,
                    "Production Scary Monsters summon failed");

            Cow original = EntityType.COW.create(level);
            helper.assertTrue(original != null, "Missing the creature to turn into a dinosaur");
            original.setNoAi(true);
            original.setNoGravity(true);
            original.moveTo(frame.at(1.0D, 0.0D, 0.0D));
            sourceUuids.add(original.getUUID());
            helper.assertTrue(level.addFreshEntity(original), "Could not add the creature");
            ScaryMonstersService.convert(owner.getUUID(), original);
            ScaryDinosaurEntity creatureDinosaur = ownedDinosaurs(level, owner.getUUID(), null).stream()
                    .filter(dinosaur -> dinosaur.getPossessedPlayerUuid() == null).findFirst().orElse(null);
            helper.assertTrue(original.isRemoved() && creatureDinosaur != null,
                    "Production conversion did not make a dinosaur of the creature");
            dinosaurs.add(creatureDinosaur);

            target.moveTo(frame.at(1.0D, 0.0D, 0.0D));
            ScaryMonstersService.convert(owner.getUUID(), target);
            UUID targetUuid = target.getUUID();
            ScaryDinosaurEntity captiveDinosaur = ownedDinosaurs(level, owner.getUUID(), targetUuid).stream()
                    .findFirst().orElse(null);
            helper.assertTrue(captiveDinosaur != null && target.isSpectator() && target.getVehicle() == captiveDinosaur
                            && ScaryMonstersAddon.state(target).ownsFacet("possession"),
                    "Production conversion did not possess the player");
            dinosaurs.add(captiveDinosaur);

            // The range is the box around the centre; the nullifier is a mob, as in the other Disabler tests.
            Vec3 centre = frame.at(5.0D, 0.0D, 5.0D);
            creatureDinosaur.setNoAi(true);
            creatureDinosaur.setNoGravity(true);
            creatureDinosaur.moveTo(frame.at(4.0D, 0.0D, 4.0D));
            captiveDinosaur.setNoAi(true);
            captiveDinosaur.setNoGravity(true);
            captiveDinosaur.moveTo(captiveSpot);
            Vec3 restoredPosition = captiveDinosaur.position().add(0.0D, 1.0D, 0.0D);
            Zombie nullifier = EntityType.ZOMBIE.create(level);
            helper.assertTrue(nullifier != null, "Missing the nullifier");
            nullifier.moveTo(centre);
            ScaryDinosaurEntity outOfRange = sourceBackedDinosaur(helper, owner.getUUID(), frame.at(1.0D, 0.0D, 5.0D),
                    sourceUuids);
            ScaryDinosaurEntity ownDinosaur = sourceBackedDinosaur(helper, nullifier.getUUID(), frame.at(5.0D, 0.0D, 6.0D),
                    sourceUuids);
            dinosaurs.add(outOfRange);
            dinosaurs.add(ownDinosaur);
            CompoundTag outOfRangeSource = outOfRange.getSourceEntityNbt().copy();

            float health = target.getHealth();
            StandNullificationEvent.post(nullifier, centre, 2.0D, DISABLER);

            Entity restored = level.getEntity(original.getUUID());
            helper.assertTrue(creatureDinosaur.isRemoved() && restored instanceof Cow cow && cow.isAlive(),
                    "The creature dinosaur of another user in range did not turn back into its creature");
            helper.assertTrue(target.isAlive() && target.getHealth() == health
                            && target.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                            && !target.isSpectator() && target.getVehicle() == null
                            && target.position().distanceToSqr(restoredPosition) < 0.000001D
                            && !ScaryMonstersAddon.state(target).ownsFacet("possession")
                            && captiveDinosaur.isRemoved()
                            && PlayerVessels.binding(level.getServer(), targetUuid).isEmpty(),
                    "The dinosaur's captive was not released unharmed in its original game mode; position="
                            + target.position() + ", expected=" + restoredPosition);
            helper.assertTrue(!outOfRange.isRemoved() && outOfRangeSource.equals(outOfRange.getSourceEntityNbt())
                            && level.getEntity(sourceUuidOf(outOfRange)) == null,
                    "A dinosaur out of range was turned back");
            helper.assertTrue(!ownDinosaur.isRemoved() && level.getEntity(sourceUuidOf(ownDinosaur)) == null,
                    "The nullifier's own dinosaur was turned back");
            helper.succeed();
        }
        finally {
            level.setBlockAndUpdate(floor, previousFloor);
            for (ScaryDinosaurEntity dinosaur : dinosaurs) {
                if (dinosaur != null && !dinosaur.isRemoved()) {
                    if (target != null && target.getUUID().equals(dinosaur.getPossessedPlayerUuid())) {
                        ScaryMonstersService.releasePossessedPlayer(target, dinosaur);
                    }
                    dinosaur.discard();
                }
            }
            for (UUID uuid : sourceUuids) {
                Entity entity = level.getEntity(uuid);
                if (entity != null) entity.discard();
            }
            if (owner != null && power != null && power.isSummoned()) {
                ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(owner, power);
            }
            if (target != null) target.close();
            if (owner != null) owner.close();
        }
    }

    // R773 SM1, camouflage stones: the stone of another user's possessed dinosaur in range releases its online captive at the
    // stone; a stone out of range keeps its captive, and a stone of the nullifier's own is left alone.
    @GameTest(template = "empty", batch = "scary_nullification_stones", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersCamouflageStoneReleasesItsCaptiveInRange(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> anotherUsersCamouflageStoneReleasesItsCaptiveInRangeBody(h));
    }

    private static void anotherUsersCamouflageStoneReleasesItsCaptiveInRangeBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Frame frame = ScaryOwnerDeathGameTests.frame(helper);
        Vec3 centre = frame.at(5.0D, 0.0D, 5.0D);
        BlockPos floor = BlockPos.containing(centre).below();
        BlockState previousFloor = level.getBlockState(floor);
        OnlinePlayer owner = null;
        OnlinePlayer inside = null;
        OnlinePlayer outside = null;
        StandPower power = null;
        List<ItemEntity> stones = new ArrayList<>();
        try {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            owner = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryStoneOwner", frame.at(0.0D, 0.0D, 0.0D), GameType.SURVIVAL);
            inside = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryStoneInside", frame.at(1.0D, 0.0D, 0.0D), GameType.ADVENTURE);
            outside = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryStoneOutside", frame.at(1.0D, 0.0D, 5.0D), GameType.ADVENTURE);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                            == StandPowerTransitions.Status.APPLIED,
                    "Could not grant the registered Scary Monsters Stand");
            helper.assertTrue(ScaryMonstersAddon.SCARY_MONSTERS.get().summon(owner, power)
                            && ScaryMonstersService.activeStand(owner) != null,
                    "Production Scary Monsters summon failed");
            ScaryMonstersService.convert(owner.getUUID(), inside);
            ScaryMonstersService.convert(owner.getUUID(), outside);
            ScaryDinosaurEntity insideDinosaur = ownedDinosaurs(level, owner.getUUID(), inside.getUUID()).stream()
                    .findFirst().orElse(null);
            ScaryDinosaurEntity outsideDinosaur = ownedDinosaurs(level, owner.getUUID(), outside.getUUID()).stream()
                    .findFirst().orElse(null);
            helper.assertTrue(insideDinosaur != null && outsideDinosaur != null && inside.isSpectator() && outside.isSpectator(),
                    "Production conversion did not possess both players");
            insideDinosaur.setNoAi(true);
            insideDinosaur.setNoGravity(true);
            insideDinosaur.moveTo(centre);
            outsideDinosaur.setNoAi(true);
            outsideDinosaur.setNoGravity(true);
            outsideDinosaur.moveTo(frame.at(1.0D, 0.0D, 5.0D));
            UUID insideId = insideDinosaur.getUUID();
            UUID outsideId = outsideDinosaur.getUUID();
            // stones as an older save holds them (phase G made the camouflage slot the core's Disguise order)
            ScaryOwnerDeathGameTests.oldSaveStone(insideDinosaur);
            ScaryOwnerDeathGameTests.oldSaveStone(outsideDinosaur);
            ItemEntity insideStone = stoneOf(level, insideId);
            ItemEntity outsideStone = stoneOf(level, outsideId);
            helper.assertTrue(insideStone != null && outsideStone != null && inside.isSpectator() && outside.isSpectator(),
                    "Setup: Camouflage did not turn both dinosaurs into stones that keep their captives");
            stones.add(insideStone);
            stones.add(outsideStone);
            Vec3 releaseSpot = insideStone.position().add(0.0D, 1.0D, 0.0D);

            Zombie nullifier = EntityType.ZOMBIE.create(level);
            helper.assertTrue(nullifier != null, "Missing the nullifier");
            nullifier.moveTo(centre);
            // A stone of the nullifier's own: were it not left alone, it would be discarded like the others it reaches.
            CompoundTag snapshot = new CompoundTag();
            snapshot.putUUID("OwnerUUID", nullifier.getUUID());
            snapshot.putUUID("PossessedPlayerUUID", outside.getUUID());
            snapshot.putUUID("UUID", UUID.randomUUID());
            ItemEntity ownStone = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.STONE));
            ownStone.setNeverPickUp();
            ownStone.getPersistentData().put(ScaryDinosaurEntity.CAMOUFLAGE_TAG, snapshot);
            helper.assertTrue(level.addFreshEntity(ownStone), "Could not add the nullifier's own stone");
            stones.add(ownStone);

            float health = inside.getHealth();
            StandNullificationEvent.post(nullifier, centre, 2.0D, DISABLER);

            helper.assertTrue(inside.isAlive() && inside.getHealth() == health
                            && inside.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                            && !inside.isSpectator() && inside.getVehicle() == null
                            && inside.position().distanceToSqr(releaseSpot) < 0.000001D
                            && !ScaryMonstersAddon.state(inside).ownsFacet("possession")
                            && insideStone.isRemoved() && PlayerVessels.binding(level.getServer(), inside.getUUID()).isEmpty(),
                    "The captive was not released unharmed at the stone in its original game mode; position="
                            + inside.position() + ", expected=" + releaseSpot);
            helper.assertTrue(outside.isSpectator() && ScaryMonstersAddon.state(outside).ownsFacet("possession")
                            && !outsideStone.isRemoved()
                            && PlayerVessels.binding(level.getServer(), outside.getUUID()).isPresent(),
                    "The captive of a stone out of range was released");
            helper.assertTrue(!ownStone.isRemoved() && ownStone.getPersistentData().contains(ScaryDinosaurEntity.CAMOUFLAGE_TAG),
                    "The nullifier's own stone was released or discarded");
            helper.succeed();
        }
        finally {
            level.setBlockAndUpdate(floor, previousFloor);
            for (ItemEntity stone : stones) {
                if (!stone.isRemoved()) stone.discard();
            }
            if (owner != null && power != null && power.isSummoned()) {
                ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(owner, power);
            }
            if (outside != null) outside.close();
            if (inside != null) inside.close();
            if (owner != null) owner.close();
        }
    }

    // R773 SM2: knockdowns and Bleeding of creatures in range end; those out of range and the nullifier's own stay.
    @GameTest(template = "empty", batch = "scary_nullification_knockdown", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void knockdownAndBleedingOfCreaturesInRangeEnd(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> knockdownAndBleedingOfCreaturesInRangeEndBody(h));
    }

    private static void knockdownAndBleedingOfCreaturesInRangeEndBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        OnlinePlayer nullifier = null;
        OnlinePlayer player = null;
        List<Cow> cows = new ArrayList<>();
        try {
            Frame frame = ScaryOwnerDeathGameTests.frame(helper);
            nullifier = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryNullKnocker", frame.at(0.0D, 0.0D, 0.0D), GameType.SURVIVAL);
            player = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryNullDown", frame.at(0.0D, 0.0D, 1.0D), GameType.SURVIVAL);
            Cow down = cow(helper, frame.at(1.0D, 0.0D, 0.0D), cows);
            Cow bleedingOnly = cow(helper, frame.at(1.0D, 0.0D, 1.0D), cows);
            Cow farDown = cow(helper, frame.at(5.0D, 0.0D, 5.0D), cows);
            ScaryMonstersService.knockDown(down);
            ScaryMonstersService.knockDown(farDown);
            ScaryMonstersService.knockDown(player);
            ScaryMonstersService.knockDown(nullifier);
            for (LivingEntity bleeder : List.of(down, bleedingOnly, farDown, player, nullifier)) {
                bleeder.addEffect(new MobEffectInstance(ScaryMonstersAddon.BLEEDING, 100, 0, false, false, true));
            }
            helper.assertTrue(ScaryMonstersService.isKnockedDown(down.getUUID()) && down.getPose() == Pose.SWIMMING
                            && down.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && player.getPose() == Pose.SWIMMING,
                    "Setup: the knockdowns did not lay the targets down");

            StandNullificationEvent.post(nullifier, frame.origin, 2.0D, DISABLER);

            helper.assertTrue(!ScaryMonstersService.isKnockedDown(down.getUUID()) && down.getPose() == Pose.STANDING
                            && !down.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && !down.hasEffect(MobEffects.WEAKNESS)
                            && !down.hasEffect(ScaryMonstersAddon.BLEEDING),
                    "A creature in range was not got up, or kept its slowness, weakness or Bleeding");
            helper.assertTrue(!ScaryMonstersService.isKnockedDown(player.getUUID()) && player.getPose() == Pose.STANDING
                            && !player.hasEffect(ScaryMonstersAddon.BLEEDING),
                    "A player in range was not got up or kept Bleeding");
            helper.assertTrue(!bleedingOnly.hasEffect(ScaryMonstersAddon.BLEEDING),
                    "Bleeding of a creature in range was not removed");
            helper.assertTrue(ScaryMonstersService.isKnockedDown(farDown.getUUID()) && farDown.getPose() == Pose.SWIMMING
                            && farDown.hasEffect(ScaryMonstersAddon.BLEEDING),
                    "A creature out of range was got up or lost its Bleeding");
            helper.assertTrue(ScaryMonstersService.isKnockedDown(nullifier.getUUID()) && nullifier.getPose() == Pose.SWIMMING
                            && nullifier.hasEffect(ScaryMonstersAddon.BLEEDING),
                    "The nullifier's own knockdown or Bleeding was ended");
            helper.succeed();
        }
        finally {
            for (Cow cow : cows) {
                ScaryMonstersService.forgetKnockdown(cow.getUUID());
                cow.discard();
            }
            if (player != null) {
                ScaryMonstersService.forgetKnockdown(player.getUUID());
                player.close();
            }
            if (nullifier != null) {
                ScaryMonstersService.forgetKnockdown(nullifier.getUUID());
                nullifier.close();
            }
        }
    }

    @GameTest(template = "empty", batch = "scary_nullification_infection_range", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void rangeCuresForeignInfectionAndEndsFormAndDisguise(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, ScaryNullificationGameTests::rangeInfection);
    }

    private static void rangeInfection(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Frame frame = ScaryOwnerDeathGameTests.frame(helper);
        Vec3 centre = frame.at(1, 0, 1);
        BlockPos hidingPlace = BlockPos.containing(frame.at(2, 0, 1));
        BlockState previousBlock = level.getBlockState(hidingPlace);
        ScaryInfectionData infections = ScaryInfectionData.get(level);
        List<Cow> victims = new ArrayList<>();
        OnlinePlayer owner = null;
        StandPower power = null;
        Zombie caster = null;
        ScaryDinosaurEntity hider = null;
        ScaryDinosaurEntity independent = null;
        try {
            caster = spawnCaster(helper, centre);
            owner = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryRangeOwner", frame.at(1, 0, 0), GameType.SURVIVAL);
            power = grantScaryMonsters(helper, owner);
            float originalMaxHealth = owner.getMaxHealth();
            ScaryMonstersService.enableDinosaurForm(owner);
            helper.assertTrue(PlayerForms.form(owner).isPresent() && NativeGifts.resistanceLevel(owner) == 1
                            && owner.getMaxHealth() > originalMaxHealth,
                    "Setup: the owner did not enter the persistent dinosaur form");

            hider = plainDinosaur(helper, owner.getUUID(), Vec3.atCenterOf(hidingPlace));
            level.setBlockAndUpdate(hidingPlace, Blocks.STONE.defaultBlockState());
            helper.assertTrue(CreatureOrders.issue(owner, hider, CoreOrders.DISGUISE.get(),
                            OrderParam.block(level.dimension(), hidingPlace)).isOrdered() && CreatureDisguise.isHeld(hider),
                    "Setup: the dinosaur did not hide in its stone");
            independent = plainDinosaur(helper, null, frame.at(2, 0, 2));

            Cow victim = cow(helper, frame.at(0, 0, 1), victims);
            Cow ownVictim = cow(helper, frame.at(1, 0, 2), victims);
            Cow outside = cow(helper, frame.at(7, 0, 7), victims);
            infect(helper, infections, victim, owner.getUUID());
            infect(helper, infections, ownVictim, caster.getUUID());
            infect(helper, infections, outside, owner.getUUID());

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(infections.get(victim.getUUID()) == null,
                    "Range nullification left the foreign pending infection in SavedData");
            helper.assertTrue(victim.isAlive() && !victim.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION),
                    "Range nullification left the foreign infection countdown or converted its victim");
            assertPending(helper, infections, ownVictim, caster.getUUID(),
                    "Range nullification cleared the caster's pending infection");
            assertPending(helper, infections, outside, owner.getUUID(),
                    "Range nullification cleared a pending infection outside the field");
            helper.assertTrue(PlayerForms.form(owner).isEmpty() && !ScaryMonstersAddon.state(owner).dinosaurForm()
                            && NativeGifts.resistanceLevel(owner) == 0 && owner.getMaxHealth() == originalMaxHealth,
                    "Range nullification did not restore the owner's form and max health");
            helper.assertTrue(hider.isAlive() && !CreatureDisguise.isHeld(hider)
                            && CreatureDisguise.hidingPlace(hider) == null && level.getBlockState(hidingPlace).is(Blocks.STONE),
                    "Range nullification did not reveal the dinosaur while preserving it and its hiding place");
            helper.assertTrue(independent.isAlive() && level.getEntity(independent.getUUID()) == independent,
                    "Range nullification removed a standalone dinosaur");
            helper.succeed();
        }
        finally {
            for (Cow victim : victims) {
                infections.remove(victim.getUUID());
                victim.discard();
            }
            if (hider != null) {
                CreatureDisguise.reveal(hider);
                hider.discard();
            }
            if (independent != null) independent.discard();
            level.setBlockAndUpdate(hidingPlace, previousBlock);
            if (owner != null) {
                ScaryMonstersService.disableDinosaurForm(owner, true);
                if (power != null && power.isSummoned()) {
                    ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(owner, power);
                }
                owner.close();
            }
            if (caster != null) caster.discard();
        }
    }

    @GameTest(template = "empty", batch = "scary_nullification_infection_target", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void explicitTargetCuresOnlyForeignInfectionAndReleasesRemoteCaptive(GameTestHelper helper) {
        Vec3 casterSpot = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(48, 2, 0)));
        GameTestChunkTickets.aroundOrigin(helper).cover(casterSpot)
                .whenTicking(() -> {}, h -> explicitTargetInfection(h, casterSpot));
    }

    private static void explicitTargetInfection(GameTestHelper helper, Vec3 casterSpot) {
        ServerLevel level = helper.getLevel();
        Frame frame = ScaryOwnerDeathGameTests.frame(helper);
        ScaryInfectionData infections = ScaryInfectionData.get(level);
        List<Cow> bystanders = new ArrayList<>();
        OnlinePlayer owner = null;
        OnlinePlayer target = null;
        OnlinePlayer captive = null;
        StandPower ownerPower = null;
        Zombie caster = null;
        ScaryDinosaurEntity captiveDinosaur = null;
        ItemEntity stone = null;
        try {
            caster = spawnCaster(helper, casterSpot);
            owner = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryTargetOwner", frame.origin, GameType.SURVIVAL);
            ownerPower = grantScaryMonsters(helper, owner);
            Vec3 targetSpot = frame.at(1, 0, 1);
            target = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryTargetBody", targetSpot, GameType.SURVIVAL);
            Cow bystander = cow(helper, targetSpot, bystanders);
            helper.assertTrue(caster.distanceTo(target) > 32.0D && target.getBoundingBox().intersects(bystander.getBoundingBox()),
                    "Setup: caster, target and overlapping bystander do not exercise exact remote selection");
            ScaryMonstersService.enableDinosaurForm(target);
            helper.assertTrue(PlayerForms.form(target).isPresent(),
                    "Setup: the target has no self-maintained persistent form");
            infect(helper, infections, target, owner.getUUID());
            infect(helper, infections, bystander, owner.getUUID());
            infect(helper, infections, caster, owner.getUUID());

            StandNullificationEvent.postStandTarget(caster, target, NEGATE_TARGET);

            helper.assertTrue(infections.get(target.getUUID()) == null,
                    "Explicit target nullification left the foreign pending infection in SavedData");
            helper.assertTrue(target.isAlive() && !target.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION),
                    "Explicit target nullification left the foreign infection countdown or converted its target");
            assertPending(helper, infections, bystander, owner.getUUID(),
                    "Explicit target nullification cleared the overlapping bystander's infection");
            assertPending(helper, infections, caster, owner.getUUID(),
                    "Explicit target nullification cleared an infection on the caster's unselected body");
            helper.assertTrue(PlayerForms.form(target).isPresent() && ScaryMonstersAddon.state(target).dinosaurForm()
                            && NativeGifts.resistanceLevel(target) == 1,
                    "Explicit target nullification ended the target's own form");

            infect(helper, infections, target, caster.getUUID());
            StandNullificationEvent.postStandTarget(caster, target, NEGATE_TARGET);
            assertPending(helper, infections, target, caster.getUUID(),
                    "Explicit target nullification cleared the caster's own infection");

            captive = ScaryOwnerDeathGameTests.onlinePlayer(helper, "ScaryTargetHold", frame.at(6, 0, 5), GameType.ADVENTURE);
            float captiveHealth = captive.getHealth();
            ScaryMonstersService.convert(owner.getUUID(), captive);
            captiveDinosaur = ownedDinosaurs(level, owner.getUUID(), captive.getUUID()).stream().findFirst().orElse(null);
            helper.assertTrue(captiveDinosaur != null && captive.isSpectator() && PlayerVessels.isBound(captive),
                    "Setup: production conversion did not bind the captive");
            stone = ScaryOwnerDeathGameTests.oldSaveStone(captiveDinosaur);
            captive.stopRiding();
            captive.moveTo(frame.at(0, 0, 2));
            helper.assertTrue(caster.distanceTo(captive) > 32.0D
                            && !captive.getBoundingBox().intersects(stone.getBoundingBox()),
                    "Setup: the captive's stone intersects the selected body or the caster is too close");

            StandNullificationEvent.postStandTarget(caster, captive, NEGATE_TARGET);

            helper.assertTrue(captive.isAlive() && captive.getHealth() == captiveHealth
                            && captive.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                            && captive.getVehicle() == null && PlayerVessels.binding(level.getServer(), captive.getUUID()).isEmpty()
                            && !ScaryMonstersAddon.state(captive).ownsFacet("possession") && stone.isRemoved(),
                    "Explicit target nullification did not release the captive unharmed and retire its remote stone");
            assertPending(helper, infections, bystander, owner.getUUID(),
                    "Explicit captive release cleared someone else's pending infection");

            infect(helper, infections, target, owner.getUUID());
            StandNullificationEvent.postContact(caster, List.of(target), DISABLER);
            helper.assertTrue(infections.get(target.getUUID()) == null
                            && !target.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION),
                    "Contact nullification left the foreign pending infection");
            assertPending(helper, infections, bystander, owner.getUUID(),
                    "Contact nullification cleared an unlisted body");
            helper.succeed();
        }
        finally {
            if (stone != null && !stone.isRemoved()) {
                ScaryMonstersService.onCamouflageStoneDestroyed(stone);
                stone.discard();
            }
            if (captiveDinosaur != null && !captiveDinosaur.isRemoved()) {
                ScaryMonstersService.releasePossessedPlayer(captive, captiveDinosaur);
                captiveDinosaur.discard();
            }
            if (captive != null) captive.close();
            if (target != null) {
                infections.remove(target.getUUID());
                ScaryMonstersService.disableDinosaurForm(target, true);
                target.close();
            }
            if (caster != null) {
                infections.remove(caster.getUUID());
                caster.discard();
            }
            for (Cow bystander : bystanders) {
                infections.remove(bystander.getUUID());
                bystander.discard();
            }
            if (owner != null) {
                if (ownerPower != null && ownerPower.isSummoned()) {
                    ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(owner, ownerPower);
                }
                owner.close();
            }
        }
    }

    private static Zombie spawnCaster(GameTestHelper helper, Vec3 position) {
        Zombie caster = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(caster != null, "Could not create the test nullifier");
        caster.moveTo(position);
        caster.setNoAi(true);
        caster.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(caster), "Could not add the test nullifier");
        return caster;
    }

    private static StandPower grantScaryMonsters(GameTestHelper helper, OnlinePlayer owner) {
        StandPower power = PowerClass.STAND.attachGet(owner);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get()))
                        .status() == StandPowerTransitions.Status.APPLIED,
                "Could not grant Scary Monsters");
        helper.assertTrue(ScaryMonstersAddon.SCARY_MONSTERS.get().summon(owner, power),
                "Could not summon Scary Monsters");
        return power;
    }

    private static ScaryDinosaurEntity plainDinosaur(GameTestHelper helper, UUID owner, Vec3 position) {
        ServerLevel level = helper.getLevel();
        Chicken source = EntityType.CHICKEN.create(level);
        ScaryDinosaurEntity dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(level);
        var kind = DinosaurKinds.get(false, DinosaurKinds.id("compsognathus"));
        helper.assertTrue(source != null && dinosaur != null && kind != null, "Could not create the standalone dinosaur");
        dinosaur.initializeFromSource(source, kind);
        dinosaur.setOwnerUuid(owner);
        dinosaur.setNoGravity(true);
        dinosaur.moveTo(position);
        helper.assertTrue(level.addFreshEntity(dinosaur), "Could not add the standalone dinosaur");
        return dinosaur;
    }

    private static void infect(GameTestHelper helper, ScaryInfectionData infections, LivingEntity target, UUID owner) {
        int duration = 200;
        infections.infect(target.getUUID(), owner, duration);
        target.addEffect(new MobEffectInstance(ScaryMonstersAddon.DINOSAUR_INFECTION, duration));
        assertPending(helper, infections, target, owner, "Setup: missing pending infection on " + target.getType());
    }

    private static void assertPending(GameTestHelper helper, ScaryInfectionData infections, LivingEntity target,
            UUID owner, String message) {
        var entry = infections.get(target.getUUID());
        helper.assertTrue(entry != null && owner.equals(entry.owner()) && target.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION),
                message);
    }

    private static Cow cow(GameTestHelper helper, Vec3 position, List<Cow> cows) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Could not create a cow");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(position);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Could not add a cow");
        cows.add(cow);
        return cow;
    }

    private static ItemEntity stoneOf(ServerLevel level, UUID dinosaur) {
        List<ItemEntity> found = new ArrayList<>();
        level.getAllEntities().forEach(entity -> {
            if (entity instanceof ItemEntity item && item.isAlive()) {
                CompoundTag snapshot = item.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
                if (snapshot.hasUUID("UUID") && dinosaur.equals(snapshot.getUUID("UUID"))) found.add(item);
            }
        });
        return found.size() == 1 ? found.getFirst() : null;
    }

    private static UUID sourceUuidOf(ScaryDinosaurEntity dinosaur) {
        return dinosaur.getSourceEntityNbt().getUUID("UUID");
    }

    private static ScaryDinosaurEntity sourceBackedDinosaur(GameTestHelper helper, UUID owner, Vec3 position,
            List<UUID> sourceUuids) {
        Cow source = EntityType.COW.create(helper.getLevel());
        ScaryDinosaurEntity dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(helper.getLevel());
        helper.assertTrue(source != null && dinosaur != null, "Missing the dinosaur fixtures");
        CompoundTag snapshot = new CompoundTag();
        helper.assertTrue(source.save(snapshot), "Could not serialize the dinosaur's source");
        sourceUuids.add(source.getUUID());
        dinosaur.setSourceEntityNbt(snapshot);
        dinosaur.setOwnerUuid(owner);
        dinosaur.setNoAi(true);
        dinosaur.setNoGravity(true);
        dinosaur.moveTo(position);
        helper.assertTrue(helper.getLevel().addFreshEntity(dinosaur), "Could not add a dinosaur");
        return dinosaur;
    }

    private static List<ScaryDinosaurEntity> ownedDinosaurs(ServerLevel level, UUID owner, UUID possessedPlayer) {
        List<ScaryDinosaurEntity> found = new ArrayList<>();
        level.getAllEntities().forEach(entity -> {
            if (entity instanceof ScaryDinosaurEntity dinosaur && owner.equals(dinosaur.getOwnerUuid())
                    && (possessedPlayer == null || possessedPlayer.equals(dinosaur.getPossessedPlayerUuid()))) {
                found.add(dinosaur);
            }
        });
        return found;
    }
}
