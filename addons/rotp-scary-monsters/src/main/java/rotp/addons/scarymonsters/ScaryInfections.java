package rotp.addons.scarymonsters;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurRelations;
import rotp.addons.scarymonsters.kind.DinosaurSources;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.addons.scarymonsters.state.ScaryInfectionData.Infection;
import rotp.core.api.stand.StandEffectResistanceEvent;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;

public final class ScaryInfections {
    public static final String DINOSAURIFY = "dinosaurify";
    private static final String WINDOW_TAG = "ScaryMonstersDinosaurify";
    private static final String CLOSES_TAG = "ClosesAt";

    private ScaryInfections() {}

    public static boolean canArm(ServerPlayer owner) {
        tickOwner(owner);
        StandPower power = StandPower.get(owner);
        return owner.isAlive() && power != null && ScaryMonstersAddon.isUser(owner)
                && !power.isAbilityOnCooldown(DINOSAURIFY) && !owner.getPersistentData().contains(WINDOW_TAG);
    }

    static boolean arm(ServerPlayer owner) {
        if (!canArm(owner)) return false;
        CompoundTag window = new CompoundTag();
        long resolve = StandPower.get(owner).getResolveLevel();
        long duration = ScaryMonstersConfig.ARMED_WINDOW_TICKS.get()
                + resolve * ScaryMonstersConfig.RESOLVE_WINDOW_TICKS.get();
        window.putLong(CLOSES_TAG, gameTime(owner) + duration);
        owner.getPersistentData().put(WINDOW_TAG, window);
        return true;
    }

    private static void tickOwner(ServerPlayer owner) {
        if (!owner.getPersistentData().contains(WINDOW_TAG)) return;
        CompoundTag window = owner.getPersistentData().getCompound(WINDOW_TAG);
        if (!window.contains(CLOSES_TAG) || gameTime(owner) < window.getLong(CLOSES_TAG)) return;
        owner.getPersistentData().remove(WINDOW_TAG);
        StandPower power = StandPower.get(owner);
        if (power != null && ScaryMonstersAddon.isUser(owner)) {
            int duration = ScaryMonstersConfig.INFECTION_COOLDOWN_TICKS.get();
            long remaining = duration - (gameTime(owner) - window.getLong(CLOSES_TAG));
            if (remaining > power.getAbilityCooldown(DINOSAURIFY)) {
                power.restoreAbilityCooldown(DINOSAURIFY, (int) remaining, duration);
            }
        }
    }

    private static long gameTime(ServerPlayer owner) {
        return owner.serverLevel().getServer().overworld().getGameTime();
    }

    @Nullable
    private static ServerPlayer meleeUser(DamageSource source) {
        if (source.is(ModDamageTypes.STAND_ATTACK)
                && source.getDirectEntity() instanceof ScaryMonstersStandEntity stand
                && stand.getUser() instanceof ServerPlayer standUser) return standUser;
        if (source.is(DamageTypes.PLAYER_ATTACK)
                && source.getDirectEntity() instanceof ServerPlayer player && source.getEntity() == player) return player;
        return null;
    }

    @Nullable
    private static ServerPlayer armedUser(DamageSource source) {
        ServerPlayer owner = meleeUser(source);
        if (owner == null || !owner.isAlive() || !ScaryMonstersAddon.isUser(owner)) return null;
        return isArmed(owner) ? owner : null;
    }

    static boolean isArmed(ServerPlayer owner) {
        CompoundTag window = owner.getPersistentData().getCompound(WINDOW_TAG);
        return window.contains(CLOSES_TAG) && gameTime(owner) < window.getLong(CLOSES_TAG);
    }

    static void onHit(LivingEntity target, DamageSource source) {
        if (!(target.level() instanceof ServerLevel level)) return;
        ServerPlayer owner = armedUser(source);
        if (owner != null) infect(level, owner, target);
    }

    static void infect(ServerLevel level, ServerPlayer owner, LivingEntity target) {
        if (!ScaryMonstersService.isEligibleVirusTarget(owner.getUUID(), target) || !virusReaches(target)) {
            return;
        }
        if (!target.isAlive() && !(target instanceof ServerPlayer && target.isDeadOrDying() && !target.isRemoved())) return;
        int duration = duration(target);
        ScaryInfectionData.get(level).infect(target.getUUID(), owner.getUUID(), duration);
        if (target.isAlive()) showCountdown(target, duration, StandEffectResistanceEvent.multiplier(target));
    }

