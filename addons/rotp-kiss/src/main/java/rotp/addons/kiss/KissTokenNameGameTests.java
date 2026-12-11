package rotp.addons.kiss;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kiss.service.KissTokenService;

@GameTestHolder(KissAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KissTokenNameGameTests {
    private KissTokenNameGameTests() {}

    @GameTest(template = "empty", templateNamespace = KissAddon.MOD_ID, timeoutTicks = 20)
    public static void copiedHeadKeepsTargetNameComponent(GameTestHelper helper) {
        FakePlayer owner = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "KissHeadName"));
        Zombie target = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(target != null, "Could not create the copied target");
        try {
            Component defaultName = headNameArgument(helper, owner, target);
            helper.assertTrue(defaultName.getContents() instanceof TranslatableContents translation
                            && translation.getKey().equals(EntityType.ZOMBIE.getDescriptionId()),
                    "Copied head lost the default entity translation key");

            Component named = Component.literal(EntityType.ZOMBIE.getDescriptionId())
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
            target.setCustomName(named);
            helper.assertTrue(headNameArgument(helper, owner, target).equals(named),
                    "Copied head changed the target's styled literal name");
            helper.succeed();
        }
        finally {
            target.discard();
        }
    }

    private static Component headNameArgument(GameTestHelper helper, FakePlayer owner, Zombie target) {
        KissTokenService.grantEntityToken(owner, target);
        ItemStack head = owner.getInventory().removeItem(0, 1);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            ItemStack.STREAM_CODEC.encode(buffer, head);
            ItemStack received = ItemStack.STREAM_CODEC.decode(buffer);
            helper.assertTrue(!buffer.isReadable() && received.is(Items.ZOMBIE_HEAD)
                            && received.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                                    .copyTag().getUUID(KissTokenService.ENTITY).equals(target.getUUID()),
                    "The copied head did not preserve its item and target identity");
            Component name = received.getHoverName();
            helper.assertTrue(name.getContents() instanceof TranslatableContents translation
                            && translation.getKey().equals(KissTokenService.MOB_HEAD_NAME)
                            && translation.getArgs().length == 1,
                    "The copied head lost its name translation or argument");
            Object argument = ((TranslatableContents) name.getContents()).getArgs()[0];
            helper.assertTrue(argument instanceof Component,
                    "Copied head flattened its target name before client translation");
            return (Component) argument;
        }
        finally {
            buffer.release();
        }
    }
}
