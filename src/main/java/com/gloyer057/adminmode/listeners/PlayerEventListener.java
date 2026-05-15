package com.gloyer057.adminmode.listeners;

import com.gloyer057.adminmode.AdminModeMod;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.TypedActionResult;

import java.util.UUID;

/**
 * Слушатели событий игрока.
 * Если игрок в активной сессии админ-мода и НЕ имеет bypass-пермишона —
 * блокируем: установку/ломание блоков, взаимодействие с блоками/сущностями/предметами.
 *
 * Подбор предметов блокируется через PlayerPickupMixin (ItemEntity.onPlayerCollision).
 * Выброс предметов блокируется через PlayerDropItemMixin (PlayerEntity.dropItem).
 */
public class PlayerEventListener {

    public static void register() {

        // ── Ломание блоков (левый клик по блоку) ─────────────────────────────
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (isRestricted(player)) return ActionResult.FAIL;
            return ActionResult.PASS;
        });

        // ── Установка блоков / взаимодействие с блоками (правый клик) ─────────
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (isRestricted(player)) return ActionResult.FAIL;
            return ActionResult.PASS;
        });

        // ── Взаимодействие с предметом в руке (правый клик в воздухе) ─────────
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (isRestricted(player)) return TypedActionResult.fail(player.getStackInHand(hand));
            return TypedActionResult.pass(player.getStackInHand(hand));
        });

        // ── Взаимодействие с сущностями (правый клик по сущности) ────────────
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (isRestricted(player)) return ActionResult.FAIL;
            return ActionResult.PASS;
        });

        // Подбор предметов — см. PlayerPickupMixin (ItemEntity.onPlayerCollision)
        // Выброс предметов — см. PlayerDropItemMixin (PlayerEntity.dropItem)
    }

    /**
     * Возвращает true если игрок находится в активной сессии админ-мода
     * И не имеет bypass-пермишона.
     * На клиенте всегда возвращает false — вся логика только на сервере.
     */
    public static boolean isRestricted(PlayerEntity player) {
        // На клиенте SessionManager и LuckPerms недоступны
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) return false;
        if (!(player instanceof ServerPlayerEntity serverPlayer)) return false;
        UUID uuid = serverPlayer.getUuid();
        if (!AdminModeMod.SESSION_MANAGER.isActive(uuid)) return false;
        return !AdminModeMod.hasPermission(serverPlayer, "adminmode.bypass");
    }
}
