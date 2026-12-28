package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import rotp.core.init.ModParticles;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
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
        scene(helper, ModStands.CRAZY_DIAMOND.get(), body);
    }

    private static void scene(GameTestHelper helper, StandType type, Consumer<Scene> body) {
        var level = helper.getLevel();
        Mob mob = EntityType.HUSK.create(level);
        Mob kin = EntityType.HUSK.create(level);
        Cow cow = EntityType.COW.create(level);
        helper.assertTrue(mob != null && kin != null && cow != null, "Missing mob fixtures");
        try {
            Vec3 pos = TemplateChunkLayout.absolute(helper, new Vec3(2.5D, 2.0D, 2.5D), -1.5D, 12.5D, -1.5D, 9.5D);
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
            helper.assertTrue(type != null && MobPowerUtil.grantStand(mob, type, true),
                    "Setup: could not give the husk its Stand.");
            StandPower power = StandPower.get(mob);
            power.setStamina(power.getMaxStamina());
            body.accept(new Scene(mob, kin, cow, power));
        }
        finally {
            StandPower power = StandPower.get(mob);
            if (power != null && power.isSummoned()) {
                power.getPowerType().forceUnsummon(mob, power);
            }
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
            var checklist = MobPowerConfig.ALLOWED_STANDS_FOR_MOBS;
            var before = checklist.get();
            try {
                checklist.set(List.of(CRAZY_DIAMOND.toString()));
                helper.assertFalse(egg.think(scene.fight()), "An unchecked form replaced the egg");
            }
            finally {
                checklist.set(before);
            }
            scene.power().setStamina(0.0F);
            try (Wall wall = Wall.place(helper.getLevel(), scene.mob().position().add(1, 1, 0));
                    Observer viewer = observer(helper, "mwp-hatch", scene.mob().position().add(0, 0, 1))) {
                helper.assertFalse(scene.mob().hasLineOfSight(scene.cow()), "Setup: the enemy was still visible");
                helper.assertTrue(egg.think(scene.fight()), "The guaranteed hatch did not progress behind cover");
                assertCue(helper, viewer, "minecraft:entity.turtle.egg_crack", "minecraft:flash");
            }
            helper.assertTrue(scene.power().getPowerType() == ModStands.GOLD_EXPERIENCE.get()
                            && scene.power().getResolveLevel() >= 1 && manifested(scene.power()),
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
            scene.power().setStamina(1.0F);
            helper.assertFalse(spray.think(scene.fight()), "Cream Starter sprayed without paying");
            helper.assertTrue(scene.mob().getHealth() == 6.0F && scene.power().getStamina() == 1.0F
                            && !scene.power().isSummoned() && TacticCooldowns.ready(scene.mob(), CreamStarterMobTactic.COOLDOWN),
                    "A refused spray changed health, stamina, summon state or cooldown");
            scene.power().setStamina(scene.power().getMaxStamina());
            try (Observer viewer = observer(helper, "mwp-spray", scene.mob().position().add(0, 0, 1))) {
                helper.assertTrue(spray.think(scene.fight()) && scene.mob().getHealth() == 6.0F + CreamStarterMobTactic.SELF_HEAL,
                        "The hurt user was not sprayed whole: " + scene.mob().getHealth());
                helper.assertTrue(manifested(scene.power()) && scene.power().getStamina() < scene.power().getMaxStamina(),
                        "The healing spray did not summon the Stand and debit stamina");
                assertCue(helper, viewer, "rotp_zcs:cs_shot", "rotp_zcs:meat_particle");
                helper.assertFalse(spray.think(scene.fight()), "Cream Starter sprayed again within its 12 seconds");
                scene.mob().getPersistentData().remove(CreamStarterMobTactic.COOLDOWN);
                scene.mob().setHealth(scene.mob().getMaxHealth());
                float before = scene.power().getStamina();
                helper.assertTrue(scene.mob().getSensing().hasLineOfSight(scene.cow()), "Setup: the target was hidden");
                try (Wall wall = Wall.place(helper.getLevel(), scene.mob().position().add(1, 1, 0))) {
                    helper.assertFalse(spray.think(scene.fight()), "Cream Starter sprayed through a newly placed wall");
                }
                helper.assertTrue(!scene.cow().hasEffect(MobEffects.BLINDNESS) && scene.power().getStamina() == before,
                        "The blocked spray applied blindness or debited stamina");
                helper.assertTrue(spray.think(scene.fight()) && scene.cow().hasEffect(MobEffects.BLINDNESS)
                                && scene.cow().hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "The visible target 3 blocks away did not get the spray in its face");
                assertCue(helper, viewer, "rotp_zcs:cs_shot", "rotp_zcs:meat_particle");
            }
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
            try (Wall wall = Wall.place(helper.getLevel(), scene.mob().position().add(1, 1, 0))) {
                helper.assertFalse(fog.think(scene.fight()), "Justice fogged or pulled its target through a wall");
                helper.assertTrue(scene.cow().getDeltaMovement().equals(Vec3.ZERO) && !scene.cow().hasEffect(MobEffects.DARKNESS)
                                && scene.power().getStamina() == scene.power().getMaxStamina(),
                        "A blocked fog moved or affixed darkness to the target, or spent stamina");
            }
            try (Wall wall = Wall.place(helper.getLevel(), scene.cow().position().add(-1, 0, 0))) {
                helper.assertTrue(scene.mob().hasLineOfSight(scene.cow()) && fog.think(scene.fight()),
                        "A low obstacle hid the target's eyes or refused the fog");
                helper.assertTrue(scene.cow().getDeltaMovement().equals(Vec3.ZERO),
                        "Justice pulled the target into a solid low obstacle");
            }
            scene.mob().getPersistentData().remove(JusticeMobTactic.COOLDOWN);
            helper.assertTrue(fog.think(scene.fight()), "Justice did not fog in combat");
            helper.assertTrue(scene.cow().hasEffect(MobEffects.DARKNESS) && scene.cow().hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "The target is not in the fog");
            helper.assertTrue(scene.cow().getDeltaMovement().x < -0.3D,
                    "The wounded target was not pulled toward the user: " + scene.cow().getDeltaMovement());
            helper.assertTrue(manifested(scene.power()) && scene.power().getStamina() < scene.power().getMaxStamina(),
                    "Justice did not manifest or spend stamina for the fog");
            helper.assertFalse(fog.think(scene.fight()), "Justice fogged again within its 20 seconds");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void justiceLeavesAPuppetedPlayersViewAlone(GameTestHelper helper) {
        scene(helper, scene -> {
            Vec3 at = scene.mob().position();
            try (Observer target = observer(helper, "mwp-puppet", at.add(3, 0, 1));
                    Observer hidden = observer(helper, "mwp-hidden", at.add(0, 0, -3));
                    Observer distant = observer(helper, "mwp-distant", at.add(6, 0, 6));
                    Wall wall = Wall.place(helper.getLevel(), at.add(0, 1, -1))) {
                ServerPlayer player = target.player();
                player.setYRot(-90.0F);
                player.setXRot(18.0F);
                player.setYHeadRot(37.0F);
                player.setLastHurtByMob(scene.mob());
                helper.assertTrue(!scene.mob().hasLineOfSight(hidden.player())
                                && scene.mob().hasLineOfSight(distant.player())
                                && scene.mob().getBoundingBox().inflate(8).intersects(distant.player().getBoundingBox()),
                        "Setup: the hidden or distant bystander was misplaced");
                sent(target.channel());
                helper.assertTrue(new JusticeMobTactic().think(new MobStandTacticContext(scene.mob(), player,
                        scene.power(), true)), "Justice did not fog its player target");
                List<Object> packets = sent(target.channel());
                helper.assertTrue(player.getYRot() == -90.0F && player.getXRot() == 18.0F && player.getYHeadRot() == 37.0F
                                && packets.stream().noneMatch(ClientboundPlayerLookAtPacket.class::isInstance),
                        "Justice forced the player's view");
                helper.assertTrue(player.hasEffect(MobEffects.DARKNESS) && player.getDeltaMovement().x < -0.3D,
                        "The visible, wounded player was not affected and pulled");
                helper.assertTrue(!hidden.player().hasEffect(MobEffects.DARKNESS)
                                && !distant.player().hasEffect(MobEffects.DARKNESS),
                        "Justice fogged a player behind a wall or outside its eight-block radius");
                assertCue(helper, packets, BuiltInRegistries.SOUND_EVENT.getKey(SoundEvents.SOUL_ESCAPE.value()).toString(),
                        "minecraft:cloud");
            }
        });
        helper.succeed();
    }

    private static Observer observer(GameTestHelper helper, String name, Vec3 at) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(at.x, at.y, at.z, 0, 0);
        sent(channel);
        return new Observer(player, channel);
    }

    private record Observer(ServerPlayer player, EmbeddedChannel channel) implements AutoCloseable {
        @Override
        public void close() {
            player.connection.disconnect(Component.literal("Tactic test complete"));
        }
    }

    private record Wall(ServerLevel level, BlockPos pos, BlockState previous) implements AutoCloseable {
        static Wall place(ServerLevel level, Vec3 at) {
            BlockPos pos = BlockPos.containing(at);
            Wall restore = new Wall(level, pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            return restore;
        }

        @Override
        public void close() {
            level.setBlockAndUpdate(pos, previous);
        }
    }

    private static boolean manifested(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null || !stand.isAddedToLevel() || stand.isInvisible()) {
            return false;
        }
        var action = stand.getCurStandAction();
        return action == null || action.ability != ModSpecialActions.STAND_UNSUMMON.get();
    }

    private static void assertCue(GameTestHelper helper, Observer viewer, String sound, String particle) {
        assertCue(helper, sent(viewer.channel()), sound, particle);
    }

    private static void assertCue(GameTestHelper helper, List<Object> packets, String sound, String particle) {
        helper.assertTrue(packets.stream().anyMatch(packet -> packet instanceof ClientboundSoundPacket heard
                        && ResourceLocation.parse(sound).equals(BuiltInRegistries.SOUND_EVENT.getKey(heard.getSound().value()))),
                "The cast sent no " + sound + " sound");
        helper.assertTrue(packets.stream().anyMatch(packet -> packet instanceof ClientboundLevelParticlesPacket seen
                        && ResourceLocation.parse(particle).equals(BuiltInRegistries.PARTICLE_TYPE.getKey(seen.getParticle().getType()))),
                "The cast sent no " + particle + " particles");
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
        scene(helper, MobPowerUtil.findStand(MobStandAdapters.PEARL_JAM.toString()), scene -> {
            StandPowerMobGoal goal = new StandPowerMobGoal(scene.mob());
            scene.kin().setHealth(10.0F);
            scene.cow().setHealth(5.0F);
            Vec3 chef = scene.mob().position();
            Vec3 guest = scene.kin().position();
            try (Wall wall = Wall.place(helper.getLevel(), chef.add(0, 1, 1))) {
                helper.assertFalse(scene.mob().hasLineOfSight(scene.kin()), "Setup: the guest was visible");
                tickIdleThink(goal);
                helper.assertTrue(scene.kin().getHealth() == 10.0F && !scene.power().isSummoned(),
                        "Pearl Jam served its only guest behind a wall");
            }
            Vec3 far = chef.add(4.5, 0, 4.5);
            scene.kin().moveTo(far.x, far.y, far.z, 0, 0);
            tickIdleThink(goal);
            helper.assertTrue(scene.kin().getHealth() == 10.0F && scene.power().getStamina() == scene.power().getMaxStamina(),
                    "Pearl Jam served its only guest outside its six-block radius or spent stamina without a meal");
            scene.kin().moveTo(guest.x, guest.y, guest.z, 0, 0);
            scene.mob().setHealth(10.0F);
            try (Observer viewer = observer(helper, "mwp-meal", chef.add(0, 0, 1))) {
                tickIdleThink(goal);
                helper.assertTrue(scene.mob().getHealth() == 10.0F + PearlJamMobTactic.HEAL
                                && scene.kin().getHealth() == 10.0F + PearlJamMobTactic.HEAL,
                        "The cook and its kin were not fed: " + scene.mob().getHealth() + ", " + scene.kin().getHealth());
                helper.assertTrue(scene.cow().getHealth() == 5.0F, "Pearl Jam fed a creature not of its kind");
                helper.assertTrue(manifested(scene.power()) && scene.power().getStamina() < scene.power().getMaxStamina(),
                        "The meal did not spend stamina or keep Pearl Jam visible");
                assertCue(helper, viewer, "minecraft:entity.generic.eat",
                        BuiltInRegistries.PARTICLE_TYPE.getKey(ModParticles.HAMON_AURA_RED.get()).toString());
                tickIdleThink(goal);
                helper.assertTrue(scene.mob().getHealth() == 10.0F + PearlJamMobTactic.HEAL,
                        "Pearl Jam fed again within its 15 seconds");
            }
        });
        helper.succeed();
    }

    private static void tickIdleThink(StandPowerMobGoal goal) {
        for (int tick = 0; tick < 20; tick++) {
            goal.tick();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_adapters")
    public static void inCombatPearlJamCooksEveryThirdThink(GameTestHelper helper) {
        scene(helper, scene -> {
            PearlJamMobTactic cook = new PearlJamMobTactic();
            scene.mob().setHealth(10.0F);
            cook.think(scene.fight());
            cook.think(scene.fight());
            helper.assertTrue(scene.mob().getHealth() == 10.0F, "In combat Pearl Jam cooked before its third think");
            helper.assertFalse(cook.think(scene.fight()), "Pearl Jam claimed a think");
            helper.assertTrue(scene.mob().getHealth() == 10.0F + PearlJamMobTactic.HEAL,
                    "In combat Pearl Jam did not cook at its third think");
        });
        helper.succeed();
    }
}