    /**
     * Owner 2026-11-25: the virus leaves other mods' large creatures alone (Make Dinosaur's channel reaches them) unless
     * the server lets it ({@code virusModdedLarge}, {@code virusLargeAllow}); vanilla ones and players stay infectable.
     */
    public static boolean virusReaches(LivingEntity target) {
        if (DinosaurSources.size(target) != ScaryDinosaurType.LARGE || ScaryMonstersConfig.VIRUS_MODDED_LARGE.get()) {
            return true;
        }
        return "minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).getNamespace())
                || ScaryBosses.listed(ScaryMonstersConfig.VIRUS_LARGE_ALLOW, target.getType());
    }

    /**
     * Bite infection (design 0.6.6; the owner: 「常見小型6.25%，常見中型12.5%為基準即可，稀有度可以跨體型提高概率」): a landed hit of
     * an owner's dinosaur rolls its chance to put the virus on the target for its owner. Never a friend (the core's
     * relation), a boss, another mod's large creature (as the virus), a target already infected or a dinosaur.
     */
    public static void onBite(LivingEntity target, DamageSource source) {
        if (!(target.level() instanceof ServerLevel level) || !ScaryMonstersConfig.BITE_INFECTION.get()) return;
        if (!(source.getEntity() instanceof ScaryDinosaurEntity dinosaur) || source.getDirectEntity() != dinosaur
                || dinosaur.isPlayerControlled() || dinosaur.getOwnerUuid() == null || !target.isAlive()) {
            return;
        }
        UUID owner = dinosaur.getOwnerUuid();
        ScaryInfectionData data = ScaryInfectionData.get(level);
        if (data.get(target.getUUID()) != null || DinosaurRelations.isFriend(dinosaur, target)
                || !ScaryMonstersService.isEligibleVirusTarget(owner, target) || !virusReaches(target)) {
            return;
        }
        if (dinosaur.getRandom().nextDouble() * 100.0D >= biteChance(dinosaur.getKind(), dinosaur.getDinosaurType())) return;
        int duration = duration(target);
        data.infect(target.getUUID(), owner, duration);
        showCountdown(target, duration, StandEffectResistanceEvent.multiplier(target));
    }

    /** A dinosaur's bite chance in percent: its kind's own, else by its size plus its rarity's bonus; under the cap. */
    public static double biteChance(DinosaurKind kind, ScaryDinosaurType size) {
        Double own = kind.profile().infection();
        double chance = own != null ? own : switch (size) {
            case SMALL -> ScaryMonstersConfig.BITE_SMALL.get();
            case MEDIUM -> ScaryMonstersConfig.BITE_MEDIUM.get();
            case LARGE -> ScaryMonstersConfig.BITE_LARGE.get();
        } + switch (kind.profile().rarity()) {
            case COMMON -> 0.0D;
            case UNCOMMON -> ScaryMonstersConfig.BITE_UNCOMMON.get();
            case RARE -> ScaryMonstersConfig.BITE_RARE.get();
        };
        return Math.min(chance, ScaryMonstersConfig.BITE_CAP.get());
    }

    public static boolean possessOnLethalHit(ServerPlayer target, DamageSource source) {
        if (!target.isDeadOrDying()) return false;
        ServerPlayer killer;
        if (source.getEntity() instanceof ServerPlayer player) killer = player;
        else if (source.getEntity() instanceof ScaryMonstersStandEntity stand
                && stand.getUser() instanceof ServerPlayer standUser) killer = standUser;
        else killer = meleeUser(source);
        if (killer == null || !ScaryMonstersAddon.isUser(killer)) return false;
        Infection infection = ScaryInfectionData.get(target.serverLevel()).get(target.getUUID());
        if (infection == null || !ScaryMonstersService.isEligibleVirusTarget(infection.owner(), target)) return false;
        target.setHealth(Math.min(1.0F, target.getMaxHealth()));
        ScaryMonstersService.convert(infection.owner(), target);
        if (!target.isSpectator() || ScaryMonstersAddon.state(target).possessedDinosaur() == null) {
            target.setHealth(0.0F);
            return false;
        }
        cancelTarget(target);
        return true;
    }

    /** D4C's optional item tag for the individual parts, eye bundle and complete corpse. */
    public static final TagKey<Item> SAINT_CORPSE_PARTS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_parts"));

