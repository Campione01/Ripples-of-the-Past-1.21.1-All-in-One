package rotp.addons.tusk.client.breach;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.util.ExecutionPlayerPose;
import rotp.addons.tusk.util.LoveTrainBreachTiming;

/**
 * 0.8.0 BreachDefenderPose, the D4C user's half: the defender holds the slit, then braces as it is forced (three
 * captured keys, assets/rotp_t/poses/breach_defender.json), and comes back to stand as the wall gives (ticks 73-109).
 * Limb frames in the player model's space, as ExecutionPlayerPose gives them for the mounted execution.
 */
public final class BreachDefenderPose {
    private static final Quaternionf BASIS = new Quaternionf(0.0F, (float) Math.sqrt(0.5), -(float) Math.sqrt(0.5), 0.0F);
    private static final List<List<Node>> KEYS = load();

    private BreachDefenderPose() {}

    private static List<List<Node>> load() {
        try (InputStream in = BreachDefenderPose.class.getResourceAsStream("/assets/rotp_t/poses/breach_defender.json")) {
            JsonObject json = JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            List<List<Node>> keys = new ArrayList<>();
            for (JsonElement key : json.getAsJsonArray("keys")) {
                List<Node> nodes = new ArrayList<>();
                for (JsonElement item : key.getAsJsonObject().getAsJsonArray("nodes")) {
                    JsonObject n = item.getAsJsonObject();
                    String id = n.get("id").getAsString();
                    JsonArray a = n.getAsJsonArray("pos");
                    JsonArray rows = n.getAsJsonArray("matrix");
                    float[] values = new float[9];
                    for (int i = 0; i < 3; i++) {
                        for (int j = 0; j < 3; j++) {
                            values[j * 3 + i] = rows.get(i).getAsJsonArray().get(j).getAsFloat();
                        }
                    }
                    nodes.add(new Node(id, parent(id),
                            new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()),
                            new Quaternionf().setFromUnnormalized(new Matrix3f().set(values)).normalize()));
                }
                keys.add(List.copyOf(nodes));
            }
            return List.copyOf(keys);
        } catch (IOException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    @Nullable
    private static String parent(String id) {
        if (id.equals("root")) {
            return null;
        }
        if (id.endsWith("/root")) {
            return "root";
        }
        String name = id.substring("defender/".length());
        return "defender/" + switch (name) {
            case "hips" -> "root";
            case "torso", "rightLeg", "leftLeg" -> "hips";
            case "head", "rightArm", "leftArm" -> "torso";
            default -> name.substring(0, name.length() - "Lower".length());
        };
    }

    private static float smooth(float x) {
        x = Math.max(0.0F, Math.min(1.0F, x));
        return x * x * (3.0F - 2.0F * x);
    }

    public static float recovery(float age) {
        return smooth((age - LoveTrainBreachTiming.CHOMIMI) / 36.0F);
    }

    private static Node sample(int i, float age) {
        int a = age < LoveTrainBreachTiming.POSE3 ? 0 : 1;
        float t = a == 0 ? smooth((age - LoveTrainBreachTiming.POSE2) / 4.0F) : smooth((age - LoveTrainBreachTiming.POSE3) / 3.0F);
        Node n = KEYS.get(a).get(i);
        Node m = KEYS.get(a + 1).get(i);
        return new Node(n.id(), n.parent(), new Vector3f(n.p()).lerp(m.p(), t), new Quaternionf(n.q()).slerp(m.q(), t));
    }

    private static Vector3f neutral(String name) {
        return switch (name) {
            case "head" -> new Vector3f(0.0F, 0.0F, 12.0F);
            case "rightArm" -> new Vector3f(5.0F, 0.0F, 10.0F);
            case "leftArm" -> new Vector3f(-5.0F, 0.0F, 10.0F);
            case "rightLeg" -> new Vector3f(1.9F, 0.0F, 0.0F);
            case "leftLeg" -> new Vector3f(-1.9F, 0.0F, 0.0F);
            default -> name.endsWith("Lower") ? new Vector3f(0.0F, 0.0F, -6.0F) : new Vector3f();
        };
    }

    /** A limb's frame (torso, head, rightArm, rightArmLower...) in the player model's space at this scene age. */
    public static ExecutionPlayerPose.Exact exact(String name, float age) {
        Map<String, Vector3f> positions = new HashMap<>();
        Map<String, Quaternionf> rotations = new HashMap<>();
        float recover = recovery(age);
        List<Node> first = KEYS.get(0);
        for (int i = 0; i < first.size(); i++) {
            Node n = sample(i, age);
            Vector3f p = new Vector3f(n.p());
            Quaternionf q = new Quaternionf(n.q());
            if (n.id().startsWith("defender/")) {
                p.lerp(neutral(n.id().substring("defender/".length())), recover);
                q.slerp(new Quaternionf(), recover);
            }
            if (n.parent() != null) {
                Quaternionf parent = rotations.get(n.parent());
                p = new Quaternionf(parent).transform(p).add(positions.get(n.parent()));
                q = new Quaternionf(parent).mul(q).normalize();
            }
            positions.put(n.id(), p);
            rotations.put(n.id(), q);
            if (n.id().equals("defender/" + name)) {
                return new ExecutionPlayerPose.Exact(new Vector3f(-p.x, -p.z, -p.y).add(0.0F, 12.0F, 0.0F),
                        new Quaternionf(BASIS).mul(q).mul(new Quaternionf(BASIS).conjugate()).normalize());
            }
        }
        throw new IllegalArgumentException(name);
    }

    private record Node(String id, @Nullable String parent, Vector3f p, Quaternionf q) {}
}
