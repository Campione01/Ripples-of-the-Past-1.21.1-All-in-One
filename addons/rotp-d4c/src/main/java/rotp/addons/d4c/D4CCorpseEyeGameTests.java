package rotp.addons.d4c;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandEffectResistanceEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.nullification.StandStatusOrigins;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseEyeGameTests {
    private static final String BATCH = "d4c_corpse_eyes_r774";
    private static final Vec3 SELF = new Vec3(1.5D, 2.0D, 1.5D);

    private D4CCorpseEyeGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void leftEyeResistsOnlyStandStatusEffects(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "EyeResist", SELF);
        ServerPlayer source = D4CCorpseTestPlayers.silent(helper, "EyeEffectSource", SELF.add(2, 0, 0));
        ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
        player.getInventory().setItem(0, left);
        D4CCorpseService.tickPlayer(player);
        helper.assertTrue(!player.hasEffect(MobEffects.NIGHT_VISION), "The left eye must not grant Night Vision");

        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 160), source);
        helper.assertTrue(player.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == 160,
                "An ordinary effect from another player must retain its duration");
        var incoming = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1);
        StandStatusOrigins.apply(player, incoming, source);
        helper.assertTrue(player.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == 50
                        && incoming.getDuration() == 100
                        && StandStatusOrigins.hasTrackedEffect(player, MobEffects.MOVEMENT_SLOWDOWN),
                "Only the incoming Stand layer must be halved, with its provenance intact");
        StandStatusOrigins.clear(player, ignored -> false);
        helper.assertTrue(player.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == 160,
                "Removing the Stand layer must reveal the ordinary effect at its original duration");

        player.getInventory().setItem(0, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, left);
        StandPowerTransitions.insert(StandPower.get(source), StandInstance.fromExistingStandId(D4CAddon.D4C.getId()));
        try (var scope = StandDamageContext.enter(StandPower.get(source))) {
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100));
        }
        helper.assertTrue(player.getEffect(MobEffects.WEAKNESS).getDuration() == 50,
                "A left eye in the offhand must also recognize the Stand execution scope");
        helper.assertTrue(D4CCorpseEvents.absorb(player, player.getOffhandItem()).isEmpty()
                        && player.getOffhandItem().isEmpty()
                        && D4CSaintCorpse.hasAbsorbed(player, D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                        && StandEffectResistanceEvent.multiplier(player) == 0.5D,
                "The absorbed left eye must still provide resistance");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void rightEyeGuidesToTheNearbyHolder(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "EyeGuide", SELF);
            try (var holder = new D4CRecordingServerPlayer(helper, "EyeGuideTarget",
                    helper.absoluteVec(SELF.add(12, 3, 0)))) {
                player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
                holder.player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
                D4CCorpseEvents.scan(player);
                D4CCorpseEvents.scan(holder.player);
                var ordinary = D4CCorpseGuidance.nearestPull(player);
                helper.assertTrue(ordinary != null && !ordinary.detailed(), "Ordinary parts must use coarse guidance");
                player.getInventory().setItem(1, new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()));
                var detailed = D4CCorpseGuidance.update(player);
                helper.assertTrue(detailed != null && detailed.detailed() && detailed.direction().equals("east")
                                && detailed.distanceInBlocks() == 12
                                && detailed.target().getY() - player.getBlockY() == 3,
                        "The right eye must give the nearby holder's precise distance and height");
                holder.player.setPos(player.getX() + 49, player.getY(), player.getZ());
                var far = D4CCorpseGuidance.nearestPull(player);
                helper.assertTrue(far != null && !far.detailed(), "A holder outside 48 blocks must use coarse guidance");
            } finally {
                D4CCorpseGuidance.forget(player.getUUID());
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theEyeBundleCombinesBothPassivesAndKeepsStamina(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "EyeBundleEffects", SELF);
            ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            ItemStack bundle = new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
            helper.assertTrue(registry.allocateFromExternal(left, player) && registry.allocateFromExternal(right, player)
                            && registry.assemble(List.of(left, right), bundle, player,
                                    player.serverLevel(), player.blockPosition()) != null,
                    "Fixture must assemble genuine eyes");
            player.getInventory().setItem(0, bundle);
            D4CCorpseService.tickPlayer(player);
            helper.assertTrue(StandEffectResistanceEvent.multiplier(player) == 0.5D
                            && D4CCorpseEyes.hasRightEyeGuidance(player) && !player.hasEffect(MobEffects.NIGHT_VISION),
                    "The bundle must give both new passives without granting Night Vision");
            helper.assertTrue(D4CCorpseService.staminaCapacityMultiplier(player) == 1.6F
                            && D4CCorpseService.staminaRegenerationMultiplier(player) == 1.3F,
                    "The eye bundle must keep both parts' stamina bonuses");
            player.setShiftKeyDown(true);
            var split = player.gameMode.useItem(player, player.serverLevel(), bundle, InteractionHand.MAIN_HAND);
            player.setShiftKeyDown(false);
            helper.assertTrue(split.consumesAction() && !player.isUsingItem()
                            && D4CSaintCorpse.absorbed(player).isEmpty()
                            && player.getInventory().countItem(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get()) == 0
                            && StandEffectResistanceEvent.multiplier(player) == 0.5D
                            && D4CCorpseEyes.hasRightEyeGuidance(player)
                            && D4CCorpseService.staminaCapacityMultiplier(player) == 1.6F
                            && D4CCorpseService.staminaRegenerationMultiplier(player) == 1.3F,
                    "Sneaking use must split the eyes without changing their passives or stamina bonuses");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void absorbingTheRightEyeClearsTheRealScaryInfection(GameTestHelper helper)
            throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("scary_monsters")) {
            helper.succeed();
            return;
        }
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "EyeCure", SELF);
        StandPowerTransitions.insert(StandPower.get(player), StandInstance.fromExistingStandId(D4CAddon.D4C.getId()));
        var dataType = Class.forName("rotp.addons.scarymonsters.state.ScaryInfectionData");
        Object data = dataType.getMethod("get", ServerLevel.class).invoke(null, player.serverLevel());
        UUID target = player.getUUID();
        var getInfection = dataType.getMethod("get", UUID.class);
        var infection = BuiltInRegistries.MOB_EFFECT.getHolderOrThrow(ResourceKey.create(Registries.MOB_EFFECT,
                ResourceLocation.fromNamespaceAndPath("scary_monsters", "dinosaur_infection")));
        dataType.getMethod("infect", UUID.class, UUID.class, int.class).invoke(data, target, UUID.randomUUID(), 100);
        player.addEffect(new MobEffectInstance(infection, 100));
        try {
            helper.assertTrue(getInfection.invoke(data, target) != null && player.hasEffect(infection),
                    "Fixture must have both the native infection and its status effect");
            ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            helper.assertTrue(D4CCorpseEvents.absorb(player, right).isEmpty() && getInfection.invoke(data, target) == null
                            && !player.hasEffect(infection)
                            && StandPower.get(player).getPowerType() == D4CAddon.D4C.get(),
                    "Right-eye absorption must clear the infection record and effect while preserving the player's Stand");
        } finally {
            dataType.getMethod("remove", UUID.class).invoke(data, target);
        }
        helper.succeed();
    }
}
