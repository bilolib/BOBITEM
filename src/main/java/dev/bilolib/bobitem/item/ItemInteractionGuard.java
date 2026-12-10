package dev.bilolib.bobitem.item;

import dev.bilolib.bobitem.BobItem;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Crafter;
import org.bukkit.event.*;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;

/** Prevent accidental vanilla recipe consumption and anvil transformations of tagged content. */
public final class ItemInteractionGuard implements Listener {
    private final BobItem plugin;
    private final NamespacedKey item,block;
    public ItemInteractionGuard(BobItem plugin){this.plugin=plugin;item=new NamespacedKey(plugin,"custom_item_id");block=new NamespacedKey(plugin,"custom_block_id");}
    private boolean tagged(ItemStack stack){
        if(stack==null||!stack.hasItemMeta())return false;
        var data=stack.getItemMeta().getPersistentDataContainer();
        return data.has(item,PersistentDataType.STRING)||data.has(block,PersistentDataType.STRING);
    }
    private boolean any(ItemStack[] stacks){for(var stack:stacks)if(tagged(stack))return true;return false;}
    private boolean crafting(){return plugin.getConfig().getBoolean("item-interactions.protect-crafting",true);}
    private boolean anvil(){return plugin.getConfig().getBoolean("item-interactions.protect-anvil",true);}
    private boolean anvilInputs(Inventory inv){return tagged(inv.getItem(0))||tagged(inv.getItem(1));}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void prepareCraft(PrepareItemCraftEvent e){if(crafting()&&any(e.getInventory().getMatrix()))e.getInventory().setResult(null);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void craft(CraftItemEvent e){if(crafting()&&any(e.getInventory().getMatrix()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void autoCraft(CrafterCraftEvent e){if(crafting()&&e.getBlock().getState() instanceof Crafter c&&any(c.getInventory().getContents()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void prepareAnvil(PrepareAnvilEvent e){if(anvil()&&anvilInputs(e.getView().getTopInventory()))e.setResult(null);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void takeAnvil(InventoryClickEvent e){if(anvil()&&e.getRawSlot()==2&&e.getView().getTopInventory() instanceof AnvilInventory inv&&anvilInputs(inv))e.setCancelled(true);}
}
