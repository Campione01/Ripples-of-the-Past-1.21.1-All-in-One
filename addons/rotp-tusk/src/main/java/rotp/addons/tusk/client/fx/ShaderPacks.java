package rotp.addons.tusk.client.fx;

import rotp.core.api.client.render.ClientRenderCompatibility;

/** Whether an Iris shader pack is in use (0.8.0 NailRingRenderType): custom blend modes are not honoured then. */
public final class ShaderPacks {
    private ShaderPacks() {}

    public static boolean inUse() {
        return ClientRenderCompatibility.snapshot().irisShaderPackInUse();
    }
}
