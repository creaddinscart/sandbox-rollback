package team.shit.sandboxrollback.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.shit.sandboxrollback.client.ClientUi;
import team.shit.sandboxrollback.client.RollbackScreen;

@Mixin(Minecraft.class)
public class MinecraftClientMixin {
    @Inject(method = "tick()V", at = @At("TAIL"), require = 0)
    private void sandboxrollback$keybind(CallbackInfo ci) {
        if (ClientUi.menuPressed() && ClientUi.currentScreen() == null) {
            ClientUi.openScreen(new RollbackScreen());
        }
    }
}
