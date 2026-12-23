package rotp.core.client.entityanim.molang.animelement;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.client.entityanim.AnimationMirror;
import rotp.core.client.entityanim.molang.AnimMolangQuery;
import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.config.MolangValue;
import com.google.gson.JsonArray;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationChannel.Interpolation;
import net.minecraft.client.animation.Keyframe;

public class KeyframeQuery {
	private Keyframe keyframe;
	private final Vector3f keyframeTarget;
	@Nullable private final MolangValue[] query;
	// what a value read from the look is mirrored as each time it is evaluated; null for a clip as it was made
	@Nullable private final AnimationChannel.Target mirroredAs;
	
	public static KeyframeQuery constant(Vector3f vec, float timestamp, Interpolation interpolation) {
		KeyframeQuery keyframe = new KeyframeQuery(vec, null);
		keyframe.setKeyframe(timestamp, interpolation);
		return keyframe;
	}
	
	protected KeyframeQuery(Vector3f keyframeTarget, @Nullable MolangValue[] query) {
		this(keyframeTarget, query, null);
	}

	private KeyframeQuery(Vector3f keyframeTarget, @Nullable MolangValue[] query, @Nullable AnimationChannel.Target mirroredAs) {
		this.keyframeTarget = keyframeTarget;
		this.query = query;
		this.mirroredAs = mirroredAs;
	}
	
	public KeyframeQuery copy() {
		return copy(new Vector3f(this.keyframeTarget), this.mirroredAs);
	}

	private KeyframeQuery copy(Vector3f value, @Nullable AnimationChannel.Target mirroredAs) {
		KeyframeQuery rotpKeyframe = new KeyframeQuery(value, this.query, mirroredAs);
		if (this.keyframe != null) {
			rotpKeyframe.keyframe = new Keyframe(keyframe.timestamp(), rotpKeyframe.keyframeTarget, keyframe.interpolation());
		}
		return rotpKeyframe;
	}

	/**
	 * This keyframe of a clip made for one hand, for the other one. A value that reads the look is the mirror image of what
	 * it is at the look turned over sideways: an arm that points up still does, a head still turns to the look's side.
	 */
	public KeyframeQuery forOtherHand(AnimationChannel.Target channelTarget) {
		return copy(AnimationMirror.mirrorVec(channelTarget, this.keyframeTarget), this.mirroredAs == null ? channelTarget : null);
	}
	
	protected KeyframeQuery setKeyframe(float timestamp, Interpolation interpolation) {
		keyframe = new Keyframe(timestamp, keyframeTarget, interpolation);
		return this;
	}
	
	
	public Keyframe getKeyframe() {
		return keyframe;
	}
	
	public boolean isNumericLiteral() {
		return query == null;
	}
	
	public void evaluate() {
		if (query == null) {
			return;
		}
		if (mirroredAs == null) {
			keyframeTarget.set(query[0].getAsFloat(), query[1].getAsFloat(), query[2].getAsFloat());
			return;
		}
		AnimMolangQuery.instance.mirrorLook();
		try {
			keyframeTarget.set(query[0].getAsFloat(), query[1].getAsFloat(), query[2].getAsFloat());
		}
		finally {
			AnimMolangQuery.instance.mirrorLook();
		}
		keyframeTarget.set(AnimationMirror.mirrorVec(mirroredAs, keyframeTarget));
	}
	
	
	public static KeyframeQuery parseJsonVec(JsonArray vecJson, float timestamp, Interpolation interpolation) {
		boolean isNumericLiteral = true;
		MolangValue[] elements = new MolangValue[3];
		for (int i = 0; i < elements.length; i++) {
			elements[i] = MolangValue.fromJson(vecJson.get(i), KeyframesMolangEngine.get());
			isNumericLiteral &= elements[i].isNumericLiteral();
		}
		KeyframeQuery keyframe;
		if (isNumericLiteral) {
			keyframe = new KeyframeQuery(new Vector3f(elements[0].getAsFloat(), elements[1].getAsFloat(), elements[2].getAsFloat()), null);
		}
		else {
			keyframe = new KeyframeQuery(new Vector3f(0, 0, 0), new MolangValue[] { elements[0], elements[1], elements[2] });
		}
		keyframe.setKeyframe(timestamp, interpolation);
		return keyframe;
	}
	
}
