package com.tsuo1951.tfcapexcore.common.data.materials;

import com.tsuo1951.tfcapexcore.TerraFirmaApexCore;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconSet;

public final class ApexMaterialsOverworldGen {

    public static Material Uranite;

    private ApexMaterialsOverworldGen() {}

    public static void register() {
        Uranite = new Material.Builder(TerraFirmaApexCore.id("uranite"))
                .ingot()
                .dust()
                .ore()
                .color(0x6FA82E)
                .iconSet(MaterialIconSet.RADIOACTIVE)
                .buildAndRegister();
    }
}
