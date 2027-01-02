package rotp.addons.wired;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;
import static rotp.core.powersystem.ability.controls.InputMethod.CLICK;
import static rotp.core.powersystem.ability.controls.InputMethod.HOLD;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(WiredAddon.MOD_ID)
public final class WiredAddon {
    public static final String MOD_ID = "rotp_wired";
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> DATA =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);
    public static final DeferredHolder<Block, WiredPlatterBlock> PLATTER = BLOCKS.register("water_platter",
            () -> new WiredPlatterBlock(BlockBehaviour.Properties.of().strength(0.4F).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> PLATTER_ITEM = ITEMS.register("water_platter",
            () -> new BlockItem(PLATTER.get(), new Item.Properties()));
    static final DeferredHolder<RecipeSerializer<?>, WiredPlatterRecipe.Serializer> PLATTER_RECIPE =
            RECIPES.register("water_platter", WiredPlatterRecipe.Serializer::new);

    public static final DeferredHolder<EntityType<?>, EntityType<WiredHook>> HOOK = hook("wired_hook");
    public static final DeferredHolder<EntityType<?>, EntityType<WiredHook>> POT_HOOK = hook("wired_pot_hook");
    static final DeferredHolder<AttachmentType<?>, AttachmentType<WiredData>> PORTAL =
            DATA.register("wired_portal", () -> AttachmentType.builder(WiredData::new).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<ItemStack>> BAIT =
            DATA.register("wired_bait", () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC).build());
    static final DeferredHolder<SoundEvent, SoundEvent> SHOT = sound("wired_shot");
    static final DeferredHolder<SoundEvent, SoundEvent> START = sound("wired_reel_start");
    static final DeferredHolder<SoundEvent, SoundEvent> LOOP = sound("wired_reel_loop");
    static final DeferredHolder<SoundEvent, SoundEvent> SUMMON = sound("wired_summon");
    static final DeferredHolder<SoundEvent, SoundEvent> RECALL = sound("wired_unsummon");

    public static SoundEvent reelLoop() { return LOOP.get(); }

    private static final DeferredHolder<AbilityType<?>, AbilityType<WiredAbility>> CAST = move("wired_hook", 8, 10);
    private static final DeferredHolder<AbilityType<?>, AbilityType<WiredAbility>> REEL = move("wired_reel", 0, 0);
    private static final DeferredHolder<AbilityType<?>, AbilityType<WiredAbility>> WHIP = move("wired_slap", 12, 20);
    private static final DeferredHolder<AbilityType<?>, AbilityType<WiredAbility>> NEXT = move("wired_next_bait", 5, 10);
    private static final DeferredHolder<AbilityType<?>, AbilityType<WiredAbility>> SEND = move("wired_send_away", 25, 60);
    public static final DeferredHolder<StandType, WiredStand> WIRED =
            STANDS.register("wired", key -> new WiredStand(key, moveset()));

    private static final ModConfigSpec.Builder CLIENT = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue MOUTH = CLIENT.define("wiredMouth", false);

    public WiredAddon(IEventBus bus, ModContainer container) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        RECIPES.register(bus);
        ABILITIES.register(bus);
        ENTITIES.register(bus);
        DATA.register(bus);
        SOUNDS.register(bus);
        STANDS.register(bus);
        container.registerConfig(ModConfig.Type.CLIENT, CLIENT.build());
        bus.addListener(WiredPackets::register);
        bus.addListener(WiredView::register);
        bus.addListener(WiredAddon::creativeTab);
        if (ModList.get().isLoaded("rotp_mwp")) WiredMobTactic.register();
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == ModItems.MAIN_TAB.getKey()) event.accept(PLATTER_ITEM.get());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static DeferredHolder<EntityType<?>, EntityType<WiredHook>> hook(String name) {
        return ENTITIES.register(name, key -> EntityType.Builder.<WiredHook>of(WiredHook::new, MobCategory.MISC)
                .noSave().noSummon().sized(0.25F, 0.25F).clientTrackingRange(12).updateInterval(1)
                .build(key.toString()));
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, SoundEvent::createVariableRangeEvent);
    }

    private static DeferredHolder<AbilityType<?>, AbilityType<WiredAbility>> move(String name, int cost, int ticks) {
        return ABILITIES.register(name, key -> new AbilityType<WiredAbility>(key,
                (type, id) -> new WiredAbility(type, id, name, cost, ticks)));
    }

    private static MovesetBuilder moveset() {
        MovesetBuilder moves = new MovesetBuilder()
                .addAbility("wired_hook", CAST).addAbility("wired_hook_right", CAST)
                .addAbility("wired_reel", REEL).addAbility("wired_reel_right", REEL)
                .addAbility("wired_slap", WHIP).addAbility("wired_slap_right", WHIP)
                .addAbility("wired_next_bait", NEXT)
                .addAbility("wired_send_away", SEND);
        // The core maps the template SHIFT token to the player's configurable Variation key.
        moves.makeControlScheme("hotbar")
                .bind("wired_hook", CLICK, InputKey.LMB)
                .bind("wired_reel", HOLD, InputKey.LMB)
                .bind("wired_hook_right", CLICK, InputKey.RMB)
                .bind("wired_reel_right", HOLD, InputKey.RMB)
                .bind("wired_slap", CLICK, InputKey.LMB.withModifier(InputKey.Modifier.SHIFT))
                .bind("wired_slap_right", CLICK, InputKey.RMB.withModifier(InputKey.Modifier.SHIFT))
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar("wired_next_bait", 0, CLICK)
                .addToHotbar("wired_send_away", 0, CLICK)
                .finalizeControlScheme();
        for (String name : new String[]{"wired_hook", "wired_reel", "wired_slap"}) {
            moves.addSkill(StandUnlockableSkill.startingAbility(name).withAbility(name + "_right"));
        }
        moves.addSkill(new StandUnlockableSkill("wired_bait_items").setIsStartingSkill())
                .addSkill(StandUnlockableSkill.startingAbility("wired_send_away"))
                .addSkill(StandUnlockableSkill.unlockableAbility("wired_next_bait", 25)
                        .prerequisiteSkill("wired_bait_items"));
        bait(moves, "holders", 25, "items");
        // StandInitWired tied this branch to the starting water skill, now supplied by the physical platter.
        bait(moves, "mob_drops", 100, "items");
        bait(moves, "eggs", 25, "mob_drops");
        bait(moves, "inventories", 150, "holders");
        bait(moves, "containers", 150, "holders");
        bait(moves, "ender_chests", 25, "containers");
        return moves;
    }

    private static void bait(MovesetBuilder moves, String skill, int xp, String prerequisite) {
        moves.addSkill(new StandUnlockableSkill("wired_bait_" + skill).setExpToUnlock(xp)
                .prerequisiteSkill("wired_bait_" + prerequisite));
    }
}
