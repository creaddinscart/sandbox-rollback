package team.shit.sandboxrollback;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class RollbackHooks {
    private RollbackHooks() {
    }

    public static void onBlockChange(Level level, BlockPos pos, BlockState before, BlockState after) {
        RollbackEngine.INSTANCE.onBlockChange(level, pos, before, after);
    }

    public static void onPlayerDeath(ServerPlayer player) {
        RollbackEngine.INSTANCE.onPlayerDeath(player);
    }

    public static void onServerTick() {
        RollbackEngine.INSTANCE.tick();
    }

    public static void onCommandRegistration(CommandDispatcher<CommandSourceStack> dispatcher) {
        RollbackCommands.register(dispatcher);
    }
}
