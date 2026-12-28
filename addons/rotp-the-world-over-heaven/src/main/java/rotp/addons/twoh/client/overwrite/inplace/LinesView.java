package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.client.overwrite.inplace.LinesControl.Mode;
import rotp.addons.twoh.client.overwrite.inplace.LinesPatience.Gaze;
import rotp.addons.twoh.client.overwrite.inplace.LinesPlacement.Place;
import rotp.addons.twoh.client.overwrite.inplace.LinesPlacement.Seen;
import rotp.addons.twoh.client.overwrite.inplace.LinesPlacement.Side;
import rotp.addons.twoh.client.overwrite.inplace.LinesPlacement.Words;
import rotp.addons.twoh.client.overwrite.inplace.SentenceBreak.Measure;
import rotp.addons.twoh.client.overwrite.inplace.WordsLayout.Said;
import rotp.addons.twoh.client.overwrite.line.LineTarget;
import rotp.addons.twoh.client.overwrite.line.TruthLines;
import rotp.addons.twoh.client.overwrite.line.TruthLines.Presence;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.core.api.client.WorldOnScreen;
import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.util.functions.ClientUtil;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** One target with its words beside it, from when they come up until they have faded away. Client thread only. */
final class LinesView implements LinesControl.Host {
    /** Facts that take longer than this to come are dropped: words that come up late belong to nothing he does. */
    private static final int SETTLE_TICKS = 20;
    /** How far he can look at a block; its words are folded long before that when he leaves it behind. */
    private static final double SIGHT_BLOCKS = 64;
    /** How far a body is taken to reach out of its box, in blocks at its usual size: all round, and to the front (arms, a head). */
    private static final double BODY_ROUND = 0.15;
    private static final double BODY_FRONT = 0.4;
    private static final double THING_ROUND = 0.1;

    private final TruthLines source;
    private final LinesControl control;
    private final WordsPainter painter = new WordsPainter();
    private final SteadyPoint point = new SteadyPoint();
    private final LinesPatience patience = new LinesPatience();
    private final FightWatch fight = new FightWatch();
    private final StandWatch standWatch = new StandWatch();
    private final BodyPicture body = new BodyPicture();
    private final Map<Side, Neighbour> neighbours = Map.of(Side.RIGHT, new Neighbour(), Side.LEFT, new Neighbour());
    private final Measure measure = (text, style) ->
            Minecraft.getInstance().font.getSplitter().stringWidth(FormattedText.of(text, style));

    private WordsLayout layout = new WordsLayout(List.of(), 0);
    /** What the layout was made of; made anew when any of it is another. */
    private List<Said> laid = List.of();
    @Nullable
    private LineList laidList;
    private int laidWidth;
    private int laidHeight;
    /** How wide the words get with any row that can come up. */
    private float most;
    /** How wide a place they need: a row that is longer goes on below itself in it. */
    private int least;
    /** How wide they are, and while he chooses how wide they may get: left of the target they give way for that once. */
    private int width;
    private boolean laidChoosing;
    private Words words = new Words(0, 0, 0, 0, List.of());
    private boolean stale = true;

    @Nullable
    private Place place;
    private List<HudBox> others = List.of();
    private boolean inView = true;
    private boolean walled;
    private Gaze gaze = Gaze.TARGET;
    /** A tick has passed since what is looked at once a tick, but only as it is drawn, was looked at. */
    private boolean due = true;
    private long lastFrame;
    private int unsettledTicks;
    private int writtenTicks = LinesPatience.GONE_TICKS;
    private boolean folded;

    LinesView(TruthLines source) {
        this.source = source;
        this.control = new LinesControl(source, this);
        lookAbout();
    }

    /** What he does to the words goes there, unless they take nothing now. */
    @Nullable
    LinesControl control() {
        return folded || patience.blind() || !source.settled() ? null : control;
    }

    TruthLines source() {
        return source;
    }

    boolean isFolded() {
        return folded;
    }

    /** Whether they have come up; until then every button is his own. */
    boolean isUp() {
        return place != null;
    }

    /** Something was done to the words: they are laid out anew before they are drawn again. */
    void changed() {
        stale = true;
    }

