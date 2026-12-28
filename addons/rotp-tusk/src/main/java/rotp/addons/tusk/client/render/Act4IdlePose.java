package rotp.addons.tusk.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import rotp.addons.tusk.TuskAddon;
import rotp.core.client.entityanim.pose.AnimFramePose;

/**
 * 0.8.2fix Act4IdlePose: while ACT4 stands idle its whole rig is held in the upright template
 * (assets/rotp_t/poses/act4_idle.json, "牙4 · 直立模板") with a slow breath, whatever the clip or the runtime left on
 * the bones (0.8.2fix TuskModel.setupAnim line 173). The donor rig's bones are renamed here to this port's ACT4 rig;
 * each bone keeps this rig's own pivot (resetPose) instead of the donor's positions, which sit in another frame.
 */
public final class Act4IdlePose {
    public static final String RESOURCE = "/assets/rotp_t/poses/act4_idle.json";
    /** Donor bone name (last id segment) to this rig's bone; names not listed are the same in both rigs. */
    public static final Map<String, String> RENAMED = Map.ofEntries(
            Map.entry("body", "body_rot"),
            Map.entry("Tusk_act_4_Head", "head"),
            Map.entry("Tusk_act_4_body", "body"),
            Map.entry("LeftLeg", "left_leg"),
            Map.entry("leftLowerLeg", "left_leg_bend"),
            Map.entry("RightLeg", "right_leg"),
            Map.entry("rightLowerLeg", "right_leg_bend"),
            Map.entry("tusk_act_4_upper_part", "torso_bend"),
            Map.entry("rightArmXRot", "right_arm_xrot"),
            Map.entry("rightArmBone", "right_arm"),
            Map.entry("rightForeArm", "right_arm_bend"),
            Map.entry("leftArmXRot", "left_arm_xrot"),
            Map.entry("leftArmBone", "left_arm"),
            Map.entry("leftForeArm", "left_arm_bend"),
            Map.entry("tusk_act_4_torso", "torso_no_arms"));
    private static final Map<String, float[]> ANGLES = load();

    private Act4IdlePose() {}

    /** 0.8.2fix's condition: ACT4, no nail phase, not executing, and no action of its own (the idle stand pose). */
    public static boolean applies(int act, int nailPhase, boolean executing, boolean acting) {
        return act == TuskAddon.ACT_4 && nailPhase == 0 && !executing && !acting;
    }

    /** A clip made for using a held item keys an item point; no other clip of ACT4 does. Null without a pose. */
    public static boolean usesItem(@Nullable AnimFramePose pose) {
        return pose != null && (pose.getIfPresent("left_item") != null || pose.getIfPresent("right_item") != null);
    }

    /** The template's angles (x, y, z radians, ModelPart order ZYX) by this rig's bone name. */
    public static Map<String, float[]> angles() {
        return ANGLES;
    }

    private static Map<String, float[]> load() {
        try (InputStream in = Act4IdlePose.class.getResourceAsStream(RESOURCE)) {
            JsonObject json = JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            Quaternionf basis = new Quaternionf(0.0F, (float) Math.sqrt(0.5), -(float) Math.sqrt(0.5), 0.0F);
            Map<String, float[]> angles = new LinkedHashMap<>();
            for (JsonElement item : json.getAsJsonArray("nodes")) {
                JsonObject n = item.getAsJsonObject();
                String id = n.get("id").getAsString();
                if (id.equals("root")) {
                    continue;
                }
                JsonArray rows = n.getAsJsonArray("matrix");
                float[] m = new float[9];
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        m[j * 3 + i] = rows.get(i).getAsJsonArray().get(j).getAsFloat();
                    }
                }
                Quaternionf q = new Quaternionf(basis)
                        .mul(new Quaternionf().setFromUnnormalized(new Matrix3f().set(m)).normalize())
                        .mul(new Quaternionf(basis).conjugate())
                        .normalize();
                String name = id.substring(id.lastIndexOf('/') + 1);
                angles.put(RENAMED.getOrDefault(name, name), euler(q));
            }
            return Map.copyOf(angles);
        } catch (IOException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    /** 0.8.2fix LoveTrainGrip.rotation: a quaternion as ModelPart angles. */
    static float[] euler(Quaternionf q) {
        double x = q.x;
        double y = q.y;
        double z = q.z;
        double w = q.w;
        return new float[] {
                (float) Math.atan2(2.0 * (w * x + y * z), 1.0 - 2.0 * (x * x + y * y)),
                (float) Math.asin(Math.max(-1.0, Math.min(1.0, 2.0 * (w * y - z * x)))),
                (float) Math.atan2(2.0 * (w * z + x * y), 1.0 - 2.0 * (y * y + z * z)) };
    }

    /** Holds the rig in the template, then the 0.8.2fix breath on the body and the chains' bell (Act4ChainSway). */
    public static void apply(Map<String, ModelPart> parts, @Nullable Act4ChainSway chains, float age) {
        for (Map.Entry<String, ModelPart> entry : parts.entrySet()) {
            float[] a = ANGLES.get(entry.getKey());
            ModelPart part = entry.getValue();
            part.resetPose();
            if (a != null) {
                part.xRot = a[0];
                part.yRot = a[1];
                part.zRot = a[2];
            }
        }
        ModelPart body = parts.get("body_rot");
        if (body != null) {
            body.y += 0.12F * (float) Math.sin(age * 0.055F);
            body.xRot += 0.012F * (float) Math.sin(age * 0.045F);
        }
        if (chains != null) {
            chains.apply(age);
        }
    }
}
