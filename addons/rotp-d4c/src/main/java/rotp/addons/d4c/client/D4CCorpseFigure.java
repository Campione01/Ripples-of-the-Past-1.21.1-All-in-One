package rotp.addons.d4c.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntFunction;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * The ten parts drawn as a body on the Saint's Corpse tab, facing the player (the body's left on the right): ears over the
 * head, the eyes beside it, the arms beside the heart, then the thorax, the spine and the legs down the middle. Indexes
 * are those of {@code D4CSaintCorpse.parts()}.
 */
public final class D4CCorpseFigure {
    public static final int PIP = 18;
    public static final int STEP = 22;
    public static final int COLUMNS = 3;
    public static final int ROWS = 6;
    public static final int WIDTH = (COLUMNS - 1) * STEP + PIP;
    public static final int HEIGHT = (ROWS - 1) * STEP + PIP;
    public static final int PACK_COLUMNS = 6;
    public static final int PACK_STEP = 20;
    /** Column and row of ears, left eye, right eye, head, heart, left arm, right arm, legs, thorax, spine. */
    private static final int[][] AT = {{1, 0}, {2, 1}, {0, 1}, {1, 1}, {1, 2}, {2, 2}, {0, 2}, {1, 5}, {1, 3}, {1, 4}};

    private static final int ALL = (1 << AT.length) - 1;
    final int entityId;
    @Nullable final UUID companionId;
    private int mask;
    private int selected = -1;
    final List<Carried> carried = new ArrayList<>();
    @Nullable private Carried selectedStack;

    public record Carried(int slot, ResourceLocation itemId) {}

    public D4CCorpseFigure() {
        entityId = -1;
        companionId = null;
    }

    public D4CCorpseFigure(int entityId, UUID companionId, int mask) {
        this.entityId = entityId;
        this.companionId = Objects.requireNonNull(companionId);
        this.mask = mask & ALL;
    }

    public boolean matchesCompanion(int id, UUID uuid) {
        return entityId == id && companionId != null && companionId.equals(uuid);
    }

    public void syncOwner(int absorbedMask) {
        if (companionId != null) return;
        mask = absorbedMask & ALL;
        if (!absorbed(selected)) clearSelection();
    }

    public boolean absorbed(int part) {
        return part >= 0 && part < count() && (mask & (1 << part)) != 0;
    }

    public int absorbedCount() {
        return Integer.bitCount(mask);
    }

    public boolean loveTrainReady(boolean carryingComplete) {
        return carryingComplete || mask == ALL;
    }

    public boolean select(int dx, int dy) {
        int part = at(dx, dy);
        selectedStack = null;
        selected = absorbed(part) ? part : -1;
        return selected >= 0;
    }

    public int selected() {
        return selected;
    }

    // The grid omits unrelated stacks. Requests must use the original inventory index, never the cell number.
    public void syncInventory(IntFunction<ResourceLocation> corpseId) {
        if (companionId == null) return;
        carried.clear();
        for (int slot = 0; slot < 36; slot++) {
            ResourceLocation itemId = corpseId.apply(slot);
            if (itemId != null) carried.add(new Carried(slot, itemId));
        }
        if (selectedStack != null && !carried.contains(selectedStack)) selectedStack = null;
    }

    int packCell(int dx, int dy) {
        if (dx < 0 || dy < 0 || dx / PACK_STEP >= PACK_COLUMNS
                || dx % PACK_STEP >= PIP || dy % PACK_STEP >= PIP) return -1;
        int cell = dy / PACK_STEP * PACK_COLUMNS + dx / PACK_STEP;
        return cell < carried.size() ? cell : -1;
    }

    public boolean selectCarried(int dx, int dy) {
        int cell = packCell(dx, dy);
        selected = -1;
        selectedStack = cell < 0 ? null : carried.get(cell);
        return selectedStack != null;
    }

    @Nullable
    public Carried selectedStack() {
        return selectedStack;
    }

    void clearSelection() {
        selected = -1;
        selectedStack = null;
    }

    public static int count() {
        return AT.length;
    }

    public static int x(int part) {
        return AT[part][0] * STEP;
    }

    public static int y(int part) {
        return AT[part][1] * STEP;
    }

    /** The part under (dx, dy) from the figure's corner, or -1. */
    public static int at(int dx, int dy) {
        for (int part = 0; part < AT.length; part++) {
            if (dx >= x(part) && dx < x(part) + PIP && dy >= y(part) && dy < y(part) + PIP) {
                return part;
            }
        }
        return -1;
    }
}
