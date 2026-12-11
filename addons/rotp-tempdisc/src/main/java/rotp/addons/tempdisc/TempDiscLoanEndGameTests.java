package rotp.addons.tempdisc;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** How a loan ends when something else touches the borrowed Stand: a form change, a death, a Stand command. */
@GameTestHolder(TempDiscAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TempDiscLoanEndGameTests {
    private TempDiscLoanEndGameTests() {}

    // Echoes' selector and ACT0's hatching change the borrowed Stand with a plain setStand, then carry the level over
    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void aFormChangeDuringALoanStillEndsInTheOriginalAndOneDisc(GameTestHelper helper) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TempDiscFormChange"));
        try (Loan loan = new Loan(helper, player, 1, 0)) {
            loan.begin();
            StandType form = loan.type("crazy_diamond");
            loan.power.setStand(form);
            loan.power.setResolveLevel(2);
            helper.assertTrue(loan.power.getPowerType() == form && StandPowerTransitions.isTemporaryLoanActive(loan.power, loan.token),
                    "A form change of the borrowed Stand ended the loan");
            loan.tick(20);
            loan.assertOriginalBackWithOneDisc("after a form change of the borrowed Stand");
            helper.assertTrue(loan.useReturnedDisc().consumesAction() && loan.power.getPowerType() == loan.borrowed,
                    "The returned disc was refused after a loan whose Stand changed form");
            loan.tick(20);
            loan.assertOriginalBackWithOneDisc("after the next loan");
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }

    // A real death and respawn: keepStandOnDeath off loses the borrowed Stand, on keeps it; dropStandDisc stays on
    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void aDeathOnALoanEndsInTheOriginalAndOneDiscWithOrWithoutKeepingTheStand(GameTestHelper helper) {
        ModConfigSpec.BooleanValue keep = deathConfig("keepStandOnDeath");
        ModConfigSpec.BooleanValue drop = deathConfig("dropStandDisc");
        boolean previousKeep = keep.get();
        boolean previousDrop = drop.get();
        Vec3 at = helper.absoluteVec(new Vec3(2.5D, 2.0D, 2.5D));
        AABB area = new AABB(at, at).inflate(4.0D);
        try {
            drop.set(true);
            for (boolean keepStand : List.of(false, true)) {
                keep.set(keepStand);
                String when = "keepStandOnDeath " + keepStand;
                ServerPlayer first = mockPlayer(helper, keepStand ? "TDiscDeathKeep" : "TDiscDeathLose");
                Loan loan = null;
                try {
                    loan = new Loan(helper, first, 1, 0);
                    first.moveTo(at.x, at.y, at.z);
                    loan.begin();
                    first.hurt(first.damageSources().genericKill(), Float.MAX_VALUE);
                    helper.assertTrue(!first.isAlive() && discsIn(helper, area) == 0, "A death on a loan dropped a disc (" + when + ")");
                    loan.respawn();
                    helper.assertTrue(StandPowerTransitions.isTemporaryLoanActive(loan.power, loan.token)
                                    && loan.power.hasPower() == keepStand && loan.countDisc() == 0,
                            "The loan did not outlive the death as the setting says (" + when + ")");
                    if (!keepStand) {
                        assertStandArrowRefused(helper, loan);
                    }
                    loan.tick(20);
                    loan.assertOriginalBackWithOneDisc("after a death (" + when + ")");
                    helper.assertTrue(discsIn(helper, area) == 0, "A disc lay on the ground after the loan (" + when + ")");
                }
                finally {
                    ServerPlayer last = loan != null ? loan.player : first;
                    if (loan != null) {
                        loan.close();
                    }
                    last.connection.disconnect(Component.literal("TempDisc death GameTest complete"));
                }
            }
        }
        finally {
            keep.set(previousKeep);
            drop.set(previousDrop);
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    // The core ends the loan for /stand remove and /stand give ... true; the disc is owed at once, with no cooldown
    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void standCommandsDuringALoanGiveTheDiscBackAtOnceWithNoCooldown(GameTestHelper helper) {
        for (boolean remove : List.of(true, false)) {
            FakePlayer player = new FakePlayer(helper.getLevel(),
                    new GameProfile(UUID.randomUUID(), remove ? "TempDiscRemove" : "TempDiscGive"));
            try (Loan loan = new Loan(helper, player, 300, 2)) {
                loan.begin();
                StandType given = loan.type("crazy_diamond");
                String command = remove ? "stand remove @s" : "stand give @s " + given.getId() + " true";
                helper.assertTrue(loan.run(command), "/" + command + " failed during a loan");
                loan.tick(1);
                helper.assertTrue(loan.countDisc() == 1 && !loan.state().contains("DiscCooldownTicks")
                                && loan.power.temporaryLoanId() == null
                                && (remove ? !loan.power.hasPower() : loan.power.getPowerType() == given),
                        "/" + command + " did not give the disc back at once with no cooldown, or left another Stand");
                if (!remove) {
                    helper.assertTrue(loan.useReturnedDisc().consumesAction() && loan.power.getPowerType() == loan.borrowed,
                            "The returned disc was refused right after a loan a command ended");
                }
            }
            finally {
                player.discard();
            }
        }
        helper.succeed();
    }

    // The core's Arrow refuses a user whose own Stand is reserved: no virus, no durability spent
    private static void assertStandArrowRefused(GameTestHelper helper, Loan loan) {
        ItemStack arrow = new ItemStack(ModItems.STAND_ARROW.get());
        int damage = arrow.getDamageValue();
        loan.player.setItemInHand(InteractionHand.MAIN_HAND, arrow);
        InteractionResult shot = loan.player.gameMode.useItem(loan.player, loan.player.serverLevel(), arrow, InteractionHand.MAIN_HAND);
        helper.assertTrue(!shot.consumesAction() && !arrow.isEmpty() && arrow.getDamageValue() == damage
                        && !loan.player.hasEffect(ModStatusEffects.STAND_VIRUS) && !loan.power.hasPower(),
                "A Stand Arrow pierced a user whose own Stand is lent away");
        loan.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static ModConfigSpec.BooleanValue deathConfig(String key) {
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Keep Powers After Death", key));
    }

    private static int discsIn(GameTestHelper helper, AABB area) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, item -> item.getItem().getItem() instanceof StandDiscItem)
                .stream().mapToInt(item -> item.getItem().getCount()).sum();
    }

    // A logged-in player, for the real death and respawn a FakePlayer does not have
    private static ServerPlayer mockPlayer(GameTestHelper helper, String name) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    /** Star Platinum lends itself away for The World's disc through the real right-click; its user is ticked by hand. */
    private static final class Loan implements AutoCloseable {
        final GameTestHelper helper;
        final StandHolders counts;
        final StandType borrowed;
        final StandInstance original;
        final ItemStack exactDisc;
        final int discsBefore;
        final int previousDuration;
        final int previousCooldown;
        ServerPlayer player;
        StandPower power;
        UUID token;

        Loan(GameTestHelper helper, ServerPlayer player, int durationSeconds, int cooldownSeconds) {
            this.helper = helper;
            this.player = player;
            previousDuration = TempDiscAddon.DURATION_SECONDS.get();
            previousCooldown = TempDiscAddon.COOLDOWN_SECONDS.get();
            TempDiscAddon.DURATION_SECONDS.set(durationSeconds);
            TempDiscAddon.COOLDOWN_SECONDS.set(cooldownSeconds);
            power = PowerClass.STAND.attachGet(player);
            counts = StandHolders.get(helper.getLevel().getServer());
            borrowed = type("the_world");
            original = new StandInstance(type("star_platinum"));
            helper.assertTrue(StandPowerTransitions.insert(power, original).applied(), "Could not grant the original Stand");
            power.setResolveLevel(2);
            exactDisc = StandDiscItem.withStand(new StandInstance(borrowed));
            discsBefore = counts.getOnDisc(borrowed.getId());
        }

        StandType type(String id) {
            StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(id));
            helper.assertTrue(type != null, "Missing registered Stand " + id);
            return type;
        }

        InteractionResult use(ItemStack disc) {
            player.setItemInHand(InteractionHand.MAIN_HAND, disc);
            return player.gameMode.useItem(player, player.serverLevel(), disc, InteractionHand.MAIN_HAND);
        }

        void begin() {
            helper.assertTrue(use(exactDisc.copy()).consumesAction() && power.getPowerType() == borrowed
                            && power.temporaryLoanId() != null && countDisc() == 0,
                    "A real right-click did not start the loan");
            token = power.temporaryLoanId();
        }

        InteractionResult useReturnedDisc() {
            int slot = TempDiscGameTests.findExactDisc(player, exactDisc);
            ItemStack disc = player.getInventory().getItem(slot);
            player.getInventory().setItem(slot, ItemStack.EMPTY);
            InteractionResult result = use(disc);
            token = power.temporaryLoanId();
            return result;
        }

        void tick(int ticks) {
            for (int i = 0; i < ticks; i++) {
                player.doTick();
            }
        }

        // PlayerList.respawn leaves the connection on the dead player; ServerGamePacketListenerImpl.handleClientCommand moves it
        void respawn() {
            ServerPlayer respawned = player.getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            respawned.connection.player = respawned;
            player = respawned;
            power = PowerClass.STAND.attachGet(respawned);
        }

        int countDisc() {
            return TempDiscGameTests.countExactDisc(player, exactDisc);
        }

        CompoundTag state() {
            return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("rotp_tempdisc");
        }

        boolean run(String command) {
            CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack()
                    .withEntity(player).withLevel(player.serverLevel()).withPermission(4).withSuppressedOutput();
            try {
                helper.getLevel().getServer().getCommands().getDispatcher().execute(JojoMod.MOD_ID + " " + command, source);
                return true;
            }
            catch (CommandSyntaxException refused) {
                return false;
            }
        }

        void assertOriginalBackWithOneDisc(String when) {
            helper.assertTrue(power.getStandInstance().filter(original::equals).isPresent() && power.temporaryLoanId() == null
                            && power.getResolveLevel() == 2 && countDisc() == 1 && counts.getOnDisc(borrowed.getId()) == discsBefore
                            && original.getStandId().equals(counts.getHeld(player.getUUID())),
                    "The original Stand and exactly one unchanged disc did not come back " + when);
        }

        @Override
        public void close() {
            TempDiscAddon.DURATION_SECONDS.set(previousDuration);
            TempDiscAddon.COOLDOWN_SECONDS.set(previousCooldown);
            if (power.temporaryLoanId() != null) {
                StandPowerTransitions.abortTemporaryLoan(power);
            }
            while (counts.getOnDisc(borrowed.getId()) > discsBefore) {
                counts.takeFromDisc(borrowed.getId());
            }
            counts.setHeld(player.getUUID(), null);
        }
    }
}
