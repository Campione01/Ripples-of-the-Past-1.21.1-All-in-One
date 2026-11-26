package rotp.core.impl.stands.goldexperience.returneffect;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

final class SpellReturn {
    private static final String MOD_ID = "irons_spellbooks";
    private static final String PACKAGE = "io.redspace.ironsspellbooks.";
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private SpellReturn() {}

    static boolean matches(ItemStack stack) {
        return ModList.get().isLoaded(MOD_ID)
                && ScrollMarker.TYPE != null && ScrollMarker.TYPE.isInstance(stack.getItem());
    }

    @Nullable
    static LifeformReturnEffect.Cast begin(ReturnContext context, ItemStack source) {
        if (!hasLiveTarget(context) || !ModList.get().isLoaded(MOD_ID) || source.isEmpty()) {
            return null;
        }

        Bindings api = RuntimeBindings.INSTANCE;
        if (api == null) {
            return null;
        }

        try {
            Object container = api.getContainer.invoke(null, source);
            if (container == null) {
                return null;
            }
            Object data = api.getSpellAtIndex.invoke(container, 0);
            if (data == null) {
                return null;
            }
            Object spell = api.getSpell.invoke(data);
            int level = (int) api.getLevel.invoke(data);
            if (spell == null || level <= 0 || !(boolean) api.isEnabled.invoke(spell)) {
                return null;
            }

            String type = ((Enum<?>) api.getCastType.invoke(spell)).name();
            return switch (type) {
                case "INSTANT", "LONG", "CONTINUOUS" ->
                        SpellReturnCast.start(new MobCaster(context, api, spell, level), type.equals("CONTINUOUS"));
                default -> null;
            };
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            warnOnce(failure);
            return null;
        }
    }

    private static boolean hasLiveTarget(ReturnContext context) {
        Entity target = context.target();
        return target != null && target != context.lifeform() && target.isAlive() && target.level() == context.level()
                && context.lifeform().isAlive() && context.lifeform().level() == context.level();
    }

    static void warnOnce(Throwable failure) {
        Throwable cause = failure instanceof InvocationTargetException invocation && invocation.getCause() != null
                ? invocation.getCause() : failure;
        if (cause instanceof VirtualMachineError fatal) {
            throw fatal;
        }
        if (WARNED.compareAndSet(false, true)) {
            LogUtils.getLogger().warn("Could not run the Iron's Spells 'n Spellbooks return cast", cause);
        }
    }

    private static final class MobCaster implements SpellReturnCast.Caster {
        private final ReturnContext context;
        private final Bindings api;
        private final Object spell;
        private final int spellLevel;
        private final Object magic;
        private final Object castSource;
        private boolean started;

        private MobCaster(ReturnContext context, Bindings api, Object spell, int spellLevel)
                throws ReflectiveOperationException {
            this.context = context;
            this.api = api;
            this.spell = spell;
            this.spellLevel = spellLevel;
            // The return cast owns its clock independently of the mob's AI.
            magic = api.newMagicData.newInstance(true);
            castSource = api.mobSource.get(null);
        }

        @Override
        public boolean withAim(SpellReturnCast.Step step) throws ReflectiveOperationException {
            if (!hasLiveTarget(context)) {
                return false;
            }
            Mob mob = context.lifeform();
            Entity target = context.target();
            LivingEntity castTarget = target instanceof LivingEntity living ? living : null;
            LivingEntity previousTarget = mob.getTarget();
            try {
                if (previousTarget != castTarget) {
                    mob.setTarget(castTarget);
                    if (mob.getTarget() != castTarget) {
                        return false;
                    }
                }
                Vec3 center = target.getBoundingBox().getCenter();
                if (center.distanceToSqr(mob.getEyePosition()) > 1.0E-8) {
                    mob.lookAt(EntityAnchorArgument.Anchor.EYES, center);
                    mob.setYBodyRot(mob.getYRot());
                }
                return step.run();
            } finally {
                if (previousTarget != castTarget && mob.getTarget() != previousTarget) {
                    mob.setTarget(previousTarget);
                }
            }
        }

