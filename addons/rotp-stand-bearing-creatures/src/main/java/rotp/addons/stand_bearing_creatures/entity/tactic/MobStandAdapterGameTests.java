package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

/**
 * mwp's four Stand adapters (R773 STANDPOOL, design 13): Echoes ACT0, Cream Starter, Justice, Pearl Jam. Their
 * tactics are asked directly with a husk holding a core Stand in their place, and the
 * registration is checked with a stand-in for the mod list.
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandAdapterGameTests {
    private static final ResourceLocation CRAZY_DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "crazy_diamond");
    private static final ResourceLocation GOLD_EXPERIENCE = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "gold_experience");

    private MobStandAdapterGameTests() {}

    /** A husk with Crazy Diamond and a cow 3 blocks away, both still; the body runs, then both are removed. */
    private static void scene(GameTestHelper helper, Consumer<Scene> body) {
        var level = helper.getLevel();
        Mob mob = EntityType.HUSK.create(level);
        Mob kin = EntityType.HUSK.create(level);
        Cow cow = EntityType.COW.create(level);
        helper.assertTrue(mob != null && kin != null && cow != null, "Missing mob fixtures");
        try {
            Vec3 pos = TemplateChunkLayout.absolute(helper, new Vec3(2.5D, 2.0D, 2.5D), -1.5D, 6.5D, 0.5D, 4.5D);
            for (Mob each : List.of(mob, kin, cow)) {
                each.setNoAi(true);
                each.setNoGravity(true);
            }
            mob.moveTo(pos.x, pos.y, pos.z, -90.0F, 0.0F);
            kin.moveTo(pos.x, pos.y, pos.z + 2.0D, 0.0F, 0.0F);
            cow.moveTo(pos.x + 3.0D, pos.y, pos.z, 0.0F, 0.0F);
            level.addFreshEntity(mob);
            level.addFreshEntity(kin);
            level.addFreshEntity(cow);
            helper.assertTrue(MobPowerUtil.grantStand(mob, ModStands.CRAZY_DIAMOND.get(), true),
                    "Setup: could not give the husk Crazy Diamond.");
            body.accept(new Scene(mob, kin, cow, StandPower.get(mob)));
        }
        finally {
            mob.discard();
            kin.discard();
            cow.discard();
        }
    }

    private record Scene(Mob mob, Mob kin, Cow cow, StandPower power) {
        MobStandTacticContext fight() {
            return new MobStandTacticContext(mob, cow, power, true);
        }

        MobStandTacticContext idle() {
            return new MobStandTacticContext(mob, null, power, false);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void eachAdapterIsRegisteredOnlyWhenItsAddOnIsLoaded(GameTestHelper helper) {
        List<ResourceLocation> adapters = List.of(MobStandAdapters.ECHOES_ACT0, MobStandAdapters.CREAM_STARTER,
                MobStandAdapters.JUSTICE, MobStandAdapters.PEARL_JAM);
        List<ResourceLocation> missing = adapters.stream()
                .filter(id -> !ModList.get().isLoaded(id.getNamespace())).toList();
        for (ResourceLocation id : adapters) {
            helper.assertTrue((MobStandTactics.forStand(id) == null) == missing.contains(id),
                    id + " registration differs from its add-on's load state");
        }
        List<ResourceLocation> registered = MobStandAdapters.register(modId -> missing.stream()
                .anyMatch(id -> id.getNamespace().equals(modId)));
        try {
            helper.assertTrue(registered.size() == missing.size()
                            && adapters.stream().allMatch(id -> MobStandTactics.forStand(id) != null),
                    "With every add-on loaded the four adapters were not all registered: " + registered);
        }
        finally {
            for (ResourceLocation id : registered) {
                MobStandTactics.unregister(id, MobStandTactics.forStand(id));
            }
        }
        helper.assertTrue(MobStandAdapters.register(modId -> false).isEmpty(),
                "An adapter was registered with no add-on loaded");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void theEggHatchesOnACreatureAtTheLatestAfterTenMinutes(GameTestHelper helper) {
        scene(helper, scene -> {
            EchoesAct0MobTactic egg = new EchoesAct0MobTactic(CRAZY_DIAMOND, GOLD_EXPERIENCE);
            helper.assertFalse(egg.think(scene.idle()) || scene.mob().getPersistentData().contains(EchoesAct0MobTactic.SINCE),
                    "The egg thought out of combat");
            scene.mob().getPersistentData().putLong(EchoesAct0MobTactic.SINCE,
                    scene.mob().level().getGameTime() - EchoesAct0MobTactic.GUARANTEE_TICKS);
            helper.assertTrue(egg.think(scene.fight()), "Ten minutes after its first think the egg did not hatch");
            helper.assertTrue(scene.power().getPowerType() == ModStands.GOLD_EXPERIENCE.get()
                            && scene.power().getResolveLevel() >= 1,
                    "The hatch did not give the hatched form and Resolve 1: " + scene.power().getPowerType());
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void anUnhurtEggWithNoEnemyStaysAnEgg(GameTestHelper helper) {
        scene(helper, scene -> {
            EchoesAct0MobTactic egg = new EchoesAct0MobTactic(CRAZY_DIAMOND, GOLD_EXPERIENCE);
            scene.mob().setHealth(scene.mob().getMaxHealth());
            scene.cow().discard();
            for (int think = 0; think < 10; think++) {
                // in combat with no enemy near (the target gone): the egg's chance is 0 at full health
                helper.assertFalse(egg.think(new MobStandTacticContext(scene.mob(), null, scene.power(), true)),
                        "An unhurt egg with no enemy near hatched");
            }
            helper.assertTrue(scene.power().getPowerType() == ModStands.CRAZY_DIAMOND.get()
                            && scene.mob().getPersistentData().contains(EchoesAct0MobTactic.SINCE),
                    "The egg changed, or did not note its first think");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void theEggsChanceIsTheAddOnsRule(GameTestHelper helper) {
        helper.assertTrue(Math.abs(EchoesAct0MobTactic.chance(2.0F, false, 1) - 0.30F) < 1.0E-6F
                        && Math.abs(EchoesAct0MobTactic.chance(1.0F, false, 5) - 0.55F) < 1.0E-6F
                        && Math.abs(EchoesAct0MobTactic.chance(20.0F, true, 4) - 0.04F) < 1.0E-6F
                        && Math.abs(EchoesAct0MobTactic.chance(10.0F, false, 2) - 0.20F / 7.0F) < 1.0E-6F
                        && EchoesAct0MobTactic.chance(15.0F, false, 0) == 0.0F,
                "The egg's hatch chance is not EchoesAct0Awakening.chance");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void creamStarterHealsItsHurtUserThenSpraysAClosetarget(GameTestHelper helper) {
        scene(helper, scene -> {
            CreamStarterMobTactic spray = new CreamStarterMobTactic();
            helper.assertFalse(spray.think(scene.idle()), "Cream Starter sprayed with no target");
            scene.mob().setHealth(6.0F);
            helper.assertTrue(spray.think(scene.fight()) && scene.mob().getHealth() == 6.0F + CreamStarterMobTactic.SELF_HEAL,
                    "The hurt user was not sprayed whole: " + scene.mob().getHealth());
            helper.assertFalse(spray.think(scene.fight()), "Cream Starter sprayed again within its 12 seconds");
            scene.mob().getPersistentData().remove(CreamStarterMobTactic.COOLDOWN);
            scene.mob().setHealth(scene.mob().getMaxHealth());
            helper.assertTrue(spray.think(scene.fight()) && scene.cow().hasEffect(MobEffects.BLINDNESS)
                            && scene.cow().hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "The target 3 blocks away did not get the spray in its face");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void justiceFogsItsTargetAndPullsItWhenWounded(GameTestHelper helper) {
        scene(helper, scene -> {
            JusticeMobTactic fog = new JusticeMobTactic();
            helper.assertFalse(fog.think(scene.idle()), "Justice fogged with no target");
            scene.cow().hurt(scene.mob().damageSources().mobAttack(scene.mob()), 1.0F);
            scene.cow().setDeltaMovement(Vec3.ZERO);
            helper.assertTrue(fog.think(scene.fight()), "Justice did not fog in combat");
            helper.assertTrue(scene.cow().hasEffect(MobEffects.DARKNESS) && scene.cow().hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "The target is not in the fog");
            helper.assertTrue(scene.cow().getDeltaMovement().x < -0.3D,
                    "The wounded target was not pulled toward the user: " + scene.cow().getDeltaMovement());
            helper.assertFalse(fog.think(scene.fight()), "Justice fogged again within its 20 seconds");
        });
        helper.succeed();
    }

    /** A player's view is his own client's: the puppet's turn toward the user has to be sent to him. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void justiceTurnsAPuppetedPlayersOwnView(GameTestHelper helper) {
        scene(helper, scene -> {
            var level = helper.getLevel();
            GameProfile profile = new GameProfile(UUID.randomUUID(), "mwp-justice-puppet");
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            EmbeddedChannel channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            try {
                player.setGameMode(GameType.SURVIVAL);
                Vec3 at = scene.cow().position().add(0.0D, 0.0D, 1.0D);
                player.moveTo(at.x, at.y, at.z, -90.0F, 0.0F);
                player.setLastHurtByMob(scene.mob());
                sent(channel);
                helper.assertTrue(new JusticeMobTactic().think(new MobStandTacticContext(scene.mob(), player,
                        scene.power(), true)), "Justice did not fog its player target");
                Vec3 toUser = scene.mob().position().subtract(player.position());
                float facing = (float) (Mth.atan2(toUser.z, toUser.x) * Mth.RAD_TO_DEG) - 90.0F;
                helper.assertTrue(Mth.degreesDifferenceAbs(player.getYRot(), facing) < 1.0F,
                        "The server did not turn the puppet toward the user: yaw " + player.getYRot() + ", not "
                                + facing);
                Vec3 look = sent(channel).stream()
                        .filter(ClientboundPlayerLookAtPacket.class::isInstance)
                        .map(packet -> ((ClientboundPlayerLookAtPacket) packet).getPosition(level))
                        .reduce((first, last) -> last).orElse(null);
                helper.assertTrue(look != null, "The puppeted player's client was not told to turn");
                Vec3 told = look.subtract(player.getEyePosition());
                float toldYaw = (float) (Mth.atan2(told.z, told.x) * Mth.RAD_TO_DEG) - 90.0F;
                helper.assertTrue(Mth.degreesDifferenceAbs(toldYaw, facing) < 1.0F,
                        "The player's client was told to face yaw " + toldYaw + ", not the user at " + facing);
            }
            finally {
                player.connection.disconnect(Component.literal("Justice test complete"));
            }
        });
        helper.succeed();
    }

    private static List<Object> sent(EmbeddedChannel channel) {
        channel.flushOutbound();
        List<Object> packets = new ArrayList<>();
        for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
            if (message instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(packets::add);
            }
            else {
                packets.add(message);
            }
        }
        return packets;
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void pearlJamFeedsItsOwnKindOutOfCombat(GameTestHelper helper) {
        scene(helper, scene -> {
            PearlJamMobTactic cook = new PearlJamMobTactic();
            scene.mob().setHealth(10.0F);
            scene.kin().setHealth(10.0F);
            scene.cow().setHealth(5.0F);
            helper.assertFalse(cook.think(scene.idle()), "Pearl Jam claimed a think");
            helper.assertTrue(scene.mob().getHealth() == 10.0F + PearlJamMobTactic.HEAL
                            && scene.kin().getHealth() == 10.0F + PearlJamMobTactic.HEAL,
                    "The cook and its kin were not fed: " + scene.mob().getHealth() + ", " + scene.kin().getHealth());
            helper.assertTrue(scene.cow().getHealth() == 5.0F, "Pearl Jam fed a creature not of its kind");
            cook.think(scene.idle());
            helper.assertTrue(scene.mob().getHealth() == 10.0F + PearlJamMobTactic.HEAL,
                    "Pearl Jam fed again within its 15 seconds");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void inCombatPearlJamCooksEveryThirdThink(GameTestHelper helper) {
        scene(helper, scene -> {
            PearlJamMobTactic cook = new PearlJamMobTactic();
            scene.mob().setHealth(10.0F);
            cook.think(scene.fight());
            cook.think(scene.fight());
            helper.assertTrue(scene.mob().getHealth() == 10.0F, "In combat Pearl Jam cooked before its third think");
            cook.think(scene.fight());
            helper.assertTrue(scene.mob().getHealth() == 10.0F + PearlJamMobTactic.HEAL,
                    "In combat Pearl Jam did not cook at its third think");
        });
        helper.succeed();
    }
}
