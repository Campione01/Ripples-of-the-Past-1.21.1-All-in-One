package rotp.addons.heyya;

import java.util.ArrayList;
import java.util.HashSet;

import com.mojang.serialization.Codec;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.type.StandType;

public final class HeyYaMod {
    public static final String MOD_ID = "rotp_heyya";

    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> DATA =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);

    static final DeferredHolder<AttachmentType<?>, AttachmentType<HeyYaState>> STATE =
            DATA.register("state", () -> AttachmentType.builder(() -> HeyYaState.EMPTY).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<CompoundTag>> WRITES =
            DATA.register("writes", () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC).build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<LuckWrites.Index>> LUCK_INDEX =
            DATA.register("luck_index", () -> AttachmentType.builder(LuckWrites.Index::new).build());
    // Ability cooldowns survive death with the Stand, and so does the time between rescues.
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> SAVE_READY =
            DATA.register("save_ready", () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> ALLY_CHEER_UNTIL =
            DATA.register("ally_cheer_until", () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());
    /** The whispers already spoken in this ride and since the health last fell; each comes once. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<HashSet<String>>> SPOKEN =
            DATA.register("spoken", () -> AttachmentType.builder(() -> new HashSet<String>()).build());
    /** The places whose treasure the passive has told of, the oldest first; each is told once. */
    static final DeferredHolder<AttachmentType<?>, AttachmentType<ArrayList<GlobalPos>>> TOLD_TREASURE =
            DATA.register("told_treasure", () -> AttachmentType.builder(() -> new ArrayList<GlobalPos>())
                    .serialize(GlobalPos.CODEC.listOf().xmap(ArrayList::new, places -> places)).copyOnDeath().build());

    static final DeferredHolder<SoundEvent, SoundEvent> SUMMON =
            SOUNDS.register("stand_summon", SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent, SoundEvent> RECALL =
            SOUNDS.register("stand_unsummon", SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent, SoundEvent> CHEER_VOICE =
            SOUNDS.register("cheer", SoundEvent::createVariableRangeEvent);

    static final DeferredHolder<AbilityType<?>, AbilityType<HeyYaAbility>> LUCK = ability("hey_ya_luck", 0, 0);
    static final DeferredHolder<AbilityType<?>, AbilityType<HeyYaAbility>> CHEER = ability("cheer_on", 10, 240);
    static final DeferredHolder<AbilityType<?>, AbilityType<HeyYaAbility>> FORESIGHT = ability("foresight", 15, 200);
    static final DeferredHolder<AbilityType<?>, AbilityType<HeyYaAbility>> BREAK = ability("lucky_break", 25, 500);
    static final DeferredHolder<AbilityType<?>, AbilityType<HeyYaAbility>> DETOUR = ability("detour", 20, 400);
    public static final DeferredHolder<StandType, HeyYaStand> HEY_YA = STANDS.register("hey_ya", HeyYaStand::new);

    private static DeferredHolder<AbilityType<?>, AbilityType<HeyYaAbility>> ability(String name, int cost, int cooldown) {
        return ABILITIES.register(name, key -> new AbilityType<HeyYaAbility>(key,
                (type, id) -> new HeyYaAbility(type, id, cost, cooldown)));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    static void register(IEventBus bus) {
        ABILITIES.register(bus);
        STANDS.register(bus);
        SOUNDS.register(bus);
        DATA.register(bus);
        bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(HeyYaWrite::register));
        bus.addListener(HeyYaMod::registerPayloads);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(HeyYaState.Snapshot.TYPE, HeyYaState.Snapshot.CODEC,
                HeyYaState.Snapshot::handle);
    }
}
