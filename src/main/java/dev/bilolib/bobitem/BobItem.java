package dev.bilolib.bobitem;

import dev.bilolib.bobitem.config.DataLayout;

import dev.bilolib.bobitem.command.BobItemCommand;
import dev.bilolib.bobitem.block.BlockEngine;
import dev.bilolib.bobitem.item.ItemRegistry;
import dev.bilolib.bobitem.pack.AssetWatcher;
import dev.bilolib.bobitem.pack.ResourcePackGenerator;
import dev.bilolib.bobitem.pack.ResourcePackManager;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.*;
import org.bukkit.scheduler.BukkitTask;

public final class BobItem extends JavaPlugin {
    private ItemRegistry itemRegistry;
    private ResourcePackGenerator packGenerator;
    private ResourcePackManager packManager;
    private AssetWatcher watcher;
    private BlockEngine blocks;
    private String activeNamespace;
    private String activeConfig;
    private final ExecutorService packWorker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"BobItem-PackBuilder");t.setDaemon(true);return t;});
    private Future<ResourcePackGenerator.Built> packJob;
    private ResourcePackManager.Prepared candidateDelivery;
    private ItemRegistry candidateItems;
    private String candidateConfig,candidateNamespace;
    private boolean candidateForce;
    private BukkitTask packPoll;
    private volatile boolean stopping;
    private CompletableFuture<dev.bilolib.bobitem.api.ContentApi.ReloadResult> apiReload;
    public CompletableFuture<dev.bilolib.bobitem.api.ContentApi.ReloadResult> reloadForApi() throws Exception {
        if (!org.bukkit.Bukkit.isPrimaryThread()) throw new IllegalStateException("Main thread required");
        reloadSettings();
        apiReload=new CompletableFuture<>();
        return apiReload;
    }

    public boolean isReloading(){return packJob!=null;}


    @Override public void onEnable() {
        try {
            saveDefaultConfig();
            // A malformed file must never be overwritten by Bukkit's default fallback.
            getConfig().load(new java.io.File(getDataFolder(),"config.yml"));
            getConfig().options().copyDefaults(true);
            dev.bilolib.bobitem.config.StrictYaml.core(getConfig());
            saveConfig(); // Merge defaults only after successful validation.
            DataLayout.prepare(getDataFolder().toPath(),getConfig().getString("resource-pack.output-zip","bobitem-resourcepack.zip"),getLogger()::info);
            installExampleItems();
            blocks = new BlockEngine(this);
            blocks.initialize();
            packGenerator = new ResourcePackGenerator(this);
            packManager = new ResourcePackManager(this);
            watcher = new AssetWatcher(this);
            getServer().getPluginManager().registerEvents(packManager, this);
            initialLoad();
            getServer().getPluginManager().registerEvents(new dev.bilolib.bobitem.item.ItemInteractionGuard(this),this);
            blocks.start();
            try{watcher.start();}catch(IOException ex){getLogger().warning("Asset watcher could not start: "+ex.getMessage());}
            getServer().getServicesManager().register(dev.bilolib.bobitem.api.ContentApi.class,
                new dev.bilolib.bobitem.api.ContentService(this,blocks),this,org.bukkit.plugin.ServicePriority.Normal);
            packPoll=getServer().getScheduler().runTaskTimer(this,this::finishReload,1L,1L);
            BobItemCommand command = new BobItemCommand(this);
            if (getCommand("bobitem") != null) {
                getCommand("bobitem").setExecutor(command);
                getCommand("bobitem").setTabCompleter(command);
            }
        } catch (Exception e) {
            getLogger().severe("BobItem failed to start: " + e.getMessage());
            e.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
        }
    }
    private void installExampleItems() throws IOException {
        if (Files.exists(getDataFolder().toPath().resolve("items.yml"))) {
            return;
        }

        // Check every bundled example asset before copying any files. The YAML is
        // installed last so an interrupted install can be retried safely.
        List<String> examples = List.of(
                "items/ice_pickaxe.png", "items/soul_pickaxe.png",
                "items/mace.png", "models/bob_mace.json",
                "items/warden_helmet.png", "items/warden_chestplate.png",
                "items/warden_leggings.png", "items/warden_boots.png",
                "armor/warden_layer_1.png", "armor/warden_layer_2.png",
                "items.yml");
        for (String name : examples) {
            if (!hasBundledResource(name)) {
                throw new IOException("Missing bundled example asset: " + name);
            }
        }
        for (String name : examples) {
            installBundled(name);
        }
        getLogger().info("Example items installed successfully.");
    }

    public void installBundled(String name) throws IOException {
        try(var stream=getResource(name)) {
            if(stream==null)throw new IOException("Missing bundled example asset: "+name);
            DataLayout.install(getDataFolder().toPath(),name,stream);
        }
    }

    private boolean hasBundledResource(String path) throws IOException {
        try (var stream = getResource(path)) {
            return stream != null;
        }
    }

    private String resolvePackNamespace()throws IOException {
        String namespace=getConfig().getString("resource-pack.namespace","bobitem");
        if(activeNamespace!=null&&!activeNamespace.equals(namespace))throw new IOException("Changing resource-pack namespace requires migration; reload rejected");
        return namespace;
    }
    private void initialLoad() throws Exception {
        dev.bilolib.bobitem.config.StrictYaml.core(getConfig());
        String namespace=resolvePackNamespace();ItemRegistry next=new ItemRegistry(this);next.load();
        blocks.lockOreReload();
        try(var delivery=packManager.prepare()){
            var defs=blocks.prepare();blocks.validateDrops(next);
            try(var built=packGenerator.build(packGenerator.settings(),next.getDefinitions(),defs)){
                delivery.stage(built.zip());cleanupRetired(packGenerator.install(built,blocks::persistPreparedSlots));
                blocks.commit();itemRegistry=next;activeNamespace=namespace;activeConfig=getConfig().saveToString();delivery.commit(true);
            }
        }finally{blocks.unlockOreReload();}
        logLoaded();
    }
    public void reloadSettings()throws Exception {
        if(isReloading())throw new IOException("A resource pack build is already running");
        try{getConfig().load(new java.io.File(getDataFolder(),"config.yml"));reloadAssets(true);}
        finally{if(activeConfig!=null)getConfig().loadFromString(activeConfig);}
    }
    public void reloadEngine()throws Exception {reloadAssets(true);}
    public void reloadAssets(boolean forceSend)throws Exception {
        if(stopping||isReloading())throw new IOException("A resource pack build is already running or plugin is stopping");
        dev.bilolib.bobitem.config.StrictYaml.core(getConfig());
        String namespace=resolvePackNamespace();ItemRegistry next=new ItemRegistry(this);next.load();
        blocks.lockOreReload();
        ResourcePackManager.Prepared delivery=null;
        try{
            var defs=List.copyOf(blocks.prepare());blocks.validateDrops(next);
            var settings=packGenerator.settings();var items=List.copyOf(next.getDefinitions());
            delivery=packManager.prepare();
            final var stagedDelivery=delivery;
            candidateConfig=getConfig().saveToString();candidateNamespace=namespace;candidateItems=next;candidateForce=forceSend;
            candidateDelivery=delivery;
            packJob=packWorker.submit(()->{
                var built=packGenerator.build(settings,items,defs);
                try{stagedDelivery.stage(built.zip());if(stopping)throw new IOException("Plugin stopping");return built;}
                catch(Exception ex){try{built.close();}catch(IOException cleanup){ex.addSuppressed(cleanup);}throw ex;}
            });
        }catch(Exception ex){if(delivery!=null)delivery.close();candidateDelivery=null;throw ex;}
        finally{blocks.unlockOreReload();}
    }
    private void finishReload(){
        if(packJob==null||!packJob.isDone())return;
        var delivery=candidateDelivery;
        boolean published=false, publicationStarted=false;
        String failure="Unknown error";
        try(delivery;var built=packJob.get()){
            blocks.lockOreReload();
            try{
                blocks.validatePreparedStillValid();
                getConfig().loadFromString(candidateConfig);
                publicationStarted=true;
                cleanupRetired(packGenerator.install(built,blocks::persistPreparedSlots));
                blocks.commit();itemRegistry=candidateItems;activeNamespace=candidateNamespace;activeConfig=candidateConfig;
                delivery.commit(candidateForce);
                published=true;
            }finally{blocks.unlockOreReload();}
            logLoaded();
            if(candidateForce)try{watcher.reconfigure();}catch(IOException ex){getLogger().warning("Asset watcher could not restart: "+ex.getMessage());}
        }catch(Exception ex){
            failure=String.valueOf(ex.getMessage());
            try{getConfig().loadFromString(activeConfig);}catch(Exception restore){ex.addSuppressed(restore);}
            getLogger().log(java.util.logging.Level.WARNING,"Resource pack reload rejected; active definitions retained where publication did not complete",ex);
        }finally{watcher.completed(published);packJob=null;candidateDelivery=null;candidateItems=null;candidateConfig=null;candidateNamespace=null;
            var completion=apiReload;apiReload=null;
            if(completion!=null)completion.complete(new dev.bilolib.bobitem.api.ContentApi.ReloadResult(published,!publicationStarted,published?"Published":failure));
        }
    }
    private void cleanupRetired(java.nio.file.Path path){if(path==null)return;packWorker.execute(()->{try{ResourcePackGenerator.cleanRetired(path);}catch(IOException ex){getLogger().warning("Old pack directory cleanup failed: "+ex.getMessage());}});}
    private void logLoaded(){getLogger().info(itemRegistry.getDefinitions().size()+" custom items and "+blocks.count()+" custom blocks loaded. Resource pack: "+packGenerator.getZipPath());}
    @Override public void onDisable() {
        stopping=true;getServer().getServicesManager().unregisterAll(this);
        if(apiReload!=null){apiReload.complete(new dev.bilolib.bobitem.api.ContentApi.ReloadResult(false,true,"Plugin stopping"));apiReload=null;}
        if(packPoll!=null)packPoll.cancel();
        if(watcher!=null)watcher.close();
        packWorker.shutdown();
        if(packJob!=null){
            try{var built=packJob.get(5,TimeUnit.SECONDS);built.close();}catch(Exception ex){getLogger().warning("Pack worker stopped without publication: "+ex.getMessage());}
            if(candidateDelivery!=null)candidateDelivery.close();
        }
        packWorker.shutdownNow();
        if(blocks!=null)blocks.close();if(packManager!=null)packManager.close();
    }
    public ItemRegistry getItemRegistry() { return itemRegistry; }
}
