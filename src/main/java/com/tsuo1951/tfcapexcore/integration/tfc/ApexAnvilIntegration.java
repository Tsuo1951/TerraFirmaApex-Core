package com.tsuo1951.tfcapexcore.integration.tfc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Primitive metalworking bridge for TFC 1.20.1 and GTCEu 7.5.3.
 * No client classes, TFC compile dependency, new blocks, or mixins.
 */
public final class ApexAnvilIntegration {

    private static final String CORE = "tfcapexcore";
    private static final String GT = "gtceu:";
    private static final String ANVIL = "recipes/anvil/";
    private static final String WELDING = "recipes/welding/";
    private static final String HEAT = "tfc/item_heats/metal/";
    private static final String MELT = "recipes/heating/metal/";

    // Only metals with a corresponding native TFC thermal/forging definition.
    // In particular, GT iron is NOT automatically treated as wrought iron.
    private static final List<String> METALS = List.of(
            "bismuth", "bismuth_bronze", "black_bronze", "bronze", "brass",
            "copper", "gold", "nickel", "rose_gold", "silver", "tin", "zinc",
            "sterling_silver", "wrought_iron", "cast_iron", "steel",
            "black_steel", "blue_steel", "red_steel");

    private ApexAnvilIntegration() {}

    static void append(Path root, Predicate<ResourceLocation> items,
                       Map<ResourceLocation, byte[]> files) throws IOException {
        for (String metal : METALS) {
            JsonObject sheet = read(root, ANVIL + metal + "_sheet");
            JsonObject rod = read(root, ANVIL + metal + "_rod");
            JsonObject ingotHeat = read(root, HEAT + metal + "_ingot");
            JsonObject doubleHeat = read(root, HEAT + metal + "_double_ingot");
            JsonObject rodHeat = read(root, HEAT + metal + "_rod");
            JsonObject ingotMelt = read(root, MELT + metal + "_ingot");
            JsonObject rodMelt = read(root, MELT + metal + "_rod");

            // Native TFC sheet recipes use a double ingot. GT plates are
            // only a single ingot, so the new recipe consumes one ingot.
            String gtPlate = GT + metal + "_plate";
            if (sheet != null && ingotHeat != null && ingotMelt != null && exists(items, gtPlate)) {
                anvil(files, metal, "plate", sheet, tag("forge:ingots/" + metal), gtPlate, 1);
                addHeat(files, metal, "plate", ingotHeat, gtPlate);
                addMelting(files, metal, "plate", ingotMelt, gtPlate, 100);
            }

            // A rod represents half an ingot in both mods. Preserve the
            // native TFC recipe as a separate plan in the anvil.
            String gtRod = GT + metal + "_rod";
            if (rod != null && rodHeat != null && rodMelt != null && exists(items, gtRod)) {
                anvil(files, metal, "rod", rod, tag("forge:ingots/" + metal), gtRod, 2);
                // TFC's existing rod heat definition already uses forge:rods/<metal>.
                // GT rods are registered to the same tag. Do not add an overlapping heat definition.
                addMelting(files, metal, "rod", rodMelt, gtRod, 50);
            }

            // GTCEu has double plates, not a standard double-ingot item.
            // The TFC welded double ingot is the correct primitive input.
            String gtDoublePlate = GT + "double_" + metal + "_plate";
            if (sheet != null && doubleHeat != null && ingotMelt != null && exists(items, gtDoublePlate)) {
                anvil(files, metal, "double_plate", sheet, sheet.get("input").deepCopy(),
                        gtDoublePlate, 1);
                addHeat(files, metal, "double_plate", doubleHeat, gtDoublePlate);
                addMelting(files, metal, "double_plate", ingotMelt, gtDoublePlate, 200);

                // Two single GT plates can also be welded into one double
                // GT plate. Never alias GT plates into forge:sheets because
                // TFC sheets cost twice as much metal.
                JsonObject weld = read(root, WELDING + metal + "_double_sheet");
                if (weld != null && exists(items, gtPlate) && ingotHeat != null) {
                    weld.add("first_input", item(gtPlate));
                    weld.add("second_input", item(gtPlate));
                    weld.add("result", result(gtDoublePlate, 1));
                    put(files, "recipes/welding/apex/" + metal + "_double_plate", weld);
                }
            }

            // Native TFC ingot heat definitions already use the shared
            // forge:ingots tags, so GT/vanilla ingots inherit them.
            // TFC heating recipes, however, normally target exact TFC items.
            if (ingotHeat != null && ingotMelt != null) {
                String gtIngot = GT + metal + "_ingot";
                if (exists(items, gtIngot)) {
                    addMelting(files, metal, "ingot", ingotMelt, gtIngot, 100);
                }
                if ("copper".equals(metal) || "gold".equals(metal)) {
                    String vanilla = "minecraft:" + metal + "_ingot";
                    if (exists(items, vanilla)) {
                        addMelting(files, metal, "vanilla_ingot", ingotMelt, vanilla, 100);
                    }
                }
            }
        }
    }

