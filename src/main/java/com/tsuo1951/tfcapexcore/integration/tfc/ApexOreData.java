package com.tsuo1951.tfcapexcore.integration.tfc;

import net.minecraft.resources.ResourceLocation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

final class ApexOreData {

    private static final String CORE = "tfcapexcore";
    private static final String FEATURES = "tags/worldgen/placed_feature/";
    private static final String CONFIGURED = "worldgen/configured_feature/";
    private static final int TINY_MB = 10;
    private static final int RAW_MB = 25;

    private final JsonObject rawPieces = tag();
    private final JsonObject tinyPieces = tag();
    private final Path root;
    private final Predicate<ResourceLocation> itemExists;
    private final Map<ResourceLocation, byte[]> files = new HashMap<>();

    private ApexOreData(Path root, Predicate<ResourceLocation> itemExists) {
        this.root = root;
        this.itemExists = itemExists;
    }

    static Map<ResourceLocation, byte[]> build(Path root, Predicate<ResourceLocation> items,
                                               Collection<ResourceLocation> blocks) {
        var data = new ApexOreData(root, items);
        try {
            data.worldgen(blocks);
            data.metallurgy();
            ApexAnvilIntegration.append(root, items, data.files);
            return Map.copyOf(data.files);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read TFC 1.20.1 ore definitions under " + root, ex);
        }
    }

    private JsonObject read(String path) throws IOException {
        return JsonParser.parseString(Files.readString(root.resolve(path + ".json"))).getAsJsonObject();
    }

    private void put(String namespace, String path, JsonObject json) {
        var key = ResourceLocation.fromNamespaceAndPath(namespace, path + ".json");
        if (files.putIfAbsent(key, json.toString().getBytes(StandardCharsets.UTF_8)) != null) {
            throw new IllegalStateException("Duplicate ore data " + key);
        }
    }

    private static JsonObject tag(String... values) {
        var tag = new JsonObject();
        var entries = new JsonArray();
        for (String value : values) entries.add(value);
        tag.addProperty("replace", false);
        tag.add("values", entries);
        return tag;
    }

