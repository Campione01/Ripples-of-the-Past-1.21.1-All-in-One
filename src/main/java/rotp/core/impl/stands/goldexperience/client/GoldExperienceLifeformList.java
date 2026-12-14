package rotp.core.impl.stands.goldexperience.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonList;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.screen.follower.FollowerRosterList;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster.Row;
import rotp.core.network.s2c.TrGELifeformRosterPacket;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/**
 * The rows of the lifeform menu: one a lifeform, nearest first, the creature in a Hamon slot, where it is, how old it
 * is, and while it counts the time it still holds its points (a gene copy: until it turns back into its item).
 */
final class GoldExperienceLifeformList extends HamonList<GoldExperienceLifeformList.Entry> {
    static final int ROW_HEIGHT = HamonLayout.SLOT_PITCH;
    /** A row's slot starts 1 above the row's top, which is 4 below the list's: its first slot is 3 below the list's top. */
    static final int SLOT_TOP = 3;
    private static final int SLOT = HamonLayout.SLOT;
    private static final int TEXT_X = SLOT + 4;
    private static final String TEXT = GoldExperienceLifeformText.TEXT;
    // narrower than this, a row drops the words around its numbers
    private static final int ROOMY_WIDTH = 236;
    private static final int ACTION_HEIGHT = 20;
    // the words stop this short of the scroll bar
    private static final int BAR_GAP = 4;
    // over the creature, which the inventory drawing puts in front of the slot
    private static final float RING_Z = 300F;

    private final GoldExperienceLifeformsScreen screen;

    GoldExperienceLifeformList(Minecraft minecraft, GoldExperienceLifeformsScreen screen, int x, int y, int width, int height) {
        super(minecraft, x, y, width, height, ROW_HEIGHT, screen::theme);
        this.screen = screen;
    }

    /**
     * Shows the server's rows. With {@code keepOrder} the rows already shown stay where they are, so the one under the
     * pointer or the keyboard is not moved away; new ones go to the end.
     */
    void show(List<Row> rows, boolean keepOrder) {
        Map<UUID, Row> fresh = new HashMap<>();
        rows.forEach(row -> fresh.put(row.id(), row));
        Map<UUID, Entry> shown = new HashMap<>();
        children().forEach(entry -> shown.put(entry.row.id(), entry));
        List<Entry> next = new ArrayList<>();
        if (keepOrder) {
            for (Entry entry : children()) {
                Row row = fresh.remove(entry.row.id());
                if (row != null) {
                    entry.row = row;
                    next.add(entry);
                }
            }
            rows.stream().filter(row -> fresh.containsKey(row.id())).forEach(row -> next.add(new Entry(row)));
        }
        else {
            List<Row> sorted = new ArrayList<>(rows);
            sorted.sort(nearestFirst());
            for (Row row : sorted) {
                Entry entry = shown.get(row.id());
                if (entry != null) {
                    entry.row = row;
                }
                next.add(entry != null ? entry : new Entry(row));
            }
        }
        Entry focused = getFocused();
        replaceEntries(next);
        if (focused != null) {
            if (next.contains(focused)) {
                setSelected(focused);
            }
            else {
                setFocused(null);
            }
        }
        // only when rows went: setting the scroll stops a glide the wheel started
        if (getScrollAmount() > getMaxScroll()) {
            setScrollAmount(getMaxScroll());
        }
    }

    private Comparator<Row> nearestFirst() {
        LocalPlayer player = minecraft.player;
        ResourceLocation dimension = player != null ? player.level().dimension().location() : null;
        Vec3 from = player != null ? player.position() : Vec3.ZERO;
        return Comparator.comparing((Row row) -> dimension == null || !dimension.equals(row.dimension()))
                .thenComparingDouble(row -> {
                    Vec3 pos = screen.livePos(row, 1.0F);
                    return pos != null ? pos.distanceToSqr(from) : Double.MAX_VALUE;
                });
    }

