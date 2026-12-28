package rotp.addons.inasilentway;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Learned sounds follow the player. Only the sound of each physical glyph is public. */
public final class SoundBank {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, InASilentWayAddon.MOD_ID);
    static final Supplier<AttachmentType<CompoundTag>> LIBRARY = TYPES.register("sound_bank",
            () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC)
                    .copyOnDeath().sync((holder, viewer) -> holder == viewer, ByteBufCodecs.COMPOUND_TAG).build());
    static final Supplier<AttachmentType<CompoundTag>> TRAPS = TYPES.register("sound_traps",
            () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC).build());
    // Transient per-level lookup, rebuilt when the mark entities load.
    static final Supplier<AttachmentType<Map<UUID, SoundMark>>> ITEM_MARKS = TYPES.register("item_marks",
            () -> AttachmentType.<Map<UUID, SoundMark>>builder(() -> new HashMap<>()).build());

    private final LivingEntity user;
    private final CompoundTag data;

    private SoundBank(LivingEntity user) {
        this.user = user;
        data = user.getData(LIBRARY);
    }

    public static SoundBank get(LivingEntity user) {
        return new SoundBank(user);
    }

    static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(SoundBank::payloads);
    }

    private static void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Select.TYPE, Select.CODEC, (packet, context) -> {
            if (InASilentWayAddon.isUser(context.player())) get(context.player()).select(packet.kind());
        });
    }

    public record Select(SoundKind kind) implements CustomPacketPayload {
        static final Type<Select> TYPE = new Type<>(InASilentWayAddon.id("select_sound"));
        static final StreamCodec<RegistryFriendlyByteBuf, Select> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeEnum(value.kind()), buf -> new Select(buf.readEnum(SoundKind.class)));

        @Override
        public Type<Select> type() {
            return TYPE;
        }
    }

    public SoundKind selected() {
        SoundKind kind = data.contains("selected") ? SoundKind.valueOf(data.getString("selected")) : SoundKind.NONE;
        return has(kind) ? kind : SoundKind.NONE;
    }

    public void select(SoundKind kind) {
        if (kind == SoundKind.NONE || has(kind)) {
            data.putString("selected", kind.name());
            user.syncData(LIBRARY);
        }
    }

    // Players choose in the Sound Library panel (Select); creatures, which have no panel, step with this.
    public void next() {
        SoundKind[] sounds = SoundKind.values();
        int start = selected().ordinal();
        for (int offset = 1; offset <= sounds.length; offset++) {
            SoundKind sound = sounds[(start + offset) % sounds.length];
            if (sound == SoundKind.NONE || has(sound)) {
                select(sound);
                return;
            }
        }
    }

    /** Each successful first harvest writes one persistent flag. Replays never spend it. */
    public void harvest(SoundKind kind) {
        if (kind == SoundKind.NONE || has(kind)) return;
        data.putBoolean(kind.name(), true);
        user.syncData(LIBRARY);
    }

    public boolean has(SoundKind kind) {
        if (kind == SoundKind.NONE) return false;
        // A positive legacy balance is evidence of a previous harvest.
        return data.contains(kind.name(), net.minecraft.nbt.Tag.TAG_INT)
                ? data.getInt(kind.name()) > 0 : data.getBoolean(kind.name());
    }
}
