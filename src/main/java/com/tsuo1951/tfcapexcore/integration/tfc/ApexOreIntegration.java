package com.tsuo1951.tfcapexcore.integration.tfc;

import com.tsuo1951.tfcapexcore.TerraFirmaApexCore;

import com.gregtechceu.gtceu.api.data.chemical.material.ItemMaterialData;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.data.worldgen.WorldGenLayers;
import com.gregtechceu.gtceu.api.data.worldgen.ores.OrePlacer;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Mod.EventBusSubscriber(modid = TerraFirmaApexCore.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ApexOreIntegration {

    // OrePlacer caches by ChunkPos, so sharing one between saves or dimensions is unsafe.
    private static final Map<ServerLevel, OrePlacer> PLACERS = new ConcurrentHashMap<>();

    private ApexOreIntegration() {}

    @SubscribeEvent
    public static void features(RegisterEvent event) {
        if (ModList.get().isLoaded("tfc")) {
            event.register(Registries.FEATURE, TerraFirmaApexCore.id("gt_veins"), Veins::new);
        }
    }

    @SubscribeEvent
    public static void packs(AddPackFindersEvent event) {
        if (ModList.get().isLoaded("tfc")) {
            ApexOrePack.register(event);
        }
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        if (!ModList.get().isLoaded("tfc")) return;
        event.enqueueWork(() -> {
            int states = 0;
            for (ResourceLocation id : ForgeRegistries.BLOCKS.getKeys()) {
                if (!id.getNamespace().equals("tfc")) continue;
                if (!id.getPath().startsWith("rock/raw/") && !id.getPath().startsWith("rock/hardened/")) continue;
                String rock = id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
                TagPrefix prefix = ApexOrePrefixes.BY_ROCK.get(rock);
                if (prefix == null) continue;
                Block block = ForgeRegistries.BLOCKS.getValue(id);
                if (block == null) continue;
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    // GT 7.5.3 compares exact states, independently of the layer predicate.
                    ItemMaterialData.ORES_INVERSE.put(() -> state, prefix);
                    states++;
                }
            }
            if (states == 0) throw new IllegalStateException("TerraFirmaApex: no TFC rock states found");
            // Both GT vein tables need a host. TFC has no vanilla deepslate transition.
            // Use private tags so other mods do not start placing vanilla ores in TFC rock.
            WorldGenLayers.STONE.setTarget(target("stone"));
            WorldGenLayers.DEEPSLATE.setTarget(target("deepslate"));
            MinecraftForge.EVENT_BUS.addListener(ApexOreIntegration::unload);
            TerraFirmaApexCore.LOGGER.info("TerraFirmaApex registered {} TFC rock states for GTCEu", states);
        });
    }

    private static TagMatchTest target(String layer) {
        return new TagMatchTest(TagKey.create(Registries.BLOCK, TerraFirmaApexCore.id("hosts/" + layer)));
    }

    private static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel server) PLACERS.remove(server);
    }

    private static final class Veins extends Feature<NoneFeatureConfiguration> {

        private Veins() {
            super(NoneFeatureConfiguration.CODEC);
        }

        @Override
        public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
            var level = context.level();
            var generator = context.chunkGenerator();
            ServerLevel server = level.getLevel();
            // Only vanilla ChunkGenerator calls GT's normal mixin. Avoid a second pass there.
            if (server.dimension() != Level.OVERWORLD ||
                    !generator.getClass().getName().equals("net.dries007.tfc.world.TFCChunkGenerator"))
                return false;
            var chunk = level.getChunk(context.origin().getX() >> 4, context.origin().getZ() >> 4);
            PLACERS.computeIfAbsent(server, key -> new OrePlacer()).placeOres(level, generator, chunk);
            ApexOreGrades.apply(chunk, level.getSeed());
            return true;
        }
    }
}
