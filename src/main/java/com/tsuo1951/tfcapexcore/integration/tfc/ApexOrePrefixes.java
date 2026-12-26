package com.tsuo1951.tfcapexcore.integration.tfc;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class ApexOrePrefixes {

    private static final List<String> ROCKS = List.of(
            "granite", "diorite", "gabbro", "shale", "claystone",
            "limestone", "conglomerate", "dolomite", "chert", "chalk",
            "rhyolite", "basalt", "andesite", "dacite", "quartzite",
            "slate", "phyllite", "schist", "gneiss", "marble");

    static final Map<String, TagPrefix> BY_ROCK = new LinkedHashMap<>();

    private ApexOrePrefixes() {}

    public static void register() {
        for (String rock : ROCKS) {
            var blockId = ResourceLocation.fromNamespaceAndPath("tfc", "rock/raw/" + rock);
            var prefix = TagPrefix.oreTagPrefix("tfc_" + rock, BlockTags.MINEABLE_WITH_PICKAXE)
                    .idPattern("tfc_" + rock + "_%s_ore")
                    .registerOre(
                            () -> Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(blockId)).defaultBlockState(),
                            () -> GTMaterials.Stone,
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.STONE)
                                    .requiresCorrectToolForDrops()
                                    .strength(3.0F, 3.0F),
                            ResourceLocation.fromNamespaceAndPath("tfc", "block/rock/raw/" + rock));
            BY_ROCK.put(rock, prefix);
        }
    }
}
