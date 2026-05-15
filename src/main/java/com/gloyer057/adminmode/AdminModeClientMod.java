package com.gloyer057.adminmode;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Клиентская точка входа — намеренно пустая.
 * Мод не имеет клиентской логики, но должен присутствовать
 * чтобы Fabric не пытался загружать серверный entrypoint на клиенте.
 */
@Environment(EnvType.CLIENT)
public class AdminModeClientMod implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Клиентская сторона не требует инициализации.
        // Вся логика мода работает только на сервере.
    }
}
