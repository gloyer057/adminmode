package com.gloyer057.adminmode.mixin;

import com.gloyer057.adminmode.listeners.PlayerEventListener;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin на ItemEntity.onPlayerCollision — блокирует подбор предметов
 * только для конкретного игрока в админ-моде без bypass.
 * На клиенте isRestricted() всегда возвращает false — безопасно.
 */
@Mixin(ItemEntity.class)
public class PlayerPickupMixin {

    @Inject(method = "onPlayerCollision", at = @At("HEAD"), cancellable = true)
    private void adminmode$blockPickup(PlayerEntity player, CallbackInfo ci) {
        if (PlayerEventListener.isRestricted(player)) {
            ci.cancel();
        }
    }
}
