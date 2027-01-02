package rotp.addons.rokakaka;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoneImmunityGameTests {
    private enum Group {
        PILLAR("jojo_ripples:pillarman", false),
        ULTIMATE("rotp_ul:ultimate_lifeform", false),
        HEAVEN("rotp_twoh:the_world_over_heaven", true),
        REQUIEM("geraddon:ger_stand", true);

        final ResourceLocation id;
        final boolean stand;

        Group(String id, boolean stand) {
            this.id = ResourceLocation.parse(id);
            this.stand = stand;
        }

        void give(GameTestHelper h, ServerPlayer player) {
            if (stand) {
                var type = JojoRegistries.DEFAULT_STANDS_REG.getOptional(id).orElseThrow();
                var power = PowerClass.STAND.attachGet(player);
                h.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                        && power.getPowerType() == type && !power.isSummoned(), "Unsummoned Stand missing " + id);
            } else {
                var type = JojoRegistries.PLAYER_POWER_TYPES_REG.getOptional(id).orElseThrow();
                var power = PowerClass.PLAYER_POWER.attachGet(player);
                h.assertTrue(power.trySetPowerType(type) && power.getPowerType() == type, "Power missing " + id);
            }
        }
    }

    private static boolean clean(RokakakaState state) {
        for (byte severity : state.zoneSeverities) if (severity != 0) return false;
        return state.tempLimbZone == -1 && state.tempLimbRemainingOnlineTicks == 0
                && state.neuroPetrification == 0 && state.rockDiseaseStage == 0 && state.rockDiseaseOnlineTicks == 0;
    }

    private static void afflict(ServerPlayer player) {
        var state = RokakakaState.get(player);
        state.zoneSeverities[2] = 2;
        state.zoneSeverities[6] = 1;
        state.tempLimbZone = 1;
        state.tempLimbRemainingOnlineTicks = 200;
        state.neuroPetrification = 4;
        state.disease(3);
        Penalties.apply(player);
    }

    private static void checkGroup(GameTestHelper h, Group group) {
        try (var player = new PenaltyTestPlayer(h)) {
            group.give(h, player);
            var state = RokakakaState.get(player);
            Shrine.firstLogin(player, 1.0);
            var source = player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
            player.serverLevel().getServer().getCommands().performPrefixedCommand(source, "rokakaka disease set @s 3");
            h.assertTrue(state.diseaseStage() == 0, "Immune player contracted rock disease");
            player.setHealth(6);
            Exchange.original(player);
            Exchange.vial(player);
            h.assertTrue(player.getHealth() == 6 && clean(state) && !player.hasEffect(net.minecraft.world.effect.MobEffects.CONFUSION),
                    "Fruit or serum affected " + group);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pillarManRejectsStoneAndDisease(GameTestHelper h) { checkGroup(h, Group.PILLAR); }

    @GameTest(template = "empty")
    public static void ultimateLifeformRejectsStoneAndDisease(GameTestHelper h) { checkGroup(h, Group.ULTIMATE); }

    @GameTest(template = "empty")
    public static void unsummonedHeavenRejectsStoneAndDisease(GameTestHelper h) { checkGroup(h, Group.HEAVEN); }

    @GameTest(template = "empty")
    public static void unsummonedRequiemRejectsStoneAndDisease(GameTestHelper h) { checkGroup(h, Group.REQUIEM); }

    @GameTest(template = "empty")
    public static void gainingImmunityClearsOnlyRokakakaInjuries(GameTestHelper h) {
        for (var group : Group.values()) {
            try (var player = new PenaltyTestPlayer(h)) {
                afflict(player);
                var state = RokakakaState.get(player);
                state.exchangeCooldownDeadlineGameTime = 12345;
                WallEyesFusionState.get(player).fused = true;
                group.give(h, player);
                // immune with another bar open too
                PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.HAMON.get());
                player.onlineTick();
                h.assertTrue(clean(state) && state.exchangeCooldownDeadlineGameTime == 12345
                        && WallEyesFusionState.get(player).fused
                        && player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(RokakakaAddon.id("stone_left_leg")) == null,
                        "Immunity did not clear exactly the injuries for " + group);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void immuneUsersKeepAllFourConsumables(GameTestHelper h) {
        for (var group : Group.values()) {
            try (var scene = new ExchangeEdgeGameTests.Scene(h)) {
                var player = scene.user;
                group.give(h, player);
                scene.mob(net.minecraft.world.entity.EntityType.COW, 1);
                player.setHealth(5);
                for (String item : List.of("rokakaka_fruit", "new_rokakaka_fruit",
                        "rokakaka_6251_vial", "mutated_rokakaka_branch")) {
                    var held = new ItemStack(Content.item(item));
                    player.setItemInHand(InteractionHand.MAIN_HAND, held);
                    // The server's own use path, which puts the returned stack in the hand.
                    player.gameMode.useItem(player, scene.level, held, InteractionHand.MAIN_HAND);
                    h.assertTrue(!player.isUsingItem() && player.getMainHandItem() == held && held.getCount() == 1,
                            "Immune user started or spent " + item);
                    var left = held.finishUsingItem(scene.level, player);
                    scene.user.stopUsingItem();
                    Pairings.flush(scene.level.getServer());
                    h.assertTrue(left == held && held.getCount() == 1 && player.getHealth() == 5
                            && clean(RokakakaState.get(player)) && !Pairings.open(player), "Immune user spent " + item);
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void immuneContactRefusesFruitAndSap(GameTestHelper h) {
        var old = Exchange.pvpMode.get();
        var server = h.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            Exchange.pvpMode.set(Exchange.PvpMode.ALLOW_ALL);
            for (var group : Group.values()) {
                try (var scene = new ExchangeEdgeGameTests.Scene(h)) {
                    var target = scene.player(1);
                    group.give(h, target);
                    float before = target.getHealth();
                    scene.user.setHealth(8);
                    afflict(scene.user);
                    var stone = RokakakaState.get(scene.user);
                    h.assertTrue(scene.use("new_rokakaka_fruit").getCount() == 1
                            && !Exchange.transfer(scene.user, target), "Immune transfer accepted for " + group);
                    var sap = new ItemStack(Content.item("mutated_rokakaka_branch"));
                    scene.user.setItemInHand(InteractionHand.MAIN_HAND, sap);
                    scene.user.gameMode.useItem(scene.user, scene.level, sap, InteractionHand.MAIN_HAND);
                    h.assertTrue(!scene.user.isUsingItem() && scene.user.getMainHandItem() == sap && sap.getCount() == 1
                            && clean(RokakakaState.get(target))
                            && target.getHealth() == before && scene.user.getHealth() == 8 && stone.diseaseStage() == 3,
                            "Sap paid or moved an injury onto " + group);
                }
            }
        } finally {
            Exchange.pvpMode.set(old);
            server.setPvpAllowed(pvp);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void immunityCancelsPaidFusionWithoutConsumption(GameTestHelper h) {
        for (var group : Group.values()) {
            try (var scene = new FusionScene(h)) {
                var owner = scene.player(0, 1);
                var other = scene.player(1, 1);
                scene.open(owner);
                group.give(h, owner);
                scene.eat(other);
                h.assertTrue(!Pairings.open(owner) && !Pairings.open(other) && owner.isAlive() && other.isAlive()
                        && FusionScene.count(owner) == 1 && FusionScene.count(other) == 1
                        && !WallEyesFusionState.get(owner).fused && !WallEyesFusionState.get(other).fused,
                        "Immunity allowed a fusion or lost a payment for " + group);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", skyAccess = true, batch = "rok_pillar_sun")
    public static void pillarSunlightAndStoneFormSurviveCleansing(GameTestHelper h) {
        var level = h.getLevel();
        long dayTime = level.getDayTime();
        try (var player = new PenaltyTestPlayer(h)) {
            level.setDayTime(6000L);
            level.updateSkyBrightness();
            player.allowDamage();
            player.setPos(player.getX(), level.getSeaLevel() + 12.0, player.getZ());
            Group.PILLAR.give(h, player);
            var data = PlayerPower.getPowerData(player, ModPlayerPowers.PILLAR_MAN).orElseThrow();
            data.setStoneFormEnabled(true);
            afflict(player);
            player.onlineTick();
            h.assertTrue(clean(RokakakaState.get(player)) && data.isStoneFormEnabled(),
                    "Rokakaka cleanup must preserve core stone form");
            player.removeEffect(ModStatusEffects.SUN_RESISTANCE);
            player.invulnerableTime = 0;
            h.assertTrue(SunWeakness.isSunny(level, player), "Missing open daylight");
            float health = player.getHealth();
            SunWeakness.tickSunBurn(player, level);
            h.assertTrue(player.getHealth() == health, "Sunlight pierced core stone form");
            data.setStoneFormEnabled(false);
            SunWeakness.tickSunBurn(player, level);
            h.assertTrue(player.getHealth() < health && player.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                    "Unprotected Pillar Man lost the core sunlight weakness");
        } finally {
            level.setDayTime(dayTime);
            level.updateSkyBrightness();
        }
        h.succeed();
    }
}