    @Nullable
    Entry entryAt(double mouseX, double mouseY) {
        return isMouseOver(mouseX, mouseY) ? getEntryAtPosition(mouseX, mouseY) : null;
    }

    int topOf(Entry entry) {
        return getRowTop(children().indexOf(entry));
    }

    /** The row's own button: Revert while the lifeform can be turned back, Forget once it is permanent, else none. */
    enum RowAction {
        NONE, REVERT, FORGET;

        static RowAction of(boolean revertible, boolean permanent) {
            return revertible ? REVERT : permanent ? FORGET : NONE;
        }

        String key() {
            return this == REVERT ? TEXT + "action.revert" : TEXT + "action.forget";
        }
    }

    final class Entry extends ContainerObjectSelectionList.Entry<Entry> {
        private Row row;
        private final RowButton button = new RowButton();
        private final Button action = Button.builder(Component.empty(), pressed -> act()).bounds(0, 0, 0, ACTION_HEIGHT).build();

        private Entry(Row row) {
            this.row = row;
        }

        UUID id() {
            return row.id();
        }

        // the owner's permanence: only a lifeform that still counts can be turned back
        private boolean revertible() {
            return row.place().revertible() && screen.liveCounts(row) && !screen.isPending(row.id());
        }

        private boolean permanent() {
            return !screen.liveCounts(row) && !screen.isPending(row.id());
        }

        private boolean sameDimension() {
            LocalPlayer player = minecraft.player;
            return player != null && player.level().dimension().location().equals(row.dimension());
        }

        private Component kind() {
            Component kind = TrGELifeformRosterPacket.kindName(row.type());
            return kind.getString().isEmpty() ? Component.translatable(TEXT + "unknown_kind") : kind;
        }

        @Nullable
        private EntitySubtype<?> subtype() {
            EntityType<?> type = row.type() != null ? BuiltInRegistries.ENTITY_TYPE.getOptional(row.type()).orElse(null) : null;
            return type != null ? EntitySubtype.base(type) : null;
        }

        private RowAction rowAction() {
            return RowAction.of(revertible(), permanent());
        }

        private void act() {
            switch (rowAction()) {
                case REVERT -> screen.requestRevert(row);
                case FORGET -> screen.requestForget(row);
                case NONE -> {}
            }
        }

        // the Followers rows' rule: a name that is the kind's own shows once
        Component title() {
            FollowerRosterList.Title title = FollowerRosterList.title(row.name(), this::kind);
            return title.kind() != null ? Component.empty().append(title.name()).append("  ").append(title.kind()) : title.name();
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                int mouseX, int mouseY, boolean hovering, float partialTick) {
            Font font = screen.font();
            HamonTheme theme = screen.theme();
            boolean revertible = revertible();
            boolean pending = screen.isPending(row.id());
            RowAction rowAction = rowAction();
            int slotY = top - 1;
            int rowRight = left + width - BAR_GAP;
            button.setRectangle(width - BAR_GAP, SLOT, left, slotY);
            // the Revert or Remove button at the row's right; the row's words end before it
            action.visible = rowAction != RowAction.NONE;
            if (action.visible) {
                Component label = Component.translatable(rowAction.key());
                action.setMessage(label);
                action.setWidth(font.width(label) + 12);
                action.setPosition(rowRight - action.getWidth(), slotY + (SLOT - ACTION_HEIGHT) / 2);
                action.render(graphics, mouseX, mouseY, partialTick);
                rowRight = action.getX() - 6;
            }

            // the creature in a Hamon slot: open while it can be reverted, closed while it cannot (from here, or any more)
            HamonWindow.slot(graphics, theme, left, slotY, revertible ? HamonWindow.Slot.OPEN : HamonWindow.Slot.CLOSED);
            LifeformSlotIcon.render(graphics, subtype(), screen.liveEntity(row), left, slotY);
            boolean cursorOn = hovering || button.isFocused();
            if (cursorOn) {
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, RING_Z);
                HamonWindow.slotHover(graphics, theme, left, slotY);
                graphics.pose().popPose();
            }

