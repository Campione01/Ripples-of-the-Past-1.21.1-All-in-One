package rotp.addons.milagroman;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Everything the module registers. */
public final class Content {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MilagromanAddon.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MoneyMark>> MARK = COMPONENTS.registerComponentType(
            "money", builder -> builder.persistent(MoneyMark.CODEC).networkSynchronized(MoneyMark.STREAM_CODEC));
    /** On goods bought with cursed money that would come apart into metal or gems. */
    static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> BOUGHT = COMPONENTS.registerComponentType(
            "bought_with_cursed_money", builder -> builder.persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MilagromanAddon.MOD_ID);
    /** The host's copy of the ledger. It goes back with them when only a part of the world does, see {@link CurseHistory}. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<CompoundTag>> HOST_COPY = ATTACHMENTS.register("host",
            () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC).copyOnDeath().build());
    /** The game time at which a player was buried; there only while they are. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> BURIED_SINCE = ATTACHMENTS.register("buried_since",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    /** On the one cursed villager, for whoever sees them. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Unit>> CURSED_VILLAGER = ATTACHMENTS.register("cursed_villager",
            () -> AttachmentType.builder(() -> Unit.INSTANCE).sync(StreamCodec.unit(Unit.INSTANCE)).build());

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MilagromanAddon.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<MilagroSpirit>> SPIRIT = ENTITIES.register("milagro_spirit",
            () -> EntityType.Builder.<MilagroSpirit>of(MilagroSpirit::new, MobCategory.MISC).sized(0.6F, 2.1F).noSave().noSummon()
                    .fireImmune().clientTrackingRange(4).updateInterval(1).build("milagro_spirit"));

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MilagromanAddon.MOD_ID);
    static final DeferredHolder<SoundEvent, SoundEvent> MONEY_APPEAR = sound("money_appear");
    static final DeferredHolder<SoundEvent, SoundEvent> MONEY_RETURN = sound("money_return");
    static final DeferredHolder<SoundEvent, SoundEvent> MONEY_TEAR = sound("money_tear");
    static final DeferredHolder<SoundEvent, SoundEvent> MONEY_CRUSH = sound("money_crush");
    static final DeferredHolder<SoundEvent, SoundEvent> CURSE_TRANSFER = sound("curse_transfer");

    static final ResourceKey<DamageType> BURIAL = ResourceKey.create(Registries.DAMAGE_TYPE, MilagromanAddon.id("milagroman_burial"));
    /** Money for money, and what the curse must never make free: no trader gives these for cursed money. */
    static final TagKey<Item> NOT_FOR_CURSED_MONEY = TagKey.create(Registries.ITEM, MilagromanAddon.id("not_for_cursed_money"));
    /** What goods bought with cursed money may not be turned back into. */
    static final TagKey<Item> NOT_WON_FROM_GOODS = TagKey.create(Registries.ITEM, MilagromanAddon.id("not_won_from_goods"));

    private Content() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(MilagromanAddon.id(name)));
    }

    static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ATTACHMENTS.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
    }
}
