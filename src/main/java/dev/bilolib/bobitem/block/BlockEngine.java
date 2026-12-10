package dev.bilolib.bobitem.block;

import dev.bilolib.bobitem.config.DataLayout;

import dev.bilolib.bobitem.BobItem;
import org.bukkit.scheduler.BukkitTask;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;

public final class BlockEngine implements TabExecutor {
    private final BobItem plugin;
    private BukkitTask repairTask, saveTask;
    private MiningEngine mining;
    private OreGenerator ores;
    private final Set<PlacedStore.Pos> pendingBreaks=new HashSet<>();
    private final Set<PlacedStore.Pos> queuedRepairs=new HashSet<>();
    public BlockEngine(BobItem plugin) { this.plugin = plugin; }
    BobItem plugin() { return plugin; }
    private BlockRegistry registry;
    private Map<String,org.bukkit.block.data.BlockData> carrierStates=Map.of();
    private PlacedStore store;
    private NamespacedKey itemKey;
    private boolean ready,backupRequested;
    private Iterator<PlacedStore.Pos> sweep=Collections.emptyIterator();
    private Iterator<PlacedStore.ChunkKey> chunkSweep=Collections.emptyIterator();
    private PlacedStore.ChunkKey repairWaiting;private int repairWaits;

    public void initialize() throws Exception {
        Path root=plugin.getDataFolder().toPath();
        boolean first=!Files.exists(root.resolve("blocks.yml"));
        Files.createDirectories(DataLayout.asset(root,"blocks"));
        Files.createDirectories(DataLayout.asset(root,"block-models"));
        if(first) {
            for(String name:List.of("blocks/ruby_block.png","blocks/steel_block.png"))
                plugin.installBundled(name);
            plugin.saveResource("blocks.yml",false);
        }
        itemKey=new NamespacedKey(plugin,"custom_block_id");
        store=new PlacedStore(DataLayout.data(root).resolve("placed-blocks.properties"),plugin.getConfig().getInt("block-engine.cache-chunks",256),plugin.getConfig().getBoolean("block-engine.durable-writes",false)); store.load();
        ores=new OreGenerator(this,DataLayout.data(root).resolve("ore-journal"));
    }
    public void start() {
        var cmd=Objects.requireNonNull(plugin.getCommand("bobblock"));
        cmd.setExecutor(this); cmd.setTabCompleter(this);
        mining=new MiningEngine(this);
        plugin.getServer().getPluginManager().registerEvents(mining,plugin);
        plugin.getServer().getPluginManager().registerEvents(new BlockListener(this),plugin);
        mining.start();
        ready=true;
        ores.start();
        repairTask=plugin.getServer().getScheduler().runTaskTimer(plugin,this::repairBatch,1L,10L);
        saveTask=plugin.getServer().getScheduler().runTaskTimer(plugin,this::savePlaced,1L,1L);
    }
    public void close() {
        if(ores!=null) ores.close();
        if(mining!=null) mining.close();
        if(repairTask!=null) repairTask.cancel();
        if(saveTask!=null) saveTask.cancel();
        if(store!=null)try {store.close();if(ready&&ores!=null)ores.afterSave();}catch(Exception ex){plugin.getLogger().log(Level.SEVERE,"Final block save failed; retain backups and ore journals",ex);} ready=false;
    }
    public Collection<BlockDefinition> prepare() throws Exception {
        pending=new BlockRegistry(plugin.getDataFolder().toPath());
        var required=store.ids();required.addAll(ores.pendingIds());
        pending.load(required,plugin.getConfig().getBoolean("auto-blocks.enabled",true),plugin.getConfig().getBoolean("block-engine.extended-slots",false));
        return pending.all();
    }
    private BlockRegistry pending;
    public void validatePreparedStillValid() throws java.io.IOException {var required=store.ids();required.addAll(ores.pendingIds());if(!pending.ids().containsAll(required))throw new java.io.IOException("Placed blocks changed during build; retry reload");}
    public void persistPreparedSlots() throws java.io.IOException {pending.persistSlots();}
    public void lockOreReload(){ores.lockReload();}
    public void unlockOreReload(){ores.unlockReload();}
    public void commit() { if(mining!=null) mining.reset(); registry=pending; pending=null;var states=new HashMap<String,org.bukkit.block.data.BlockData>();for(var def:registry.all())states.put(def.id(),Bukkit.createBlockData(def.blockState()));carrierStates=Map.copyOf(states); ores.configure(registry); sweep=Collections.emptyIterator(); }
    public Collection<BlockDefinition> apiDefinitions(){ return List.copyOf(registry.all()); }
    public boolean apiOreEnabled(String id){return registry.ores().containsKey(id);}
    public ItemStack apiItem(String id){var def=registry.get(id);if(def==null)throw new IllegalArgumentException("Unknown block: "+id);return item(def,1);}
    public String apiStatus(){return store.status()+", pending breaks="+pendingBreaks.size();}
    public void apiBackup(){backupRequested=true;}
    public int count() { return registry.ids().size(); }
    void savePlaced() { try { if(ores!=null)ores.retryFailedImports();if(store.save()&&ores!=null){ores.afterSave();if(store.maintenance(plugin.getLogger()::info,backupRequested))backupRequested=false;} } catch(Exception ex) { plugin.getLogger().log(Level.SEVERE,"Cannot save placed blocks",ex); } }
    BlockDefinition definition(Block b) {
        if(b==null||registry==null||b.getType()!=Material.NOTE_BLOCK)return null;
        String id=store.get(b);var def=id==null?null:registry.get(id);
        return def!=null&&(queuedRepairs.contains(PlacedStore.Pos.of(b))||b.getBlockData().equals(carrierStates.get(def.id())))?def:null;
    }
    void sound(Block b,String key,float volume) {
        if(b!=null&&!key.isEmpty())b.getWorld().playSound(b.getLocation().add(.5,.5,.5),key,SoundCategory.BLOCKS,volume,1f);
    }
    public void validateDrops(dev.bilolib.bobitem.item.ItemRegistry items) throws java.io.IOException {
        for(var def:pending.all()){int maxStacks=0;for(var drop:def.rules().drops()) {
            String ref=drop.item();
            if((ref.startsWith("bobitem:")&&items.get(ref.substring(8))==null)||(ref.startsWith("bobblock:")&&pending.get(ref.substring(9))==null))
                throw new java.io.IOException(def.id()+": unknown drop "+ref);
            int max=ref.startsWith("bobitem:")?items.get(ref.substring(8)).material().getMaxStackSize():ref.startsWith("minecraft:")?Objects.requireNonNull(Material.matchMaterial(ref)).getMaxStackSize():Material.NOTE_BLOCK.getMaxStackSize();
            maxStacks+=DropBudget.stacks(DropBudget.maxItems(drop),max);
            if(maxStacks>DropBudget.MAX_STACKS)throw new java.io.IOException(def.id()+": maximum potential drops exceed "+DropBudget.MAX_STACKS+" stacks; reduce amounts or Fortune-enabled entries");
        }}
    }
    BlockRegistry registry() { return registry; }
    PlacedStore store() { return store; }
    String itemId(ItemStack stack) { return stack==null||!stack.hasItemMeta()?null:stack.getItemMeta().getPersistentDataContainer().get(itemKey,PersistentDataType.STRING); }
    ItemStack item(BlockDefinition def,int amount) {
        ItemStack result=new ItemStack(Material.NOTE_BLOCK,amount); var meta=result.getItemMeta();
        meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(def.name()));
        meta.setItemModel(NamespacedKey.fromString("bobblock:block/"+def.id()));
        meta.getPersistentDataContainer().set(itemKey,PersistentDataType.STRING,def.id()); result.setItemMeta(meta); return result;
    }
    void apply(Block b,BlockDefinition def) {
        var state=carrierStates.get(def.id());
        if(!b.getBlockData().equals(state)) b.setBlockData(state,false);
    }
    boolean beginBreak(PlacedStore.Pos pos) { return pendingBreaks.add(pos); }
    boolean pendingBreak(PlacedStore.Pos pos) { return pendingBreaks.contains(pos); }
    void endBreak(PlacedStore.Pos pos) { pendingBreaks.remove(pos); }
    void queueRepair(PlacedStore.Pos pos){
        if(queuedRepairs.add(pos))plugin.getServer().getScheduler().runTask(plugin,()->{queuedRepairs.remove(pos);repair(pos);});
    }
    void repair(PlacedStore.Pos pos) {
        if(pendingBreaks.contains(pos))return;
        String id=store.get(pos); if(id==null) return;
        Block b=pos.loadedBlock(); if(b==null) return;
        if(b.getType()!=Material.NOTE_BLOCK) { store.remove(pos); return; }
        var def=registry.get(id); if(def!=null) apply(b,def);
    }
    private void repairBatch() {
        if(repairWaiting==null&&!chunkSweep.hasNext()&&!sweep.hasNext()) {
            List<PlacedStore.ChunkKey> loaded=new ArrayList<>();
            for(World w:Bukkit.getWorlds())for(Chunk c:w.getLoadedChunks())loaded.add(new PlacedStore.ChunkKey(w.getUID(),c.getX(),c.getZ()));
            chunkSweep=loaded.iterator();
        }
        int visited=0, chunks=0;
        while(visited<256){
            if(sweep.hasNext()){var pos=sweep.next();var live=pos.loadedBlock();if(live!=null&&live.getType()!=Material.NOTE_BLOCK&&!pendingBreak(pos))store.remove(pos);visited++;}
            else if(chunks<32&&(repairWaiting!=null||chunkSweep.hasNext())){
                var key=repairWaiting!=null?repairWaiting:chunkSweep.next();
                var positions=store.cachedPositionsOrPrefetch(key);
                if(positions==null){repairWaiting=key;if(++repairWaits<10)break;positions=store.positions(key);}
                repairWaiting=null;repairWaits=0;sweep=positions.iterator();chunks++;
            }
            else break;
        }
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if(!sender.hasPermission("bobblock.admin")) { sender.sendMessage("You do not have permission."); return true; }
        if(args.length==0) return false;
        switch(args[0].toLowerCase(Locale.ROOT)) {
            case "ore" -> {return ores.command(sender,args);}
            case "status" -> sender.sendMessage("BobBlock: "+store.status()+", pending breaks="+pendingBreaks.size()+", pack reload="+plugin.isReloading());
            case "backup" -> {backupRequested=true;sender.sendMessage("SQLite integrity check and backup requested; check console for result.");}
            case "audit" -> {
                if(!(sender instanceof Player player)){sender.sendMessage("Run /bobblock audit as a player in the chunk to inspect.");return true;}
                var chunk=player.getLocation().getChunk();var key=new PlacedStore.ChunkKey(player.getWorld().getUID(),chunk.getX(),chunk.getZ());
                boolean clean=args.length==2&&args[1].equalsIgnoreCase("forget-stale");
                if(args.length>1&&!clean){sender.sendMessage("/bobblock audit [forget-stale]");return true;}
                int matched=0,mismatch=0,missing=0;
                for(var pos:store.positions(key)){
                    var block=pos.loadedBlock();var def=registry.get(store.get(pos));
                    if(block==null||def==null||block.getType()!=Material.NOTE_BLOCK){missing++;if(clean&&!pendingBreak(pos)&&!queuedRepairs.contains(pos))store.remove(pos);continue;}
                    if(block.getBlockData().equals(Bukkit.createBlockData(def.blockState())))matched++;else {mismatch++;if(clean&&!pendingBreak(pos)&&!queuedRepairs.contains(pos))store.remove(pos);}
                }
                sender.sendMessage("BobBlock audit (current chunk, "+(clean?"stale records forgotten":"read-only")+"): "+matched+" matched, "+mismatch+" carrier state mismatch, "+missing+" missing. Unregistered copied carriers are not inferred.");
            }
            case "list" -> sender.sendMessage("BOBBlock: "+String.join(", ",registry.ids())+" ("+registry.ids().size()+" active; up to "+CarrierSlots.MAX+" carrier slots)");
            case "pack", "reload" -> {
                try { if(args[0].equalsIgnoreCase("reload")) plugin.reloadSettings(); else plugin.reloadEngine(); sender.sendMessage("BOBBlock: resource pack build queued; see console for result."); }
                catch(Exception ex) { sender.sendMessage("BOBBlock: "+ex.getMessage()); plugin.getLogger().log(Level.WARNING,"Reload rejected",ex); }
            }
            case "give" -> {
                if(args.length<3||args.length>4) { sender.sendMessage("/bobblock give <player> <id> [amount]"); return true; }
                Player target=Bukkit.getPlayerExact(args[1]); var def=registry.get(args[2].toLowerCase(Locale.ROOT));
                if(target==null||def==null) { sender.sendMessage("Unknown online player or block ID."); return true; }
                int count=1; try { if(args.length==4) count=Integer.parseInt(args[3]); } catch(NumberFormatException e) { sender.sendMessage("Amount must be an integer."); return true; }
                if(count<1||count>2304) { sender.sendMessage("Amount must be 1-2304."); return true; }
                int left=count; while(left>0) { int n=Math.min(64,left); target.getInventory().addItem(item(def,n)).values().forEach(s->target.getWorld().dropItemNaturally(target.getLocation(),s)); left-=n; }
                sender.sendMessage("Gave "+count+" x "+def.id()+" to "+target.getName());
            }
            default -> { return false; }
        } return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args) {
        if(!sender.hasPermission("bobblock.admin")) return List.of();
        Collection<String> options=List.of();
        if(args.length==1) options=List.of("give","list","reload","pack","ore","audit","status","backup");
        else if(args[0].equalsIgnoreCase("audit")&&args.length==2)options=List.of("forget-stale");
        else if(args[0].equalsIgnoreCase("ore")) {
            if(args.length==2)options=List.of("list","info","preview","test");
            else if(args.length==3&&!args[1].equalsIgnoreCase("list"))options=registry.ores().keySet();
        }
        else if(args[0].equalsIgnoreCase("give")) {
            if(args.length==2) options=Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
            else if(args.length==3) options=registry.ids(); else if(args.length==4) options=List.of("1","16","64");
        }
        String prefix=args.length==0?"":args[args.length-1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s->s.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();
    }
}
