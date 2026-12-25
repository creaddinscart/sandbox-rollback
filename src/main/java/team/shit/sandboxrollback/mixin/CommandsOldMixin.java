package team.shit.sandboxrollback.mixin;

import com.mojang.brigadier.CommandDispatcher;
import java.lang.reflect.Method;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.shit.sandboxrollback.RollbackHooks;

@Mixin(Commands.class)
public class CommandsOldMixin {
    @Inject(method = "<init>(Lnet/minecraft/commands/Commands$CommandSelection;Lnet/minecraft/commands/CommandBuildContext;)V",
            at = @At("TAIL"), require = 0)
    private void sandboxrollback$registerOld(CallbackInfo ci) {
        try {
            Method method = Commands.class.getMethod("getDispatcher");
            Object dispatcher = method.invoke((Object) this);
            if (dispatcher instanceof CommandDispatcher<?> raw) {
                @SuppressWarnings("unchecked")
                CommandDispatcher<CommandSourceStack> typed = (CommandDispatcher<CommandSourceStack>) raw;
                RollbackHooks.onCommandRegistration(typed);
            }
        } catch (Exception ignored) {
        }
    }
}
