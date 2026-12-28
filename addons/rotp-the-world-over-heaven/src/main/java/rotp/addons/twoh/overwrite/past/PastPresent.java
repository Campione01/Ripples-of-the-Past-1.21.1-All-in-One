package rotp.addons.twoh.overwrite.past;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.past.PastDeed.Cause;
import rotp.addons.twoh.overwrite.past.PastDeed.Converted;
import rotp.addons.twoh.overwrite.past.PastSubject.Live;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandPower;

/** What the game itself keeps of a being: read from it each time, and told like the entries of its past. */
final class PastPresent {
    /** What a rewrite says, and the words that the game's own state is told in while it shows that. */
    private static final Map<String, Set<String>> SHOWN_AS = Map.of(
            PastOption.AGE_YOUNG.id(), Set.of(PastForm.AGE_CHILD.id()),
            PastOption.AGE_GROWN.id(), Set.of(PastForm.AGE_ADULT.id(), PastForm.AGE_BRED.id()),
            PastOption.AGE_NOT_BRED.id(), Set.of(PastForm.AGE_ADULT.id()));
    /** What says that there is nothing, for which the game shows nothing either. */
    private static final Set<String> NOTHING = Set.of(PastOption.TRADE_FORGOTTEN.id());

    private PastPresent() {}

    /** All that the game shows of a being by itself, each on its line. */
    static Map<PastSubject, PastFact> all(LivingEntity being, ServerPlayer reader) {
        var lines = new LinkedHashMap<PastSubject, PastFact>();
        if (being instanceof Mob mob) {
            lines.put(Live.ORIGIN.subject(), origin(mob));
            lines.put(Live.OWNER.subject(), master(mob));
            lines.put(Live.NAME.subject(), name(mob));
            converted(mob).ifPresent(change -> lines.put(Live.CONVERSION.subject(), conversion(change)));
            if (PastGrudge.canHold(mob)) {
                lines.put(Live.GRUDGE.subject(), grudge(mob).orElseGet(PastOption.GRUDGE_NEVER::fact));
            }
            if (mob instanceof AbstractVillager trader) trade(trader).ifPresent(trade -> lines.put(Live.TRADE.subject(), trade));
            age(mob).ifPresent(age -> lines.put(Live.AGE.subject(), age));
            if (rider(mob).who().isPresent()) lines.put(Live.RIDING.subject(), rider(mob));
            if (!PastLeash.of(mob).isNone()) lines.put(Live.LEASH.subject(), leash(mob));
        } else if (being instanceof Player && being != reader) {
            // Nobody says of themselves that they never were.
            lines.put(Live.ORIGIN.subject(), PastForm.ORIGIN_HERE.fact());
        }
        stand(being).ifPresent(stand -> lines.put(Live.STAND.subject(), stand));
        race(being).ifPresent(race -> lines.put(Live.RACE.subject(), race));
        return lines;
    }

    /**
     * Whether a line still shows what was written over it: by now somebody may have tamed it again, or given it another name.
     *
     * @param shown null when the game shows nothing there
     */
    static boolean isStill(PastFact written, @Nullable PastFact shown) {
        return switch (written.kind()) {
            case OWNER -> shown != null && written.sameWho(shown);
            case NAME -> shown != null && written.sameThing(shown);
            // It can have let go by itself.
            case GRUDGE -> shown != null && (shown.who().isEmpty() || written.sameWho(shown));
            case RIDING -> written.who().isEmpty() ? shown == null : shown != null && written.sameWho(shown);
            case VILLAGER, AGE -> shown == null ? NOTHING.contains(written.form())
                    : SHOWN_AS.getOrDefault(written.form(), Set.of(written.form())).contains(shown.form());
            default -> true;
        };
    }

    /** The Stand it has now. How it came by it only its past knows. */
    static Optional<PastFact> stand(LivingEntity being) {
        return StandPower.getOptional(being).flatMap(StandPower::getStandInstance)
                .map(stand -> PastForm.POWERS_HAS.fact().thing(PastTold.standName(stand.getStandId())));
    }

    /** What it is or has learned beside a Stand. */
    static Optional<PastFact> race(LivingEntity being) {
        PlayerPower power = PlayerPower.getOptional(being).orElse(null);
        PlayerPowerType<?> path = power == null ? null : power.getPowerType();
        return path == null ? Optional.empty() : Optional.of(PastForm.ofPower(path.getId().getPath()).fact().thing(path.getName(power)));
    }

    /** Where it comes from, as far as the game keeps that. Who built it only its past knows. */
    static PastFact origin(Mob mob) {
        MobSpawnType way = mob.getSpawnType();
        return (mob instanceof IronGolem golem && golem.isPlayerCreated() ? PastForm.ORIGIN_BUILT : MobSpawnType.isSpawner(way) ? PastForm.ORIGIN_CAGE
                : way == MobSpawnType.BREEDING ? PastForm.ORIGIN_BORN : PastForm.ORIGIN_HERE).fact();
    }

