package rotp.core.impl.stands.goldexperience.client;

import java.util.List;
import java.util.stream.Stream;

import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;

final class GoldExperienceDiscoveryLook {
    private List<String> requestedIds = List.of();

    boolean start(Stream<String> matchingIds, GoldExperienceLifeformState state) {
        requestedIds = matchingIds.filter(id -> !state.hasMetLifeform(id)).toList();
        return !requestedIds.isEmpty();
    }

    boolean confirm(GoldExperienceLifeformState state) {
        if (requestedIds.stream().noneMatch(id -> state.hasMetLifeform(id) && state.isNewUnseen(id))) {
            return false;
        }
        reset();
        return true;
    }

    void reset() {
        requestedIds = List.of();
    }
}
