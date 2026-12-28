package rotp.addons.whitesnake.disc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.memory.MemoryDiscService;
import rotp.addons.whitesnake.standdisc.StandDiscService;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DiscNameGameTests {
    private static final String COW_KEY = EntityType.COW.getDescriptionId();

    private DiscNameGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 40)
    public static void memoryDiscKeepsTargetNameComponent(GameTestHelper helper) {
        Cow target = helper.spawn(EntityType.COW, 0, 2, 0);
        Cow other = helper.spawn(EntityType.COW, 0, 3, 0);
        FakePlayer recipient = recipient(helper);
        try {
            helper.assertTrue(MemoryDiscService.extractTo(target, recipient).applied(),
                    "Fixture: memory extraction did not succeed");
            ItemStack original = recipient.getInventory().removeItem(0, 1);
            ItemStack synced = saveAndSync(helper, original);
            MemoryDiscData data = MemoryDiscItem.getData(synced).orElseThrow();
            helper.assertTrue(data.targetId().equals(target.getUUID())
                            && data.matchesPayload(((MemoryDiscItem) original.getItem())
                                    .copyMemoryPayload(original).orElseThrow()),
                    "Memory disc round trip changed its UUIDs");
            Component name = memoryTooltipName(helper, synced);
            helper.assertTrue(name.getContents() instanceof TranslatableContents translated
                            && COW_KEY.equals(translated.getKey()),
                    "Memory disc tooltip lost the target entity translation key after save and sync");

            helper.assertTrue(MemoryDiscService.restore(synced, other).status()
                            == MemoryDiscService.Status.TARGET_MISMATCH,
                    "A second cow with the same displayed name could restore this memory");
            ItemStack legacy = withLegacyName(helper, original,
                    "rotp_whitesnake:memory_owner", "target_name");
            helper.assertTrue(memoryTooltipName(helper, legacy)
                            .equals(Component.literal(COW_KEY).withStyle(ChatFormatting.GOLD)),
                    "Legacy memory disc changed a saved string into a translation");
            helper.assertTrue(MemoryDiscService.restore(legacy, target).applied(),
                    "Legacy memory disc no longer restores the correct target");

            Component named = Component.literal(COW_KEY).withStyle(ChatFormatting.BOLD);
            target.setCustomName(named);
            Component custom = memoryTooltipName(helper,
                    saveAndSync(helper, MemoryDiscItem.withMemoryOf(target, UUID.randomUUID())));
            helper.assertTrue(custom.getContents().equals(named.getContents())
                            && custom.getStyle().isBold(),
                    "Memory disc did not preserve a styled literal name");
            helper.succeed();
        } finally {
            other.discard();
            target.discard();
        }
    }

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 40)
    public static void standDiscKeepsOwnerNameComponent(GameTestHelper helper) {
        Cow owner = helper.spawn(EntityType.COW, 0, 2, 0);
        Cow other = helper.spawn(EntityType.COW, 0, 3, 0);
        FakePlayer recipient = recipient(helper);
        try {
            PowerClass.STAND.attachGet(owner).setStand(WhitesnakeAddon.WHITESNAKE.get());
            helper.assertTrue(StandDiscService.extractTo(owner, recipient).applied(),
                    "Fixture: Stand extraction did not succeed");
            ItemStack original = recipient.getInventory().removeItem(0, 1);
            helper.assertTrue(StandDiscAuthorityData.get(original).isEmpty(),
                    "A Stand disc is bound to its owner again");
            // as versions before R775 wrote it
            StandDiscAuthorityData issued = new StandDiscAuthorityData(owner.getUUID(), UUID.randomUUID(),
                    WhitesnakeAddon.WHITESNAKE.get().getId(), owner.getName());
            original.set(WhitesnakeAddon.STAND_DISC_AUTHORITY.get(), issued);
            ItemStack synced = saveAndSync(helper, original);
            StandDiscAuthorityData data = StandDiscAuthorityData.get(synced).orElseThrow();
            helper.assertTrue(data.ownerId().equals(owner.getUUID())
                            && data.extractionId().equals(issued.extractionId())
                            && data.standId().equals(WhitesnakeAddon.WHITESNAKE.get().getId()),
                    "Stand disc round trip changed its authority fields");
            Object name = data.ownerName();
            helper.assertTrue(name instanceof Component component
                            && component.getContents() instanceof TranslatableContents translated
                            && COW_KEY.equals(translated.getKey()),
                    "Stand disc authority lost the owner entity translation key after save and sync");

            ItemStack legacy = withLegacyName(helper, original,
                    "rotp_whitesnake:stand_disc_authority", "owner_name");
            helper.assertTrue(Component.literal(COW_KEY)
                            .equals(StandDiscAuthorityData.get(legacy).orElseThrow().ownerName()),
                    "Legacy Stand disc changed a saved string into a translation");
            PowerClass.STAND.attachPower(other);
            helper.assertTrue(StandDiscItem.giveStandFromDisc(other, legacy)
                            && PowerClass.STAND.get(other).getPowerType() == WhitesnakeAddon.WHITESNAKE.get(),
                    "Legacy Stand disc no longer gives its Stand to somebody else");
            helper.succeed();
        } finally {
            other.discard();
            owner.discard();
        }
    }

    private static FakePlayer recipient(GameTestHelper helper) {
        return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ws-disc-name"));
    }

    private static Component memoryTooltipName(GameTestHelper helper, ItemStack disc) {
        List<Component> tooltip = new ArrayList<>();
        disc.getItem().appendHoverText(disc, Item.TooltipContext.EMPTY, tooltip, TooltipFlag.NORMAL);
        helper.assertTrue(tooltip.size() == 1
                        && tooltip.getFirst().getContents() instanceof TranslatableContents translated
                        && "rotp_whitesnake.memory_disc.current_player".equals(translated.getKey())
                        && translated.getArgs().length == 1
                        && translated.getArgs()[0] instanceof Component,
                "Memory disc lost its tooltip or name argument");
        return (Component) ((TranslatableContents) tooltip.getFirst().getContents()).getArgs()[0];
    }

    private static ItemStack saveAndSync(GameTestHelper helper, ItemStack disc) {
        var registries = helper.getLevel().registryAccess();
        helper.assertTrue(!disc.isEmpty(), "Fixture: extraction did not issue an item");
        ItemStack loaded = ItemStack.parse(registries, disc.save(registries)).orElseThrow();
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            ItemStack.STREAM_CODEC.encode(buffer, loaded);
            ItemStack synced = ItemStack.STREAM_CODEC.decode(buffer);
            helper.assertTrue(!buffer.isReadable() && synced.is(disc.getItem()),
                    "Disc item round trip left unread bytes or changed the item type");
            return synced;
        } finally {
            buffer.release();
        }
    }

    private static ItemStack withLegacyName(GameTestHelper helper, ItemStack disc, String componentId, String field) {
        var registries = helper.getLevel().registryAccess();
        CompoundTag saved = (CompoundTag) disc.save(registries);
        saved.getCompound("components").getCompound(componentId).putString(field, COW_KEY);
        return ItemStack.parse(registries, saved).orElseThrow();
    }
}
