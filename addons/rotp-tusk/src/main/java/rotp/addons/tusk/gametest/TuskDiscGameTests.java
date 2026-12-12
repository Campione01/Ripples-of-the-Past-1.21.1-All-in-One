package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;

@GameTestHolder("rotp_t_evolution")
@PrefixGameTestTemplate(false)
public final class TuskDiscGameTests {
    private TuskDiscGameTests() {}

    @GameTest(template = "empty", batch = "tusk_discs")
    public static void discExplainsRefusalAndInsertsWhenAllowed(GameTestHelper helper) {
        boolean spin = ModList.get().isLoaded("rotp_spin");
        String hosts = System.getProperty("tusk.evolutionTestHosts");
        helper.assertTrue(hosts == null || spin == hosts.contains("spin"), "Wrong Spin host for the disc test");
        checkDisc(helper, TuskAddon.TUSK.get());
        if (spin) {
            StandType breaker = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.parse("rotp_spin:ball_breaker"));
            helper.assertTrue(breaker != null, "Spin did not register Ball Breaker");
            checkDisc(helper, breaker);
        }
        helper.succeed();
    }

    private static void checkDisc(GameTestHelper helper, StandType type) {
        ModConfigSpec.ConfigValue<List<? extends String>> bans =
                JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "bannedStands"));
        List<? extends String> previous = bans.get();
        var player = new DiscPlayer(helper);
        var power = PowerClass.STAND.attachGet(player);
        try {
            player.getAbilities().instabuild = false;
            ItemStack disc = StandDiscItem.withStand(new StandInstance(type));
            bans.set(List.of(type.getId().toString()));
            player.assertRefused(helper, disc, "jojo.disc.banned");
            helper.assertTrue(!power.hasPower(), "A refused disc granted " + type.getId());

            bans.set(List.of());
            InteractionResult result = disc.use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getResult();
            helper.assertTrue(result.consumesAction() && disc.isEmpty() && power.getPowerType() == type,
                    "The same disc did not grant " + type.getId() + " after lifting the ban: " + result);

            player.assertRefused(helper, new ItemStack(ModItems.STAND_DISC.get()), "jojo.disc.empty");
            var context = new StandPowerTransitions.TransitionContext(TuskAddon.id("disc_test"), player);
            var loan = StandPowerTransitions.beginTemporaryLoan(power,
                    new StandInstance(ModStands.THE_WORLD.get()), context);
            helper.assertTrue(loan.applied(), "Could not borrow The World: " + loan.status());
            player.assertRefused(helper, StandDiscItem.withStand(new StandInstance(type)), "jojo.disc.loan");
            helper.assertTrue(power.getPowerType() == ModStands.THE_WORLD.get()
                            && StandPowerTransitions.isTemporaryLoanActive(power, loan.token()),
                    "A refused swap changed the borrowed Stand");
        } finally {
            bans.set(previous);
            StandPowerTransitions.abortTemporaryLoan(power);
            power.setStand(null);
            player.discard();
        }
    }

    private static final class DiscPlayer extends FakePlayer {
        private final List<String> messages = new ArrayList<>();

        DiscPlayer(GameTestHelper helper) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TuskDisc"));
        }

        @Override
        public void displayClientMessage(Component message, boolean actionBar) {
            messages.add(actionBar && message.getContents() instanceof TranslatableContents contents
                    ? contents.getKey() : "Unexpected message: " + message.getString());
        }

        void assertRefused(GameTestHelper helper, ItemStack disc, String reason) {
            setItemInHand(InteractionHand.MAIN_HAND, disc);
            ItemStack before = disc.copy();
            messages.clear();
            InteractionResult result = disc.use(helper.getLevel(), this, InteractionHand.MAIN_HAND).getResult();
            helper.assertTrue(result == InteractionResult.FAIL && ItemStack.matches(before, getMainHandItem())
                            && messages.equals(List.of(reason)),
                    "Expected intact disc and one action bar line " + reason + ", got " + result + " and " + messages);
        }
    }
}
