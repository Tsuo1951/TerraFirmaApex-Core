package com.tsuo1951.tfcapexcore.integration.tfc;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class ApexOrePack extends AbstractPackResources {

    private static final String ID = "tfcapexcore:ores";
    private static final byte[] META = """
            {"pack":{"pack_format":15,"description":"TerraFirmaApex | GTCEu ores for TFC"}}
            """.getBytes(StandardCharsets.UTF_8);
    private static final Set<String> NAMESPACES = Set.of("tfc", "minecraft", "tfcapexcore");
    private final Map<ResourceLocation, byte[]> resources;

    private ApexOrePack(String id, Map<ResourceLocation, byte[]> resources) {
        super(id, true);
        this.resources = resources;
    }

    static void register(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) return;
        event.addRepositorySource(output -> {
            var root = ModList.get().getModFileById("tfc").getFile().findResource("data", "tfc");
            var data = ApexOreData.build(root, ForgeRegistries.ITEMS::containsKey, ForgeRegistries.BLOCKS.getKeys());
            Pack pack = Pack.readMetaAndCreate(ID, Component.literal("TerraFirmaApex Ores"), true,
                    id -> new ApexOrePack(id, data), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.BUILT_IN);
            output.accept(Objects.requireNonNull(pack, "TerraFirmaApex ore pack metadata"));
        });
    }

    private static IoSupplier<InputStream> stream(byte[] bytes) {
        return bytes == null ? null : () -> new ByteArrayInputStream(bytes);
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return path.length == 1 && "pack.mcmeta".equals(path[0]) ? stream(META) : null;
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        return type == PackType.SERVER_DATA ? stream(resources.get(id)) : null;
    }

    @Override
    public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
        if (type != PackType.SERVER_DATA) return;
        String prefix = path.isEmpty() || path.endsWith("/") ? path : path + "/";
        resources.forEach((id, bytes) -> {
            if (id.getNamespace().equals(namespace) && id.getPath().startsWith(prefix)) {
                output.accept(id, stream(bytes));
            }
        });
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.SERVER_DATA ? NAMESPACES : Set.of();
    }

    @Override
    public void close() {}
}
