package rotp.addons.softandwet;

import java.util.Map;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;

public final class SoftAndWetClips {
    private static final Map<String, Clip> CLIPS = Map.ofEntries(
            Map.entry("plunder", new Clip("plunder_shot")),
            Map.entry("plunder_spread", new Clip("plunder_spread")),
            Map.entry("plunder_redirect", new Clip("plunder_redirect")),
            Map.entry("bubble_pop", new Clip("bubble_pop")),
            Map.entry("bubble_pop_one", new Clip("bubble_pop")),
            Map.entry("bubble_recall", new Clip("bubble_recall")),
            Map.entry("shooting_mode", new Clip("shooting_mode_on")),
            Map.entry("shooting_aim", new Clip("shooting_aim")),
            Map.entry("explosive_bubble", new Clip("explosive_shot")),
            Map.entry("rapid_fire", new Clip("explosive_shot")),
            Map.entry("charged_bomb", new Clip("charged_bomb")),
            Map.entry("item_bubble", new Clip("item_bubble_throw")),
            Map.entry("go_beyond", new Clip("go_beyond")),
            Map.entry("water_shield", new Clip("water_shield")),
            Map.entry("encasement_bubble", new Clip("encase_create")),
            Map.entry("encase_self", new Clip("encase_self")),
            Map.entry("encase_float", new Clip("encase_self")),
            Map.entry("bubble_ladder", new Clip("bubble_ladder")),
            Map.entry("bubble_ladder_clear", new Clip("bubble_ladder")),
            Map.entry("encasement_strike", new Clip("encasement_strike")));

    private SoftAndWetClips() {}

    public static ActionAnimIdentifier forAbility(String ability) {
        return ActionAnimIdentifier.getOrCreate(CLIPS.get(ability).name(), false);
    }

    public static Map<String, Clip> clips() { return CLIPS; }

    public record Clip(String name) {}
}
