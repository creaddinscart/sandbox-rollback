package team.shit.sandboxrollback.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.shit.sandboxrollback.RollbackHooks;

@Mixin(Commands.class)
public class CommandsNewMixin {
    @Inject(method = "registerVanillaCommands(Lcom/mojang/brigadier/CommandDispatcher;Lnet/minecraft/commands/Commands$CommandSelection;Lnet/minecraft/commands/CommandBuildContext;)V",
            at = @At("TAIL"), require = 0)
    private static void sandboxrollback$registerNew(CommandDispatcher<CommandSourceStack> dispatcher,
                                                    Commands.CommandSelection selection,
                                                    CommandBuildContext context, CallbackInfo ci) {
        RollbackHooks.onCommandRegistration(dispatcher);
    }
}
