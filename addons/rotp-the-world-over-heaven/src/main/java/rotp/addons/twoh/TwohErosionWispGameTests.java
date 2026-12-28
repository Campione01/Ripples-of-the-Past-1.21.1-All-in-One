package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.blackhole.BlackHoleEntity;
import rotp.addons.twoh.fx.ErosionWispFxOptions;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohErosionWispGameTests {
    private TwohErosionWispGameTests() {}

    @GameTest(template = "empty", batch = "twohR36SoulWisp")
    public static void r36SoulWispRequiresCreditedDarkEnergyBossOrPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var packets = new ArrayList<ClientboundLevelParticlesPacket>();
        var viewer = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundLevelParticlesPacket particles
                    && particles.getParticle() instanceof ErosionWispFxOptions) {
                packets.add(particles);
            }
        });
        var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
        var owner = online.player;
        level.players().add(viewer);
        cleanup(helper, () -> {
            level.players().remove(viewer);
            online.close();
        });
        PowerClass.STAND.attachGet(owner).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var melee = owner.damageSources().playerAttack(owner);
        var pos = new BlockPos(2, 1, 2);

        var cow = helper.spawnWithNoFreeWill(EntityType.COW, pos);
        assertKill(helper, packets, cow, owner, melee, false, "ordinary cow");
        cow.discard();

        var linkedCow = helper.spawnWithNoFreeWill(EntityType.COW, pos);
        PowerClass.STAND.attachGet(viewer).setStand(TheWorldOverHeavenAddon.TWOH.get());
        TwohErosion.apply(owner, linkedCow, null);
        helper.assertTrue(TwohErosion.erodedRemainingTicks(linkedCow) > 0, "cow lacks its erosion link");
        assertKill(helper, packets, linkedCow, owner, viewer.damageSources().playerAttack(viewer), false,
                "eroded cow killed by another player's punch");
        helper.assertValueEqual(TwohSoulEnergy.get(viewer), 0L, "ordinary blow stole the eroder's soul credit");
        PowerClass.STAND.attachGet(viewer).setStand(null);
        linkedCow.discard();

        var types = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        var whirlwind = new DamageSource(types.getHolderOrThrow(TwohAttacks.WHIRLWIND_DAMAGE_TYPE), owner);
        var windVictim = helper.spawnWithNoFreeWill(EntityType.COW, pos);
        assertKill(helper, packets, windVictim, owner, whirlwind, false, "standalone Whirlwind");
        windVictim.discard();

        var hole = BlackHoleEntity.create(level, owner, helper.absoluteVec(pos.getCenter()), 0, 8, 2);
        for (String path : List.of("black_hole", "black_hole_burst")) {
            var type = ResourceKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id(path));
            var damage = new DamageSource(types.getHolderOrThrow(type), hole, owner);
            var victim = helper.spawnWithNoFreeWill(EntityType.COW, pos);
            assertKill(helper, packets, victim, owner, damage, true, path);
            victim.discard();
        }

        var boss = helper.spawnWithNoFreeWill(EntityType.ELDER_GUARDIAN, pos);
        assertKill(helper, packets, boss, owner, melee, true, "ordinary hit against a boss");
        boss.discard();
        var otherPlayer = new TwohMockPlayer(helper);
        otherPlayer.setPos(helper.absoluteVec(pos.getCenter()));
        assertKill(helper, packets, otherPlayer, owner, melee, true, "ordinary hit against another player");

        var eroded = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, pos);
        eroded.setHealth(0.1F);
        var corpseId = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_spine");
        boolean hasCorpse = BuiltInRegistries.ITEM.containsKey(corpseId);
        eroded.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        if (hasCorpse) {
            eroded.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(BuiltInRegistries.ITEM.get(corpseId)));
        }
        var erosionDeaths = new ArrayList<DamageSource>();
        Consumer<LivingDeathEvent> transfer = event -> {
            if (event.getEntity() == eroded) {
                erosionDeaths.add(event.getSource());
                eroded.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, transfer);
        cleanup(helper, () -> NeoForge.EVENT_BUS.unregister(transfer));
        long expectedBalance = TwohSoulEnergy.get(owner) + TwohSoulEnergy.killValue(eroded, false);
        int expectedPackets = packets.size() + 1;
        TwohErosion.apply(owner, eroded, null);
        helper.runAfterDelay(TwohConfig.erosionSettings().erosionIntervalTicks() + 1, () -> {
            helper.assertTrue(eroded.isDeadOrDying(), "the erosion pulse did not kill its victim");
            helper.assertValueEqual(erosionDeaths.size(), 1, "erosion death count");
            var source = erosionDeaths.getFirst();
            helper.assertTrue(source.is(TwohErosion.EROSION_DAMAGE), "erosion did not deal the final damage");
            helper.assertValueEqual(TwohSoulEnergy.get(owner), expectedBalance, "erosion soul award");
            helper.assertValueEqual(packets.size(), expectedPackets, "erosion wisp packet count");
            assertWisp(helper, packets.getLast(), owner, hasCorpse);
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(eroded, source));
            helper.assertValueEqual(TwohSoulEnergy.get(owner), expectedBalance, "replayed erosion soul award");
            helper.assertValueEqual(packets.size(), expectedPackets, "replayed erosion wisp");
            helper.succeed();
        });
    }

    private static void assertKill(GameTestHelper helper, List<ClientboundLevelParticlesPacket> packets,
            LivingEntity victim, Player owner, DamageSource source, boolean wisp, String scenario) {
        long balance = TwohSoulEnergy.get(owner);
        long income = TwohSoulEnergy.killValue(victim, false);
        int packetCount = packets.size();
        helper.assertTrue(income > 0, scenario + " fixture must pay souls");
        // A fresh server player shrugs off every hit for three seconds, so his death is reported directly.
        if (victim instanceof ServerPlayer) {
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(victim, source));
        } else {
            helper.assertTrue(victim.hurt(source, 1_000) && victim.isDeadOrDying(), scenario + " did not die");
        }
        helper.assertValueEqual(TwohSoulEnergy.get(owner), balance + income, scenario + " soul award");
        helper.assertValueEqual(packets.size(), packetCount + (wisp ? 1 : 0), scenario + " wisp packet count");
        if (wisp) {
            assertWisp(helper, packets.getLast(), owner, false);
        }
    }

    private static void assertWisp(GameTestHelper helper, ClientboundLevelParticlesPacket packet, Player owner,
            boolean corpse) {
        var options = (ErosionWispFxOptions) packet.getParticle();
        helper.assertValueEqual(options.eroderId(), owner.getId(), "wisp recipient");
        helper.assertValueEqual(options.corpse(), corpse, "wisp corpse presence before transfer");
        helper.assertTrue(packet.isOverrideLimiter() && packet.getCount() == 1 && packet.getMaxSpeed() == 0,
                "wisp particle transport");
    }

    private static void cleanup(GameTestHelper helper, Runnable action) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { action.run(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { action.run(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }
}
