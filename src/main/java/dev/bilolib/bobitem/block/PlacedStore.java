package dev.bilolib.bobitem.block;

import org.bukkit.block.Block;
import org.bukkit.Bukkit;
import org.bukkit.World;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Main-thread index with one asynchronous, transactional writer. */
final class PlacedStore {
    record Pos(UUID world,int x,int y,int z) {
        static Pos of(Block b) { return new Pos(b.getWorld().getUID(),b.getX(),b.getY(),b.getZ()); }
        String encode() { return world+","+x+","+y+","+z; }
        static Pos decode(String s) { String[] a=s.split(","); if(a.length!=4) throw new IllegalArgumentException(s); return new Pos(UUID.fromString(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3])); }
        Block loadedBlock() { World w=Bukkit.getWorld(world); return w!=null && w.isChunkLoaded(x>>4,z>>4) && y>=w.getMinHeight() && y<w.getMaxHeight() ? w.getBlockAt(x,y,z) : null; }
        ChunkKey chunk(){return new ChunkKey(world,x>>4,z>>4);}
    }
    record ChunkKey(UUID world,int x,int z) {String encode(){return world+","+x+","+z;}}
    private final Path path;
    private final int maxChunks;
    private final boolean durable;
    private final LinkedHashMap<ChunkKey,Map<Pos,String>> cache=new LinkedHashMap<>(16,.75f,true);
    private final Map<Pos,String> dirty=new LinkedHashMap<>();
    private Map<Pos,String> inFlight=Map.of();
    private Future<?> job;
    private BlockDatabase db,reader,prefetchReader;
    private final Map<ChunkKey,Future<Map<Pos,String>>> prefetches=new LinkedHashMap<>();
    private final ThreadPoolExecutor prefetchWorker=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(64),r->{Thread t=new Thread(r,"BobItem-SQLite-Read");t.setDaemon(true);return t;});
    private Future<?> maintenance;
    private long lastBackup=System.nanoTime();
    private final ExecutorService writer=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"BobItem-SQLite");t.setDaemon(true);return t;});
    PlacedStore(Path path,int maxChunks,boolean durable) { this.path=path;this.maxChunks=Math.max(16,Math.min(4096,maxChunks));this.durable=durable; }
    void load() throws Exception {
        db=new BlockDatabase(path.resolveSibling("placed-blocks.db"));
        db.migrate(path);
        db.backup(path.resolveSibling("placed-blocks.startup-backup.db"));
        reader=new BlockDatabase(path.resolveSibling("placed-blocks.db"),true);
        prefetchReader=new BlockDatabase(path.resolveSibling("placed-blocks.db"),true);
    }
    private Map<Pos,String> chunk(ChunkKey key){
        var existing=cache.get(key);if(existing!=null)return existing;
        Map<Pos,String> result=null;
        var queued=prefetches.remove(key);
        if(queued!=null){if(queued.isDone())try{result=queued.get();}catch(Exception ignored){}else queued.cancel(false);}
        if(result==null)try{result=readPositions(reader,key);}
        catch(java.sql.SQLException ex){throw new IllegalStateException("Cannot load block identities for "+key,ex);}
        overlay(result,key,inFlight);overlay(result,key,dirty);
        cacheChunk(key,result);
        return result;
    }
    private void cacheChunk(ChunkKey key,Map<Pos,String> result){
        cache.put(key,result);
        while(cache.size()>maxChunks){var it=cache.keySet().iterator();it.next();it.remove();}
    }
    private static Map<Pos,String> readPositions(BlockDatabase connection,ChunkKey key)throws java.sql.SQLException{
        Map<Pos,String> result=new HashMap<>();
        for(var e:connection.readChunk(key.encode()).entrySet())result.put(Pos.decode(e.getKey()),e.getValue());
        return result;
    }
    void prefetch(ChunkKey key){
        if(cache.containsKey(key)||prefetches.containsKey(key)||prefetches.size()>=Math.min(64,maxChunks))return;
        Map<Pos,String> outstanding=new HashMap<>();
        for(var changes:List.of(inFlight,dirty))changes.forEach((p,id)->{if(p.chunk().equals(key))outstanding.put(p,id);});
        try{prefetches.put(key,prefetchWorker.submit(()->{var result=readPositions(prefetchReader,key);overlay(result,key,outstanding);return result;}));}catch(RejectedExecutionException ignored){/* bounded queue; synchronous fallback remains available */}
    }
    void cancelPrefetch(ChunkKey key){var future=prefetches.remove(key);if(future!=null){future.cancel(false);prefetchWorker.purge();}}
    private void collectPrefetches(){
        for(var it=prefetches.entrySet().iterator();it.hasNext();){var entry=it.next();if(!entry.getValue().isDone())continue;
            it.remove();if(cache.containsKey(entry.getKey()))continue;
            try{var result=entry.getValue().get();overlay(result,entry.getKey(),inFlight);overlay(result,entry.getKey(),dirty);cacheChunk(entry.getKey(),result);}catch(Exception ignored){/* synchronous fallback will report any persistent database error */}
        }
    }
    private static void overlay(Map<Pos,String> data,ChunkKey key,Map<Pos,String> changes){
        changes.forEach((p,id)->{if(p.chunk().equals(key)){if(id==null)data.remove(p);else data.put(p,id);}});
    }
    String get(Block b) { return get(Pos.of(b)); }
    String get(Pos p) { return chunk(p.chunk()).get(p); }
    private void change(Pos p,String id){
        var data=chunk(p.chunk());if(Objects.equals(data.get(p),id))return;
        cancelPrefetch(p.chunk());
        if(durable){
            // Optional strict mode: synchronous FULL WAL commit. The game world's own save is still independent.
            Map<String,String> one=new HashMap<>();one.put(p.encode(),id);
            try{db.write(one);}catch(java.sql.SQLException ex){throw new IllegalStateException("Durable block write failed",ex);}
        }else dirty.put(p,id);
        if(id==null)data.remove(p);else data.put(p,id);
    }
    void put(Block b,String id){change(Pos.of(b),id);}
    void remove(Pos p){change(p,null);}
    Set<String> ids(){
        try{Set<String> result=reader.ids();for(var changes:List.of(inFlight,dirty))for(String id:changes.values())if(id!=null)result.add(id);return result;}
        catch(java.sql.SQLException ex){throw new IllegalStateException("Cannot read placed block IDs",ex);}
    }
    List<Pos> positions(ChunkKey key){return new ArrayList<>(chunk(key).keySet());}
    List<Pos> cachedPositionsOrPrefetch(ChunkKey key){var found=cache.get(key);if(found==null){prefetch(key);return null;}return new ArrayList<>(found.keySet());}
    private void submit(){
        if(dirty.isEmpty())return;
        inFlight=new LinkedHashMap<>(dirty);dirty.clear();
        Map<String,String> encoded=new LinkedHashMap<>();inFlight.forEach((p,id)->encoded.put(p.encode(),id));
        job=writer.submit(()->{db.write(encoded);return null;});
    }
    private void finish() throws Exception {
        if(job==null)return;
        try{job.get();}catch(ExecutionException ex){Map<Pos,String> retry=new LinkedHashMap<>(inFlight);retry.putAll(dirty);dirty.clear();dirty.putAll(retry);throw new IOException("SQLite batch failed; retained for retry",ex.getCause());}
        finally{job=null;inFlight=Map.of();}
    }
    /** True only if every mutation observed so far is committed. */
    boolean save() throws Exception {
        collectPrefetches();
        if(job!=null){if(!job.isDone())return false;finish();}
        if(!dirty.isEmpty()){submit();return false;}
        return true;
    }
    String status(){return "cached chunks="+cache.size()+"/"+maxChunks+", prefetch="+prefetches.size()+", queued changes="+dirty.size()+", writing changes="+inFlight.size()+", durable="+durable;}
    boolean maintenance(java.util.function.Consumer<String> report,boolean force){
        if(maintenance!=null&&!maintenance.isDone())return false;
        if(!force&&System.nanoTime()-lastBackup<TimeUnit.HOURS.toNanos(6))return false;
        lastBackup=System.nanoTime();
        maintenance=writer.submit(()->{
            try{
                String result=db.integrity();if(!result.equals("ok")){report.accept("SQLite integrity check failed: "+result);return;}
                Path dir=path.resolveSibling("backups");Files.createDirectories(dir);
                db.backup(dir.resolve("placed-blocks-"+System.currentTimeMillis()+".db"));
                try(var files=Files.list(dir)){
                    var backups=files.filter(p->p.getFileName().toString().matches("placed-blocks-[0-9]+\\.db")).sorted(Comparator.reverseOrder()).toList();
                    for(int i=7;i<backups.size();i++)Files.deleteIfExists(backups.get(i));
                }
                report.accept("SQLite quick_check: ok; rotating backup complete.");
            }catch(Exception ex){report.accept("SQLite maintenance failed: "+ex);}
        });
        return true;
    }
    void close() throws Exception {
        try {if(db!=null){try{finish();}catch(IOException failed){/* failed batch remains dirty; retry once during shutdown */}submit();finish();}}
        finally {writer.shutdown();prefetches.values().forEach(f->f.cancel(false));prefetches.clear();prefetchWorker.shutdown();
            try{if(maintenance!=null)maintenance.get();}
            finally{try{if(prefetchReader!=null)prefetchReader.close();}finally{try{if(reader!=null)reader.close();}finally{if(db!=null)db.close();}}}}

    }
}