    private void worldgen(Collection<ResourceLocation> blocks) throws IOException {
        // Forge's remove list leaves additions from other packs untouched.
        var removed = new JsonArray();
        for (var value : read(FEATURES + "in_biome/veins").getAsJsonArray("values")) {
            String id = value.getAsString();
            if (id.equals("tfc:geode") || (id.startsWith("tfc:vein/") && !id.endsWith("_dike") &&
                    !id.equals("tfc:vein/gravel") && !id.equals("tfc:vein/kaolin_disc"))) {
                removed.add(id);
            }
        }
        var veins = tag();
        veins.add("remove", removed);
        put("tfc", FEATURES + "in_biome/veins", veins);

        var deposits = tag();
        deposits.add("remove", read(FEATURES + "feature/ore_deposits").getAsJsonArray("values"));
        put("tfc", FEATURES + "feature/ore_deposits", deposits);

        // These six features embed TFC gem blocks outside the vein and deposit tags.
        for (String name : List.of("diamond_volcano_fissure", "topaz_volcano_fissure", "emerald_hot_spring",
                "emerald_empty_hot_spring", "sapphire_hot_spring", "sapphire_empty_hot_spring")) {
            var feature = read(CONFIGURED + name);
            feature.getAsJsonObject("config").remove("decoration");
            put("tfc", CONFIGURED + name, feature);
        }

        var biomes = tag();
        try (var paths = Files.list(root.resolve("worldgen/biome"))) {
            paths.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".json")).sorted()
                    .map(name -> "tfc:" + name.substring(0, name.length() - 5))
                    .forEach(biomes.getAsJsonArray("values")::add);
        }
        if (biomes.getAsJsonArray("values").size() == 0) throw new IOException("No TFC biomes found");
        put("minecraft", "tags/worldgen/biome/is_overworld", biomes);

        for (String layer : List.of("stone", "deepslate")) {
            put(CORE, "tags/blocks/hosts/" + layer,
                    tag("#minecraft:" + layer + "_ore_replaceables", "#tfc:rock/raw", "#tfc:rock/hardened"));
        }

        // No count, spread or biome modifier. TFC invokes each distinct feature once per chunk.
        var configured = new JsonObject();
        configured.addProperty("type", CORE + ":gt_veins");
        configured.add("config", new JsonObject());
        put(CORE, CONFIGURED + "gt_veins", configured);
        var placed = new JsonObject();
        placed.addProperty("feature", CORE + ":gt_veins");
        placed.add("placement", new JsonArray());
        put(CORE, "worldgen/placed_feature/gt_veins", placed);
        put("tfc", FEATURES + "in_biome/top_layer_modification", tag(CORE + ":gt_veins"));

        var ores = tag("minecraft:copper_ore", "minecraft:gold_ore", "minecraft:iron_ore");
        blocks.stream().filter(id -> id.getPath().endsWith("_ore") &&
                        (id.getNamespace().equals("gtceu") || id.getPath().startsWith("tfc_")))
                .map(ResourceLocation::toString).sorted().forEach(ores.getAsJsonArray("values")::add);
        put("tfc", "tags/blocks/prospectable", ores);
    }

    private void metallurgy() throws IOException {
        // The template determines the fluid and temperature. Only the input and yield change.
        metal("native_copper", "copper", "chalcopyrite", "bornite", "chalcocite");
        metal("malachite", "malachite");
        metal("tetrahedrite", "tetrahedrite");
        metal("cassiterite", "tin", "cassiterite", "cassiterite_sand");
        metal("bismuthinite", "bismuth");
        metal("sphalerite", "sphalerite", "zinc");
        metal("native_gold", "gold");
        metal("native_silver", "silver");
        metal("garnierite", "garnierite", "nickel");
        metal("hematite", "iron", "hematite");
        metal("magnetite", "magnetite");
        metal("limonite", "limonite", "yellow_limonite", "goethite");

        // TFC uses these tags for small-vessel capacity and inventory weight.
        put("tfc", "tags/items/ore_pieces", rawPieces);
        put("tfc", "tags/items/small_ore_pieces", tinyPieces);

        // Preserve early fire clay, flux and powder recipes after removing TFC veins.
        for (String name : List.of("graphite", "sulfur", "salt", "saltpeter", "borax", "cinnabar", "sylvite")) {
            String item = "gtceu:raw_" + name;
            if (!itemExists.test(ResourceLocation.parse(item))) continue;
            var recipe = read("recipes/quern/" + name);
            recipe.add("ingredient", ingredient(item));
            put(CORE, "recipes/quern/" + name, recipe);
        }
    }

    private static JsonObject ingredient(String id) {
        var ingredient = new JsonObject();
        ingredient.addProperty("item", id);
        return ingredient;
    }

    private void metal(String template, String... materials) throws IOException {
        var heat = read("tfc/item_heats/ore/" + template);
        var normal = read("recipes/heating/ore/normal_" + template);
        var small = read("recipes/heating/ore/small_" + template);
        for (String name : materials) {
            melt("gtceu:raw_" + name, normal, heat, RAW_MB);
            for (ApexOreGrades.Grade grade : ApexOreGrades.Grade.values()) {
                melt("gtceu:" + grade.id + "_raw_" + name, normal, heat, grade.millibuckets);
            }
            melt("gtceu:tiny_" + name + "_dust", small, heat, TINY_MB);
            if (name.equals("copper") || name.equals("gold") || name.equals("iron")) {
                melt("minecraft:raw_" + name, normal, heat, RAW_MB);
            }
        }
    }

    private void melt(String id, JsonObject template, JsonObject heatTemplate, int amount) {
        ResourceLocation item = ResourceLocation.parse(id);
        if (!itemExists.test(item)) return;
        var sizeTag = item.getPath().startsWith("tiny_") ? tinyPieces : rawPieces;
        sizeTag.getAsJsonArray("values").add(id);
        String path = "apex/" + item.getNamespace() + "/" + item.getPath();
        var heat = heatTemplate.deepCopy();
        heat.add("ingredient", ingredient(id));
        put(CORE, "tfc/item_heats/" + path, heat);
        var recipe = template.deepCopy();
        recipe.add("ingredient", ingredient(id));
        recipe.getAsJsonObject("result_fluid").addProperty("amount", amount);
        put(CORE, "recipes/heating/" + path, recipe);
    }
}