    // ---------------------------------------------------------------------------------------------- life
    /** Once a client tick. Returns false once they fold away. */
    boolean tick() {
        if (folded) {
            return false;
        }
        source.tick();
        fight.tick();
        boolean calledBack = standWatch.calledBack();
        if (!source.settled()) {
            return !calledBack && ++unsettledTicks < SETTLE_TICKS;
        }
        unsettledTicks = 0;
        control.tick();
        stale = true;
        due = true;
        writtenTicks++;
        lookAbout();
        boolean choosing = control.mode() != Mode.ASLEEP || QuickStrip.isOpen();
        return !folded && !calledBack && !fight.struck() && (rewriting() || !fight.hit()) && patience.tick(inView && !walled, gaze,
                source.presence(), choosing, rewriting() || writtenTicks < LinesPatience.GONE_TICKS);
    }

    /** He is setting a value, or picking in the window: a hit does not fold the words away then, and they stand still. */
    private boolean rewriting() {
        return control.mode() == Mode.OPENED || picking();
    }

    private boolean picking() {
        return Minecraft.getInstance().screen instanceof PickWindow window && window.isOf(source);
    }

    /** They take nothing more and fade. The source ends with them. */
    void fold() {
        if (!folded) {
            folded = true;
            source.close();
        }
    }

    /** What changes too seldom to be looked for in every frame. */
    private void lookAbout() {
        ClientLevel level = Minecraft.getInstance().level;
        walled = switch (source.target()) {
            case LineTarget.Being being when level.getEntity(being.entityId()) instanceof Entity entity -> WorldOnScreen.walled(entity);
            case LineTarget.Blocks blocks -> WorldOnScreen.walled(level, blocks.pos());
            default -> false;
        };
        List<HudBox> now = new ArrayList<>(InPlaceHud.drawn(InPlaceHud.IDS));
        now.add(HudLayout.ref(HudRef.BOSS_BARS));
        now.add(HudLayout.ref(HudRef.EFFECTS));
        others = List.copyOf(now);
    }

    // ---------------------------------------------------------------------------------------------- the picture
    /**
     * @param makeWay something else stands in front of him for now: they fade, keep all he did to them, and come back after it
     * @return whether there is anything to see, now or later
     */
    boolean draw(GuiGraphics g, boolean makeWay) {
        long now = Util.getMillis();
        double passed = lastFrame == 0 ? 0 : now - lastFrame;
        lastFrame = now;
        if (!folded && source.settled()) {
            layOut(g.guiWidth(), g.guiHeight());
            stand(g.guiWidth(), g.guiHeight(), passed);
        }
        if (place == null) {
            return !folded;
        }
        double pixel = Minecraft.getInstance().getWindow().getGuiScale();
        double x = Math.round(point.x() * pixel) / pixel;
        double y = Math.round(point.y() * pixel) / pixel;
        HudBox box = new HudBox((int) x, (int) y, (int) Math.ceil(most), layout.height());
        try (Placement at = HudLayout.place(g, InPlaceHud.LINES, box)) {
            if (at.shown()) {
                g.pose().pushPose();
                g.pose().translate(x, y, 0);
                // the window he picks from stands where the words do
                boolean window = Minecraft.getInstance().screen instanceof PickWindow;
                painter.draw(g, patience.blind(), !folded && !window && !makeWay, now);
                g.pose().popPose();
            }
        }
        return !folded || painter.visible();
    }

    private void layOut(int screenWidth, int screenHeight) {
        boolean resized = screenWidth != laidWidth || screenHeight != laidHeight;
        if (!stale && !resized) {
            return;
        }
        stale = false;
        List<Said> said = control.said();
        if (said.equals(laid) && control.list() == laidList && !resized) {
            return;
        }
        float widest = LinesLook.widest(screenWidth);
        if (control.list() != laidList || resized) {
            most = Math.max(resized ? 0 : most, WordsLayout.room(control.list().all(), widest, measure));
        }
        boolean choosing = control.mode() != Mode.ASLEEP;
        if (choosing && place != null) {
            widest = Math.min(widest, place.room());
        }
        layout = WordsLayout.of(said, widest, screenHeight - LinesLook.FREE_TOP - LinesLook.FREE_BOTTOM_LEAST, measure);
        most = Math.max(most, layout.width());
        int now = (int) Math.ceil(layout.width());
        int enough = Math.min((int) Math.ceil(most), LinesLook.LEAST_ROOM);
        if (choosing) {
            int priced = (int) Math.ceil(WordsLayout.room(said.stream().map(Said::row).toList(), widest, measure));
            width = Math.max(laidChoosing ? width : enough, Math.max(now, priced));
        }
        else {
            width = now;
            least = Math.max(now, enough);
        }
        words = new Words((int) Math.ceil(most), least, width, layout.height(), layout.boxes());
        painter.set(layout);
        laid = said;
        laidList = control.list();
        laidChoosing = choosing;
        laidWidth = screenWidth;
        laidHeight = screenHeight;
    }

