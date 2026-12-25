package team.shit.sandboxrollback;

import com.mojang.serialization.Codec;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class StateBridge {
    public static final ProblemReporter REPORTER = ProblemReporter.DISCARDING;
    private static final Method INPUT_CREATE;
    private static final Method BLOCK_ENTITY_LOAD_STATIC;

    static {
        Method create = null;
        for (Method m : TagValueInput.class.getMethods()) {
            if (m.getName().equals("create") && m.getParameterCount() == 3
                    && m.getParameterTypes()[2] == CompoundTag.class
                    && m.getParameterTypes()[0] == ProblemReporter.class) {
                create = m;
                break;
            }
        }
        INPUT_CREATE = create;
        Method loadStatic = null;
        for (Method m : BlockEntity.class.getMethods()) {
            if (m.getName().equals("loadStatic") && m.getParameterCount() == 4
                    && m.getParameterTypes()[0] == BlockPos.class
                    && m.getParameterTypes()[1] == BlockState.class
                    && m.getParameterTypes()[2] == CompoundTag.class) {
                loadStatic = m;
                break;
            }
        }
        BLOCK_ENTITY_LOAD_STATIC = loadStatic;
    }

    private StateBridge() {
    }

    public static TagValueOutput output() {
        return TagValueOutput.createWithoutContext(REPORTER);
    }

    public static ValueInput input(Object provider, CompoundTag tag) {
        if (INPUT_CREATE == null) {
            return TagValueInput.create(REPORTER, (net.minecraft.core.HolderLookup.Provider) provider, tag);
        }
        try {
            return (ValueInput) INPUT_CREATE.invoke(null, REPORTER, provider, tag);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot create ValueInput", e);
        }
    }

    public static CompoundTag blockTag(Level level, BlockPos pos) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        tag.put("state", NbtUtils.writeBlockState(level.getBlockState(pos)));
        return tag;
    }

    public static void restoreBlock(Level level, CompoundTag tag) {
        BlockPos pos = new BlockPos(tag.getIntOr("x", 0), tag.getIntOr("y", 0), tag.getIntOr("z", 0));
        BlockState state = NbtUtils.readBlockState(
                level.registryAccess().lookupOrThrow(Registries.BLOCK), tag.getCompoundOrEmpty("state"));
        level.setBlock(pos, state, 3);
    }

    public static CompoundTag blockEntityTag(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return null;
        }
        TagValueOutput out = TagValueOutput.createWithoutContext(REPORTER);
        be.saveWithFullMetadata(out);
        CompoundTag tag = out.buildResult();
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        return tag;
    }

    public static void restoreBlockEntity(Level level, CompoundTag tag) {
        if (BLOCK_ENTITY_LOAD_STATIC == null) {
            return;
        }
        BlockPos pos = new BlockPos(tag.getIntOr("x", 0), tag.getIntOr("y", 0), tag.getIntOr("z", 0));
        BlockState state = level.getBlockState(pos);
        try {
            Object result = BLOCK_ENTITY_LOAD_STATIC.invoke(null, pos, state, tag, level.registryAccess());
            if (result instanceof BlockEntity be) {
                level.setBlockEntity(be);
            }
        } catch (Exception ignored) {
        }
    }

    public static CompoundTag playerTag(ServerPlayer player) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("x", player.getX());
        tag.putDouble("y", player.getY());
        tag.putDouble("z", player.getZ());
        tag.putFloat("yaw", player.getYRot());
        tag.putFloat("pitch", player.getXRot());
        tag.putFloat("health", player.getHealth());
        tag.putInt("food", player.getFoodData().getFoodLevel());
        tag.putFloat("saturation", player.getFoodData().getSaturationLevel());
        tag.putInt("xpLevel", player.experienceLevel);
        tag.putInt("totalXp", player.totalExperience);
        tag.putFloat("xpProgress", player.experienceProgress);
        tag.putString("gamemode", player.gameMode().getName());
        tag.put("inventory", stackListTag(player));
        return tag;
    }

    private static CompoundTag stackListTag(ServerPlayer player) {
        TagValueOutput out = output();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            out.store("s" + i, ItemStack.CODEC, player.getInventory().getItem(i));
        }
        ItemStack offhand = player.getInventory().getItem(net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND);
        out.store("offhand", ItemStack.CODEC, offhand);
        return out.buildResult();
    }

    public static void restorePlayer(ServerPlayer player, CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return;
        }
        player.setPos(tag.getDoubleOr("x", player.getX()), tag.getDoubleOr("y", player.getY()),
                tag.getDoubleOr("z", player.getZ()));
        player.setYRot(tag.getFloatOr("yaw", player.getYRot()));
        player.setXRot(tag.getFloatOr("pitch", player.getXRot()));
        player.setHealth(Math.max(1.0F, tag.getFloatOr("health", 20.0F)));
        player.getFoodData().setFoodLevel(tag.getIntOr("food", 20));
        player.getFoodData().setSaturation(tag.getFloatOr("saturation", 5.0F));
        player.experienceLevel = tag.getIntOr("xpLevel", 0);
        player.totalExperience = tag.getIntOr("totalXp", 0);
        player.experienceProgress = tag.getFloatOr("xpProgress", 0.0F);
        GameType mode = GameType.byName(tag.getStringOr("gamemode", "survival"));
        if (mode != null) {
            player.setGameMode(mode);
        }
        ValueInput in = input(player.level().registryAccess(), tag.getCompoundOrEmpty("inventory"));
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            Optional<ItemStack> stack = in.read("s" + i, ItemStack.CODEC);
            if (stack.isPresent()) {
                player.getInventory().setItem(i, stack.get());
            }
        }
        in.read("offhand", ItemStack.CODEC).ifPresent(
                item -> player.getInventory().setItem(net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND, item));
    }

    public static CompoundTag entityTag(Entity entity) {
        TagValueOutput out = output();
        entity.save(out);
        CompoundTag tag = out.buildResult();
        tag.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
        tag.putString("uuid", entity.getUUID().toString());
        return tag;
    }

    public static void restoreEntity(Level level, CompoundTag tag) {
        ValueInput in = input(level.registryAccess(), tag);
        Entity entity = EntityType.loadEntityRecursive(in, level, EntitySpawnReason.LOAD, EntityProcessor.NOP);
        if (entity != null && level instanceof ServerLevel serverLevel) {
            serverLevel.addFreshEntity(entity);
        }
    }

    public static CompoundTag worldTag(Level level) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("dayTime", level.getOverworldClockTime());
        tag.putFloat("rainLevel", level.getRainLevel(1.0F));
        tag.putFloat("thunderLevel", level.getThunderLevel(1.0F));
        return tag;
    }

    public static void restoreWorld(Level level, CompoundTag tag, boolean time, boolean weather) {
        if (tag == null) {
            return;
        }
        if (time) {
            invoke(level, "setDayTime", long.class, tag.getLongOr("dayTime", level.getOverworldClockTime()));
            invoke(level, "setOverworldClockTime", long.class, tag.getLongOr("dayTime", level.getOverworldClockTime()));
        }
        if (weather) {
            level.setRainLevel(tag.getFloatOr("rainLevel", 0.0F));
            level.setThunderLevel(tag.getFloatOr("thunderLevel", 0.0F));
        }
    }

    private static void invoke(Object target, String name, Class<?>[] types, Object... args) {
        try {
            Method m = target.getClass().getMethod(name, types);
            m.invoke(target, args);
        } catch (Exception ignored) {
        }
    }

    private static void invoke(Object target, String name, Class<?> one, Object arg) {
        invoke(target, name, new Class<?>[]{one}, arg);
    }

    private static void invoke(Object target, String name, Class<?> a, Class<?> b, Class<?> c, Class<?> d,
                               Object v1, Object v2, Object v3, Object v4) {
        invoke(target, name, new Class<?>[]{a, b, c, d}, v1, v2, v3, v4);
    }
}
