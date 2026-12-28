package rotp.addons.twoh.compat;

import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;

import net.neoforged.fml.loading.LoadingModList;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Where Sodium copies what it draws, and where it skips what is empty. Is one of these places gone, all hooks stay out: a block is
 * drawn as what it is then, whatever it should look like.
 */
public final class SodiumLooksGuard implements IMixinConfigPlugin {
    public static final String SECTION_COPY = "net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSection";
    public static final String SLICE = "net.caffeinemc.mods.sodium.client.world.LevelSlice";
    public static final String PREPARE_SLICE = "prepare";
    public static final String SECTIONS = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager";
    public static final String ADD_SECTION = "onSectionAdded";
    public static final String IS_EMPTY = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z";
    private static final List<Place> PLACES = List.of(
            new Place(SECTION_COPY, "<init>", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/chunk/LevelChunk;"
                    + "Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/core/SectionPos;)V", false,
                    List.of("blockEntityMap:Lit/unimi/dsi/fastutil/ints/Int2ReferenceMap;",
                            "blockData:Lnet/minecraft/world/level/chunk/PalettedContainerRO;",
                            "lightDataArrays:[Lnet/minecraft/world/level/chunk/DataLayer;")),
            new Place(SLICE, PREPARE_SLICE, "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/SectionPos;", true, List.of()),
            new Place(SECTIONS, ADD_SECTION, "(III)V", true, List.of("level:Lnet/minecraft/client/multiplayer/ClientLevel;")));
    private Boolean available;

    /**
     * @param descriptor what that of the method begins with
     * @param asks       whether the method has to ask exactly once if a section is empty
     */
    private record Place(String owner, String method, String descriptor, boolean asks, List<String> fields) {}

    @Override
    public synchronized boolean shouldApplyMixin(String target, String mixin) {
        if (available == null) available = isAvailable();
        return available;
    }

    private static boolean isAvailable() {
        LoadingModList mods = LoadingModList.get();
        if (mods == null || mods.getModFileById("sodium") == null) return false;
        for (Place place : PLACES) {
            String missing = missing(place);
            if (missing == null) continue;
            TwohHookWarning.unavailable("placed-looks-sodium", place.owner.replace('.', '/'), place.method, place.descriptor, missing);
            return false;
        }
        return true;
    }

    @Nullable
    private static String missing(Place place) {
        ClassNode node = SealHookGuard.read(place.owner);
        if (node == null) return "class not found";
        for (String field : place.fields) {
            if (node.fields.stream().noneMatch(found -> field.equals(found.name + ":" + found.desc))) return "missing field " + field;
        }
        for (MethodNode method : node.methods) {
            if (!method.name.equals(place.method) || !method.desc.startsWith(place.descriptor)) continue;
            return !place.asks || StreamSupport.stream(method.instructions.spliterator(), false).filter(instruction ->
                    instruction instanceof MethodInsnNode call && IS_EMPTY.equals("L" + call.owner + ";" + call.name + call.desc)).count() == 1
                    ? null : "expected one INVOKE " + IS_EMPTY;
        }
        return "missing method";
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
