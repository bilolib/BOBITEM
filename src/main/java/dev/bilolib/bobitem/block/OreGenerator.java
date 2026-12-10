package dev.bilolib.bobitem.block;

import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.world.*;
import org.bukkit.generator.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.logging.Level;

/** Generation threads use only LimitedRegion and immutable rule snapshots.
 * A per-chunk journal bridges asynchronous generation and the main-thread placed-block store.
 */
final class OreGenerator extends BlockPopulator implements Listener {
    private record Entry(String id,OreRules rules,BlockData state) {}
    private final BlockEngine engine;
    private final Path root;
    private final ReentrantReadWriteLock lock=new ReentrantReadWriteLock(true);
    private List<Entry> entries=List.of(); // guarded by lock
    private long nextRetryScan;
    private final Map<PlacedStore.ChunkKey,Long> retryImports=new LinkedHashMap<>();
    private final Set<Path> imported=new HashSet<>(); // main thread only
    OreGenerator(BlockEngine engine,Path root) {this.engine=engine;this.root=root;}
    void lockReload(){lock.writeLock().lock();}
    void unlockReload(){lock.writeLock().unlock();}
    void configure(BlockRegistry registry) {
        var next=new ArrayList<Entry>();
        registry.ores().forEach((id,rules)->next.add(new Entry(id,rules,Bukkit.createBlockData(registry.get(id).blockState()))));
        entries=List.copyOf(next);
    }
    void start() {
        Bukkit.getPluginManager().registerEvents(this,engine.plugin());
        for(World world:Bukkit.getWorlds()) {
            attach(world);
            for(Chunk chunk:world.getLoadedChunks()) {prefetch(chunk);importChunk(chunk);}
        }
    }
    void close() {
        lockReload();try{entries=List.of();}finally{unlockReload();}
        for(World world:Bukkit.getWorlds())world.getPopulators().remove(this);
    }
    private void attach(World world){if(!world.getPopulators().contains(this))world.getPopulators().add(this);}
    @EventHandler public void init(WorldInitEvent e){attach(e.getWorld());}
    @EventHandler public void loadWorld(WorldLoadEvent e){attach(e.getWorld());}
    @EventHandler(priority=EventPriority.LOWEST) public void loadChunk(ChunkLoadEvent e){prefetch(e.getChunk());importChunk(e.getChunk());}
    private PlacedStore.ChunkKey key(Chunk c){return new PlacedStore.ChunkKey(c.getWorld().getUID(),c.getX(),c.getZ());}
    private void prefetch(Chunk c){engine.store().prefetch(key(c));}
    @EventHandler public void unloadChunk(ChunkUnloadEvent e){var key=key(e.getChunk());engine.store().cancelPrefetch(key);retryImports.remove(key);}
    void retryFailedImports(){
        long now=System.nanoTime();if(now<nextRetryScan)return;nextRetryScan=now+java.util.concurrent.TimeUnit.SECONDS.toNanos(1);int count=0;
        for(var key:List.copyOf(retryImports.keySet())){
            if(count>=8)break;
            Long due=retryImports.get(key);if(due==null||now<due)continue;
            retryImports.remove(key);var world=Bukkit.getWorld(key.world());
            if(world!=null&&world.isChunkLoaded(key.x(),key.z())){count++;importChunk(world.getChunkAt(key.x(),key.z()));}
        }
    }
    private Path journal(UUID world,int cx,int cz){return root.resolve(world.toString()).resolve(cx+"_"+cz+".properties");}
    private static Properties read(Path path)throws IOException {var p=new Properties();try(var in=Files.newInputStream(path)){p.load(in);}return p;}
    Set<String> pendingIds()throws IOException {
        Set<String> ids=new HashSet<>();if(!Files.isDirectory(root))return ids;
        try(var paths=Files.walk(root)) {
            for(Path p:paths.filter(x->Files.isRegularFile(x)&&x.toString().endsWith(".properties")).toList()) {
                if(imported.contains(p))continue;
                var data=read(p);for(String k:data.stringPropertyNames())ids.add(data.getProperty(k));
            }
        }
        return ids;
    }
    @Override public void populate(WorldInfo world,Random ignored,int cx,int cz,LimitedRegion region) {
        lock.readLock().lock();
        try {
            if(entries.isEmpty())return;
            Path path=journal(world.getUID(),cx,cz);
            Map<OrePlanner.Cell,Entry> plan=new LinkedHashMap<>();
            for(Entry e:entries) {
                if(plan.size()>=OrePlanner.MAX_PER_CHUNK)break;
                if(!e.rules().matchesWorld(world.getName()))continue;
                for(var p:OrePlanner.plan(world.getSeed(),e.id(),cx,cz,world.getMinHeight(),world.getMaxHeight(),e.rules().settings(),
                    new OrePlanner.Terrain(){
                        public boolean eligible(OrePlanner.Cell p){return region.isInRegion(p.x(),p.y(),p.z())&&e.rules().replace().contains(region.getType(p.x(),p.y(),p.z()))&&e.rules().matchesBiome(region.getBiome(p.x(),p.y(),p.z()));}
                        public boolean exposed(OrePlanner.Cell p){
                            for(var n:p.neighbors())if(n.y()>=world.getMinHeight()&&n.y()<world.getMaxHeight()&&region.isInRegion(n.x(),n.y(),n.z())&&region.getType(n.x(),n.y(),n.z()).isAir())return true;
                            return false;
                        }
                    },plan.keySet(),OrePlanner.MAX_PER_CHUNK-plan.size()))plan.put(p,e);
            }
            if(plan.isEmpty())return;
            if(Files.exists(path)){engine.plugin().getLogger().warning("Existing ore journal retained for "+path);return;}
            // Persist positions before emitting any carrier blocks. Never touch the live World here.
            var data=new Properties();plan.forEach((p,e)->data.setProperty(p.x()+","+p.y()+","+p.z(),e.id()));
            Files.createDirectories(path.getParent());
            Path temp=Files.createTempFile(path.getParent(),"ore-",".tmp");
            try {try(var out=new FileOutputStream(temp.toFile())){data.store(out,"BOBBlock generated ore journal");out.getFD().sync();}BlockRegistry.move(temp,path);}
            finally {Files.deleteIfExists(temp);}
            plan.forEach((p,e)->region.setBlockData(p.x(),p.y(),p.z(),e.state().clone()));
        }catch(Exception ex){engine.plugin().getLogger().log(Level.SEVERE,"Ore generation failed in "+world.getName()+" chunk "+cx+","+cz,ex);}
        finally{lock.readLock().unlock();}
    }
    void importChunk(Chunk chunk) {
        Path path=journal(chunk.getWorld().getUID(),chunk.getX(),chunk.getZ());
        if(imported.contains(path)||!Files.isRegularFile(path))return;
        try {
            Properties data=read(path);
            // Resolve all IDs before importing; keep journal intact if a definition is missing.
            for(String k:data.stringPropertyNames())if(engine.registry().get(data.getProperty(k))==null)throw new IOException("Missing ore definition: "+data.getProperty(k));
            Map<OrePlanner.Cell,String> validated=new LinkedHashMap<>();
            for(String k:data.stringPropertyNames()) {
                String[] xyz=k.split(",");if(xyz.length!=3)throw new IOException("Invalid ore journal coordinate: "+k);
                int x=Integer.parseInt(xyz[0]),y=Integer.parseInt(xyz[1]),z=Integer.parseInt(xyz[2]);
                if(x>>4!=chunk.getX()||z>>4!=chunk.getZ()||y<chunk.getWorld().getMinHeight()||y>=chunk.getWorld().getMaxHeight())throw new IOException("Ore journal outside chunk: "+k);
                validated.put(new OrePlanner.Cell(x,y,z),data.getProperty(k));
            }
            for(var entry:validated.entrySet()){var p=entry.getKey();
                var b=chunk.getBlock(p.x()&15,p.y(),p.z()&15);
                // No retro-generation: only register carriers already written by the populator.
                if(b.getType()!=Material.NOTE_BLOCK||engine.store().get(b)!=null)continue;
                var def=engine.registry().get(entry.getValue());
                if(!b.getBlockData().equals(Bukkit.createBlockData(def.blockState())))continue;
                engine.store().put(b,def.id());
            }
            imported.add(path);retryImports.remove(key(chunk));
        }catch(Exception ex){retryImports.put(key(chunk),System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5));engine.plugin().getLogger().log(Level.SEVERE,"Cannot import ore journal "+path+"; retry scheduled while chunk is loaded",ex);}
    }
    void afterSave() {
        for(var it=imported.iterator();it.hasNext();) {
            Path p=it.next();try{Files.deleteIfExists(p);it.remove();}catch(IOException ex){engine.plugin().getLogger().warning("Cannot remove saved ore journal: "+p);}
        }
    }
    boolean command(CommandSender sender,String[] args) {
        var ores=engine.registry().ores();
        if(args.length==2&&args[1].equalsIgnoreCase("list")) {
            sender.sendMessage("Enabled natural ores ("+ores.size()+"): "+String.join(", ",ores.keySet()));return true;
        }
        if(args.length!=3){sender.sendMessage("/bobblock ore <list|info|preview|test> [id]");return true;}
        String id=args[2].toLowerCase(Locale.ROOT);var r=ores.get(id);
        if(r==null){sender.sendMessage("Natural generation disabled or unknown block: "+id);return true;}
        var s=r.settings();
        switch(args[1].toLowerCase(Locale.ROOT)) {
            case "info" -> sender.sendMessage(id+": worlds="+r.worlds()+", Y="+s.minY()+".."+s.maxY()+", attempts="+s.attempts()+", vein="+s.minSize()+".."+s.maxSize()+", chance="+s.chance()+"%, air discard="+s.discard()+", replace="+r.replace()+", biomes="+(r.biomes().isEmpty()?"ALL":r.biomes()));
            case "preview","test" -> {
                if(!(sender instanceof Player p)){sender.sendMessage("Run this command in-game to preview your current chunk.");return true;}
                var world=p.getWorld();var chunk=p.getLocation().getChunk();int cx=chunk.getX(),cz=chunk.getZ();
                if(!r.matchesWorld(world.getName())){sender.sendMessage("This world is not enabled for "+id);return true;}
                var points=OrePlanner.plan(world.getSeed(),id,cx,cz,world.getMinHeight(),world.getMaxHeight(),s,new OrePlanner.Terrain(){
                    public boolean eligible(OrePlanner.Cell q){var b=chunk.getBlock(q.x()&15,q.y(),q.z()&15);return r.replace().contains(b.getType())&&r.matchesBiome(b.getBiome());}
                    public boolean exposed(OrePlanner.Cell q){for(var n:q.neighbors())if(n.x()>>4==cx&&n.z()>>4==cz&&n.y()>=world.getMinHeight()&&n.y()<world.getMaxHeight()&&chunk.getBlock(n.x()&15,n.y(),n.z()&15).getType().isAir())return true;return false;}
                },Set.of(),OrePlanner.MAX_PER_CHUNK);
                sender.sendMessage("Dry run: "+id+" would replace "+points.size()+" blocks in current chunk (single ore, current terrain, no edge air check). No blocks changed.");
                if(!points.isEmpty()) {var q=points.getFirst();sender.sendMessage("Example candidate: "+q.x()+", "+q.y()+", "+q.z());}
            }
            default -> sender.sendMessage("/bobblock ore <list|info|preview|test> [id]");
        }
        return true;
    }
}
