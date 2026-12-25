package team.shit.sandboxrollback.mixin;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.shit.sandboxrollback.client.ClientUi;

@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin {
    @Shadow
    protected abstract <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderableWidget(T widget);

    @Inject(method = "init()V", at = @At("TAIL"), require = 0)
    private void sandboxrollback$deathButton(CallbackInfo ci) {
        DeathScreen self = (DeathScreen) (Object) this;
        this.addRenderableWidget(Button.builder(
                        Component.literal("Rewind Before Death"),
                        btn -> ClientUi.sendCommand("rollback death force"))
                .bounds(self.width / 2 - 110, self.height / 2 + 68, 220, 22).build());
    }
}
