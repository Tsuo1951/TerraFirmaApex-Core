package com.tsuo1951.tfcapexcore.integration.tfc;

import com.tsuo1951.tfcapexcore.TerraFirmaApexCore;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.OreBlock;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconType;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterialBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterialItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;

import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

public final class ApexOreGrades {

    // The normal grade uses the existing TFC rock prefix and raw ore item.
    // Fractions are relative to normal raw ore: 3/5 and 7/5.
    public enum Grade {
        POOR("poor", 15, 3),
        RICH("rich", 35, 7);

        final String id;
        final int millibuckets;
        final int batchOutput;

        Grade(String id, int millibuckets, int batchOutput) {
            this.id = id;
            this.millibuckets = millibuckets;
            this.batchOutput = batchOutput;
        }
    }

    private static final int BATCH = 5;
    private static final Map<TagPrefix, EnumMap<Grade, TagPrefix>> BY_NORMAL = new IdentityHashMap<>();
    private static final EnumMap<Grade, TagPrefix> RAW = new EnumMap<>(Grade.class);

    private ApexOreGrades() {}

    public static void register() {
        if (!RAW.isEmpty()) return;

        for (Grade grade : Grade.values()) {
            TagPrefix raw = namedPrefix("apex_" + grade.id + "_raw", title(grade.id) + " Raw %s")
                    .idPattern(grade.id + "_raw_%s")
                    .defaultTagPath("tfcapexcore/" + grade.id + "_raw_materials/%s")
                    .unformattedTagPath("tfcapexcore/" + grade.id + "_raw_materials")
                    .materialIconType(MaterialIconType.rawOre)
                    .materialAmount(GTValues.M * grade.batchOutput / BATCH)
                    .unificationEnabled(true)
                    .generateItem(true)
                    .generationCondition(material -> material.hasProperty(PropertyKey.ORE));
            RAW.put(grade, raw);
        }

        ApexOrePrefixes.BY_ROCK.forEach((rock, normal) -> {
            var grades = new EnumMap<Grade, TagPrefix>(Grade.class);
            for (Grade grade : Grade.values()) {
                String name = "tfc_" + rock + "_" + grade.id;
                TagPrefix prefix = namedPrefix(name, title(grade.id) + " " + title(rock) + " %s Ore")
                        .idPattern(name + "_%s_ore")
                        // Keep grades out of forge:ores/<material> unification.
                        .defaultTagPath("tfcapexcore/" + grade.id + "_ores/%s")
                        .prefixOnlyTagPath("ores_in_ground/%s")
                        .unformattedTagPath("ores")
                        .materialIconType(MaterialIconType.ore)
                        .miningToolTag(BlockTags.MINEABLE_WITH_PICKAXE)
                        .unificationEnabled(true)
                        .generationCondition(material -> material.hasProperty(PropertyKey.ORE))
                        .blockConstructor((properties, tag, material) ->
                                new GradedOreBlock(properties, tag, material, grade))
                        // AIR is deliberately not an ore host. Only the normal prefix
                        // maps to raw/hardened TFC rocks in GT's inverse mapping.
                        .registerOre(Blocks.AIR::defaultBlockState, () -> GTMaterials.Stone,
                                BlockBehaviour.Properties.of()
                                        .mapColor(MapColor.STONE)
                                        .requiresCorrectToolForDrops()
                                        .strength(3.0F, 3.0F),
                                ResourceLocation.fromNamespaceAndPath("tfc", "block/rock/raw/" + rock));
                grades.put(grade, prefix);
            }
            BY_NORMAL.put(normal, grades);
        });
    }

    private static TagPrefix namedPrefix(String name, String english) {
        return new TagPrefix(name) {
            @Override
            public MutableComponent getLocalizedName(Material material) {
                return Component.translatableWithFallback(getUnlocalizedName(material),
                        english, material.getLocalizedName());
            }
        }.langValue(english);
    }

    private static String title(String text) {
        return text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }

    private static boolean isNormalOre(BlockState state) {
        return state.getBlock() instanceof OreBlock ore && BY_NORMAL.containsKey(ore.tagPrefix);
    }

