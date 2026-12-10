package dev.bilolib.bobitem.pack;

import dev.bilolib.bobitem.config.DataLayout;

import java.io.IOException;
import java.nio.file.*;
import java.util.Set;
import javax.imageio.ImageIO;

/** Optional appearance settings only. No gameplay attributes are changed. */
public final class EquipmentAssets {
    private EquipmentAssets() {}
    private static final Set<String> ARMOR_TIERS = Set.of("LEATHER", "CHAINMAIL", "IRON", "GOLDEN", "DIAMOND", "NETHERITE", "COPPER");
    public static String layer(String material) {
        int i = material.lastIndexOf('_');
        if (i < 0 || !ARMOR_TIERS.contains(material.substring(0,i))) return null;
        return switch (material.substring(i+1)) {
            case "HELMET", "CHESTPLATE", "BOOTS" -> "humanoid";
            case "LEGGINGS" -> "humanoid_leggings";
            default -> null;
        };
    }
    public static Path safeAsset(Path root, String name, String extension) throws IOException {
        if (!name.matches("[a-z0-9_-]+(?:/[a-z0-9_-]+)*\\."+extension)) throw new IOException("Invalid appearance asset path: "+name);
        Path base = root.toAbsolutePath().normalize();
        Path file = base.resolve(name).normalize();
        if (!file.startsWith(base) || !Files.isRegularFile(file) || !file.toRealPath().startsWith(base.toRealPath()))
            throw new IOException("Missing or unsafe appearance asset: "+file);
        return file;
    }
    public static void validate(Path root, String material, String type, String armor, String blocking) throws IOException {
        if (!armor.isEmpty()) {
            if (layer(material)==null) throw new IOException("armor-texture requires a humanoid armor material: "+material);
            Path file = safeAsset(DataLayout.asset(root,"armor"),armor,"png");
            var img = ImageIO.read(file.toFile());
            if(img==null || img.getWidth()<64 || img.getWidth()%64!=0 || img.getHeight()!=img.getWidth()/2)
                throw new IOException("Armor texture must use a 64x32 layout or an integer multiple: "+file);
        }
        if (!blocking.isEmpty()) {
            if (!material.equals("SHIELD") || !type.equals("3d")) throw new IOException("shield-blocking-model requires a 3d SHIELD");
            safeAsset(DataLayout.asset(root,"models"),blocking,"json");
        }
    }
}