        @Override
        public boolean start() throws ReflectiveOperationException {
            Mob mob = context.lifeform();
            Level level = context.level();
            // Iron's MagicData initializes its synced state lazily.
            api.getSyncedData.invoke(magic);
            if (!(boolean) api.checkPreCast.invoke(spell, level, spellLevel, mob, magic) || !prepareMobCastData()) {
                return false;
            }
            int ticks = Math.max(0, (int) api.getCastTime.invoke(spell, spellLevel, mob));
            started = true;
            api.initiateCast.invoke(magic, spell, spellLevel, ticks, castSource, EquipmentSlot.MAINHAND.getName());
            api.preCast.invoke(spell, level, spellLevel, mob, magic);
            return true;
        }

        private boolean prepareMobCastData() throws ReflectiveOperationException {
            ResourceLocation id = (ResourceLocation) api.getSpellResource.invoke(spell);
            if (!MOD_ID.equals(id.getNamespace())) {
                return true;
            }

            Object data;
            switch (id.getPath()) {
                case "teleport", "frost_step", "blood_step" -> {
                    Vec3 destination = teleportDestination(id.getPath().equals("blood_step") ? 3 : 10);
                    if (destination == null) {
                        return false;
                    }
                    data = api.newTeleportData.newInstance(destination);
                }
                case "burning_dash" -> data = api.newDashData.newInstance();
                case "ray_of_siphoning" -> {
                    if (!(context.target() instanceof LivingEntity)) {
                        return true;
                    }
                    data = api.getEmptyCastData.invoke(spell);
                }
                default -> {
                    return true;
                }
            }
            api.setAdditionalCastData.invoke(magic, data);
            return true;
        }

        @Nullable
        private Vec3 teleportDestination(int distance) throws ReflectiveOperationException {
            Entity target = context.target();
            Mob mob = context.lifeform();
            Vec3 behind = target.position().subtract(Vec3.directionFromRotation(0, target.getYRot()).scale(distance));
            BlockPos anchor = BlockPos.containing(behind);
            var level = context.level();
            if (!level.hasChunkAt(anchor) || level.isOutsideBuildHeight(anchor)
                    || !level.getWorldBorder().isWithinBounds(anchor)) {
                return null;
            }
            Vec3 destination = (Vec3) api.solveTeleport.invoke(null, level, mob, anchor, behind);
            return level.noCollision(mob, mob.getBoundingBox().move(destination.subtract(mob.position())))
                    ? destination : null;
        }

        @Override
        public int advance() throws ReflectiveOperationException {
            api.handleCastDuration.invoke(magic);
            api.castTick.invoke(spell, context.level(), spellLevel, context.lifeform(), magic);
            return (int) api.getRemaining.invoke(magic);
        }

        @Override
        public void emit() throws ReflectiveOperationException {
            api.cast.invoke(spell, context.level(), spellLevel, context.lifeform(), castSource, magic);
        }

        @Override
        public void finish(boolean cancelled) throws ReflectiveOperationException {
            if (started) {
                started = false;
                api.castComplete.invoke(spell, context.level(), spellLevel, context.lifeform(), magic, cancelled);
            }
        }
    }

    static void verifyBindings(ClassLoader loader) throws ReflectiveOperationException {
        load(loader, "api.item.IScroll");
        new Bindings(loader);
    }

    private static Class<?> load(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(PACKAGE + name, false, loader);
    }

    private static final class ScrollMarker {
        private static final Class<?> TYPE = findType();

        private static Class<?> findType() {
            try {
                return load(SpellReturn.class.getClassLoader(), "api.item.IScroll");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                warnOnce(failure);
                return null;
            }
        }
    }

    private static final class RuntimeBindings {
        private static final Bindings INSTANCE = link();

        private static Bindings link() {
            try {
                return new Bindings(SpellReturn.class.getClassLoader());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                warnOnce(failure);
                return null;
            }
        }
    }

    private static final class Bindings {
        private final Method getContainer;
        private final Method getSpellAtIndex;
        private final Method getSpell;
        private final Method getLevel;
        private final Method isEnabled;
        private final Method getCastType;
        private final Method getCastTime;
        private final Method getSpellResource;
        private final Method getEmptyCastData;
        private final Field mobSource;
        private final Constructor<?> newMagicData;
        private final Constructor<?> newTeleportData;
        private final Constructor<?> newDashData;
        private final Method solveTeleport;
        private final Method getSyncedData;
        private final Method setAdditionalCastData;
        private final Method initiateCast;
        private final Method handleCastDuration;
        private final Method getRemaining;
        private final Method checkPreCast;
        private final Method preCast;
        private final Method castTick;
        private final Method cast;
        private final Method castComplete;

