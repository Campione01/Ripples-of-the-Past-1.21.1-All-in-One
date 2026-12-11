package rotp.addons.tempdisc;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TempDiscAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TempDiscGameTests {
    private static final ThreadLocal<UUID> VETOED_OWNER = new ThreadLocal<>();

    static {
        StandPowerTransitions.registerVeto(JojoMod.resLoc("tempdisc_gametest_restore_veto"), query ->
                TempDiscEvents.SOURCE.equals(query.context().source())
                        && query.target() != null && query.target().getUUID().equals(VETOED_OWNER.get())
                        && query.current().getStandId().equals(JojoMod.resLoc("the_world")));
    }

    private TempDiscGameTests() {}

    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void rightClickLoanKeepsTheDiscEscrowedUntilAnAllowedRestore(GameTestHelper helper) {
        int duration = TempDiscAddon.DURATION_SECONDS.get();
        int cooldown = TempDiscAddon.COOLDOWN_SECONDS.get();
        var level = helper.getLevel();
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TempDiscRealInput"));
        StandPower power = PowerClass.STAND.attachGet(player);
        StandType initial = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
        StandType borrowed = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
        StandHolders counts = StandHolders.get(level.getServer());
        int originalDiscs = counts.getOnDisc(borrowed.getId());
        boolean marked = false;
        try {
            TempDiscAddon.DURATION_SECONDS.set(1);
            TempDiscAddon.COOLDOWN_SECONDS.set(2);
            StandInstance original = new StandInstance(initial);
            original.removePart(StandPart.LEGS);
            helper.assertTrue(StandPowerTransitions.insert(power, original).applied(), "Could not grant the original Stand");
            power.setResolveLevel(3);
            ItemStack disc = StandDiscItem.withStand(new StandInstance(borrowed));
            StandDiscItem.markPutOut(player, disc);
            marked = true;
            ItemStack exactDisc = disc.copy();
            player.setItemInHand(InteractionHand.MAIN_HAND, disc);
            InteractionResult start = player.gameMode.useItem(player, level, disc, InteractionHand.MAIN_HAND);
            helper.assertTrue(start.consumesAction() && player.getMainHandItem().isEmpty()
                            && power.getPowerType() == borrowed && power.getResolveLevel() == 3
                            && power.temporaryLoanId() != null,
                    "A real right-click did not enter the loan and escrow exactly one disc");
            UUID token = power.temporaryLoanId();
            VETOED_OWNER.set(player.getUUID());
            for (int i = 0; i < 21; i++) {
                player.doTick();
            }
            var pending = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("rotp_tempdisc");
            helper.assertTrue(token.equals(power.temporaryLoanId()) && power.getPowerType() == borrowed
                            && pending.hasUUID("LoanToken") && pending.contains("Disc")
                            && !pending.contains("DiscCooldownTicks")
                            && countExactDisc(player, exactDisc) == 0
                            && counts.getOnDisc(borrowed.getId()) == originalDiscs + 1
                            && original.getStandId().equals(counts.getHeld(player.getUUID())),
                    "An expiry veto lost escrow, changed ownership, started cooldown, or returned a disc");
            VETOED_OWNER.remove();
            player.doTick();
            helper.assertTrue(power.temporaryLoanId() == null && power.getStandInstance().filter(original::equals).isPresent()
                            && power.getResolveLevel() == 3 && countExactDisc(player, exactDisc) == 1
                            && counts.getOnDisc(borrowed.getId()) == originalDiscs + 1,
                    "Allowed expiry did not restore the exact original Stand and return one unchanged disc");
            int returnedSlot = findExactDisc(player, exactDisc);
            ItemStack returned = player.getInventory().getItem(returnedSlot);
            player.getInventory().setItem(returnedSlot, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, returned);
            helper.assertTrue(player.gameMode.useItem(player, level, returned, InteractionHand.MAIN_HAND) == InteractionResult.FAIL,
                    "A second Stand disc was accepted during the donor cooldown");
            player.doTick();
            helper.assertTrue(countExactDisc(player, exactDisc) == 1, "A later tick returned another disc");
        }
        finally {
            VETOED_OWNER.remove();
            TempDiscAddon.DURATION_SECONDS.set(duration);
            TempDiscAddon.COOLDOWN_SECONDS.set(cooldown);
            if (marked) {
                counts.takeFromDisc(borrowed.getId());
            }
            counts.setHeld(player.getUUID(), null);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void repeatedUnmarkedLoansDoNotLeaveTakenCounts(GameTestHelper helper) {
        int duration = TempDiscAddon.DURATION_SECONDS.get();
        int cooldown = TempDiscAddon.COOLDOWN_SECONDS.get();
        var level = helper.getLevel();
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TempDiscUnmarkedRepeat"));
        StandPower power = PowerClass.STAND.attachGet(player);
        StandType initial = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
        StandType borrowed = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
        StandHolders counts = StandHolders.get(level.getServer());
        int originalDiscs = counts.getOnDisc(borrowed.getId());
        try {
            TempDiscAddon.DURATION_SECONDS.set(1);
            TempDiscAddon.COOLDOWN_SECONDS.set(0);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(initial)).applied(),
                    "Could not grant the original Stand");
            ItemStack disc = StandDiscItem.withStand(new StandInstance(borrowed));
            ItemStack exactDisc = disc.copy();
            for (int cycle = 0; cycle < 2; cycle++) {
                player.setItemInHand(InteractionHand.MAIN_HAND, disc);
                helper.assertTrue(player.gameMode.useItem(player, level, disc, InteractionHand.MAIN_HAND).consumesAction()
                                && power.getPowerType() == borrowed && countExactDisc(player, exactDisc) == 0,
                        "An unmarked disc did not enter escrow on actual right-click");
                for (int tick = 0; tick < 19; tick++) {
                    player.doTick();
                }
                helper.assertTrue(power.getPowerType() == borrowed, "The one-second loan ended before 20 ticks");
                player.doTick();
                helper.assertTrue(power.getPowerType() == initial && power.temporaryLoanId() == null
                                && countExactDisc(player, exactDisc) == 1 && counts.getOnDisc(borrowed.getId()) == originalDiscs,
                        "Returning an unmarked disc changed the item or left a taken count");
                int slot = findExactDisc(player, exactDisc);
                disc = player.getInventory().getItem(slot);
                player.getInventory().setItem(slot, ItemStack.EMPTY);
            }
        }
        finally {
            TempDiscAddon.DURATION_SECONDS.set(duration);
            TempDiscAddon.COOLDOWN_SECONDS.set(cooldown);
            while (counts.getOnDisc(borrowed.getId()) > originalDiscs) {
                counts.takeFromDisc(borrowed.getId());
            }
            counts.setHeld(player.getUUID(), null);
            player.discard();
        }
        helper.succeed();
    }

    static int findExactDisc(Player player, ItemStack disc) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (ItemStack.isSameItemSameComponents(player.getInventory().getItem(slot), disc)) {
                return slot;
            }
        }
        throw new IllegalStateException("The returned disc is absent");
    }

    static int countExactDisc(Player player, ItemStack disc) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (ItemStack.isSameItemSameComponents(stack, disc)) {
                count += stack.getCount();
            }
        }
        return count;
    }
}