    /**
     * Filter just the GT manual plate/rod crafts for which the equivalent
     * anvil recipe is available. Steam forge hammers, benders, lathes and
     * other machine recipes remain unchanged.
     */
    public static void removeRecipes(Consumer<ResourceLocation> remove) {
        if (!ModList.get().isLoaded("tfc")) return;
        var root = ModList.get().getModFileById("tfc").getFile().findResource("data", "tfc");

        for (String metal : METALS) {
            boolean sheet = has(root, ANVIL + metal + "_sheet");
            boolean ingotMelt = has(root, MELT + metal + "_ingot");

            if (sheet && ingotMelt && has(root, HEAT + metal + "_ingot")
                    && ForgeRegistries.ITEMS.containsKey(ResourceLocation.parse(GT + metal + "_plate"))) {
                remove.accept(ResourceLocation.parse(GT + "shaped/plate_" + metal));
            }
            if (has(root, ANVIL + metal + "_rod") && has(root, HEAT + metal + "_rod")
                    && has(root, MELT + metal + "_rod")
                    && ForgeRegistries.ITEMS.containsKey(ResourceLocation.parse(GT + metal + "_rod"))) {
                remove.accept(ResourceLocation.parse(GT + "shaped/stick_" + metal));
            }
            if (sheet && ingotMelt && has(root, HEAT + metal + "_double_ingot")
                    && ForgeRegistries.ITEMS.containsKey(
                            ResourceLocation.parse(GT + "double_" + metal + "_plate"))) {
                remove.accept(ResourceLocation.parse(GT + "shaped/plate_double_" + metal));
            }
        }
    }

    private static void anvil(Map<ResourceLocation, byte[]> files, String metal, String form,
                              JsonObject template, com.google.gson.JsonElement input,
                              String output, int count) {
        JsonObject recipe = template.deepCopy();
        recipe.add("input", input);
        recipe.add("result", result(output, count));
        // The tier and rules are taken directly from the installed TFC recipe.
        // Parts are not tools, so no forging durability bonus is needed.
        recipe.remove("apply_forging_bonus");
        put(files, "recipes/anvil/apex/" + metal + "_" + form, recipe);
    }

    private static void addHeat(Map<ResourceLocation, byte[]> files, String metal, String form,
                                JsonObject template, String input) {
        JsonObject definition = template.deepCopy();
        definition.add("ingredient", item(input));
        put(files, "tfc/item_heats/apex/anvil/" + metal + "_" + form, definition);
    }

    private static void addMelting(Map<ResourceLocation, byte[]> files, String metal, String form,
                                   JsonObject template, String input, int amount) {
        JsonObject recipe = template.deepCopy();
        recipe.add("ingredient", item(input));
        recipe.getAsJsonObject("result_fluid").addProperty("amount", amount);
        put(files, "recipes/heating/apex/anvil/" + metal + "_" + form, recipe);
    }

    private static boolean exists(Predicate<ResourceLocation> items, String id) {
        return items.test(ResourceLocation.parse(id));
    }

    private static boolean has(Path root, String path) {
        return Files.isRegularFile(root.resolve(path + ".json"));
    }

    private static JsonObject read(Path root, String path) throws IOException {
        if (!has(root, path)) return null;
        return JsonParser.parseString(Files.readString(root.resolve(path + ".json"))).getAsJsonObject();
    }

    private static JsonObject item(String id) {
        JsonObject json = new JsonObject();
        json.addProperty("item", id);
        return json;
    }

    private static JsonObject tag(String id) {
        JsonObject json = new JsonObject();
        json.addProperty("tag", id);
        return json;
    }

    private static JsonObject result(String id, int count) {
        JsonObject json = item(id);
        if (count != 1) json.addProperty("count", count);
        return json;
    }

    private static void put(Map<ResourceLocation, byte[]> files, String path, JsonObject json) {
        ResourceLocation key = ResourceLocation.fromNamespaceAndPath(CORE, path + ".json");
        if (files.putIfAbsent(key, json.toString().getBytes(StandardCharsets.UTF_8)) != null) {
            throw new IllegalStateException("Duplicate anvil integration data: " + key);
        }
    }
}
