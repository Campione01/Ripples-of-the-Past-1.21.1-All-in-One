package rotp.addons.bdth;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import rotp.addons.bdth.compat.mwp.BdthMwpCompat;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.bdth.ability.CloseCrackAbility;
import rotp.addons.bdth.ability.EnterRoomAbility;
import rotp.addons.bdth.ability.GrabAbility;
import rotp.addons.bdth.ability.InviteAbility;
import rotp.addons.bdth.ability.OpenCrackAbility;
import rotp.addons.bdth.ability.PocketAbility;
import rotp.addons.bdth.ability.ReleaseAbility;
import rotp.addons.bdth.block.GhostRoomBlock;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.entity.GhostBulletEntity;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.addons.bdth.item.GhostBookItem;
import rotp.addons.bdth.item.GhostComputerItem;
import rotp.addons.bdth.item.GhostFoodItem;
import rotp.addons.bdth.item.GhostFurnitureItem;
import rotp.addons.bdth.item.GhostItem;
import rotp.addons.bdth.item.GhostPistolItem;
import rotp.addons.bdth.menu.GhostPocketMenu;
import rotp.addons.bdth.network.BdthPayloads;
import rotp.core.api.RotpAddonApi;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(BdthAddon.MOD_ID)
public final class BdthAddon {
    public static final String MOD_ID = "burningdownthehouse";

    public static final String OPEN_CRACK = "bdth_open_crack";
    public static final String CLOSE_CRACK = "bdth_close_crack";
    public static final String ENTER_ROOM = "bdth_enter_room";
    public static final String INVITE = "bdth_invite";
    public static final String POCKET = "bdth_pocket";
    public static final String GRAB = "bdth_grab";
    public static final String RELEASE = "bdth_release";
    public static final List<String> ABILITIES = List.of(OPEN_CRACK, CLOSE_CRACK, ENTER_ROOM, INVITE, POCKET, GRAB, RELEASE);