            boolean roomy = width >= ROOMY_WIDTH;
            int textX = left + TEXT_X;
            int lineOne = slotY + 4;
            int lineTwo = slotY + 15;
            int strong = cursorOn ? theme.heading : revertible ? theme.text : theme.soft;
            int soft = theme.soft;

            int oneRight = rowRight;
            Vec3 pos = screen.livePos(row, partialTick);
            LocalPlayer player = minecraft.player;
            if (pending) {
                String dots = "...";
                text(graphics, font, theme, dots, oneRight - font.width(dots), lineOne, soft);
                oneRight -= font.width(dots) + 6;
            }
            else if (sameDimension() && pos != null && player != null) {
                double distance = Math.sqrt(pos.distanceToSqr(player.position()));
                String text = Component.translatable(TEXT + "distance", Math.round(distance)).getString();
                text(graphics, font, theme, text, oneRight - font.width(text), lineOne, soft);
                oneRight -= font.width(text) + 4;
                if (distance >= 1.5) {
                    float yaw = GoldExperienceLifeformText.relativeYaw(player.getX(), player.getZ(), player.getYRot(), pos.x, pos.z);
                    arrow(graphics, oneRight - 4, lineOne + 3.5F, yaw, 0xFF000000 | soft);
                    oneRight -= 11;
                }
            }
            else {
                String dimension = PaperKit.oneLine(font, GoldExperienceLifeformText.dimensionName(row.dimension()).getString(),
                        Math.max(width / 3, 40));
                text(graphics, font, theme, dimension, oneRight - font.width(dimension), lineOne, soft);
                oneRight -= font.width(dimension) + 6;
            }
            // a gene copy's Stand after its name: the Stand's head and name, when there is room for them
            ResourceLocation stand = screen.standId(row);
            String standName = stand != null ? LifeformStandHead.name(stand).getString() : null;
            int standWidth = standName != null ? LifeformStandHead.LINE_NAME_X + font.width(standName) : 0;
            boolean standShown = standName != null && oneRight - textX - standWidth - 6 >= 40;
            int titleEnd = drawTitle(graphics, font, theme, textX, lineOne,
                    oneRight - textX - (standShown ? standWidth + 6 : 0), strong, soft);
            if (standShown) {
                int standX = titleEnd + 6;
                LifeformStandHead.render(graphics, stand, standX, lineOne - 1, LifeformStandHead.LINE_SIZE);
                text(graphics, font, theme, standName, standX + LifeformStandHead.LINE_NAME_X, lineOne, soft);
            }

            int twoRight = rowRight;
            String age = roomy
                    ? Component.translatable(TEXT + "age", GoldExperienceLifeformText.age(screen.liveAge(row))).getString()
                    : GoldExperienceLifeformText.age(screen.liveAge(row));
            text(graphics, font, theme, age, twoRight - font.width(age), lineTwo, soft);
            twoRight -= font.width(age) + 6;
            // while it holds points: the time icon, how long, and how many; in the heading's colour while it can be reverted
            Component holds = screen.holdsText(row, roomy);
            if (holds != null) {
                boolean holding = screen.liveCounts(row) || screen.copyTicksLeft(row) >= 0;
                HamonWindow.text(graphics, font, theme, holds, twoRight - font.width(holds), lineTwo,
                        holding && revertible ? theme.heading : soft);
                twoRight -= font.width(holds) + 6;
            }
            String place = PaperKit.oneLine(font, placeText(pos).getString(), twoRight - textX);
            text(graphics, font, theme, place, textX, lineTwo, soft);
        }

