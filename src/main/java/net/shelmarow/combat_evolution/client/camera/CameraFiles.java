package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;
import net.shelmarow.combat_evolution.CombatEvolution;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CameraFiles {
    private CameraFiles() {}

    public static String read(MinecraftServer server, String id, String folder, int maxChars) throws IOException {
        ResourceLocation location = ResourceLocation.tryParse(id.contains(":") ? id : CombatEvolution.MOD_ID + ":" + id);
        if (location == null) throw new IllegalArgumentException("Invalid camera ID: " + id);
        for (String segment : location.getPath().split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals(".."))
                throw new IllegalArgumentException("Invalid camera ID: " + id);
        }

        Path root = FMLPaths.GAMEDIR.get().resolve(CombatEvolution.MOD_ID).normalize();
        Path file = root.resolve(folder).resolve(location.getNamespace()).resolve(location.getPath() + ".json");
        for (Path part = file; part != null && part.startsWith(root); part = part.getParent()) {
            if (Files.isSymbolicLink(part)) throw new IOException("Symbolic camera paths are not supported: " + id);
        }
        if (Files.exists(file)) {
            try (InputStream input = Files.newInputStream(file)) {
                return read(input, maxChars);
            }
        }

        ResourceLocation resource = ResourceLocation.fromNamespaceAndPath(
                location.getNamespace(), folder + "/" + location.getPath() + ".json");
        var source = server.getResourceManager().getResource(resource)
                .orElseThrow(() -> new IOException("Camera file not found: " + id));
        try (InputStream input = source.open()) {
            return read(input, maxChars);
        }
    }

    private static String read(InputStream input, int maxChars) throws IOException {
        byte[] data = input.readNBytes(maxChars * 4 + 1);
        if (data.length > maxChars * 4) throw new IOException("Camera file exceeds size limit");
        return new String(data, StandardCharsets.UTF_8);
    }
}