    public static final ResourceKey<Level> GHOST_ROOM = ResourceKey.create(Registries.DIMENSION, id("ghost_room"));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITY_TYPES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<StandType> STANDS = DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);

    public static final DeferredBlock<GhostRoomBlock> GHOST_WALL = BLOCKS.register("ghost_wall", GhostRoomBlock::new);
    public static final DeferredBlock<GhostRoomBlock> GHOST_FLOOR_A = BLOCKS.register("ghost_floor_a", GhostRoomBlock::new);
    public static final DeferredBlock<GhostRoomBlock> GHOST_FLOOR_B = BLOCKS.register("ghost_floor_b", GhostRoomBlock::new);

    private static final Map<GhostObjectType, DeferredItem<GhostItem>> GHOST_ITEMS = new EnumMap<>(GhostObjectType.class);
    static {
        for (GhostObjectType type : GhostObjectType.values()) {
            GHOST_ITEMS.put(type, ITEMS.register(type.getItemId(), () -> createGhostItem(type, new Item.Properties())));
        }
    }
    public static final DeferredItem<BlockItem> GHOST_WALL_ITEM = ITEMS.registerSimpleBlockItem(GHOST_WALL);
    public static final DeferredItem<BlockItem> GHOST_FLOOR_A_ITEM = ITEMS.registerSimpleBlockItem(GHOST_FLOOR_A);
    public static final DeferredItem<BlockItem> GHOST_FLOOR_B_ITEM = ITEMS.registerSimpleBlockItem(GHOST_FLOOR_B);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register(MOD_ID, () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup." + MOD_ID))
            .icon(() -> new ItemStack(ghostItem(GhostObjectType.PIANO)))
            .displayItems((params, output) -> {
                for (GhostObjectType type : GhostObjectType.values()) {
                    output.accept(ghostItem(type));
                }
                output.accept(GHOST_WALL_ITEM.get());
                output.accept(GHOST_FLOOR_A_ITEM.get());
                output.accept(GHOST_FLOOR_B_ITEM.get());
            })
            .build());

    public static final DeferredHolder<EntityType<?>, EntityType<GhostObjectEntity>> GHOST_OBJECT =
            ENTITIES.register("ghost_object", key -> EntityType.Builder.<GhostObjectEntity>of(GhostObjectEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F).fireImmune().noSummon().clientTrackingRange(10).updateInterval(20).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<GhostCrackEntity>> GHOST_CRACK =
            ENTITIES.register("ghost_crack", key -> EntityType.Builder.<GhostCrackEntity>of(GhostCrackEntity::new, MobCategory.MISC)
                    .sized(0.8F, 2.0F).fireImmune().noSummon().clientTrackingRange(10).updateInterval(20).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<GhostBulletEntity>> GHOST_BULLET =
            ENTITIES.register("ghost_bullet", key -> EntityType.Builder.<GhostBulletEntity>of(GhostBulletEntity::new, MobCategory.MISC)
                    .sized(0.2F, 0.2F).noSummon().clientTrackingRange(8).updateInterval(5).build(key.toString()));

    public static final DeferredHolder<MenuType<?>, MenuType<ChestMenu>> POCKET_MENU =
            MENUS.register("pocket", () -> new MenuType<>(GhostPocketMenu::client, FeatureFlags.VANILLA_SET));

    public static final Supplier<AttachmentType<GhostUserData>> USER_DATA = ATTACHMENTS.register("ghost_user",
            () -> AttachmentType.builder(GhostUserData::new).serialize(GhostUserData.SERIALIZER).copyOnDeath().build());

    public static final DeferredHolder<AbilityType<?>, AbilityType<OpenCrackAbility>> OPEN_CRACK_TYPE =
            ability(OPEN_CRACK, OpenCrackAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<CloseCrackAbility>> CLOSE_CRACK_TYPE =
            ability(CLOSE_CRACK, CloseCrackAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<EnterRoomAbility>> ENTER_ROOM_TYPE =
            ability(ENTER_ROOM, EnterRoomAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<InviteAbility>> INVITE_TYPE =
            ability(INVITE, InviteAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<PocketAbility>> POCKET_TYPE =
            ability(POCKET, PocketAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<GrabAbility>> GRAB_TYPE =
            ability(GRAB, GrabAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<ReleaseAbility>> RELEASE_TYPE =
            ability(RELEASE, ReleaseAbility::new);

    public static final DeferredHolder<StandType, NoSummonStandType> BURNING_DOWN_THE_HOUSE =
            STANDS.register("burning_down_the_house", BdthAddon::createStand);

    public BdthAddon(IEventBus bus) {
        if (!RotpAddonApi.supportsAbi(1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1)) {
            throw new IllegalStateException("Burning Down the House requires ROTP addon ABI 1 and namespaced ability resources.");
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
        ATTACHMENTS.register(bus);
        ABILITY_TYPES.register(bus);
        STANDS.register(bus);
        bus.addListener(BdthPayloads::register);
        if (ModList.get().isLoaded("rotp_mwp")) {
            BdthMwpCompat.register();
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static GhostItem ghostItem(GhostObjectType type) {
        return GHOST_ITEMS.get(type).get();
    }

    private static GhostItem createGhostItem(GhostObjectType type, Item.Properties properties) {
        return switch (type) {
            case CHOCOLATE -> new GhostFoodItem(type, false, properties);
            case JUICE -> new GhostFoodItem(type, true, properties);
            case BOOK -> new GhostBookItem(type, properties);
            case COMPUTER -> new GhostComputerItem(type, properties);
            case PISTOL -> new GhostPistolItem(type, properties);
            default -> new GhostFurnitureItem(type, properties);
        };
    }

    private static <A extends Ability> DeferredHolder<AbilityType<?>, AbilityType<A>> ability(
            String name, BiFunction<AbilityType<A>, AbilityId, A> factory) {
        return ABILITY_TYPES.register(name, key -> new AbilityType<>(key, factory));
    }

    private static NoSummonStandType createStand(ResourceLocation id) {
        MovesetBuilder moveset = new MovesetBuilder()
                .addAbility(OPEN_CRACK, OPEN_CRACK_TYPE)
                .addAbility(CLOSE_CRACK, CLOSE_CRACK_TYPE)
                .addAbility(ENTER_ROOM, ENTER_ROOM_TYPE)
                .addAbility(INVITE, INVITE_TYPE)
                .addAbility(POCKET, POCKET_TYPE)
                .addAbility(GRAB, GRAB_TYPE)
                .addAbility(RELEASE, RELEASE_TYPE);
        // 1.16 left hotbar (Open Crack, Shift: Close Crack) and right hotbar (Pocket, Invite) in donor order. Enter Room
        // and Grab/Release had no default slot in the donor; they stay registered and bindable, not bound.
        moveset.makeControlScheme("hotbar")
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar(OPEN_CRACK, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(CLOSE_CRACK, OPEN_CRACK, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addToHotbar(POCKET, 0, InputMethod.CLICK)
                .addToHotbar(INVITE, 0, InputMethod.CLICK)
                .finalizeControlScheme();
        moveset.makeControlScheme("keybinds")
                .finalizeControlScheme();
        for (String ability : ABILITIES) {
            moveset.addSkill(StandUnlockableSkill.startingAbility(ability));
        }
        return new NoSummonStandType(new StandStats.Builder()
                .power(0)
                .speed(0)
                .range(0, 0)
                .durability(0)
                .precision(0)
                .build(), moveset, id);
    }
}
