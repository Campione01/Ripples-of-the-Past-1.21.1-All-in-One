package rotp.addons.twoh.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

public final class TwohIrisHooks {
    private static final String IRIS = "net/irisshaders/iris/";
    private static final String SHADER_PACK = IRIS + "shaderpack/ShaderPack";
    private static final String PACK_OPTIONS = IRIS + "shaderpack/option/ShaderPackOptions";
    private static final String OPTION_VALUES = IRIS + "shaderpack/option/values/OptionValues";
    private static final String OPTION_SET = IRIS + "shaderpack/option/OptionSet";
    private static final String DIMENSION_ID = IRIS + "shaderpack/materialmap/NamespacedId";
    private static final String IMMUTABLE_MAP = "()Lcom/google/common/collect/ImmutableMap;";

    public static final String PIPELINE_CLASS = "net.irisshaders.iris.pipeline.PipelineManager";
    static final String PIPELINE = IRIS + "pipeline/PipelineManager";
    static final String DESTROY = "destroyPipeline";
    static final String DESTROY_DESC = "()V";
    static final String PREPARE = "preparePipeline";
    static final String PREPARE_DESC = "(L" + DIMENSION_ID + ";)L" + IRIS + "pipeline/WorldRenderingPipeline;";
    public static final String DESTROY_TARGET = DESTROY + DESTROY_DESC;
    public static final String PREPARE_TARGET = PREPARE + PREPARE_DESC;
    public static final String RELOAD_COUNTER = "versionCounterForSodiumShaderReload";
    public static final String MAP_CONTAINS = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z";
    public static final String MAP_GET = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;";
    public static final String MAP_PUT = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
    public static final String FACTORY_APPLY = "Ljava/util/function/Function;apply(Ljava/lang/Object;)Ljava/lang/Object;";
    static final List<String> ALIAS_ANCHORS = List.of(MAP_CONTAINS, MAP_GET, MAP_PUT, FACTORY_APPLY);

    public static final String WORLD_INFO_CLASS = "net.irisshaders.iris.uniforms.IrisExclusiveUniforms$WorldInfoUniforms";
    static final String WORLD_INFO = IRIS + "uniforms/IrisExclusiveUniforms$WorldInfoUniforms";
    static final String DESCRIBE = "addWorldInfoUniforms";
    static final String DESCRIBE_DESC = "(L" + IRIS + "gl/uniform/UniformHolder;)V";
    /**
     * The suppliers of the dimension's values, each compiled into a method that is given the level Iris took. Not the cloud
     * height ($1): the realm has none, and Iris' NaN for that would reach programs written for the overworld.
     */
    private static final String VALUE = "lambda$" + DESCRIBE + "$";
    private static final String OF_LEVEL = "(Lnet/minecraft/client/multiplayer/ClientLevel;)";
    public static final String BEDROCK_LEVEL = VALUE + "0" + OF_LEVEL + "I";
    public static final String HEIGHT_LIMIT = VALUE + "2" + OF_LEVEL + "I";
    public static final String LOGICAL_HEIGHT_LIMIT = VALUE + "3" + OF_LEVEL + "I";
    public static final String HAS_CEILING = VALUE + "4" + OF_LEVEL + "Z";
    public static final String HAS_SKYLIGHT = VALUE + "5" + OF_LEVEL + "Z";
    public static final String AMBIENT_LIGHT = VALUE + "6" + OF_LEVEL + "F";
    static final List<String> DIMENSION_VALUES = List.of(BEDROCK_LEVEL, HEIGHT_LIMIT, LOGICAL_HEIGHT_LIMIT,
            HAS_CEILING, HAS_SKYLIGHT, AMBIENT_LIGHT);

    public static final String RETAIN_BRANCH = "iris-realm-pipeline-retention";
    public static final String ALIAS_BRANCH = "iris-realm-pipeline-alias";
    public static final String VALUES_BRANCH = "iris-realm-dimension-values";
    public static final String DOF_BRANCH = "iris-pack-depth-of-field";
    public static final Member CURRENT_PACK = new Member(IRIS + "Iris", "getCurrentPack", "()Ljava/util/Optional;", true);
    public static final Member DIMENSION_MAP = new Member(SHADER_PACK, "getDimensionMap", "()Ljava/util/Map;", false);
    public static final Member MAKE_ID = new Member(DIMENSION_ID, "<init>", "(Ljava/lang/String;Ljava/lang/String;)V", false);
    static final List<Member> ALIAS_MEMBERS = List.of(CURRENT_PACK, DIMENSION_MAP, MAKE_ID);
    public static final Member GET_OPTIONS = new Member(SHADER_PACK, "getShaderPackOptions", "()L" + PACK_OPTIONS + ";", false);
    public static final Member GET_VALUES = new Member(PACK_OPTIONS, "getOptionValues", "()L" + OPTION_VALUES + ";", false);
    public static final Member GET_OPTION_SET = new Member(OPTION_VALUES, "getOptionSet", "()L" + OPTION_SET + ";", false);
    public static final Member BOOLEAN_OPTIONS = new Member(OPTION_SET, "getBooleanOptions", IMMUTABLE_MAP, false);
    public static final Member STRING_OPTIONS = new Member(OPTION_SET, "getStringOptions", IMMUTABLE_MAP, false);
    public static final Member BOOLEAN_VALUE = new Member(OPTION_VALUES, "getBooleanValueOrDefault", "(Ljava/lang/String;)Z", false);
    public static final Member STRING_VALUE = new Member(OPTION_VALUES, "getStringValueOrDefault",
            "(Ljava/lang/String;)Ljava/lang/String;", false);

    public record Member(String owner, String name, String descriptor, boolean isStatic) {
        public MethodHandle bind(ClassLoader loader) throws MissingMember {
            try {
                var type = Class.forName(owner.replace('/', '.'), false, loader);
                var signature = MethodType.fromMethodDescriptorString(descriptor, loader);
                var lookup = MethodHandles.publicLookup();
                if (name.equals("<init>")) return lookup.findConstructor(type, signature);
                return isStatic ? lookup.findStatic(type, name, signature) : lookup.findVirtual(type, name, signature);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                throw new MissingMember(this, failure);
            }
        }

        private void warn(String branch, String reason) {
            TwohHookWarning.unavailable(branch, owner, name, descriptor, reason);
        }
    }

    public static final class MissingMember extends Exception {
        private final Member member;

        private MissingMember(Member member, Throwable cause) {
            super(cause);
            this.member = member;
        }
    }

    public static void warn(String branch, Member member, Throwable failure) {
        if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
        if (failure instanceof MissingMember missing) {
            missing.member.warn(branch, "member unavailable: " + missing.getCause().getClass().getSimpleName());
        } else {
            member.warn(branch, "invocation unavailable: " + failure.getClass().getSimpleName());
        }
    }

    private TwohIrisHooks() {}
}
