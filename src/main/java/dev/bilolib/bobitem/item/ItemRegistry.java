package dev.bilolib.bobitem.item;

import dev.bilolib.bobitem.config.DataLayout;

import dev.bilolib.bobitem.BobItem;
import org.bukkit.Material;
import static dev.bilolib.bobitem.config.StrictYaml.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.nio.file.*;
import org.bukkit.configuration.InvalidConfigurationException;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

public final class ItemRegistry {
    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_\\-]+");
    private final BobItem plugin;
    private final Map<String, ItemDefinition> definitions = new LinkedHashMap<>();

    public ItemRegistry(BobItem plugin) {
        this.plugin = plugin;
    }

    public void load() throws IOException {
        File file = new File(plugin.getDataFolder(), "items.yml");
        if (!file.exists()) {
            plugin.saveResource("items.yml", false);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try { yaml.load(file); } catch (InvalidConfigurationException e) {
            throw new IOException("Invalid items.yml", e);
        }
        ConfigurationSection section = yaml.getConfigurationSection("items");
        Set<Path> usedTextures = new HashSet<>();
        Path root = DataLayout.asset(plugin.getDataFolder().toPath(),"items").toAbsolutePath().normalize();

        if (section == null) {
            throw new IOException("Missing items section in items.yml (use items: {} for empty)");
        }

        for (String id : section == null ? Set.<String>of() : section.getKeys(false)) {
            if (!ID_PATTERN.matcher(id).matches()) {
                throw new IOException("Invalid item ID: " + id);
            }

            ConfigurationSection item = section.getConfigurationSection(id);
            if (item == null) throw new IOException("Invalid item section: "+id);

            String type = string(item,"type", "2d").toLowerCase(Locale.ROOT);
            if (!type.equals("2d") && !type.equals("3d")) {
                throw new IOException(id + ": type must be 2d or 3d.");
            }

            Material material = Material.matchMaterial(string(item,"material", "PAPER"));
            if (material == null || !material.isItem() || material.isAir()) {
                throw new IOException(id + ": invalid item material");
            }

            String texture = string(item,"texture", id + ".png");
            String model = string(item,"model", id + ".json");
            ItemDefinition definition = new ItemDefinition(
                    id,
                    type,
                    material,
                    texture,
                    model,
                    string(item,"display-name", id),
                    strings(item,"lore",List.of()),
                    bool(item,"unbreakable", false),
                    bool(item,"glow", false),
                    string(item,"armor-texture", ""),
                    string(item,"shield-blocking-model", "")
            );
            Path texturePath = root.resolve(texture).normalize();
            usedTextures.add(texturePath);
            Path modelRoot = DataLayout.asset(plugin.getDataFolder().toPath(),"models").toAbsolutePath().normalize();
            Path modelPath = modelRoot.resolve(model).normalize();
            if (!texturePath.startsWith(root) || !Files.isRegularFile(texturePath) || !texturePath.toRealPath().startsWith(root.toRealPath())
                    || (type.equals("3d") && (!modelPath.startsWith(modelRoot) || !Files.isRegularFile(modelPath) || !modelPath.toRealPath().startsWith(modelRoot.toRealPath())))) {
                throw new IOException(id + ": missing PNG or model");
            }
            dev.bilolib.bobitem.pack.EquipmentAssets.validate(plugin.getDataFolder().toPath(), definition.material().name(), type,
                    definition.armorTexture(), definition.shieldBlockingModel());
            // Reserve auxiliary PNGs only for configured 3D models, including shield blocking.
            if (type.equals("3d") && bool(plugin.getConfig(),"auto-items.enabled",true)) {
                usedTextures.addAll(dev.bilolib.bobitem.pack.ResourcePackGenerator.modelTexturePaths(root,texturePath,modelPath));
                if (!definition.shieldBlockingModel().isEmpty()) {
                    Path blocking=dev.bilolib.bobitem.pack.EquipmentAssets.safeAsset(modelRoot,definition.shieldBlockingModel(),"json");
                    usedTextures.addAll(dev.bilolib.bobitem.pack.ResourcePackGenerator.modelTexturePaths(root,texturePath,blocking));
                }
            }
            definitions.put(id, definition);
        }
        if (bool(plugin.getConfig(),"auto-items.enabled",true)) {
            Material fallback = Material.matchMaterial(string(plugin.getConfig(),"auto-items.material","PAPER"));
            if (fallback == null || !fallback.isItem() || fallback.isAir()) throw new IOException("Invalid auto-items.material");
            try (var paths = Files.list(root)) {
                for (Path png : paths.filter(Files::isRegularFile).sorted().toList()) {
                    String name = png.getFileName().toString();
                    if (!name.toLowerCase(Locale.ROOT).endsWith(".png")) continue;
                    String id = name.substring(0, name.length() - 4);
                    if (!ID_PATTERN.matcher(id).matches()) {
                        plugin.getLogger().warning("PNG filename must contain only lowercase letters, digits, underscores or hyphens: " + name);
                        continue;
                    }
                    if (usedTextures.contains(png.normalize()) || usedTextures.contains(png.toRealPath()) || definitions.containsKey(id)
                            || (section != null && section.contains(id))) continue;
                    definitions.put(id, new ItemDefinition(id, "2d", fallback, name,
                            id + ".json", id.replace('_', ' '), List.of(), false, false));
                }
            }
        }
    }

    public Collection<ItemDefinition> getDefinitions() {
        return Collections.unmodifiableCollection(definitions.values());
    }

    public ItemDefinition get(String id) {
        return definitions.get(id.toLowerCase(Locale.ROOT));
    }
}
