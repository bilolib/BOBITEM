
package dev.bilolib.bobitem.item;

import dev.bilolib.bobitem.BobItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class CustomItemFactory {

    private final BobItem plugin;
    private final NamespacedKey itemIdKey;

    public CustomItemFactory(BobItem plugin) {
        this.plugin = plugin;
        this.itemIdKey = new NamespacedKey(plugin, "custom_item_id");
    }

    public ItemStack create(ItemDefinition definition, int amount) {
        ItemStack stack = new ItemStack(definition.material());
        if(amount<1||amount>stack.getMaxStackSize())throw new IllegalArgumentException("Amount exceeds stack limit");
        stack.setAmount(amount);

        ItemMeta meta = stack.getItemMeta();

        LegacyComponentSerializer legacy =
                LegacyComponentSerializer.legacyAmpersand();

        meta.displayName(legacy.deserialize(definition.displayName()));

        List<Component> lore = definition.lore()
                .stream()
                .map(line -> (Component) legacy.deserialize(line))
                .toList();

        if (!lore.isEmpty()) {
            meta.lore(lore);
        }

        meta.setUnbreakable(definition.unbreakable());

        if (definition.glow()) {
            meta.setEnchantmentGlintOverride(true);
        }

        meta.setItemModel(NamespacedKey.fromString(
                plugin.getConfig().getString(
                        "resource-pack.namespace",
                        "bobitem"
                ) + ":" + definition.id()
        ));

        meta.getPersistentDataContainer().set(
                itemIdKey,
                PersistentDataType.STRING,
                definition.id()
        );

        stack.setItemMeta(meta);
        if (!definition.armorTexture().isEmpty()) {
            // Copy the effective vanilla component (slot, sounds, damage, interaction etc.).
            // ItemMeta.getEquippable() may instead return an empty component.
            var type = io.papermc.paper.datacomponent.DataComponentTypes.EQUIPPABLE;
            var original = stack.getData(type);
            if (original == null) throw new IllegalStateException("Missing vanilla equippable component: " + definition.material());
            var asset = net.kyori.adventure.key.Key.key(plugin.getConfig().getString("resource-pack.namespace", "bobitem"), "armor/" + definition.id());
            stack.setData(type, original.toBuilder().assetId(asset));
        }

        return stack;
    }
}
