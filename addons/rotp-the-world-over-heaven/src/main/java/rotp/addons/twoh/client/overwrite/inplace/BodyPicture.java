package rotp.addons.twoh.client.overwrite.inplace;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import rotp.core.api.client.WorldOnScreen;
import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.api.client.WorldOnScreen.Spot;
import rotp.core.client.util.functions.ClientUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/**
 * What an entity covers on the screen as the game draws it: with the arms it holds out, what it has in them and what it
 * wears, of which its box knows nothing. Once a client tick its own renderer draws it once more, into memory. What it covered
 * within the last second still counts, so that nothing beside it moves with every step or swinging arm. In GUI pixels; client
 * thread only, from a GUI layer.
 */
final class BodyPicture {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Kinds that could not be drawn this way: their box has to do. */
    private static final Set<EntityType<?>> FAILED = new HashSet<>();
    private static final int KEPT_TICKS = 20;
    /** So many halvings lead to the point where an edge that runs behind the camera leaves the picture. */
    private static final int HALVINGS = 12;

    /** What it covered in one tick, and where its box was then. */
    private record Look(Area box, List<Area> parts) {}

    private final Deque<Look> looks = new ArrayDeque<>();
    @Nullable
    private Entity of;

    /**
     * Once a tick, before {@link #parts}.
     *
     * @param box where the entity's box is in the frame just drawn
     */
    void take(Entity entity, Area box, int screenHeight) {
        if (entity != of) {
            looks.clear();
            of = entity;
        }
        if (looks.size() == KEPT_TICKS) {
            looks.removeFirst();
        }
        looks.addLast(new Look(box, drawn(entity, screenHeight)));
    }

    /**
     * What it covers in the frame just drawn, from the top down; empty when nothing of it is drawn, or none of that can be told.
     *
     * @param box where the entity's box is in this frame
     */
    List<Area> parts(Area box, int screenHeight) {
        Slices all = new Slices(screenHeight);
        for (Look look : looks) {
            boolean moves = !box.cut() && !look.box().cut() && look.box().height() > 0;
            // of a box that reaches behind the camera one cannot tell where it has gone since
            if (moves || look == looks.getLast()) {
                double scale = moves ? box.height() / look.box().height() : 1;
                double x = moves ? box.centreX() - look.box().centreX() * scale : 0;
                double y = moves ? box.top() - look.box().top() * scale : 0;
                for (Area part : look.parts()) {
                    all.box(new Area(x + part.left() * scale, y + part.top() * scale, x + part.right() * scale,
                            y + part.bottom() * scale, false));
                }
            }
        }
        return all.areas();
    }

    private static List<Area> drawn(Entity entity, int screenHeight) {
        if (FAILED.contains(entity.getType())) {
            return List.of();
        }
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        float partial = ClientUtil.partialTick(entity);
        Slices slices = new Slices(screenHeight);
        dispatcher.setRenderShadow(false);
        try (Faces faces = new Faces()) {
            dispatcher.render(entity, 0, 0, 0, Mth.lerp(partial, entity.yRotO, entity.getYRot()), partial, new PoseStack(), faces,
                    LightTexture.FULL_BRIGHT);
            // the place it is drawn at, not getPosition: that one goes by other old coordinates
            faces.addTo(slices, new Vec3(Mth.lerp(partial, entity.xOld, entity.getX()), Mth.lerp(partial, entity.yOld, entity.getY()),
                    Mth.lerp(partial, entity.zOld, entity.getZ())));
        }
        catch (RuntimeException exception) {
            FAILED.add(entity.getType());
            LOGGER.error("Could not take the outline of {}, its box is used instead", entity.getType(), exception);
            return List.of();
        }
        finally {
            dispatcher.setRenderShadow(true);
        }
        return slices.areas();
    }

    /** Where a flat face falls: its outline up to where it runs behind the camera. */
    private static void add(Slices slices, Vec3[] corners) {
        List<Spot> outline = new ArrayList<>();
        for (int i = 0; i < corners.length; i++) {
            Vec3 from = corners[i];
            Vec3 to = corners[(i + 1) % corners.length];
            Spot here = WorldOnScreen.of(from);
            boolean goesOn = WorldOnScreen.of(to) != null;
            if (here != null) {
                outline.add(here);
            }
            if (here != null && !goesOn) {
                outline.add(leaving(from, here, to));
            }
            else if (here == null && goesOn) {
                outline.add(leaving(to, WorldOnScreen.of(to), from));
            }
        }
        for (int i = 0; i < outline.size(); i++) {
            slices.line(outline.get(i), outline.get((i + 1) % outline.size()));
        }
    }

    /** The last that is seen of the way from a point on the screen to one behind the camera. */
    private static Spot leaving(Vec3 from, Spot seen, Vec3 to) {
        Spot last = seen;
        double near = 0;
        double far = 1;
        for (int i = 0; i < HALVINGS; i++) {
            double middle = (near + far) / 2;
            Spot spot = WorldOnScreen.of(from.lerp(to, middle));
            if (spot == null) {
                far = middle;
            }
            else {
                near = middle;
                last = spot;
            }
        }
        return last;
    }

    /**
     * What is drawn, kept in memory. The buffers are the game's own, since its renderers and other mods write past the
     * interface into these.
     */
    private static final class Faces implements MultiBufferSource, AutoCloseable {
        private final Map<RenderType, BufferBuilder> building = new LinkedHashMap<>();
        private final List<ByteBufferBuilder> memory = new ArrayList<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return building.computeIfAbsent(type, each -> {
                ByteBufferBuilder bytes = new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE);
                memory.add(bytes);
                return new BufferBuilder(bytes, each.mode(), each.format());
            });
        }

        /** The faces of the body; its name, a leash and the light that runs over an enchanted thing are not among them. */
        void addTo(Slices slices, Vec3 at) {
            for (BufferBuilder builder : building.values()) {
                try (MeshData data = builder.build()) {
                    if (data != null && data.drawState().format().contains(VertexFormatElement.NORMAL)) {
                        addTo(slices, at, data);
                    }
                }
            }
        }

        private static void addTo(Slices slices, Vec3 at, MeshData data) {
            VertexFormat.Mode mode = data.drawState().mode();
            if (mode != VertexFormat.Mode.QUADS && mode != VertexFormat.Mode.TRIANGLES) {
                return;
            }
            VertexFormat format = data.drawState().format();
            ByteBuffer bytes = data.vertexBuffer().order(ByteOrder.nativeOrder());
            Vec3[] corners = new Vec3[mode.primitiveLength];
            int position = format.getOffset(VertexFormatElement.POSITION);
            for (int i = 0; i < data.drawState().vertexCount(); i++, position += format.getVertexSize()) {
                corners[i % corners.length] = at.add(bytes.getFloat(position), bytes.getFloat(position + Float.BYTES),
                        bytes.getFloat(position + 2 * Float.BYTES));
                if ((i + 1) % corners.length == 0) {
                    add(slices, corners);
                }
            }
        }

        @Override
        public void close() {
            memory.forEach(ByteBufferBuilder::close);
        }
    }
}
