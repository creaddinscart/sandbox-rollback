package team.shit.sandboxrollback.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.shit.sandboxrollback.RollbackHooks;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {
    @Inject(method = "die(Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At("HEAD"), require = 0)
    private void sandboxrollback$recordDeath(DamageSource source, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            RollbackHooks.onPlayerDeath(player);
        }
    }
}
