package rotp.addons.scarymonsters;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE;

/** The self morph's head, trunk and linked tail segments. Ground keeps the original raptor traits. */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID)
public record DinosaurParts(Body head, Body torso, Body tail) {
    public enum Part { HEAD, TORSO, TAIL }

    public static final DinosaurParts RAPTOR = new DinosaurParts(Body.GROUND, Body.GROUND, Body.GROUND);
    static final Codec<Body> BODY = Codec.STRING.xmap(Body::valueOf, Body::name);
    public static final Codec<DinosaurParts> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            BODY.fieldOf("head").forGetter(DinosaurParts::head),
            BODY.fieldOf("torso").forGetter(DinosaurParts::torso),
            BODY.fieldOf("tail").forGetter(DinosaurParts::tail)).apply(builder, DinosaurParts::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurParts> STREAM_CODEC = StreamCodec.of(
            (buf, parts) -> {
                buf.writeEnum(parts.head);
                buf.writeEnum(parts.torso);
                buf.writeEnum(parts.tail);
            }, buf -> new DinosaurParts(buf.readEnum(Body.class), buf.readEnum(Body.class), buf.readEnum(Body.class)));

    public Body form(Part part) {
        return switch (part) {
            case HEAD -> head;
            case TORSO -> torso;
            case TAIL -> tail;
        };
    }

    public DinosaurParts with(Part part, Body form) {
        return switch (part) {
            case HEAD -> new DinosaurParts(form, torso, tail);
            case TORSO -> new DinosaurParts(head, form, tail);
            case TAIL -> new DinosaurParts(head, torso, form);
        };
    }

    private static final ResourceLocation BEAK = ScaryMonstersAddon.id("form_beak");
    private static final ResourceLocation FINS = ScaryMonstersAddon.id("form_fins");
    private static final ResourceLocation WINGS = ScaryMonstersAddon.id("form_wings");
    private static final ResourceLocation FLUKE = ScaryMonstersAddon.id("form_fluke");
    private static final ResourceLocation RUDDER = ScaryMonstersAddon.id("form_rudder");

    /** The synced rendering view. The picker edits PARTS, which stays underneath temporary writes. */
    public static DinosaurParts effective(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return rendered(player);
        if (!player.hasData(ScaryMonstersAddon.STATE) || !ScaryMonstersAddon.state(player).dinosaurForm()
                || ScaryPossessions.occupied(serverPlayer)) return RAPTOR;
        DinosaurParts preset = preset(player);
        return player.hasData(ScaryMonstersAddon.MORPH_OVERLAYS)
                ? player.getData(ScaryMonstersAddon.MORPH_OVERLAYS).view(preset, serverPlayer.server.overworld().getGameTime())
                : preset;
    }

    static DinosaurParts preset(Player player) {
        return player.hasData(ScaryMonstersAddon.PARTS) ? player.getData(ScaryMonstersAddon.PARTS) : RAPTOR;
    }

    private static DinosaurParts rendered(Player player) {
        return player.hasData(ScaryMonstersAddon.EFFECTIVE_PARTS)
                ? player.getData(ScaryMonstersAddon.EFFECTIVE_PARTS) : RAPTOR;
    }

    @SubscribeEvent
    public static void expire(PlayerTickEvent.Pre event) {
        // A rewind puts back the saved parts and writes; the view of them is not saved and still shows those of now.
        if (event.getEntity() instanceof ServerPlayer player && (player.hasData(ScaryMonstersAddon.MORPH_OVERLAYS)
                && player.getData(ScaryMonstersAddon.MORPH_OVERLAYS).hasExpired(player.server.overworld().getGameTime())
                || !rendered(player).equals(effective(player)))) {
            refresh(player);
        }
    }

    /** Changing a part must never re-enter the form (which would heal the user), or change a captive's host. */
    static void refresh(ServerPlayer player) {
        MorphOverlays.refreshLifetime(player, ScaryMonstersAddon.state(player).dinosaurForm());
        DinosaurParts active = effective(player);
        if (!rendered(player).equals(active)) player.setData(ScaryMonstersAddon.EFFECTIVE_PARTS, active);
        set(player, Attributes.ENTITY_INTERACTION_RANGE, BEAK, active.head == Body.FLYING, 1, ADD_VALUE);
        set(player, Attributes.WATER_MOVEMENT_EFFICIENCY, FINS, active.torso == Body.AQUATIC, 1, ADD_VALUE);
        set(player, NeoForgeMod.SWIM_SPEED, FLUKE, active.tail == Body.AQUATIC, 0.5, ADD_MULTIPLIED_TOTAL);
        set(player, Attributes.FALL_DAMAGE_MULTIPLIER, RUDDER, active.tail == Body.FLYING, -1, ADD_MULTIPLIED_TOTAL);
        boolean lostWings = set(player, NeoForgeMod.CREATIVE_FLIGHT, WINGS, active.torso == Body.FLYING, 1, ADD_VALUE);
        if (lostWings && player.getAbilities().flying && !player.mayFly()) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    /** Returns true only when this morph actually released its own modifier. */
    private static boolean set(ServerPlayer player, Holder<Attribute> type, ResourceLocation id, boolean enabled,
            double amount, AttributeModifier.Operation operation) {
        var attribute = player.getAttribute(type);
        if (!enabled) return attribute.removeModifier(id);
        if (attribute.getModifier(id) == null) {
            attribute.addTransientModifier(new AttributeModifier(id, amount, operation));
        }
        return false;
    }

    @SubscribeEvent
    public static void breathe(LivingBreatheEvent event) {
        // the own client asks too: answered only on the server, its air bar drained while the server kept full air
        if (event.getEntity() instanceof Player player && player.isEyeInFluidType(NeoForgeMod.WATER_TYPE.value())
                && effective(player).head == Body.AQUATIC) {
            event.setCanBreathe(true);
        }
    }
}