    private static final ResourceLocation LEFT_EYE =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_left_eye");
    private static final ResourceLocation RIGHT_EYE =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_right_eye");
    private static final ResourceLocation EYE_BUNDLE =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_eye_bundle");
    private static final ResourceLocation COMPLETE_CORPSE =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "complete_saint_corpse");
    private static final Set<String> CORPSE_PARTS = Set.of("saint_corpse_heart", "saint_corpse_ears",
            LEFT_EYE.getPath(), RIGHT_EYE.getPath(), "saint_corpse_head", "saint_corpse_left_arm",
            "saint_corpse_right_arm", "saint_corpse_legs", "saint_corpse_thorax", "saint_corpse_spine");

    private static final ResourceLocation ABSORBED_CORPSE =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
    private static final ResourceLocation HELD_CORPSE = ABSORBED_CORPSE.withPath("held_saint_corpse");

    /** A Saint's Corpse item by D4C's optional tag or its known item IDs. */
    public static boolean isCorpsePart(ItemStack stack) {
        return !stack.isEmpty()
                && (stack.is(SAINT_CORPSE_PARTS) || isCorpsePart(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }

    /**
     * Counts distinct parts carried or absorbed. A held bundle contributes both eyes, and a held complete corpse
     * contributes all ten. The absorbed attachment contains individual part IDs.
     */
    public static int distinctCorpseParts(Collection<ResourceLocation> held, Collection<?> absorbed) {
        Set<ResourceLocation> parts = new HashSet<>();
        for (ResourceLocation id : held) {
            if (COMPLETE_CORPSE.equals(id)) return CORPSE_PARTS.size();
            if (EYE_BUNDLE.equals(id)) {
                parts.add(LEFT_EYE);
                parts.add(RIGHT_EYE);
            }
            else if (isIndividualCorpsePart(id)) parts.add(id);
        }
        for (Object entry : absorbed) {
            if (entry instanceof ResourceLocation id && isIndividualCorpsePart(id)) parts.add(id);
        }
        return parts.size();
    }

    private static Collection<?> absorbedCorpse(ServerPlayer player) {
        AttachmentType<?> type = NeoForgeRegistries.ATTACHMENT_TYPES.get(ABSORBED_CORPSE);
        return type != null && player.getExistingDataOrNull(type) instanceof Collection<?> absorbed ? absorbed : List.of();
    }

    public static boolean isCorpsePart(ResourceLocation id) {
        return COMPLETE_CORPSE.equals(id) || EYE_BUNDLE.equals(id) || isIndividualCorpsePart(id);
    }

    private static boolean isIndividualCorpsePart(ResourceLocation id) {
        return "rotp_d4c".equals(id.getNamespace()) && CORPSE_PARTS.contains(id.getPath());
    }

    public static int playerDuration(int parts) {
        return (int) Math.min(Integer.MAX_VALUE, ScaryMonstersConfig.PLAYER_VIRUS_TICKS.get()
                + (long) parts * ScaryMonstersConfig.CORPSE_PART_VIRUS_TICKS.get());
    }

    private static int duration(LivingEntity target) {
        if (!(target instanceof ServerPlayer player)) {
            int longest = ScaryDinosaurType.byMaxHealth(target.getMaxHealth()).settings().virusTicks().get();
            double health = Mth.clamp((double) target.getHealth() / target.getMaxHealth(),
                    ScaryMonstersConfig.MOB_VIRUS_HEALTH_FLOOR.get(), 1.0D);
            return (int) Math.ceil(longest * health);
        }
        List<ResourceLocation> held = new ArrayList<>();
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (isCorpsePart(stack)) held.add(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }
        // A published part can leave between scans. Never add an unverified pickup to a published set.
        AttachmentType<?> type = NeoForgeRegistries.ATTACHMENT_TYPES.get(HELD_CORPSE);
        if (type != null && player.getExistingDataOrNull(type) instanceof Set<?> published) {
            ItemStack cursor = player.containerMenu.getCarried();
            if (!cursor.isEmpty()) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(cursor.getItem());
                if (isIndividualCorpsePart(id)) held.add(id);
            }
            published = stillHeld(published, held, absorbedCorpse(player));
            return playerDuration(distinctCorpseParts(List.of(), published));
        }
        return playerDuration(distinctCorpseParts(held, absorbedCorpse(player)));
    }

    private static Set<?> stillHeld(Set<?> published, List<ResourceLocation> held, Collection<?> absorbed) {
        if (held.contains(COMPLETE_CORPSE)) return published;
        Set<Object> current = new HashSet<>(absorbed);
        current.addAll(held);
        if (held.contains(EYE_BUNDLE)) {
            current.add(LEFT_EYE);
            current.add(RIGHT_EYE);
        }
        current.retainAll(published);
        return current;
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayer owner : server.getPlayerList().getPlayers()) tickOwner(owner);
        ScaryInfectionData data = ScaryInfectionData.get(server.overworld());
        for (UUID targetId : data.targets()) {
            Infection infection = data.get(targetId);
            LivingEntity target = loadedTarget(server, targetId);
            if (infection != null && target != null) tickTarget(data, target, infection);
        }
    }

    private static void tickTarget(ScaryInfectionData data, LivingEntity target, Infection infection) {
        if (!ScaryMonstersService.canConvert(infection.owner(), target)) {
            cancelTarget(target);
            return;
        }
        double rate = StandEffectResistanceEvent.multiplier(target);
        double elapsed = infection.elapsed() + rate;
        int duration = target instanceof ServerPlayer && infection.duration() > 0
                ? infection.duration() : duration(target);
        double remaining = duration - elapsed;
        if (remaining <= 0) {
            cancelTarget(target);
            ScaryMonstersService.convert(infection.owner(), target);
        }
        else {
            data.updateElapsed(target.getUUID(), infection.owner(), elapsed, duration);
            showCountdown(target, remaining, rate);
        }
    }

    private static void showCountdown(LivingEntity target, double remaining, double rate) {
        int ticks = (int) Math.ceil(remaining / rate);
        var effect = ScaryMonstersAddon.DINOSAUR_INFECTION;
        MobEffectInstance current = target.getEffect(effect);
        if (current == null || current.getDuration() != ticks) {
            target.forceAddEffect(new MobEffectInstance(effect, ticks, 0, false, true,
                    target instanceof ServerPlayer), null);
        }
    }

    /** Clears a pending dinosaur infection on the server, including its countdown effect. */
    public static void cancelTarget(LivingEntity target) {
        if (target.level() instanceof ServerLevel level) {
            ScaryInfectionData.get(level).remove(target.getUUID());
            target.removeEffect(ScaryMonstersAddon.DINOSAUR_INFECTION);
        }
    }

    static void clearWindow(ServerPlayer owner) {
        owner.getPersistentData().remove(WINDOW_TAG);
    }

    public static void cancelOwner(ServerPlayer owner) {
        clearWindow(owner);
        ScaryInfectionData data = ScaryInfectionData.get(owner.serverLevel());
        for (UUID target : data.removeOwnedBy(owner.getUUID())) {
            LivingEntity loaded = loadedTarget(owner.server, target);
            if (loaded != null) loaded.removeEffect(ScaryMonstersAddon.DINOSAUR_INFECTION);
        }
    }

    @Nullable
    private static LivingEntity loadedTarget(MinecraftServer server, UUID target) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(target) instanceof LivingEntity living) return living;
        }
        return null;
    }

    static void reconcileEffect(LivingEntity target, ServerLevel level) {
        if (target.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION)
                && ScaryInfectionData.get(level).get(target.getUUID()) == null) {
            target.removeEffect(ScaryMonstersAddon.DINOSAUR_INFECTION);
        }
    }

    static boolean revertLookedAt(ServerPlayer owner, @Nullable LivingEntity dinosaur) {
        ScaryInfectionData data = ScaryInfectionData.get(owner.serverLevel());
        Vec3 eye = owner.getEyePosition();
        Vec3 look = owner.getLookAngle().normalize();
        double nearest = dinosaur == null ? 80.0D : dinosaur.position().subtract(eye).dot(look);
        LivingEntity best = null;
        for (LivingEntity target : owner.serverLevel().getEntitiesOfClass(LivingEntity.class,
                owner.getBoundingBox().inflate(80.0D), entity -> {
                    Infection infection = data.get(entity.getUUID());
                    return entity.isAlive() && infection != null && owner.getUUID().equals(infection.owner());
                })) {
            Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
            double along = to.dot(look);
            if (along > 0.0D && along <= nearest && to.subtract(look.scale(along)).lengthSqr() <= 9.0D) {
                best = target;
                nearest = along;
            }
        }
        if (best == null) return false;
        cancelTarget(best);
        return true;
    }
}
