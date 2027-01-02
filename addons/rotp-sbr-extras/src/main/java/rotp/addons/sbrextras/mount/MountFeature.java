package rotp.addons.sbrextras.mount;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.core.api.creature.HandAnswers;

public final class MountFeature {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ExtrasAddon.MOD_ID);
    static final DeferredHolder<AttachmentType<?>, AttachmentType<MountInventory>> WARDROBE =
            ATTACHMENTS.register("mount_wardrobe", () -> AttachmentType.serializable(
                    holder -> new MountInventory((Mob) holder)).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<MountSync.View>> VIEW =
            ATTACHMENTS.register("mount_view", () -> AttachmentType.builder(MountSync.View::empty).build());

    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, ExtrasAddon.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<PigMenu>> PIG_MENU =
            MENUS.register("pig_wardrobe", () -> IMenuTypeExtension.create(PigMenu::fromNetwork));

    private MountFeature() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(MountSync::register);
        NeoForge.EVENT_BUS.addListener(MountSync::startTracking);
        NeoForge.EVENT_BUS.addListener(MountInventory::settle);
        NeoForge.EVENT_BUS.addListener(MountInventory::converted);
        NeoForge.EVENT_BUS.addListener(PigMenu::interact);
        HandAnswers.register(ExtrasAddon.id("pig_menu"), PigMenu::opens);
    }
}
