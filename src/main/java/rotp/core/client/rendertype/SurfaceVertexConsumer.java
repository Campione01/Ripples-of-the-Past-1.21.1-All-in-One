package rotp.core.client.rendertype;

import java.nio.ByteBuffer;
import java.util.Objects;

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
 * The buffer a Stand surface's model writes to, in place of the source's own builder. A renderer that takes over model
 * drawing when it recognises the builder (Accelerated Rendering draws it later with the render type's state shards alone)
 * would keep the geometry from the surface's own draw, which replays it; this class is not one it recognises.
 */
public final class SurfaceVertexConsumer implements VertexConsumer {
	private final VertexConsumer delegate;

	public SurfaceVertexConsumer(VertexConsumer delegate) {
		this.delegate = Objects.requireNonNull(delegate, "delegate");
	}

	@Override
	public VertexConsumer addVertex(float x, float y, float z) {
		delegate.addVertex(x, y, z);
		return this;
	}

	@Override
	public VertexConsumer addVertex(Vector3f position) {
		delegate.addVertex(position);
		return this;
	}

	@Override
	public VertexConsumer addVertex(PoseStack.Pose pose, Vector3f position) {
		delegate.addVertex(pose, position);
		return this;
	}

	@Override
	public VertexConsumer addVertex(PoseStack.Pose pose, float x, float y, float z) {
		delegate.addVertex(pose, x, y, z);
		return this;
	}

	@Override
	public VertexConsumer addVertex(Matrix4f pose, float x, float y, float z) {
		delegate.addVertex(pose, x, y, z);
		return this;
	}

	@Override
	public VertexConsumer setColor(int red, int green, int blue, int alpha) {
		delegate.setColor(red, green, blue, alpha);
		return this;
	}

	@Override
	public VertexConsumer setColor(float red, float green, float blue, float alpha) {
		delegate.setColor(red, green, blue, alpha);
		return this;
	}

	@Override
	public VertexConsumer setColor(int color) {
		delegate.setColor(color);
		return this;
	}

	@Override
	public VertexConsumer setWhiteAlpha(int alpha) {
		delegate.setWhiteAlpha(alpha);
		return this;
	}

	@Override
	public VertexConsumer setUv(float u, float v) {
		delegate.setUv(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv1(int u, int v) {
		delegate.setUv1(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv2(int u, int v) {
		delegate.setUv2(u, v);
		return this;
	}

	@Override
	public VertexConsumer setLight(int packedLight) {
		delegate.setLight(packedLight);
		return this;
	}

	@Override
	public VertexConsumer setOverlay(int packedOverlay) {
		delegate.setOverlay(packedOverlay);
		return this;
	}

	@Override
	public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
		delegate.setNormal(normalX, normalY, normalZ);
		return this;
	}

	@Override
	public VertexConsumer setNormal(PoseStack.Pose pose, float normalX, float normalY, float normalZ) {
		delegate.setNormal(pose, normalX, normalY, normalZ);
		return this;
	}

	@Override
	public void addVertex(float x, float y, float z, int color, float u, float v,
			int packedOverlay, int packedLight, float normalX, float normalY, float normalZ) {
		delegate.addVertex(x, y, z, color, u, v, packedOverlay, packedLight, normalX, normalY, normalZ);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float red, float green,
			float blue, float alpha, int packedLight, int packedOverlay) {
		delegate.putBulkData(pose, quad, red, green, blue, alpha, packedLight, packedOverlay);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness,
			float red, float green, float blue, float alpha, int[] lightmap,
			int packedOverlay, boolean readAlpha) {
		delegate.putBulkData(pose, quad, brightness, red, green, blue, alpha, lightmap,
				packedOverlay, readAlpha);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float red, float green,
			float blue, float alpha, int packedLight, int packedOverlay, boolean readExistingColor) {
		delegate.putBulkData(pose, quad, red, green, blue, alpha, packedLight, packedOverlay, readExistingColor);
	}

	@Override
	public VertexConsumer misc(VertexFormatElement element, int... rawData) {
		delegate.misc(element, rawData);
		return this;
	}

	@Override
	public int applyBakedLighting(int packedLight, ByteBuffer data) {
		return delegate.applyBakedLighting(packedLight, data);
	}

	@Override
	public void applyBakedNormals(Vector3f generated, ByteBuffer data, Matrix3f normalTransform) {
		delegate.applyBakedNormals(generated, data, normalTransform);
	}

	// Sodium's VertexBufferWriter, which the core's mixin plugin adds to this class when Sodium is present; both of its
	// method names are here (sodium$-prefixed in newer Sodium, plain in older). Its writes go on raw where the wrapped
	// consumer takes them, else models and text through this consumer's own vertex methods: under a shader pack every
	// entity buffer has the pack's own format and refuses Sodium's.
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
		return SodiumVertexWriter.canUse(delegate, format) || TransformingVertexWriter.canReplay(format);
	}

	private void write(MemoryStack stack, long pointer, int count, VertexFormat format) {
		if (SodiumVertexWriter.canUse(delegate, format)) {
			SodiumVertexWriter.push(delegate, stack, pointer, count, format);
		}
		else {
			TransformingVertexWriter.replay(this, pointer, count, format);
		}
	}
}