    /** They follow their target for as long as it is seen; while he sets a value they only make way for it. */
    private void stand(int screenWidth, int screenHeight, double passedMs) {
        LineTarget target = source.target();
        Area area = area(target);
        boolean somewhere = target instanceof LineTarget.Being || target instanceof LineTarget.Blocks;
        inView = !somewhere || area != null && area.within(screenWidth, screenHeight);
        boolean visible = inView && !walled;
        Side was = place == null ? null : place.side();
        LinesPlacement.Screen screen = new LinesPlacement.Screen(screenWidth, screenHeight, HudLayout.ref(HudRef.CROSSHAIR), others);
        Seen seen = area == null ? null : seen(target, area, screenHeight);
        if (place != null && rewriting()) {
            place = LinesPlacement.still(place, words, visible ? seen : null, screen);
        }
        else if (place == null || visible) {
            place = LinesPlacement.place(seen, words, place, screen, seen == null ? Set.of() : taken(target, seen, screen));
        }
        if (due) {
            gaze = gaze(target, visible ? seen : null, screen);
        }
        due = false;
        if (place.side() != was) {
            point.put(place.x(width), place.y());
            painter.appearAgain();
        }
        else {
            point.follow(place.x(width), place.y(), passedMs);
        }
    }

    /** The target by its own picture, or by its box when there is none. What only looks like something else is as large as that. */
    private Seen seen(LineTarget target, Area area, int screenHeight) {
        Entity entity = target instanceof LineTarget.Being being ? Minecraft.getInstance().level.getEntity(being.entityId()) : null;
        Area box = entity == null ? null : WorldOnScreen.of(entity);
        if (box == null) {
            return new Seen(area);
        }
        if (due) {
            body.take(entity, box, screenHeight);
        }
        List<Area> drawn = body.parts(box, screenHeight);
        List<Area> parts = drawn.isEmpty() ? List.of(area) : drawn;
        Area whole = LookRenderer.replaces(entity) ? drawn.stream().reduce(Area::with).orElse(box) : box;
        return LookRenderer.isSeenAsThing(entity) ? new Seen(whole.top(), parts) : Seen.body(whole, parts);
    }

    /** On which sides of the target another creature is where the words would stand. */
    private Set<Side> taken(LineTarget target, Seen seen, LinesPlacement.Screen screen) {
        Set<Side> taken = EnumSet.noneOf(Side.class);
        neighbours.forEach((side, neighbour) -> {
            if (due) {
                Place there = LinesPlacement.on(side, seen, words, place, screen);
                boolean covered = there != null && LinesPlacement.covers(there, words, creaturesAt(there, target));
                if (place == null) {
                    neighbour.begin(covered);
                }
                else {
                    neighbour.tick(covered);
                }
            }
            if (neighbour.isThere()) {
                taken.add(side);
            }
        });
        return taken;
    }

    /** By what a press would meet; the target itself also from farther off, and whoever passes in front of it. */
    private Gaze gaze(LineTarget target, @Nullable Seen seen, LinesPlacement.Screen screen) {
        double x = screen.width() / 2.0;
        double y = screen.height() / 2.0;
        LineTarget met = OverwritePress.PRESS.aimed();
        if (target instanceof LineTarget.Place || target instanceof LineTarget.Oneself || met != null && target.isSame(met)
                || seen != null && target instanceof LineTarget.Being && seen.parts().stream().anyMatch(part ->
                        x >= part.left() && x <= part.right() && y >= part.top() && y <= part.bottom())
                || Minecraft.getInstance().getCameraEntity() instanceof Entity eye
                        && LineTarget.of(eye.pick(SIGHT_BLOCKS, 1, false)) instanceof LineTarget.Blocks on
                        && cells(target).contains(on.pos())) {
            return Gaze.TARGET;
        }
        // a creature walks out from under the crosshair by itself: he does not look at the ground behind it then
        Area other = met == null || met instanceof LineTarget.Blocks && walksAbout(target) ? null : area(met);
        return other != null && LinesPlacement.covers(place, words, List.of(other)) ? Gaze.UNDER_THEM : Gaze.ELSEWHERE;
    }

