package dev.bilolib.bobitem.pack;

import dev.bilolib.bobitem.BobItem;
import org.bukkit.scheduler.BukkitTask;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Debounced async filesystem polling; all registry/config operations stay on main thread. */
public final class AssetWatcher implements AutoCloseable {
    private final BobItem plugin;
    private BukkitTask task;
    private final ReloadTracker<Map<Path,AssetFingerprint.Stamp>> tracker=new ReloadTracker<>();
    private volatile long generation;
    private boolean watchItems,watchBlocks;
    private long scanTicks;
    public void reconfigure()throws IOException{
        if(watchItems!=plugin.getConfig().getBoolean("auto-items.watch",true)||watchBlocks!=plugin.getConfig().getBoolean("auto-blocks.watch",true)||scanTicks!=Math.max(20L,plugin.getConfig().getLong("auto-items.scan-ticks",20L))) start();
    }
    private final AtomicBoolean scanning=new AtomicBoolean();
    public AssetWatcher(BobItem plugin){this.plugin=plugin;}
    public void start()throws IOException{
        close();
        boolean items=plugin.getConfig().getBoolean("auto-items.watch",true),blocks=plugin.getConfig().getBoolean("auto-blocks.watch",true);
        watchItems=items;watchBlocks=blocks;scanTicks=Math.max(20L,plugin.getConfig().getLong("auto-items.scan-ticks",20L));
        Path root=plugin.getDataFolder().toPath();
        tracker.reset(AssetFingerprint.capture(root,items,blocks));
        if(!items&&!blocks)return;
        long token=generation;
        long ticks=Math.max(20L,plugin.getConfig().getLong("auto-items.scan-ticks",20L));
        var scheduler=plugin.getServer().getScheduler();
        task=scheduler.runTaskTimerAsynchronously(plugin,()->{
            if(token!=generation||!scanning.compareAndSet(false,true))return;
            try{
                var now=AssetFingerprint.capture(root,items,blocks);
                if(token==generation)scheduler.runTask(plugin,()->{if(token==generation)accept(now);});
            }catch(Exception ex){if(token==generation)plugin.getLogger().warning("Asset scan failed: "+ex.getMessage());}
            finally{scanning.set(false);}
        },ticks,ticks);
    }
    private void accept(Map<Path,AssetFingerprint.Stamp> now){
        if(plugin.isReloading())return;
        if(!tracker.observe(now,System.nanoTime()))return;
        try{plugin.reloadAssets(false);}catch(Exception ex){completed(false);plugin.getLogger().warning("Automatic reload failed: "+ex.getMessage());}
    }
    /** Called on the main thread, only after the candidate has been published or rejected. */
    public void completed(boolean success){
        tracker.complete(success,System.nanoTime());
    }
    @Override public void close(){generation++;if(task!=null){task.cancel();task=null;}}
}
