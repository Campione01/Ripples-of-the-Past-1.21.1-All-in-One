package rotp.addons.maidinheaven.compat.tlm.hooks;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/** The common and client halves are checked from resources, before registering their consumers. */
public final class TlmHooks {
    /** TLM's maid screens: the job's whole name in the task switch, where TLM draws only its first 42 px. */
    public static final String TASK_NAME = "maid-screen-task-name";
    // each mixin's target and selector; the manifest's mixin hook of its branch names the same (MihTlmStubContract)
    public static final String MAID_SCREEN =
            "com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui";
    public static final String TASK_NAME_SELECTOR = "drawCurrentTaskText(Lnet/minecraft/client/gui/GuiGraphics;)V";
    /** TLM's list of jobs: the job's whole name in its row, whose edge TLM lets a long name run over. */
    public static final String TASK_ROW_NAME = "maid-task-row-name";
    public static final String TASK_ROW =
            "com.github.tartaricacid.touhoulittlemaid.client.gui.widget.button.TaskButton";
    public static final String TASK_ROW_SELECTOR = "renderWidget(Lnet/minecraft/client/gui/GuiGraphics;IIF)V";

    private static final String MANIFEST = "/META-INF/hooks/rotp_maid_in_heaven.json";
    private static final String TLM_PACKAGE = "com/github/tartaricacid/touhoulittlemaid/";
    private static final String MAID_CLASS = "com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private TlmHooks() {}

    public static boolean ready(String branch) {
        return report(branch, Common.MISSING.get(branch));
    }

    public static boolean clientReady(String branch) {
        return ready(branch) && report(branch, Client.MISSING.get(branch));
    }

    /** Called by Mixin before mod construction. Optional hosts that are absent do not log here. */
    public static boolean mayApplyMaidTaskMixin() {
        return !Common.MISSING.containsKey("maid-task");
    }

    /** Called by Mixin for a client-only mixin of this branch; its WARN comes from clientReady at client setup. */
    public static boolean mayApplyClientMixin(String branch) {
        return !Common.MISSING.containsKey(branch) && !Client.MISSING.containsKey(branch);
    }

    /** The branch's line for a hook that failed at run time after its preflight passed (a member gone). */
    public static void unavailable(String branch, String owner, String selector, Throwable failure) {
        if (WARNED.add(branch)) {
            int desc = selector.indexOf('(');
            LOGGER.warn(new TlmHookChecks.Missing(owner.replace('.', '/'), selector.substring(0, desc),
                    selector.substring(desc), failure.toString()).warning(branch));
        }
    }

    /** Identifies an already-created entity, including subclasses, without resolving an optional host type. */
    public static boolean isMaid(Object entity) {
        for (Class<?> type = entity.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals(MAID_CLASS)) {
                return true;
            }
        }
        return false;
    }

    private static boolean report(String branch, TlmHookChecks.Missing missing) {
        if (missing == null) {
            return true;
        }
        if (WARNED.add(branch)) {
            LOGGER.warn(missing.warning(branch));
        }
        return false;
    }

    private record Manifest(List<Host> hosts) {}
    private record Host(String modId, List<TlmHookChecks.Hook> hooks) {}

    private static final class Declarations {
        private static final List<TlmHookChecks.Hook> HOOKS = load();
    }

    private static final class Common {
        private static final Map<String, TlmHookChecks.Missing> MISSING = check(false);
    }

    private static final class Client {
        private static final Map<String, TlmHookChecks.Missing> MISSING = check(true);
    }

    private static Map<String, TlmHookChecks.Missing> check(boolean client) {
        return TlmHookChecks.check(Declarations.HOOKS.stream()
                .filter(hook -> isClient(hook.owner()) == client).toList(), TlmHooks::readClass);
    }

    private static boolean isClient(String owner) {
        return owner.startsWith(TLM_PACKAGE + "client/") || owner.startsWith(TLM_PACKAGE + "api/event/client/");
    }

    private static List<TlmHookChecks.Hook> load() {
        try (InputStream resource = TlmHooks.class.getResourceAsStream(MANIFEST)) {
            if (resource == null) {
                throw new IllegalStateException("Missing Maid in Heaven hook manifest");
            }
            Manifest manifest = new Gson().fromJson(new InputStreamReader(resource, StandardCharsets.UTF_8), Manifest.class);
            return manifest.hosts().stream().filter(host -> host.modId().equals("touhou_little_maid"))
                    .findFirst().orElseThrow().hooks();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read Maid in Heaven hook manifest", failure);
        }
    }

    private static byte[] readClass(String owner) {
        try (InputStream resource = TlmHooks.class.getClassLoader().getResourceAsStream(owner + ".class")) {
            return resource == null ? null : resource.readAllBytes();
        } catch (IOException failure) {
            return null;
        }
    }
}