        // the name, then the kind if there is room; where the text ends
        private int drawTitle(GuiGraphics graphics, Font font, HamonTheme theme, int x, int y, int room, int strong, int soft) {
            FollowerRosterList.Title title = FollowerRosterList.title(row.name(), this::kind);
            String name = PaperKit.oneLine(font, title.name().getString(), room);
            text(graphics, font, theme, name, x, y, strong);
            if (title.kind() == null) {
                return x + font.width(name);
            }
            int kindX = x + font.width(name) + 6;
            if (room - (kindX - x) > 20) {
                String kind = PaperKit.oneLine(font, title.kind().getString(), room - (kindX - x));
                text(graphics, font, theme, kind, kindX, y, soft);
                return kindX + font.width(kind);
            }
            return x + font.width(name);
        }

        private Component placeText(@Nullable Vec3 pos) {
            if (pos == null) {
                return Component.translatable(TEXT + "unknown_place");
            }
            String coordinates = GoldExperienceLifeformText.coordinates(pos);
            return switch (row.place()) {
                case FORMING -> Component.translatable(TEXT + "place.forming", coordinates);
                case UNLOADED -> Component.translatable(TEXT + "place.unloaded", coordinates);
                default -> Component.literal(coordinates);
            };
        }

        List<Component> tooltip() {
            List<Component> lines = new ArrayList<>();
            lines.add(title());
            if (!row.source().getString().isEmpty()) {
                lines.add(Component.translatable(TEXT + "tooltip.source", row.source()));
            }
            Vec3 pos = screen.livePos(row, 1.0F);
            Component dimension = GoldExperienceLifeformText.dimensionName(row.dimension());
            String coordinates = pos != null ? GoldExperienceLifeformText.coordinates(pos) : "?";
            lines.add(switch (row.place()) {
                case HERE -> Component.translatable(TEXT + "tooltip.here", dimension, coordinates);
                case FORMING -> Component.translatable(TEXT + "tooltip.forming", dimension, coordinates);
                case ELSEWHERE -> Component.translatable(TEXT + "tooltip.elsewhere", dimension, coordinates);
                case UNLOADED -> Component.translatable(TEXT + "tooltip.unloaded", dimension, coordinates);
            });
            lines.add(GoldExperienceLifeformsScreen.holdsLine(screen.copyTicksLeft(row), screen.liveCounts(row),
                    GECreatedLifeformEffect.COUNTED_TICKS - screen.liveAge(row), row.lifeformPoints()));
            if (permanent()) {
                lines.add(Component.translatable(TEXT + "tooltip.permanent"));
            }
            return lines;
        }

        // the action first: a click on it is its own, never the row's
        @Override
        public List<? extends GuiEventListener> children() {
            return action.visible ? List.of(action, button) : List.of(button);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return action.visible ? List.of(button, action) : List.of(button);
        }

        private final class RowButton extends AbstractButton {
            private RowButton() {
                super(0, 0, 100, SLOT, Component.empty());
            }

            @Override
            public Component getMessage() {
                return title();
            }

            // picking a row only selects it: reverting and forgetting are the row's own buttons
            @Override
            public void onPress() {
            }

            // the row draws itself; the button only takes the focus and the keys
            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            }

            @Override
            protected void updateWidgetNarration(NarrationElementOutput output) {
                defaultButtonNarrationText(output);
            }
        }
    }

    private static void text(GuiGraphics graphics, Font font, HamonTheme theme, String text, int x, int y, int rgb) {
        HamonWindow.text(graphics, font, theme, Component.literal(text), x, y, rgb);
    }

    // a dart pointing where the lifeform is, turned from straight ahead (up) by the yaw
    private static void arrow(GuiGraphics graphics, float x, float y, float yaw, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(yaw));
        Matrix4f matrix = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        buffer.addVertex(matrix, 0.0F, -4.5F, 0.0F).setColor(color);
        buffer.addVertex(matrix, -3.5F, 3.5F, 0.0F).setColor(color);
        buffer.addVertex(matrix, 0.0F, 1.5F, 0.0F).setColor(color);
        buffer.addVertex(matrix, 3.5F, 3.5F, 0.0F).setColor(color);
        graphics.pose().popPose();
    }
}
