package rotp.addons.twoh.client.overwrite.page;

import java.lang.ref.WeakReference;
import java.util.List;

import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.PositionChoice.Saved;
import rotp.core.subsystems.target.ActionTargetRange;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The places this player has chosen, kept while he stays in one world: they outlive the page that set them. */
final class ClientPlaces extends Places {
    static final ClientPlaces INSTANCE = new ClientPlaces();

    private WeakReference<Object> chosenIn = new WeakReference<>(null);

    private ClientPlaces() {}

    /** A new session: its rows are others. Returns whether he is in another world by now, where all starts anew. */
    boolean newPage() {
        Object level = Minecraft.getInstance().level;
        boolean moved = !chosenIn.refersTo(level);
        if (moved) {
            chosenIn = new WeakReference<>(level);
            forget();
        }
        choice().newPage();
        return moved;
    }

    @Override
    protected Vec3 here() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.position() : Vec3.ZERO;
    }

    @Override
    protected ResourceLocation world() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.dimension().location() : Level.OVERWORLD.location();
    }

    @Override
    protected Vec3 look() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? ActionTargetRange.standLooker(mc.player).getLookAngle() : new Vec3(0, 0, 1);
    }

    @Override
    protected List<Saved> saved() {
        var limits = OwState.corpseLimits();
        return limits == null ? List.of() : limits.returnPoints().stream()
                .map(point -> new Saved(point.slot(), point.dimension(), point.position())).toList();
    }
}
