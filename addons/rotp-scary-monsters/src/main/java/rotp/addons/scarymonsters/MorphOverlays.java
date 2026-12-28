package rotp.addons.scarymonsters;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.scarymonsters.DinosaurParts.Part;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.core.api.overwrite.OverwriteLifecycle;

/** One generation per native transformation. Later writes cover earlier writes only on their own part. */
record MorphOverlays(UUID generation, List<Layer> layers) {
    record Layer(UUID recordId, Part part, Body body, long until) {
        static final Codec<Layer> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Layer::recordId),
                Codec.STRING.xmap(Part::valueOf, Part::name).fieldOf("part").forGetter(Layer::part),
                DinosaurParts.BODY.fieldOf("body").forGetter(Layer::body),
                Codec.LONG.fieldOf("until").forGetter(Layer::until)).apply(builder, Layer::new));
    }

    static final Codec<MorphOverlays> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            UUIDUtil.CODEC.fieldOf("generation").forGetter(MorphOverlays::generation),
            Layer.CODEC.listOf().fieldOf("layers").forGetter(MorphOverlays::layers)).apply(builder, MorphOverlays::new));

    MorphOverlays() {
        this(UUID.randomUUID(), List.of());
    }

    MorphOverlays {
        layers = List.copyOf(layers);
    }

    DinosaurParts view(DinosaurParts preset, long now) {
        DinosaurParts active = preset;
        for (Layer layer : layers) {
            if (now < layer.until) active = active.with(layer.part, layer.body);
        }
        return active;
    }

    String revision(Part part, Body preset, long now) {
        String key = generation + "/" + preset.name();
        for (Layer layer : layers.reversed()) {
            if (layer.part == part && now < layer.until) return key + "/" + layer.recordId;
        }
        return key;
    }

    MorphOverlays add(Layer layer) {
        var updated = new ArrayList<>(layers);
        updated.add(layer);
        return new MorphOverlays(generation, updated);
    }

    MorphOverlays remove(UUID recordId) {
        return new MorphOverlays(generation, layers.stream().filter(layer -> !layer.recordId.equals(recordId)).toList());
    }

    boolean hasExpired(long now) {
        for (Layer layer : layers) {
            if (layer.until <= now) return true;
        }
        return false;
    }

    /** Called on native entry, recovery, expiry and exit. A forced possession only suspends the traits. */
    static void refreshLifetime(ServerPlayer player, boolean transformed) {
        var attachment = ScaryMonstersAddon.MORPH_OVERLAYS;
        if (!transformed && !player.hasData(attachment)) return;
        MorphOverlays current = player.getData(attachment);
        long now = player.server.overworld().getGameTime();
        if (!transformed) {
            player.removeData(attachment.get());
        } else if (current.hasExpired(now)) {
            player.setData(attachment, new MorphOverlays(current.generation,
                    current.layers.stream().filter(layer -> layer.until > now).toList()));
        } else {
            return;
        }
        for (Layer layer : current.layers) {
            if (!transformed || layer.until <= now) {
                OverwriteLifecycle.complete(player.server, MorphPartProvider.HANDLER, layer.recordId);
            }
        }
    }
}
