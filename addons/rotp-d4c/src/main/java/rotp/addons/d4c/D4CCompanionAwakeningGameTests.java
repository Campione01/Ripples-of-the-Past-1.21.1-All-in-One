package rotp.addons.d4c;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCompanionAwakeningGameTests {
    private static final String BATCH = "d4c_companion_awaken";
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("jojo_ripples:crazy_diamond");
    private static final ResourceLocation TWOH = ResourceLocation.parse("rotp_twoh:the_world_over_heaven");

    private D4CCompanionAwakeningGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aCompanionsAbsorbedHeartAwakensAtHalfHealth(GameTestHelper helper) {
        withWolf(helper, scene -> {
            Wolf wolf = scene.wolf;
            scene.absorb(D4CAddon.SAINT_CORPSE_HEART.get());
            wolf.setHealth(wolf.getMaxHealth() * 0.5F + 1.0F);
            D4CCompanions.scan(wolf);
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(wolf), "The heart awakened above the threshold");
            wolf.setHealth(wolf.getMaxHealth() * 0.5F);
            scene.whileD4CIsHeldOffline(() -> {
                D4CCompanions.scan(wolf);
                helper.assertTrue(!D4CCorpseAwakenings.hasStand(wolf), "The heart granted an offline player's D4C");
            });
            D4CCompanions.scan(wolf);
            helper.assertTrue(D4CCorpseAwakenings.hasStand(wolf) && StandPower.get(wolf).getStandInstance()
                            .orElseThrow().getStandId().equals(D4CAddon.D4C.getId()),
                    "The same absorbed heart did not awaken D4C at the threshold");
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(scene.owner), "The owner received the wolf's Stand");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCompanionsHeartAwakensOnTheHitThatHalvesIt(GameTestHelper helper) {
        withWolf(helper, scene -> {
            Wolf wolf = scene.wolf;
            scene.absorb(D4CAddon.SAINT_CORPSE_HEART.get());
            wolf.setHealth(wolf.getMaxHealth() * 0.5F + 1.0F);
            helper.assertTrue(wolf.hurt(wolf.damageSources().generic(), 2.0F) && D4CCorpseAwakenings.hasStand(wolf),
                    "The hit that took the wolf below half health did not awaken its heart");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void firstCompanionPartAwakens(GameTestHelper helper) {
        withWolf(helper, scene -> {
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
            scene.absorb(D4CAddon.SAINT_CORPSE_EARS.get());
            helper.assertTrue(D4CCorpseAwakenings.hasStand(scene.wolf), "First part did not awaken the wolf");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionRollSkipsStandsOnDiscs(GameTestHelper helper) {
        withWolf(helper, scene -> {
            StandHolders holders = StandHolders.get(helper.getLevel().getServer());
            Map<UUID, ResourceLocation> discs = new HashMap<>();
            StandType.getAllEnabledStands().forEach(stand -> discs.put(UUID.randomUUID(), stand.getId()));
            ModConfigSpec.ConfigValue<Boolean> exclusion = JojoModConfig.COMMON_SPEC.getValues()
                    .get(List.of("Stand settings", "Stand uniqueness", "excludeDiscStands"));
            boolean previous = exclusion.get();
            try {
                // Exercise the fallback directly even when Stand-Bearing Creatures supplies the live roll.
                exclusion.set(false);
                var available = D4CCompanionAwakening.fallbackPool(scene.wolf);
                helper.assertTrue(!available.isEmpty(), "The fallback needs at least one eligible Stand");
                exclusion.set(true);
                discs.forEach(holders::putOnDisc);
                helper.assertTrue(D4CCompanionAwakening.fallbackPool(scene.wolf).isEmpty(),
                        "The companion fallback pool kept a Stand on a disc");
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
                scene.absorb(D4CAddon.SAINT_CORPSE_EARS.get());
                helper.assertTrue(!D4CCorpseAwakenings.hasStand(scene.wolf),
                        "A companion rolled a Stand despite every candidate being on a disc");
                exclusion.set(false);
                helper.assertTrue(D4CCompanionAwakening.fallbackPool(scene.wolf).equals(available),
                        "Disabling disc exclusion did not restore the original fallback pool");
                D4CCompanionAwakening.awakenRandom(scene.wolf, D4CAddon.COMPLETE_SAINT_CORPSE.getId());
                helper.assertTrue(D4CCorpseAwakenings.hasStand(scene.wolf),
                        "Disabling disc exclusion did not restore the companion pool");
            }
            finally {
                discs.forEach(holders::takeFromDisc);
                exclusion.set(previous);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void companionReceiptSurvivesReloadAndReabsorption(GameTestHelper helper) {
        withWolf(helper, scene -> {
            scene.absorb(D4CAddon.SAINT_CORPSE_EARS.get());
            CompoundTag saved = scene.wolf.saveWithoutId(new CompoundTag());
            scene.wolf.discard();
            Wolf restored = EntityType.WOLF.create(helper.getLevel());
            helper.assertTrue(restored != null, "Could not reconstruct the wolf");
            restored.load(saved);
            try {
                helper.assertTrue(helper.getLevel().addFreshEntity(restored), "Could not rejoin the wolf");
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
                D4CCompanions.scan(restored);
                helper.assertTrue(D4CCompanions.extract(scene.owner, restored, D4CAddon.SAINT_CORPSE_EARS.get())
                                && D4CCompanions.absorb(scene.owner, restored, scene.owner.getMainHandItem())
                                && !D4CCorpseAwakenings.hasStand(restored),
                        "Reloading or reabsorbing the ears rerolled the first receipt");
                helper.assertTrue(D4CCompanions.absorb(scene.owner, restored, scene.issue(D4CAddon.SAINT_CORPSE_HEAD.get()))
                                && !D4CCorpseAwakenings.hasStand(restored),
                        "A different part rerolled the companion awakening");
            }
            finally {
                restored.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCompanionWithAStandAbsorbsTheEyeAndKeepsItsOwnStand(GameTestHelper helper) {
        withWolf(helper, scene -> {
            Item left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
            ItemStack eye = scene.issue(left);
            var token = eye.get(D4CSaintCorpse.TOKEN.get());
            StandPower donor = PowerClass.STAND.attachGet(scene.owner);
            StandPower recipient = PowerClass.STAND.attachGet(scene.wolf);
            helper.assertTrue(StandPowerTransitions.insert(donor, new StandInstance(D4CAddon.D4C.get())).applied()
                            && D4CCorpseAwakenings.seal(donor, scene.owner, eye)
                            && StandPowerTransitions.insert(recipient, StandInstance.fromExistingStandId(DIAMOND)).applied(),
                    "Could not set up the original seal and occupied recipient");
            helper.assertTrue(D4CCompanions.absorb(scene.owner, scene.wolf, eye) && scene.owner.getMainHandItem().isEmpty()
                            && D4CSaintCorpse.hasAbsorbed(scene.wolf, left)
                            && recipient.getStandInstance().map(StandInstance::getStandId).filter(DIAMOND::equals).isPresent(),
                    "The wolf refused the eye or lost Crazy Diamond");
            var body = scene.registry.body(left, scene.wolf.getUUID());
            helper.assertTrue(body != null && token != null && token.equals(body.token()) && !body.sealed()
                            && body.sealPayload == null && D4CCompanions.extract(scene.owner, scene.wolf, left)
                            && scene.registry.activeStack(scene.owner.getMainHandItem())
                            && token.equals(scene.owner.getMainHandItem().get(D4CSaintCorpse.TOKEN.get()))
                            && !scene.owner.getMainHandItem().has(D4CSaintCorpse.SEALED_STAND.get()),
                    "The original eye must come back clean after the companion dissolves its seal");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aCompanionTakesTheSealedStandOnlyOnce(GameTestHelper helper) {
        withWolf(helper, scene -> {
            ItemStack eye = scene.issue(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            StandInstance original = new StandInstance(D4CAddon.D4C.get());
            original.removePart(StandInstance.StandPart.LEGS);
            StandPower donor = PowerClass.STAND.attachGet(scene.owner);
            StandPower recipient = PowerClass.STAND.attachGet(scene.wolf);
            helper.assertTrue(StandPowerTransitions.insert(donor, original).applied()
                            && D4CCorpseAwakenings.seal(donor, scene.owner, eye)
                            && StandPowerTransitions.insert(recipient, StandInstance.fromExistingStandId(DIAMOND)).applied(),
                    "Could not set up the original seal and occupied recipient");
            ItemStack before = eye.copy();
            helper.assertTrue(StandPowerTransitions.extract(recipient, DIAMOND).applied(),
                    "Could not clear the recipient's previous Stand");
            scene.whileD4CIsHeldOffline(() -> {
                helper.assertTrue(!D4CCompanions.absorb(scene.owner, scene.wolf, eye)
                                && recipient.getStandInstance().isEmpty()
                                && ItemStack.matches(before, scene.owner.getMainHandItem())
                                && scene.registry.activeStack(eye) && D4CSaintCorpse.absorbed(scene.wolf).isEmpty(),
                        "The sealed eye granted an offline player's D4C or consumed the seal on refusal");
            });
            helper.assertTrue(D4CCompanions.absorb(scene.owner, scene.wolf, eye)
                            && recipient.getStandInstance().filter(original::equals).isPresent(),
                    "The companion did not receive the exact sealed Stand");
            helper.assertTrue(D4CCompanions.extract(scene.owner, scene.wolf, D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                            && scene.owner.getMainHandItem().is(D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                            && !scene.owner.getMainHandItem().has(D4CSaintCorpse.SEALED_STAND.get()),
                    "Extracting the eye returned a second copy of the Stand");
        });
    }

    @GameTestGenerator
    public static Collection<TestFunction> mobRules() {
        if (!Boolean.getBoolean("rotp_d4c.requireMwp") && !ModList.get().isLoaded("rotp_mwp")) return List.of();
        return List.of(new TestFunction(BATCH, "d4ccompanionawakeninggametests.companionsrespectmobstandchoices",
                D4CAddon.MOD_ID + ":empty", 40, 0L, true, D4CCompanionAwakeningGameTests::companionsRespectMobStandChoices));
    }

    private static void companionsRespectMobStandChoices(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "D4C companion tests require Stand-Bearing Creatures");
        withWolf(helper, scene -> {
            var setting = checklist();
            var before = setting.get();
            try {
                setting.set(List.of());
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
                scene.wolf.setHealth(scene.wolf.getMaxHealth() * 0.5F);
                scene.absorb(D4CAddon.SAINT_CORPSE_HEART.get());
                helper.assertTrue(D4CSaintCorpseAwakeningService.receivedBefore(scene.wolf,
                                D4CAddon.SAINT_CORPSE_HEART.getId().toString()),
                        "The eligible wolf never reached its first heart receipt");
                helper.assertTrue(!D4CCorpseAwakenings.hasStand(scene.wolf)
                                && !D4CCompanionAwakening.allows(scene.wolf, D4CAddon.D4C.getId()),
                        "An empty checklist still granted a fixed or random Stand");
                if (D4CMaidBaubleGameTests.loaded()) {
                    checkMaid(helper, scene);
                }
                setting.set(List.of(D4CAddon.D4C.getId().toString(), TWOH.toString()));
                D4CCompanions.scan(scene.wolf);
                helper.assertTrue(D4CCorpseAwakenings.hasStand(scene.wolf)
                                && StandPower.get(scene.wolf).getStandInstance().orElseThrow().getStandId().equals(D4CAddon.D4C.getId())
                                && !D4CCompanionAwakening.allows(scene.wolf, TWOH),
                        "The companion ignored a changed setting or could awaken a player-only Stand");
            }
            finally {
                setting.set(before);
            }
        });
    }

    private static void checkMaid(GameTestHelper helper, Scene scene) {
        var maid = D4CMaidBaubleGameTests.maid(helper, scene.owner, new Vec3(1.5, 2, 3.5));
        try {
            maid.setOwnerUUID(null);
            StandPower power = StandPower.get(maid);
            if (power != null && power.hasPower()) {
                helper.assertTrue(StandPowerTransitions.extract(power, power.getStandInstance().orElseThrow()
                        .getStandId()).applied(), "Could not clear the maid's spawn roll");
            }
            var slots = D4CMaidBaubles.storage(maid).getFirst();
            ItemStack ears = scene.registry.issueArchaeology(D4CAddon.SAINT_CORPSE_EARS.get(), helper.getLevel(),
                    maid.blockPosition());
            helper.assertTrue(!ears.isEmpty() && slots.insertItem(0, ears, false).isEmpty(), "Could not fill the maid's pack");
            D4CCompanions.scan(maid);
            helper.assertTrue(D4CCorpseAwakenings.hasStand(maid) == ModList.get().isLoaded("rotp_maid_in_heaven")
                            && !D4CCompanionAwakening.allows(maid, TWOH),
                    "Only Maid in Heaven maids ignore the checklist, and TWOH remains player-only");
        }
        finally {
            maid.discard();
        }
    }

    @SuppressWarnings("unchecked")
    private static ModConfigSpec.ConfigValue<List<? extends String>> checklist() {
        try {
            return (ModConfigSpec.ConfigValue<List<? extends String>>) Class.forName(
                    "rotp.addons.stand_bearing_creatures.config.MobPowerConfig").getField("ALLOWED_STANDS_FOR_MOBS").get(null);
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError("This integration test requires the mob Stand checklist", error);
        }
    }

    private static void withWolf(GameTestHelper helper, Consumer<Scene> test) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            double chance = D4CConfig.partAwakenChance();
            double fraction = D4CConfig.awakenHealthFraction();
            var owner = D4CCorpseTestPlayers.silent(helper, "AwakenOwner", new Vec3(1.5, 2, 1.5));
            Wolf wolf = EntityType.WOLF.create(helper.getLevel());
            helper.assertTrue(wolf != null, "Could not create the wolf");
            // Connected players from earlier batches still own their Stands after logout.
            var stands = PlayerStandRegistry.get(helper.getLevel().getServer());
            CompoundTag saved = stands.save(new CompoundTag(), helper.getLevel().registryAccess());
            try {
                stands.readFrom(new CompoundTag());
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
                D4CConfig.CORPSE_AWAKEN_HEALTH_FRACTION.set(0.5D);
                wolf.moveTo(owner.getX() + 2, owner.getY(), owner.getZ(), 0.0F, 0.0F);
                wolf.setNoAi(true);
                wolf.tame(owner);
                wolf.setHealth(wolf.getMaxHealth());
                wolf.getPersistentData().putBoolean("rotp_mwp:processed", true);
                helper.assertTrue(helper.getLevel().addFreshEntity(wolf), "Could not add the wolf");
                test.accept(new Scene(helper, owner, wolf, registry));
            }
            finally {
                stands.readFrom(saved);
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
                D4CConfig.CORPSE_AWAKEN_HEALTH_FRACTION.set(fraction);
                if (!wolf.isRemoved()) wolf.discard();
            }
        });
        helper.succeed();
    }

    private record Scene(GameTestHelper helper, ServerPlayer owner, Wolf wolf, D4CCorpseRegistry registry) {
        void whileD4CIsHeldOffline(Runnable check) {
            var server = helper.getLevel().getServer();
            var stands = PlayerStandRegistry.get(server);
            UUID holder = UUID.randomUUID();
            ResourceLocation d4c = D4CAddon.D4C.getId();
            helper.assertTrue(stands.seedFrom(Map.of(holder, d4c), holder::equals, System.currentTimeMillis()) == 1
                            && StandUniquenessApi.isHeldByAPlayer(server, d4c),
                    "Could not register an offline D4C holder");
            check.run();
            stands.readFrom(new CompoundTag());
        }

        ItemStack issue(Item item) {
            ItemStack stack = new ItemStack(item);
            helper.assertTrue(registry.allocateForIssue(stack, false, owner), "Could not issue " + item);
            owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
            helper.assertTrue(registry.mayUseStack(owner, stack), "Could not claim " + item);
            return stack;
        }

        void absorb(Item item) {
            helper.assertTrue(D4CCompanions.absorb(owner, wolf, issue(item)) && owner.getMainHandItem().isEmpty(),
                    "Could not absorb " + item);
        }
    }
}