    private static boolean walksAbout(LineTarget target) {
        return target instanceof LineTarget.Being being
                && Minecraft.getInstance().level.getEntity(being.entityId()) instanceof LivingEntity living
                && (WalkingForms.of(living) == null || WalkingForms.of(living).settled() == null);
    }

    /** All cells of the target: a door, a bed or a large chest has two, a creature has them only while it rests as a block. */
    private static List<BlockPos> cells(LineTarget target) {
        ClientLevel level = Minecraft.getInstance().level;
        return switch (target) {
            case LineTarget.Being being when level.getEntity(being.entityId()) instanceof Entity entity
                    && WalkingForms.of(entity) instanceof WalkingForm form -> form.cells();
            case LineTarget.Blocks blocks -> {
                BlockPos pos = blocks.pos();
                BlockState state = level.getBlockState(pos);
                yield state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                        ? List.of(pos, pos.relative(ChestBlock.getConnectedDirection(state)))
                        : WholeBlock.parts(WholeBlock.foot(pos, state), state).stream().map(WholeBlock.Part::pos).toList();
            }
            default -> List.of();
        };
    }

    /** The others he sees there. His own Stand is with him anywhere, and what he rides goes where he goes. */
    private List<Area> creaturesAt(Place there, LineTarget target) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        int x = there.x(words.width());
        List<Area> found = new ArrayList<>();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity && entity != ClientGlobals.playerStandEntity
                    && !(target instanceof LineTarget.Being being && being.entityId() == entity.getId())
                    && entity.getRootVehicle() != player.getRootVehicle()) {
                Area area = WorldOnScreen.of(entity);
                if (area != null && area.right() > x && area.left() < x + words.width() && area.bottom() > there.y()
                        && area.top() < there.y() + words.height() && !entity.isInvisibleTo(player) && !WorldOnScreen.walled(entity)) {
                    found.add(area);
                }
            }
        }
        return found;
    }

    /** Where a target is seen now; null for one that has no place in the picture. */
    @Nullable
    static Area area(LineTarget target) {
        ClientLevel level = Minecraft.getInstance().level;
        return switch (target) {
            case LineTarget.Being being when level.getEntity(being.entityId()) instanceof Entity entity -> WorldOnScreen.of(body(entity));
            case LineTarget.Blocks blocks -> WorldOnScreen.of(level, blocks.pos());
            default -> null;
        };
    }

    /** Its box, and what the picture of it has outside of that. */
    private static AABB body(Entity entity) {
        AABB box = WorldOnScreen.drawnBox(entity);
        if (!(entity instanceof LivingEntity living)) {
            return box.inflate(THING_ROUND);
        }
        double size = living.getScale();
        Vec3 front = Vec3.directionFromRotation(0, living.getPreciseBodyRotation(ClientUtil.partialTick(entity)));
        return box.inflate(BODY_ROUND * size, 0, BODY_ROUND * size)
                .expandTowards(front.x * BODY_FRONT * size, 0, front.z * BODY_FRONT * size);
    }

    // ---------------------------------------------------------------------------------------------- what the words ask for
    @Override
    public void close() {
        fold();
    }

    @Override
    public void openWindow(String line, String way) {
        // the answer to his touch has only what is about its target
        PacketDistributor.sendToServer(new OverwriteClientPayloads.PageRest());
        Minecraft.getInstance().setScreen(new PickWindow(source, line, way));
    }

    @Override
    public void steppedBack(boolean byHim) {
        TargetLines.steppedBack(byHim);
    }

    @Override
    public void refused(String row, @Nullable Component why) {
        painter.refused(row, Util.getMillis());
        if (why != null) {
            OwHud.say(why, true);
        }
    }

    @Override
    public void written(String line, boolean undone) {
        writtenTicks = 0;
        painter.written(line, undone, Util.getMillis());
    }

    /** The screen he picks from a grid in is theirs; any other one is something else he does. */
    boolean covered() {
        return Minecraft.getInstance().screen != null && !picking();
    }
}
