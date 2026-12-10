package dev.bilolib.bobitem.command;

import dev.bilolib.bobitem.BobItem;
import dev.bilolib.bobitem.item.CustomItemFactory;
import dev.bilolib.bobitem.item.ItemDefinition;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class BobItemCommand implements CommandExecutor, TabCompleter {
    private final BobItem plugin;
    private final CustomItemFactory itemFactory;

    public BobItemCommand(BobItem plugin) {
        this.plugin = plugin;
        this.itemFactory = new CustomItemFactory(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("bobitem.admin")) {
            sender.sendMessage("§cYou do not have permission to use this command.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("§6BobItem §7- §f/bobitem give <player> <item> [amount]");
            sender.sendMessage("§7/bobitem list §8| §7/bobitem reload");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                sender.sendMessage("§6Loaded custom items:");
                for (ItemDefinition definition : plugin.getItemRegistry().getDefinitions()) {
                    sender.sendMessage(" §e- §f" + definition.id() + " §7(" + definition.type() + ")");
                }
                return true;
            }
            case "reload" -> {
                try {
                    plugin.reloadSettings();
                    sender.sendMessage("§aResource pack build queued. See server console for the result.");
                } catch (Exception exception) {
                    sender.sendMessage("§cReload failed: " + exception.getMessage());
                    plugin.getLogger().severe("Reload failed: " + exception.getMessage());
                }
                return true;
            }
            case "give" -> {
                if (args.length < 3 || args.length > 4) {
                    sender.sendMessage("§cUsage: /bobitem give <player> <item> [amount]");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer is not online.");
                    return true;
                }
                ItemDefinition definition = plugin.getItemRegistry().get(args[2]);
                if (definition == null) {
                    sender.sendMessage("§cCustom item not found: " + args[2]);
                    return true;
                }
                int amount = 1;
                if (args.length >= 4) {
                    try {
                        amount = Integer.parseInt(args[3]);
                    } catch (NumberFormatException exception) {
                        sender.sendMessage("§cAmount must be a number.");
                        return true;
                    }
                }
                if(amount<1||amount>2304){sender.sendMessage("§cAmount must be 1-2304.");return true;}
                ItemStack prototype=itemFactory.create(definition,1);
                int left=amount;
                while(left>0){int n=Math.min(left,prototype.getMaxStackSize());ItemStack stack=prototype.clone();stack.setAmount(n);
                    target.getInventory().addItem(stack).values().forEach(extra->target.getWorld().dropItemNaturally(target.getLocation(),extra));left-=n;
                }
                sender.sendMessage("§aGave " + definition.id() + " to " + target.getName() + ".");
                target.sendMessage("§aYou received a custom item: §f" + definition.displayName());
                return true;
            }
            default -> {
                sender.sendMessage("§cUnknown subcommand. /bobitem");
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("bobitem.admin")) return List.of();
        if (args.length == 1) return List.of("give", "list", "reload");
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            return plugin.getItemRegistry().getDefinitions().stream()
                    .map(ItemDefinition::id).collect(Collectors.toList());
        }
        return new ArrayList<>();
    }
}
