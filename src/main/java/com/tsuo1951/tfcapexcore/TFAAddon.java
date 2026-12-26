package com.tsuo1951.tfcapexcore;

import com.tsuo1951.tfcapexcore.integration.tfc.ApexOrePrefixes;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

import net.minecraft.data.recipes.FinishedRecipe;

import java.util.function.Consumer;

@GTAddon
@SuppressWarnings("unused")
public class TFAAddon implements IGTAddon {

    @Override
    public GTRegistrate getRegistrate() {
        return TerraFirmaApexCore.REGISTRATE;
    }

    @Override
    public void initializeAddon() {}

    @Override
    public String addonModId() {
        return TerraFirmaApexCore.MOD_ID;
    }

    @Override
    public void registerTagPrefixes() {
        ApexOrePrefixes.register();
    }

    @Override
    public void addRecipes(Consumer<FinishedRecipe> provider) {}

    @Override
    public void registerElements() {}
}
