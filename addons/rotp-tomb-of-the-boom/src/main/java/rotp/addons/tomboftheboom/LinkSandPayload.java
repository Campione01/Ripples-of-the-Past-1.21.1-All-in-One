package rotp.addons.tomboftheboom;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One message per drawn tether; the client lays out the sand itself instead of receiving every grain. */
public record LinkSandPayload(Vec3 start, Vec3 end, double sag, long time) implements CustomPacketPayload {
    private static final Type<LinkSandPayload> TYPE = new Type<>(TombOfTheBoomAddon.id("link_sand"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LinkSandPayload> CODEC =
            StreamCodec.ofMember(LinkSandPayload::write, LinkSandPayload::read);

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC, (payload, context) ->
                context.enqueueWork(() -> payload.draw(context.player().level())));
    }

    private static LinkSandPayload read(RegistryFriendlyByteBuf buf) {
        return new LinkSandPayload(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readFloat(), buf.readLong());
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeDouble(start.x).writeDouble(start.y).writeDouble(start.z);
        buf.writeDouble(end.x).writeDouble(end.y).writeDouble(end.z);
        buf.writeFloat((float) sag).writeLong(time);
    }

    static int segments(Vec3 start, Vec3 end) {
        return Math.clamp((int) Math.ceil(end.subtract(start).length() * 5), 1, 72);
    }

    void draw(Level level) {
        RandomSource random = level.getRandom();
        int segments = segments(start, end);
        for (int i = 0; i <= segments; i++) {
            double offset = i == 0 || i == segments ? 0 : 0.22 * Math.sin(i * 2.4 + time * 0.3);
            double t = (i + offset) / segments;
            double drop = sag * (Math.cosh(1) - Math.cosh(2 * t - 1)) / (Math.cosh(1) - 1);
            Vec3 p = start.lerp(end, t);
            level.addParticle(TombOfTheBoomAddon.IRON_SAND.get(), p.x + random.nextGaussian() * 0.02,
                    p.y - drop + random.nextGaussian() * 0.015, p.z + random.nextGaussian() * 0.02, 0, 0, 0);
        }
    }

    @Override public Type<LinkSandPayload> type() { return TYPE; }
}
