package rotp.addons.twoh.client.canonfx.blink;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Where the Stand's afterimage draws go: to its one batch, except what has the item glint's vertex format. The batch has a
 * single shared buffer, so asking it for a render type while another's consumer is still held ends that consumer's builder
 * (a vanilla source keeps a buffer of its own for each glint type, which this one does not), and an enchanted item takes
 * its glint beside its own type, which crashed the draw at the first vertex. The afterimage has no glint: its draws get a
 * consumer that takes every vertex and keeps none, and the batch is not asked for them at all. T is the render type, F its
 * vertex format and C the consumer; no Minecraft type is named here, so that the GameTests can drive it on the server.
 */
final class GhostRoute<T, F, C> {
    private final Function<T, F> formatOf;
    private final F glintFormat;
    private final Function<T, C> batch;
    private final Supplier<C> nothing;

    GhostRoute(Function<T, F> formatOf, F glintFormat, Function<T, C> batch, Supplier<C> nothing) {
        this.formatOf = formatOf;
        this.glintFormat = glintFormat;
        this.batch = batch;
        this.nothing = nothing;
    }

    C get(T type) {
        return formatOf.apply(type) == glintFormat ? nothing.get() : batch.apply(type);
    }
}
