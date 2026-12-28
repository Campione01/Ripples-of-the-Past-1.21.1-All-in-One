package rotp.core.client.rendertype;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.function.Supplier;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.client.renderer.block.model.BakedQuad;

/**
 * One barrage fist's buffer within its Stand's fist batch: it writes to the batch's buffer and records which of the batch's
 * vertices are this fist's. The batch's buffer is fetched again whenever another fist wrote in between, since a vanilla
 * buffer source may have drawn the batch since. Like SurfaceVertexConsumer, it is not a builder Accelerated Rendering
 * recognises.
 */
final class BarrageRangeWriter implements VertexConsumer {
	private final BarrageRanges ranges;
	private final Supplier<VertexConsumer> batchBuffer;
	private final Object groupKey;
	private VertexConsumer current;

	BarrageRangeWriter(BarrageRanges ranges, Supplier<VertexConsumer> batchBuffer, Object groupKey) {
		this.ranges = Objects.requireNonNull(ranges, "ranges");
		this.batchBuffer = Objects.requireNonNull(batchBuffer, "batchBuffer");
		this.groupKey = Objects.requireNonNull(groupKey, "groupKey");
	}

	private VertexConsumer target() {
		if (ranges.begin(this, groupKey) || current == null) {
			current = Objects.requireNonNull(batchBuffer.get(), "batch buffer");
		}
		return current;
	}

	private VertexConsumer vertices(int count) {
		VertexConsumer target = target();
		ranges.count(count);
		return target;
	}

	@Override
	public VertexConsumer addVertex(float x, float y, float z) {
		vertices(1).addVertex(x, y, z);
		return this;
	}

	@Override
	public VertexConsumer addVertex(Vector3f position) {
		vertices(1).addVertex(position);
		return this;
	}

	@Override
	public VertexConsumer addVertex(PoseStack.Pose pose, Vector3f position) {
		vertices(1).addVertex(pose, position);
		return this;
	}

	@Override
	public VertexConsumer addVertex(PoseStack.Pose pose, float x, float y, float z) {
		vertices(1).addVertex(pose, x, y, z);
		return this;
	}

	@Override
	public VertexConsumer addVertex(Matrix4f pose, float x, float y, float z) {
		vertices(1).addVertex(pose, x, y, z);
		return this;
	}

	@Override
	public void addVertex(float x, float y, float z, int color, float u, float v,
			int packedOverlay, int packedLight, float normalX, float normalY, float normalZ) {
		vertices(1).addVertex(x, y, z, color, u, v, packedOverlay, packedLight, normalX, normalY, normalZ);
	}

	@Override
	public VertexConsumer setColor(int red, int green, int blue, int alpha) {
		target().setColor(red, green, blue, alpha);
		return this;
	}

	@Override
	public VertexConsumer setColor(float red, float green, float blue, float alpha) {
		target().setColor(red, green, blue, alpha);
		return this;
	}

	@Override
	public VertexConsumer setColor(int color) {
		target().setColor(color);
		return this;
	}

	@Override
	public VertexConsumer setWhiteAlpha(int alpha) {
		target().setWhiteAlpha(alpha);
		return this;
	}

	@Override
	public VertexConsumer setUv(float u, float v) {
		target().setUv(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv1(int u, int v) {
		target().setUv1(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv2(int u, int v) {
		target().setUv2(u, v);
		return this;
	}

	@Override
	public VertexConsumer setLight(int packedLight) {
		target().setLight(packedLight);
		return this;
	}

	@Override
	public VertexConsumer setOverlay(int packedOverlay) {
		target().setOverlay(packedOverlay);
		return this;
	}

	@Override
	public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
		target().setNormal(normalX, normalY, normalZ);
		return this;
	}

	@Override
	public VertexConsumer setNormal(PoseStack.Pose pose, float normalX, float normalY, float normalZ) {
		target().setNormal(pose, normalX, normalY, normalZ);
		return this;
	}

	// A baked quad is written as one vertex per eight ints (vanilla's block format), four for every quad.
	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float red, float green,
			float blue, float alpha, int packedLight, int packedOverlay) {
		vertices(quad.getVertices().length / 8).putBulkData(pose, quad, red, green, blue, alpha, packedLight, packedOverlay);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness,
			float red, float green, float blue, float alpha, int[] lightmap,
			int packedOverlay, boolean readAlpha) {
		vertices(quad.getVertices().length / 8).putBulkData(pose, quad, brightness, red, green, blue, alpha, lightmap,
				packedOverlay, readAlpha);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float red, float green,
			float blue, float alpha, int packedLight, int packedOverlay, boolean readExistingColor) {
		vertices(quad.getVertices().length / 8).putBulkData(pose, quad, red, green, blue, alpha, packedLight, packedOverlay,
				readExistingColor);
	}

	@Override
	public VertexConsumer misc(VertexFormatElement element, int... rawData) {
		target().misc(element, rawData);
		return this;
	}

	@Override
	public int applyBakedLighting(int packedLight, ByteBuffer data) {
		return target().applyBakedLighting(packedLight, data);
	}

	@Override
	public void applyBakedNormals(Vector3f generated, ByteBuffer data, Matrix3f normalTransform) {
		target().applyBakedNormals(generated, data, normalTransform);
	}

	// Sodium's VertexBufferWriter, which the core's mixin plugin adds to this class when Sodium is present; both of its
	// method names are here (sodium$-prefixed in newer Sodium, plain in older). A raw write counts as this fist's vertices;
	// where the batch's buffer refuses it (a shader pack's entity buffer), models and text go through this writer's own
	// vertex methods, which count them vertex by vertex.
	public boolean sodium$canUseIntrinsics() {
		return true;
	}

	public boolean sodium$canUseIntrinsics(VertexFormat format) {
		return takes(format);
	}

	public void sodium$push(MemoryStack stack, long pointer, int count, VertexFormat format) {
		write(stack, pointer, count, format);
	}

	public boolean canUseIntrinsics() {
		return true;
	}

	public boolean canUseIntrinsics(VertexFormat format) {
		return takes(format);
	}

	public void push(MemoryStack stack, long pointer, int count, VertexFormat format) {
		write(stack, pointer, count, format);
	}

	private boolean takes(VertexFormat format) {
		return SodiumVertexWriter.canUse(target(), format) || TransformingVertexWriter.canReplay(format);
	}

	private void write(MemoryStack stack, long pointer, int count, VertexFormat format) {
		if (SodiumVertexWriter.canUse(target(), format)) {
			SodiumVertexWriter.push(vertices(count), stack, pointer, count, format);
		}
		else {
			TransformingVertexWriter.replay(this, pointer, count, format);
		}
	}
}
