package rotp.core.client.rendertype;

import java.nio.ByteBuffer;

import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

public final class AlphaVertexConsumer implements VertexConsumer {
	private final VertexConsumer delegate;
	private final float alphaMultiplier;

	public AlphaVertexConsumer(VertexConsumer delegate, float alphaMultiplier) {
		this.delegate = delegate;
		this.alphaMultiplier = Mth.clamp(alphaMultiplier, 0.0F, 1.0F);
	}

	@Override
	public VertexConsumer addVertex(float x, float y, float z) {
		delegate.addVertex(x, y, z);
		return this;
	}

	@Override
	public VertexConsumer setColor(int red, int green, int blue, int alpha) {
		delegate.setColor(red, green, blue, scaleAlpha(alpha));
		return this;
	}

	@Override
	public VertexConsumer setColor(float red, float green, float blue, float alpha) {
		delegate.setColor(red, green, blue, Mth.clamp(alpha * alphaMultiplier, 0.0F, 1.0F));
		return this;
	}

	@Override
	public VertexConsumer setColor(int color) {
		int scaledColor = FastColor.ARGB32.color(scaleAlpha(FastColor.ARGB32.alpha(color)), color);
		delegate.setColor(scaledColor);
		return this;
	}

	@Override
	public VertexConsumer setWhiteAlpha(int alpha) {
		delegate.setWhiteAlpha(scaleAlpha(alpha));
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
	public void addVertex(float x, float y, float z, int color, float u, float v,
			int packedOverlay, int packedLight, float normalX, float normalY, float normalZ) {
		int scaledColor = FastColor.ARGB32.color(scaleAlpha(FastColor.ARGB32.alpha(color)), color);
		delegate.addVertex(x, y, z, scaledColor, u, v, packedOverlay, packedLight, normalX, normalY, normalZ);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float red, float green,
			float blue, float alpha, int packedLight, int packedOverlay) {
		delegate.putBulkData(pose, quad, red, green, blue, alpha * alphaMultiplier, packedLight, packedOverlay);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness,
			float red, float green, float blue, float alpha, int[] lightmap,
			int packedOverlay, boolean readAlpha) {
		delegate.putBulkData(pose, quad, brightness, red, green, blue, alpha * alphaMultiplier,
				lightmap, packedOverlay, readAlpha);
	}

	@Override
	public void putBulkData(PoseStack.Pose pose, BakedQuad bakedQuad, float red, float green,
			float blue, float alpha, int packedLight, int packedOverlay, boolean readExistingColor) {
		delegate.putBulkData(pose, bakedQuad, red, green, blue, alpha * alphaMultiplier,
				packedLight, packedOverlay, readExistingColor);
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
	// method names are here (sodium$-prefixed in newer Sodium, plain in older).
	public boolean sodium$canUseIntrinsics() {
		return SodiumVertexWriter.canUse(delegate);
	}

	public boolean sodium$canUseIntrinsics(VertexFormat format) {
		return SodiumVertexWriter.canUse(delegate, format);
	}

	public void sodium$push(MemoryStack stack, long pointer, int count, VertexFormat format) {
		scaleAlpha(pointer, count, format);
		SodiumVertexWriter.push(delegate, stack, pointer, count, format);
	}

	public boolean canUseIntrinsics() {
		return SodiumVertexWriter.canUse(delegate);
	}

	public boolean canUseIntrinsics(VertexFormat format) {
		return SodiumVertexWriter.canUse(delegate, format);
	}

	public void push(MemoryStack stack, long pointer, int count, VertexFormat format) {
		scaleAlpha(pointer, count, format);
		SodiumVertexWriter.push(delegate, stack, pointer, count, format);
	}

	// In place, as Sodium's outline writer does: a caller that feeds one buffer to several writers copies it first.
	private void scaleAlpha(long pointer, int count, VertexFormat format) {
		if (alphaMultiplier == 1.0F || !format.contains(VertexFormatElement.COLOR)) {
			return;
		}
		long stride = format.getVertexSize();
		// Bytes R, G, B, A, as BufferBuilder.setColor writes them.
		long alpha = pointer + format.getOffset(VertexFormatElement.COLOR) + 3L;
		for (int vertex = 0; vertex < count; vertex++, alpha += stride) {
			MemoryUtil.memPutByte(alpha, (byte) scaleAlpha(MemoryUtil.memGetByte(alpha) & 0xFF));
		}
	}

	private int scaleAlpha(int alpha) {
		return Mth.clamp(Math.round(alpha * alphaMultiplier), 0, 255);
	}
}