    /** What has changed it, when it still shows that and its past has no entry of it. */
    static Optional<Converted> converted(Mob mob) {
        if (ConversionService.concerns(mob.getServer(), mob.getUUID())) return Optional.of(converted(mob.getType(), Cause.CHANGED));
        if (mob instanceof ZombieVillager) return Optional.of(converted(EntityType.VILLAGER, Cause.BITTEN));
        return mob instanceof Creeper creeper && creeper.isPowered() ? Optional.of(converted(EntityType.CREEPER, Cause.STRUCK)) : Optional.empty();
    }

    private static Converted converted(EntityType<?> former, Cause cause) {
        return new Converted(BuiltInRegistries.ENTITY_TYPE.getKey(former), cause, Optional.empty());
    }

    static PastFact conversion(Converted change) {
        return (switch (change.cause()) {
            case BITTEN -> PastForm.CONVERSION_BITTEN;
            case DROWNED -> PastForm.CONVERSION_DROWNED;
            case STRUCK -> PastForm.CONVERSION_STRUCK;
            case CHANGED -> PastForm.CONVERSION_CHANGED;
            case CURED -> PastForm.CONVERSION_CURED;
            case GROWN -> PastForm.CONVERSION_GROWN;
        }).fact().thing(BuiltInRegistries.ENTITY_TYPE.get(change.former()).getDescription());
    }

    /** Empty for a kind that is never young. */
    static Optional<PastFact> age(Mob mob) {
        if (PastAge.canBecome(mob, false)) return Optional.of(PastForm.AGE_CHILD.fact());
        if (mob instanceof AgeableMob ageable && ageable.getAge() > 0) return Optional.of(PastForm.AGE_BRED.fact());
        return PastAge.canBecome(mob, true) ? Optional.of(PastForm.AGE_ADULT.fact()) : Optional.empty();
    }

    static PastFact grudge(MinecraftServer server, UUID foe) {
        return PastForm.GRUDGE_HOLDS.fact().by(PastBeing.named(server, foe));
    }

    /** Empty when it is after nobody. */
    static Optional<PastFact> grudge(Mob mob) {
        return PastGrudge.of(mob).foe().map(foe -> grudge(mob.getServer(), foe));
    }

    static PastFact master(Mob mob) {
        return PastTies.masterOf(mob).map(id -> PastForm.OWNER_SOMEBODY.fact().by(PastBeing.named(mob.getServer(), id)))
                .orElseGet(PastForm.OWNER_NONE::fact);
    }

    static PastFact name(LivingEntity being) {
        Component name = being.getCustomName();
        return name == null ? PastForm.NAME_NEVER.fact() : PastForm.NAME_CALLED.fact().thing(name);
    }

    static PastFact rider(LivingEntity being) {
        return being.getPassengers().stream().filter(LivingEntity.class::isInstance).findFirst()
                .map(rider -> PastForm.RIDING_CARRIES.fact().by(PastBeing.of(rider))).orElseGet(PastOption.RIDING_NO_ONE::fact);
    }

    static PastFact leash(Mob mob) {
        PastLeash leash = PastLeash.of(mob);
        return leash.isNone() ? PastOption.LEASH_UNTIED.fact()
                : leash.holder().map(id -> PastForm.LEASH_HELD.fact().by(PastBeing.named(mob.getServer(), id))).orElseGet(PastForm.LEASH_POST::fact);
    }

    /** Those who hear of what happens to somebody. */
    static List<Villager> villagers(LivingEntity around) {
        double blocks = PastRules.current().reach().kinBlocks();
        return around.level().getEntitiesOfClass(Villager.class, around.getBoundingBox().inflate(blocks), Villager::isAlive);
    }

    /** What a trader deals in; empty for one that has not taken anything up, or not since that was forgotten. */
    static Optional<PastFact> trade(AbstractVillager trader) {
        if (!(trader instanceof Villager) && PastTrade.of(trader).offers().isEmpty()) return Optional.empty();
        Component craft = trader.getType().getDescription();
        if (trader instanceof Villager villager) {
            VillagerProfession profession = villager.getVillagerData().getProfession();
            if (profession == VillagerProfession.NONE || profession == VillagerProfession.NITWIT) return Optional.empty();
            ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
            boolean ofTheGame = id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
            craft = Component.translatable(trader.getType().getDescriptionId() + "." + (ofTheGame ? "" : id.getNamespace() + ".") + id.getPath());
        }
        return Optional.of(PastForm.TRADE_CRAFT.fact().thing(craft));
    }
}
