package pub.sandboxrollback.mixin;

import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pub.sandboxrollback.RollbackEngine;
import pub.sandboxrollback.RollbackHooks;

@Mixin(ServerLevel.class)
public class ServerLevelMixin {
    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V",
            at = @At("TAIL"), require = 0)
    private void sandboxrollback$tick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        RollbackEngine.INSTANCE.init(self.getServer());
        RollbackHooks.onServerTick();
    }
}
