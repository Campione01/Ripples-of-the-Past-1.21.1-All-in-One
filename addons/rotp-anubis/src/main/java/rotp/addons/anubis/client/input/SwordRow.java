package rotp.addons.anubis.client.input;

import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.BladeInfusion;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.Moving;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.stand.StandHands;
import rotp.addons.anubis.strike.Rests;
import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.api.skillbar.SkillBarExtraRowProvider;
import rotp.core.client.ClientGlobals;
import rotp.core.client.input.InputHandler;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The holder's own row of the core's skill bar: the next slots of their Stand's while that is out, else a row by itself. The only
 * class that knows how the bar wants a row.
 */
final class SwordRow implements SkillBarExtraRowProvider {
    /** Ahead of a row that belongs to a shape or a power: this one is there only while the sword is at hand. */
    static final int PRIORITY = 10;
    private static final Component TITLE = Component.translatable(key("title"));
    /** The press and its end may be on the way for different times, and the server counts what lies between them. */
    private static final int LATE_TICKS = 5;

    /**
     * @param power the name of the power that can go into the blade, null for none
     * @param canPay whether they have what that costs
     * @param powerLeft how much of its time in the blade is left, from 1 to 0; 0 while it is not in it
     * @param rests for each act how much of its rest is still to come, from 1 to 0
     */
    private record Shown(List<HolderAct> acts, boolean standIsOut, boolean sheathed, boolean taken, boolean standTakesIt,
            @Nullable String power, boolean canPay, float powerLeft, List<Float> rests) {}

    @Nullable
    private Shown shown;
    @Nullable
    private SkillBarExtraRow row;

    /** Asked every frame, so a row is made only when it says something else than the last one. */
    @Override
    @Nullable
    public SkillBarExtraRow row(Player player) {
        if (!(player instanceof LocalPlayer local)) {
            return null;
        }
        Held held = InputSetup.held(local);
        StandPower power = StandPower.get(local);
        BladeInfusion infusion = BladeInfusions.of(local);
        List<HolderAct> acts = held.row(power != null && power.hasPower(), infusion != null, BladeInfusions.runs(local));
        Shown now = new Shown(acts, standIsOut(), held.place() == Held.Place.SHEATHED, held.taken(),
                standIsOut() && StandHands.canHold(power, ClientGlobals.playerStandEntity) && !isPoint(local, held),
                infusion == null ? null : infusion.name(), infusion != null && infusion.canPay(local), BladeInfusions.shareLeft(local, 0),
                acts.stream().map(act -> Rests.shareLeft(local, act)).toList());
        if (!now.equals(shown)) {
            row = acts.isEmpty() ? null
                    : new SkillBarExtraRow(TITLE, IntStream.range(0, acts.size()).mapToObj(i -> slot(i, now)).toList(), now.standIsOut());
            shown = now;
        }
        return row;
    }

    /** The arms that come for one blow do not stay to hold anything. */
    private static boolean standIsOut() {
        StandEntity stand = ClientGlobals.playerStandEntity;
        return stand != null && !stand.isArmsOnlyMode();
    }

    /** The broken-off half has no grip a Stand could hold. */
    private static boolean isPoint(LocalPlayer player, Held held) {
        return held.hand() != null && Hosts.partOf(player.getItemInHand(held.hand())) == SwordPart.POINT;
    }

    private static SkillBarExtraRow.Slot slot(int index, Shown now) {
        HolderAct act = now.acts().get(index);
        boolean runs = now.powerLeft() > 0;
        String name = act == HolderAct.INFUSE ? now.power() : act.name().toLowerCase(Locale.ROOT);
        if (runs && now.power() != null && (act == HolderAct.PHASING || act == HolderAct.DRAW_SLASH)) {
            name = now.power() + "_" + name;
        }
        String picture = act == HolderAct.LEND && now.sheathed() ? "draw_for_stand" : name;
        boolean goesOn = act == HolderAct.INFUSE && runs;
        // One that goes on is lit all the same: the core dims no slot whose time runs.
        boolean usable = !now.taken() && !goesOn && (act != HolderAct.INFUSE || now.canPay()) && (act != HolderAct.LEND || now.standTakesIt());
        return new SkillBarExtraRow.Slot(AnubisAddon.id("textures/gui/row/" + picture + ".png"), Component.translatable(key(name)),
                now.rests().get(index), usable, () -> HeldActs.press(act, usedFor()), goesOn ? now.powerLeft() : 0);
    }

    /**
     * Whether the bar's key is still down, for an act that lasts. The core keeps its presses from the game, so the key itself is asked.
     * A slot can also be used by letting a key go: then the act gets the time it needs.
     */
    private static BooleanSupplier usedFor() {
        KeyMapping key = InputHandler.getInstance().vanillaKeybinds.useAbility;
        if (isHeldDown(key.getKey())) {
            return () -> isHeldDown(key.getKey());
        }
        int[] ticksLeft = {Moving.HOLD_TICKS + LATE_TICKS};
        return () -> ticksLeft[0]-- > 0;
    }

    /** Of the key or mouse button itself, whatever the game has been told of it. */
    static boolean isHeldDown(InputConstants.Key key) {
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (key.getType()) {
            case KEYSYM -> key != InputConstants.UNKNOWN && InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
    }

    private static String key(String name) {
        return "row." + AnubisAddon.MOD_ID + "." + name;
    }
}
