package rotp.core.api.entity;

import java.util.Objects;
import java.util.Optional;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.ApiStatus;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

/** A player's appearance and optional species dimensions. The player remains its own entity. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class PlayerForms {
    private PlayerForms() {}

    public record Form(ResourceLocation source, EntityType<?> entityType, boolean speciesDimensions, boolean persistOnDeath) {
        private static final Codec<Form> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("source").forGetter(Form::source),
                BuiltInRegistries.ENTITY_TYPE.byNameCodec().fieldOf("entity_type").forGetter(Form::entityType),
                Codec.BOOL.optionalFieldOf("species_dimensions", true).forGetter(Form::speciesDimensions),
                Codec.BOOL.optionalFieldOf("persist_on_death", true).forGetter(Form::persistOnDeath)).apply(instance, Form::new));

        public Form {
            Objects.requireNonNull(source);
            Objects.requireNonNull(entityType);
        }
    }

    public static Optional<Form> form(Player player) {
        var attachment = ModDataAttachmentTypes.PLAYER_FORM.get();
        return player.hasData(attachment) ? Optional.ofNullable(player.getData(attachment).form) : Optional.empty();
    }

    public static boolean set(ServerPlayer player, Form form) {
        Form current = form(player).orElse(null);
        if (current != null && !current.source.equals(form.source)) return false;
        if (sample(player, form) == null) return false;
        if (!form.equals(current)) change(player, form);
        return true;
    }

    public static boolean clear(ServerPlayer player, ResourceLocation source) {
        if (form(player).filter(form -> form.source.equals(source)).isEmpty()) return false;
        change(player, null);
        return true;
    }

    @ApiStatus.Internal
    @Nullable
    public static EntityDimensions dimensions(Player player, Pose pose) {
        Form form = form(player).orElse(null);
        LivingEntity sample = form != null && form.speciesDimensions ? sample(player, form) : null;
        // LivingEntity applies the player's scale to these default dimensions.
        return sample == null ? null : sample.getDimensions(pose).scale(1.0F / sample.getScale());
    }

    @Nullable
    private static LivingEntity sample(Player player, Form form) {
        return form.entityType != EntityType.PLAYER
                && EntityTypeToInstance.getEntityInstance(EntitySubtype.base(form.entityType), player.level()) instanceof LivingEntity living
                ? living : null;
    }

    private static void change(ServerPlayer player, @Nullable Form form) {
        State state = new State();
        state.form = form;
        player.setData(ModDataAttachmentTypes.PLAYER_FORM.get(), state);
        player.refreshDimensions();
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        form(event.getOriginal()).filter(form -> !event.isWasDeath() || form.persistOnDeath)
                .ifPresent(form -> change(player, form));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (form(event.getEntity()).isPresent()) event.getEntity().refreshDimensions();
    }

    @ApiStatus.Internal
    public static final class State implements INBTSerializable<CompoundTag> {
        public static final AttachmentSyncHandler<State> SYNC = new AttachmentSyncHandler<>() {
            @Override
            public void write(RegistryFriendlyByteBuf buffer, State state, boolean initialSync) {
                buffer.writeBoolean(state.form != null);
                if (state.form != null) {
                    buffer.writeResourceLocation(state.form.source);
                    buffer.writeResourceLocation(EntityType.getKey(state.form.entityType));
                    buffer.writeBoolean(state.form.speciesDimensions);
                    buffer.writeBoolean(state.form.persistOnDeath);
                }
            }

            @Override
            public State read(IAttachmentHolder holder, RegistryFriendlyByteBuf buffer, @Nullable State previous) {
                if (!(holder instanceof Player player) || !player.level().isClientSide()) {
                    throw new IllegalArgumentException("Player form sync requires a client player");
                }
                State state = previous != null ? previous : player.getData(ModDataAttachmentTypes.PLAYER_FORM.get());
                state.form = readForm(buffer);
                player.refreshDimensions();
                return state;
            }
        };

        @Nullable private Form form;

        @Nullable
        public static Form readForm(RegistryFriendlyByteBuf buffer) {
            if (!buffer.readBoolean()) return null;
            ResourceLocation source = buffer.readResourceLocation();
            ResourceLocation type = buffer.readResourceLocation();
            boolean dimensions = buffer.readBoolean();
            boolean persist = buffer.readBoolean();
            return BuiltInRegistries.ENTITY_TYPE.getOptional(type).filter(entityType -> entityType != EntityType.PLAYER)
                    .map(entityType -> new Form(source, entityType, dimensions, persist)).orElse(null);
        }

        @Override
        public CompoundTag serializeNBT(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            if (form != null) tag.put("Form", Form.CODEC.encodeStart(NbtOps.INSTANCE, form).getOrThrow());
            return tag;
        }

        @Override
        public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
            form = tag.contains("Form", Tag.TAG_COMPOUND) ? Form.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("Form"))
                    .resultOrPartial(JojoMod.getLogger()::warn).orElse(null) : null;
        }
    }
}
