package com.miaddon;

import com.miaddon.modules.AutoMiner;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Clase principal del addon. Se registra con el entrypoint "meteor".
 */
public class AutoMinerAddon extends MeteorAddon {
    public static final Logger LOG = LoggerFactory.getLogger("AutoMiner");

    // Categoría propia que aparecerá en el menú de Meteor
    public static final Category CATEGORY = new Category("AutoMiner");

    @Override
    public void onInitialize() {
        LOG.info("Iniciando addon AutoMiner...");

        // Registrar el módulo
        Modules.get().add(new AutoMiner());
    }

    @Override
    public void onRegisterCategories() {
        // Registrar la categoría propia
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        // Paquete base del addon
        return "com.miaddon";
    }
}
