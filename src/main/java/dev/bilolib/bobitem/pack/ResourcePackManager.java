package dev.bilolib.bobitem.pack;

import dev.bilolib.bobitem.BobItem;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

public final class ResourcePackManager implements Listener, AutoCloseable {
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("BobItem:resourcepack".getBytes(StandardCharsets.UTF_8));
    private final BobItem plugin;
    private ResourcePackHost host;
    private String bind;
    private int port;
    private URI publicUrl;
    private ResourcePackRequest request;

    public ResourcePackManager(BobItem plugin) { this.plugin = plugin; }

    /** Prepare a new listener and resource-pack request before replacing the active revision. */
    public final class Prepared implements AutoCloseable {
        private final ResourcePackHost candidate;
        private final boolean enabled, owned;
        private final String nextBind;
        private final int nextPort;
        private final URI nextUrl;
        private final boolean required;
        private final Component prompt;
        private ResourcePackHost.Snapshot snapshot;
        private ResourcePackRequest nextRequest;
        private boolean committed;
        private Prepared(boolean enabled,ResourcePackHost candidate,boolean owned,String bind,int port,URI url){
            this.enabled=enabled;this.candidate=candidate;this.owned=owned;this.nextBind=bind;this.nextPort=port;this.nextUrl=url;
            this.required=plugin.getConfig().getBoolean("resource-pack.required",true);
            this.prompt=Component.text(plugin.getConfig().getString("resource-pack.prompt","Please install the custom item resource pack."));
        }
        public void stage(Path zip)throws IOException {
            if(!enabled)return;
            snapshot=ResourcePackHost.readSnapshot(zip);
            URI url=URI.create(nextUrl.toASCIIString()+"/bobitem/"+snapshot.hash()+".zip");
            nextRequest=ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK_ID,url,snapshot.hash())).replace(false)
                .required(required)
                .prompt(prompt).build();
        }
        public void commit(boolean forceSend){
            if(!enabled){ResourcePackManager.this.close();committed=true;return;}
            boolean changed=candidate.publish(snapshot)||!nextUrl.equals(publicUrl)||owned;
            ResourcePackHost old=host;host=candidate;bind=nextBind;port=nextPort;publicUrl=nextUrl;request=nextRequest;committed=true;
            if(old!=null&&old!=candidate)old.close();
            if(changed||forceSend)for(Player p:plugin.getServer().getOnlinePlayers())try{send(p);}catch(RuntimeException ex){plugin.getLogger().warning("Pack delivery failed for "+p.getName()+": "+ex.getMessage());}
        }
        public void close(){if(!committed&&owned&&candidate!=null)candidate.close();}
    }
    public Prepared prepare() throws IOException {
        if(!plugin.getConfig().getBoolean("resource-pack.hosting.enabled",true))return new Prepared(false,null,false,null,0,null);
        String nextBind=plugin.getConfig().getString("resource-pack.hosting.bind-address","0.0.0.0");
        int nextPort=plugin.getConfig().getInt("resource-pack.hosting.port",8080);
        String base=plugin.getConfig().getString("resource-pack.hosting.public-url","http://127.0.0.1:8080");
        URI nextUrl;
        try{
            nextUrl=URI.create(base.replaceAll("/+$",""));
            if(!("http".equals(nextUrl.getScheme())||"https".equals(nextUrl.getScheme()))||nextUrl.getHost()==null||nextUrl.getQuery()!=null||nextUrl.getFragment()!=null||nextUrl.getUserInfo()!=null)throw new IllegalArgumentException();
        }catch(IllegalArgumentException e){throw new IOException("Invalid hosting.public-url: "+base,e);}
        if(nextPort<1||nextPort>65535)throw new IOException("Invalid HTTP port: "+nextPort);
        boolean restart=host==null||!nextBind.equals(bind)||nextPort!=port;
        if(host!=null&&nextPort==port&&restart)throw new IOException("Changing HTTP bind address on the same port requires a server restart");
        ResourcePackHost candidate=restart?new ResourcePackHost(nextBind,nextPort):host;
        if(restart)plugin.getLogger().info("Resource Pack HTTP prepared: "+nextBind+":"+nextPort+" | "+nextUrl);
        if(nextUrl.getHost().equals("127.0.0.1")||nextUrl.getHost().equals("localhost"))plugin.getLogger().warning("Resource pack URL is local-only; remote clients cannot download it.");
        return new Prepared(true,candidate,restart,nextBind,nextPort,nextUrl);
    }

    public void send(Player player) {
        if (request == null || !player.isOnline()) return;
        // Replace only our own pack, not packs from other plugins.
        player.removeResourcePacks(PACK_ID);
        player.sendResourcePacks(request);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> send(player), 20L);
    }

    @EventHandler public void onStatus(PlayerResourcePackStatusEvent event) {
        if (!PACK_ID.equals(event.getID())) return;
        plugin.getLogger().info("Resource Pack " + event.getPlayer().getName() + ": " + event.getStatus());
    }

    @Override public void close() {
        request = null;
        if (host != null) { host.close(); host = null; }
    }
}