    /**
     * Called after GT has placed veins in this newly generated TFC chunk.
     * The section palette check skips sections that contain no eligible ores.
     * Uses a separate seeded RNG so GT vein positions and indicators are unchanged.
     */
    static void apply(ChunkAccess chunk, long worldSeed) {
        if (BY_NORMAL.isEmpty()) return;
        RandomSource random = RandomSource.create(worldSeed ^ chunk.getPos().toLong() ^ 0x5D3A4219B1C07E2FL);
        for (var section : chunk.getSections()) {
            if (section.hasOnlyAir() || !section.maybeHas(ApexOreGrades::isNormalOre)) continue;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (!(state.getBlock() instanceof OreBlock ore)) continue;
                        var grades = BY_NORMAL.get(ore.tagPrefix);
                        if (grades == null) continue;
                        int roll = random.nextInt(100);
                        // 30% poor, 50% normal, 20% rich.
                        Grade grade = roll < 30 ? Grade.POOR : roll >= 80 ? Grade.RICH : null;
                        if (grade == null) continue;
                        var entry = GTMaterialBlocks.MATERIAL_BLOCKS.get(grades.get(grade), ore.material);
                        if (entry != null) {
                            section.setBlockState(x, y, z, entry.get().defaultBlockState(), false);
                        }
                    }
                }
            }
        }
    }

    private static ItemStack rawPiece(Grade grade, Material material) {
        var entry = GTMaterialItems.MATERIAL_ITEMS.get(RAW.get(grade), material);
        return entry == null ? ItemStack.EMPTY : new ItemStack(entry.get());
    }

    private static final class GradedOreBlock extends OreBlock {
        private final Grade grade;

        private GradedOreBlock(Properties properties, TagPrefix prefix, Material material, Grade grade) {
            super(properties, prefix, material);
            this.grade = grade;
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            ItemStack tool = params.getOptionalParameter(LootContextParams.TOOL);
            if (tool != null && EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, tool) > 0) {
                return List.of(new ItemStack(this));
            }
            ItemStack raw = rawPiece(grade, material);
            if (raw.isEmpty()) return super.getDrops(state, params);

            RandomSource random = params.getLevel().getRandom();
            int fortune = tool == null ? 0 :
                    EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, tool);
            if (fortune > 0) raw.setCount(1 + Math.max(0, random.nextInt(fortune + 2) - 1));

            Float explosionRadius = params.getOptionalParameter(LootContextParams.EXPLOSION_RADIUS);
            if (explosionRadius != null && random.nextFloat() > 1.0F / explosionRadius) {
                return List.of();
            }
            return List.of(raw);
        }
    }

    // GT 7.5.3 creates default hammer/macerator and furnace recipes for
    // every entry in TagPrefix.ORES. Remove those for the graded blocks so
    // Silk Touch does not bypass the grade-dependent yield.
    public static void removeRecipes(Consumer<ResourceLocation> remove) {
        for (Material material : GTCEuAPI.materialManager.getRegisteredMaterials()) {
            if (!material.hasProperty(PropertyKey.ORE)) continue;
            for (var grades : BY_NORMAL.values()) {
                for (TagPrefix prefix : grades.values()) {
                    String suffix = prefix.name + "_" + material.getName() + "_ore";
                    remove.accept(new ResourceLocation("gtceu", "forge_hammer/hammer_" + suffix + "_to_crushed_ore"));
                    remove.accept(new ResourceLocation("gtceu", "macerator/macerate_" + suffix + "_to_crushed_ore"));
                    remove.accept(new ResourceLocation("gtceu", "smelting/smelt_" + suffix + "_to_ingot"));
                    remove.accept(new ResourceLocation("gtceu", "blasting/smelt_" + suffix + "_to_ingot"));
                }
            }
        }
    }

    /**
     * Exact grade conversion: five poor pieces yield three normal raw ores;
     * five rich pieces yield seven. Silk-touched blocks follow the same rule.
     * The standard raw ores retain the full GT processing chain.
     */
    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        for (Material material : GTCEuAPI.materialManager.getRegisteredMaterials()) {
            if (!material.hasProperty(PropertyKey.ORE)) continue;
            ItemStack normal = ChemicalHelper.get(TagPrefix.rawOre, material);
            if (normal.isEmpty()) normal = ChemicalHelper.get(TagPrefix.gem, material);
            if (normal.isEmpty()) normal = ChemicalHelper.get(TagPrefix.dust, material);
            if (normal.isEmpty()) continue;

            for (Grade grade : Grade.values()) {
                ItemStack raw = rawPiece(grade, material);
                if (!raw.isEmpty()) addBatch(provider, raw, normal, grade);
                for (var grades : BY_NORMAL.values()) {
                    var entry = GTMaterialBlocks.MATERIAL_BLOCKS.get(grades.get(grade), material);
                    if (entry != null) addBatch(provider, new ItemStack(entry.get()), normal, grade);
                }
            }
        }
    }

    private static void addBatch(Consumer<FinishedRecipe> provider, ItemStack input, ItemStack normal, Grade grade) {
        ItemStack result = normal.copyWithCount(grade.batchOutput);
        ResourceLocation key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(input.getItem());
        if (key == null) return;
        ResourceLocation recipe = TerraFirmaApexCore.id("ore_grades/" + key.getNamespace() + "/" + key.getPath());

        Object[] ingredients = new Object[BATCH];
        Arrays.fill(ingredients, input.getItem());
        VanillaRecipeHelper.addShapelessRecipe(provider, recipe, result, ingredients);

        GTRecipeTypes.FORGE_HAMMER_RECIPES.recipeBuilder(recipe)
                .inputItems(input.copyWithCount(BATCH))
                .outputItems(result)
                .duration(50)
                .EUt(16)
                .save(provider);
    }
}
