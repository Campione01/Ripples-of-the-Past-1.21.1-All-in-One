package rotp.addons.d4c;

import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CPassiveAwakeningGameTests {
    private D4CPassiveAwakeningGameTests() {}

    @GameTest(template = "empty", batch = "d4c_once_palm")
    public static void anotherPalmCannotRerollButAPartCan(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "PalmOnce", new Vec3(1.5, 2, 1.5));
        double palm = D4CConfig.palmAwakenChance();
        double part = D4CConfig.partAwakenChance();
        try {
            D4CConfig.PALM_AWAKEN_CHANCE.set(0.0D);
            enter(player, player.blockPosition());
            var next = reloadAndRespawn(player);
            D4CConfig.PALM_AWAKEN_CHANCE.set(1.0D);
            enter(next, player.blockPosition().above(50));
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(next), "A different Palm rolled again");
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
            receive(next, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
            helper.assertTrue(D4CCorpseAwakenings.hasStand(next), "A Palm spent the first part roll");
        }
        finally {
            D4CConfig.PALM_AWAKEN_CHANCE.set(palm);
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(part);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_once_part")
    public static void differentPartCannotRerollButTheWholeCorpseStillAwakensOnce(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "PartOnce", new Vec3(1.5, 2, 1.5));
        double chance = D4CConfig.partAwakenChance();
        try {
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
            receive(player, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
            var next = reloadAndRespawn(player);
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
            receive(next, new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_LEG.get()));
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(next), "A different part rolled again");
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
            // some in the body, the others in the bag, the last one missing at first
            var parts = D4CSaintCorpse.parts();
            Set<ResourceLocation> body = Set.of(D4CSaintCorpse.id(parts.get(0)), D4CSaintCorpse.id(parts.get(1)));
            List<ItemStack> bag = parts.stream().skip(2).map(ItemStack::new).toList();
            D4CSaintCorpseAwakeningService.onReceived(next, bag.subList(1, bag.size()), body);
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(next), "The corpse awakened a Stand without " + bag.getFirst());
            D4CSaintCorpseAwakeningService.onReceived(next, bag, body);
            helper.assertTrue(D4CCorpseAwakenings.hasStand(next), "The first whole corpse lost its guaranteed grant");
            helper.assertTrue(StandPowerTransitions.clear(PowerClass.STAND.get(next), new StandPowerTransitions.TransitionContext(
                    D4CAddon.id("gametest_once"), next)).applied() && !D4CCorpseAwakenings.hasStand(next),
                    "Fixture: the Stand did not go");
            D4CSaintCorpseAwakeningService.onReceived(next, bag, body);
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(next), "The whole corpse awakened a Stand twice");
        }
        finally {
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_once_legacy")
    public static void oldPalmAndPartRecordsSpendTheirSources(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "OldRolls", new Vec3(1.5, 2, 1.5));
        double palm = D4CConfig.palmAwakenChance();
        double part = D4CConfig.partAwakenChance();
        try {
            D4CConfig.PALM_AWAKEN_CHANCE.set(1.0D);
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
            var entered = new ListTag();
            entered.add(StringTag.valueOf("minecraft:overworld@123"));
            var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            persisted.put(D4CDevilPalms.ENTERED, entered);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
            var parts = new ListTag();
            parts.add(StringTag.valueOf(D4CAddon.SAINT_CORPSE_HEAD.getId().toString()));
            player.getPersistentData().put(D4CSaintCorpseAwakeningService.PICKUP_RECORD, parts);
            enter(player, player.blockPosition().above(100));
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(player), "Ignored old Palm history");
            receive(player, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
            helper.assertTrue(!D4CCorpseAwakenings.hasStand(player), "Ignored old root part history");
        }
        finally {
            D4CConfig.PALM_AWAKEN_CHANCE.set(palm);
            D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(part);
            player.discard();
        }
        helper.succeed();
    }

    private static void enter(ServerPlayer player, BlockPos pos) {
        player.setPos(pos.getCenter());
        D4CCorpseRegistry.get(player.server).recordFinderPalm(player.serverLevel(), pos);
        D4CDevilPalms.checkEntry(player);
    }

    private static void receive(ServerPlayer player, ItemStack stack) {
        D4CSaintCorpseAwakeningService.onReceived(player, List.of(stack), Set.of());
    }

    private static ServerPlayer reloadAndRespawn(ServerPlayer player) {
        var saved = player.saveWithoutId(new CompoundTag());
        player.getPersistentData().remove(Player.PERSISTED_NBT_TAG);
        player.load(saved);
        var next = new ServerPlayer(player.server, player.serverLevel(), player.getGameProfile(),
                ClientInformation.createDefault());
        next.connection = player.connection;
        next.restoreFrom(player, false);
        next.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        return next;
    }
}
