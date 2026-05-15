package com.gloyer057.adminmode.mixin;

import com.gloyer057.adminmode.listeners.PlayerEventListener;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Блокирует выброс предметов (клавиша Q) для игрока в админ-моде.
 * Перехватываем dropItem(ItemStack, boolean, boolean) — это финальный метод
 * который вызывается при любом выбросе: Q, shift+Q, выброс из инвентаря.
 */
@Mixin(PlayerEntity.class)
public class PlayerDropItemMixin {

    // Перехватываем трёхаргументный dropItem — он вызывается всегда
    @Inject(
        method = "dropItem(Lnet/minecraft/item/ItemStack;ZZ)Lnet/minecraft/entity/ItemEntity;",
        at = @At("HEAD"),
        cancellable = true
    )
    private void adminmode$blockDrop(ItemStack stack, boolean throwRandomly, boolean retainOwnership,
                                     CallbackInfoReturnable<ItemEntity> cir) {
        PlayerEntity self = (PlayerEntity) (Object) this;
        if (PlayerEventListener.isRestricted(self)) {
            cir.setReturnValue(null);
        }
    }
}