        private Bindings(ClassLoader loader) throws ReflectiveOperationException {
            Class<?> container = load(loader, "api.spells.ISpellContainer");
            Class<?> data = load(loader, "api.spells.SpellData");
            Class<?> spell = load(loader, "api.spells.AbstractSpell");
            Class<?> castType = load(loader, "api.spells.CastType");
            Class<?> castSource = load(loader, "api.spells.CastSource");
            Class<?> castData = load(loader, "api.spells.ICastData");
            Class<?> castDataSerializable = load(loader, "api.spells.ICastDataSerializable");
            Class<?> magic = load(loader, "api.magic.MagicData");
            Class<?> syncedData = load(loader, "capabilities.magic.SyncedSpellData");

            getContainer = method(container, "get", container, true, ItemStack.class);
            getSpellAtIndex = method(container, "getSpellAtIndex", data, false, int.class);
            getSpell = method(data, "getSpell", spell, false);
            getLevel = method(data, "getLevel", int.class, false);
            isEnabled = method(spell, "isEnabled", boolean.class, false);
            getCastType = method(spell, "getCastType", castType, false);
            getCastTime = method(spell, "getEffectiveCastTime", int.class, false, int.class, LivingEntity.class);
            getSpellResource = method(spell, "getSpellResource", ResourceLocation.class, false);
            getEmptyCastData = method(spell, "getEmptyCastData", castDataSerializable, false);
            enumConstant(castType, "INSTANT");
            enumConstant(castType, "LONG");
            enumConstant(castType, "CONTINUOUS");
            mobSource = enumConstant(castSource, "MOB");

            newMagicData = magic.getConstructor(boolean.class);
            newTeleportData = load(loader, "spells.ender.TeleportSpell$TeleportData").getConstructor(Vec3.class);
            newDashData = load(loader, "spells.fire.BurningDashSpell$BurningDashDirectionOverrideCastData")
                    .getConstructor();
            solveTeleport = method(load(loader, "spells.ender.TeleportSpell"), "solveTeleportDestination",
                    Vec3.class, true, Level.class, LivingEntity.class, BlockPos.class, Vec3.class);
            getSyncedData = method(magic, "getSyncedData", syncedData, false);
            setAdditionalCastData = method(magic, "setAdditionalCastData", void.class, false, castData);
            initiateCast = method(magic, "initiateCast", void.class, false, spell, int.class, int.class,
                    castSource, String.class);
            handleCastDuration = method(magic, "handleCastDuration", void.class, false);
            getRemaining = method(magic, "getCastDurationRemaining", int.class, false);

            Class<?>[] castArgs = {Level.class, int.class, LivingEntity.class, magic};
            checkPreCast = method(spell, "checkPreCastConditions", boolean.class, false, castArgs);
            preCast = method(spell, "onServerPreCast", void.class, false, castArgs);
            castTick = method(spell, "onServerCastTick", void.class, false, castArgs);
            cast = method(spell, "onCast", void.class, false,
                    Level.class, int.class, LivingEntity.class, castSource, magic);
            castComplete = method(spell, "onServerCastComplete", void.class, false,
                    Level.class, int.class, LivingEntity.class, magic, boolean.class);
        }

        private static Method method(Class<?> owner, String name, Class<?> result, boolean isStatic,
                Class<?>... parameters) throws NoSuchMethodException {
            Method method = owner.getMethod(name, parameters);
            if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic) {
                throw new NoSuchMethodException("Unexpected signature for " + method);
            }
            return method;
        }

        private static Field enumConstant(Class<?> owner, String name) throws NoSuchFieldException {
            Field field = owner.getField(name);
            if (!field.isEnumConstant() || field.getType() != owner) {
                throw new NoSuchFieldException(owner.getName() + "." + name);
            }
            return field;
        }
    }
}