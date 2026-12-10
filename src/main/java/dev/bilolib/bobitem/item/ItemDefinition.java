package dev.bilolib.bobitem.item;

import org.bukkit.Material;

import java.util.List;

public record ItemDefinition(
        String id,
        String type,
        Material material,
        String texture,
        String model,
        String displayName,
        List<String> lore,
        boolean unbreakable,
        boolean glow,
        String armorTexture,
        String shieldBlockingModel
) {
    // Retain the original constructor for existing callers and addons.
    public ItemDefinition(String id,String type,Material material,String texture,String model,
                          String displayName,List<String> lore,boolean unbreakable,boolean glow) {
        this(id,type,material,texture,model,displayName,lore,unbreakable,glow,"", "");
    }
}
