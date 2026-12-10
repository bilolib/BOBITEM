package dev.bilolib.bobitem.block;

import dev.bilolib.bobitem.config.DataLayout;

import com.google.gson.JsonParser;
import static dev.bilolib.bobitem.config.StrictYaml.*;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class BlockRegistry {
    private final Path root;
    private Map<String,BlockDefinition> blocks = Map.of();
    private Map<String,OreRules> ores=Map.of();
    private Properties preparedSlots;
    Map<String,OreRules> ores() {return ores;}
    BlockRegistry(Path root) { this.root=root; }
    BlockDefinition get(String id) { return blocks.get(id); }
    Collection<BlockDefinition> all() { return blocks.values(); }
    Set<String> ids() { return blocks.keySet(); }

    void load(Set<String> placedIds, boolean auto, boolean extended) throws Exception {
        var yaml=new YamlConfiguration(); yaml.load(root.resolve("blocks.yml").toFile());
        ConfigurationSection section=yaml.getConfigurationSection("blocks");
        if(section==null) throw new IOException("blocks.yml must contain a blocks section (use blocks: {} for empty)");
        Properties slots=new Properties(); Path slotFile=DataLayout.data(root).resolve("slots.properties");
        if(Files.exists(slotFile)) try(var in=Files.newInputStream(slotFile)) { slots.load(in); }
        Set<Integer> used=new HashSet<>();
        for(String id:slots.stringPropertyNames()) {
            int n=Integer.parseInt(slots.getProperty(id));
            if(n<1 || n>CarrierSlots.MAX || !used.add(n)) throw new IOException("Invalid slots.properties: "+id);
        }
        Map<String,BlockDefinition> next=new LinkedHashMap<>();
        Map<String,OreRules> nextOres=new LinkedHashMap<>();
        if (auto) {
            Set<String> usedTextures = new HashSet<>();
            for (String id : section.getKeys(false)) {
                var config = section.getConfigurationSection(id);
                if (config != null && config.getString("texture") != null) usedTextures.add(config.getString("texture"));
            }
            try (var paths = Files.list(DataLayout.asset(root,"blocks"))) {
                for (Path png : paths.filter(Files::isRegularFile).sorted().toList()) {
                    String file = png.getFileName().toString();
                    if (!file.matches("[a-z0-9_-]+\\.png") || usedTextures.contains(file)) continue;
                    String id = file.substring(0, file.length()-4);
                    if (section.contains(id)) continue;
                    var config = section.createSection(id);
                    config.set("texture", file);
                    config.set("name", id.replace('_', ' '));
                }
            }
        }
        for(String id:section.getKeys(false)) {
            if(!id.matches("[a-z0-9_-]+")) throw new IOException("Invalid block ID: "+id);
            var s=section.getConfigurationSection(id);
            if(s==null) throw new IOException("Invalid section: "+id);
            if(!bool(s,"enabled",true)) continue;
            String texture=string(s,"texture",null), model=string(s,"model",null);
            if((texture==null)==(model==null)) throw new IOException(id+": choose exactly one of texture or model");
            if(texture!=null) PackBuilder.asset(DataLayout.asset(root,"blocks"),texture,"png");
            if(model!=null) PackBuilder.asset(DataLayout.asset(root,"block-models"),model,"json");
            int slot;
            if(slots.containsKey(id)) slot=Integer.parseInt(slots.getProperty(id));
            else {
                slot=CarrierSlots.next(used,extended?CarrierSlots.MAX:CarrierSlots.LEGACY_LIMIT);
                if(slot<0) throw new IOException("No unused carrier slots. Extended head slots are opt-in in config.yml; retired IDs remain reserved.");
                slots.setProperty(id,Integer.toString(slot)); used.add(slot);
            }
            BlockRules rules;
            try { rules=BlockRuleLoader.read(s); var ore=OreRules.read(s); if(ore!=null) nextOres.put(id,ore); } catch(IllegalArgumentException ex) { throw new IOException(id+": "+ex.getMessage(),ex); }
            var def=new BlockDefinition(id,string(s,"name",id),texture,model,slot,rules);
            Bukkit.createBlockData(def.blockState()); // fail early if the carrier state is unsupported
            next.put(id,def);
        }
        if(!next.keySet().containsAll(placedIds)) {
            var missing=new TreeSet<>(placedIds); missing.removeAll(next.keySet());
            throw new IOException("Restore definitions for placed blocks before reload: "+missing);
        }
        try(var files=Files.walk(DataLayout.asset(root,"block-models"))) {
            for(Path p:files.filter(x->Files.isRegularFile(x)&&x.toString().endsWith(".json")).toList()) {
                try(var reader=Files.newBufferedReader(p)) {
                    if(!JsonParser.parseReader(reader).isJsonObject()) throw new IOException("Model must be a JSON object: "+p);
                }
            }
        }
        preparedSlots=slots;
        blocks=Collections.unmodifiableMap(next);
        ores=Collections.unmodifiableMap(nextOres);
    }
    void persistSlots() throws IOException {
        Path temp=Files.createTempFile(DataLayout.data(root),"slots-",".tmp");
        try { try(var out=Files.newOutputStream(temp)) { preparedSlots.store(out,"BOBBlock stable slots - do not edit"); }
            move(temp,DataLayout.data(root).resolve("slots.properties"));
        } finally { Files.deleteIfExists(temp); }
    }
    static void move(Path from,Path to) throws IOException {
        try { Files.move(from,to,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
        catch(AtomicMoveNotSupportedException e) { Files.move(from,to,StandardCopyOption.REPLACE_EXISTING); }
    }
}
