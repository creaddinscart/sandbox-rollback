package team.shit.sandboxrollback.mixin;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.shit.sandboxrollback.client.ClientUi;
import team.shit.sandboxrollback.client.RollbackScreen;

@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin {
    @Shadow
    protected abstract <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderableWidget(T widget);

    @Inject(method = "init()V", at = @At("TAIL"), require = 0)
    private void sandboxrollback$pauseButton(CallbackInfo ci) {
        PauseScreen self = (PauseScreen) (Object) this;
        this.addRenderableWidget(Button.builder(
                        Component.literal("Sandbox Rollback"),
                        btn -> ClientUi.openScreen(new RollbackScreen()))
                .bounds(self.width / 2 - 102, self.height / 4 + 96, 204, 20).build());
    }
}
