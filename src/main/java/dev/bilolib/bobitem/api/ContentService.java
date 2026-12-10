package dev.bilolib.bobitem.api;

import dev.bilolib.bobitem.config.DataLayout;
import dev.bilolib.bobitem.pack.EquipmentAssets;

import dev.bilolib.bobitem.BobItem;
import dev.bilolib.bobitem.block.*;
import dev.bilolib.bobitem.item.*;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.io.IOException;

/** Internal implementation of the public service. Only the interface is an addon contract. */
public final class ContentService implements ContentApi {
    private final BobItem plugin;
    private final BlockEngine blocks;
    public ContentService(BobItem plugin,BlockEngine blocks){this.plugin=plugin;this.blocks=blocks;}
    private void main(){if(!Bukkit.isPrimaryThread()||!plugin.isEnabled())throw new IllegalStateException("BobItem must be enabled; use the server thread");}
    public int version(){return 2;}
    public List<Entry> entries(Kind k){main();return (k==Kind.ITEM?plugin.getItemRegistry().getDefinitions().stream().map(x->new Entry(k,x.id(),x.displayName(),false)):blocks.apiDefinitions().stream().map(x->new Entry(k,x.id(),x.name(),blocks.apiOreEnabled(x.id())))).sorted(Comparator.comparing(Entry::id)).toList();}
    public List<Entry> editableEntries(Kind k)throws Exception{
        main();var active=entries(k);if(k==Kind.ITEM)return active;
        var all=new TreeMap<String,Entry>();for(var e:active)all.put(e.id(),e);
        var section=yaml(Files.readAllBytes(path(k))).getConfigurationSection("blocks");
        if(section!=null)for(String id:section.getKeys(false)){
            var def=section.getConfigurationSection(id);
            if(def!=null&&!def.getBoolean("enabled",true))all.putIfAbsent(id,new Entry(k,id,def.getString("name",id),false));
        }
        return List.copyOf(all.values());
    }
    public ItemStack preview(Kind k,String id){main();if(k==Kind.BLOCK)return blocks.apiItem(id);var d=plugin.getItemRegistry().get(id);if(d==null)throw new IllegalArgumentException("Unknown item: "+id);return new CustomItemFactory(plugin).create(d,1);}
    private Path path(Kind k){return plugin.getDataFolder().toPath().resolve(k==Kind.ITEM?"items.yml":"blocks.yml");}
    private String prefix(Kind k){return k==Kind.ITEM?"items.":"blocks.";}
    private String digest(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    private YamlConfiguration yaml(byte[] bytes)throws Exception{var y=new YamlConfiguration();y.loadFromString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));return y;}
    private static void add(List<Field> f,String key,Object value,String hint){f.add(new Field(key,String.valueOf(value),hint));}
    private static Object get(ConfigurationSection s,String k,Object def){return s==null?def:s.get(k,def);}
    private static String joined(ConfigurationSection s,String k,List<String> fallback){return s!=null&&s.contains(k)?String.join("|",s.getStringList(k)):String.join("|",fallback);}
    public Draft edit(Kind k,String id)throws Exception{return draft(k,id,false);}
    public Draft create(Kind k,String id)throws Exception{return draft(k,id,true);}
    private Draft draft(Kind k,String id,boolean create)throws Exception{
        main();FieldCodec.id(id);if(plugin.isReloading())throw new IllegalStateException("Reload in progress; try again after completion");
        byte[] bytes=Files.readAllBytes(path(k));var y=yaml(bytes);var s=y.getConfigurationSection(prefix(k)+id);
        boolean active=entries(k).stream().anyMatch(e->e.id().equals(id));
        if(create&&(active||y.contains(prefix(k)+id)))throw new IllegalArgumentException("ID already exists");
        if(!create&&!active&&(k!=Kind.BLOCK||s==null||s.getBoolean("enabled",true)))throw new IllegalArgumentException("Unknown ID");
        var f=new ArrayList<Field>();
        if(k==Kind.ITEM){
            var d=create?null:plugin.getItemRegistry().get(id);
            add(f,"display-name",get(s,"display-name",d==null?id:d.displayName()),"Text; & color codes");
            add(f,"type",d==null?"2d":d.type(),"2d or 3d");
            add(f,"material",d==null?"PAPER":d.material().name(),"Vanilla item material");
            add(f,"texture",get(s,"texture",d==null?id+".png":d.texture()),"Existing assets/textures/items/ PNG");
            add(f,"model",get(s,"model",d==null?id+".json":d.model()),"Existing assets/models/items/ JSON (3d only)");
            add(f,"armor-texture",get(s,"armor-texture",d==null?"":d.armorTexture()),"Existing assets/textures/armor/ PNG; empty = vanilla armor");
            add(f,"shield-blocking-model",get(s,"shield-blocking-model",d==null?"":d.shieldBlockingModel()),"Existing assets/models/items/ JSON; optional for 3D shields");
            add(f,"lore",joined(s,"lore",d==null?List.of():d.lore()),"Lines separated by |; empty clears");
            add(f,"unbreakable",get(s,"unbreakable",d!=null&&d.unbreakable()),"true/false");
            add(f,"glow",get(s,"glow",d!=null&&d.glow()),"true/false");
        }else{
            var d=blocks.apiDefinitions().stream().filter(x->x.id().equals(id)).findFirst().orElse(null);
            var r=d!=null?d.rules():s!=null?BlockRuleLoader.read(s):BlockRules.defaults();
            add(f,"enabled",get(s,"enabled",true),"Disable only if no placed blocks or dependent drops remain");
            add(f,"name",get(s,"name",d==null?id:d.name()),"Text; & color codes");
            add(f,"texture",get(s,"texture",d==null?(s!=null&&s.contains("model")?"":id+".png"):Objects.toString(d.texture(),"")),"Existing assets/textures/blocks/ PNG; empty for JSON");
            add(f,"model",get(s,"model",d==null?"":Objects.toString(d.model(),"")),"Existing assets/models/blocks/ JSON; empty for PNG");
            add(f,"properties.hardness",get(s,"properties.hardness",r.hardness()),"0..10000");
            add(f,"properties.unbreakable",get(s,"properties.unbreakable",r.unbreakable()),"true/false");
            add(f,"properties.blast-protected",get(s,"properties.blast-protected",r.blastProtected()),"true/false");
            add(f,"mining.tool",get(s,"mining.tool",r.tool()),"ANY HAND PICKAXE AXE SHOVEL HOE SHEARS SWORD");
            add(f,"mining.minimum-tier",get(s,"mining.minimum-tier",r.minimumTier()),"ANY WOOD GOLD STONE COPPER IRON DIAMOND NETHERITE");
            add(f,"mining.requires-correct-tool",get(s,"mining.requires-correct-tool",r.requiresCorrectTool()),"true/false");
            add(f,"mining.efficiency",get(s,"mining.efficiency",r.efficiency()),"true/false");
            add(f,"mining.haste",get(s,"mining.haste",r.haste()),"true/false");
            add(f,"drops",String.join("; ",r.drops().stream().map(x->x.item()+" "+x.amount().min()+" "+x.amount().max()+" "+x.chance()+" "+x.fortune()).toList()),"item min max chance fortune; next drop, or none");
            add(f,"experience.min",get(s,"experience.min",r.experience().min()),"0..10000");
            add(f,"experience.max",get(s,"experience.max",r.experience().max()),"0..10000");
            add(f,"silk-touch.enabled",get(s,"silk-touch.enabled",true),"true/false");
            add(f,"silk-touch.drop-self",get(s,"silk-touch.drop-self",true),"true/false");
            add(f,"placement.allow-top",get(s,"placement.allow-top",r.allowTop()),"true/false");
            add(f,"placement.allow-bottom",get(s,"placement.allow-bottom",r.allowBottom()),"true/false");
            add(f,"placement.allow-sides",get(s,"placement.allow-sides",r.allowSides()),"true/false");
            for(String key:List.of("place","break","hit","step","fall"))add(f,"sounds."+key,get(s,"sounds."+key,""),"Sound event key, empty = default");
            add(f,"world-generation.enabled",get(s,"world-generation.enabled",false),"true/false; new chunks only");
            for(var e:Map.of("min-y",-64,"max-y",16,"veins-per-chunk",3,"min-vein-size",2,"max-vein-size",6).entrySet().stream().sorted(Map.Entry.comparingByKey()).toList())add(f,"world-generation."+e.getKey(),get(s,"world-generation."+e.getKey(),e.getValue()),"Integer");
            add(f,"world-generation.chance",get(s,"world-generation.chance",35.0),"0..100 percent");
            add(f,"world-generation.discard-on-air-exposure",get(s,"world-generation.discard-on-air-exposure",0.5),"0..1");
            add(f,"world-generation.worlds",joined(s,"world-generation.worlds",List.of("world")),"World names separated by |");
            add(f,"world-generation.replace",joined(s,"world-generation.replace",List.of("STONE","DEEPSLATE")),"Terrain materials separated by |");
            add(f,"world-generation.biomes",joined(s,"world-generation.biomes",List.of("ALL")),"Biome keys separated by |");
        }
        return new Draft(k,id,digest(bytes),create,f);
    }
    private Object parse(String key,String v){
        if(v.length()>(key.equals("drops")?16384:4096)||v.indexOf('\n')>=0||v.indexOf('\r')>=0)throw new IllegalArgumentException("Field too long or multiline");
        return switch(key){
            case "enabled","unbreakable","glow","properties.unbreakable","properties.blast-protected","mining.requires-correct-tool","mining.efficiency","mining.haste","silk-touch.enabled","silk-touch.drop-self","placement.allow-top","placement.allow-bottom","placement.allow-sides","world-generation.enabled" -> FieldCodec.bool(v);
            case "properties.hardness" -> FieldCodec.number(v,0,10000);
            case "experience.min","experience.max" -> FieldCodec.integer(v,0,10000);
            case "world-generation.min-y","world-generation.max-y" -> FieldCodec.integer(v,-4096,4096);
            case "world-generation.veins-per-chunk" -> FieldCodec.integer(v,0,16);
            case "world-generation.min-vein-size","world-generation.max-vein-size" -> FieldCodec.integer(v,1,32);
            case "world-generation.chance" -> FieldCodec.number(v,0,100);
            case "world-generation.discard-on-air-exposure" -> FieldCodec.number(v,0,1);
            case "texture","armor-texture" -> FieldCodec.asset(v,"png");case "model","shield-blocking-model" -> FieldCodec.asset(v,"json");
            case "lore","world-generation.worlds","world-generation.replace","world-generation.biomes" -> FieldCodec.list(v);
            case "drops" -> FieldCodec.drops(v);
            case "mining.tool" -> BlockRules.Tool.valueOf(v.toUpperCase(Locale.ROOT)).name();
            case "mining.minimum-tier" -> BlockRules.Tier.valueOf(v.toUpperCase(Locale.ROOT)).name();
            case "type" -> {if(!v.equalsIgnoreCase("2d")&&!v.equalsIgnoreCase("3d"))throw new IllegalArgumentException("Type must be 2d or 3d");yield v.toLowerCase(Locale.ROOT);}
            default -> v;
        };
    }
    private void write(Path path,byte[] bytes)throws IOException{
        Path temp=Files.createTempFile(path.getParent(),"gui-",".tmp");try{Files.write(temp,bytes);try{Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException ex){Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(temp);}
    }
    private ReloadResult restore(Path file,byte[] before,byte[] changed,ReloadResult failure){
        if(!failure.safeToRestore())return new ReloadResult(false,false,failure.message()+"; publication may be partial, check console and .gui-backup");
        try{if(!Arrays.equals(Files.readAllBytes(file),changed))return new ReloadResult(false,false,failure.message()+"; concurrent file edit retained, check .gui-backup");write(file,before);return new ReloadResult(false,true,failure.message()+"; YAML restored");}
        catch(Exception ex){plugin.getLogger().severe("GUI rollback failed: "+ex);return new ReloadResult(false,false,failure.message()+"; YAML restore failed, check .gui-backup");}
    }
    public CompletableFuture<ReloadResult> save(Draft d,Map<String,String> changes)throws Exception{
        main();var fresh=draft(d.kind(),d.id(),d.creating());if(!fresh.revision().equals(d.revision()))throw new IllegalStateException("File changed; reopen editor");
        var values=new LinkedHashMap<String,String>();for(var f:fresh.fields())values.put(f.key(),f.value());
        if(!values.keySet().containsAll(changes.keySet()))throw new IllegalArgumentException("Unknown field");
        Path file=path(d.kind());byte[] before=Files.readAllBytes(file);if(!digest(before).equals(d.revision()))throw new IllegalStateException("File changed; reopen editor");
        var y=yaml(before);String base=prefix(d.kind())+d.id();boolean materialize=!y.contains(base)||d.creating();
        values.putAll(changes);if(!materialize&&changes.isEmpty())throw new IllegalArgumentException("No changes");
        for(var e:values.entrySet())if(materialize||changes.containsKey(e.getKey())){
            Object val=parse(e.getKey(),e.getValue());if(d.kind()==Kind.BLOCK&&(e.getKey().equals("texture")||e.getKey().equals("model"))&&val.equals(""))val=null;
            y.set(base+"."+e.getKey(),val);
        }
        if(d.kind()==Kind.ITEM){
            Material material=Material.matchMaterial(values.get("material"));
            if(material==null||!material.isItem()||material.isAir())throw new IllegalArgumentException("Invalid item material");
            EquipmentAssets.validate(plugin.getDataFolder().toPath(),material.name(),values.get("type").toLowerCase(Locale.ROOT),values.get("armor-texture"),values.get("shield-blocking-model"));
        }
        // Validate ore ranges even when disabled; the existing loader validates active definitions and references.
        if(d.kind()==Kind.BLOCK){
            if(Integer.parseInt(values.get("experience.min"))>Integer.parseInt(values.get("experience.max")))throw new IllegalArgumentException("XP min > max");
            if(Integer.parseInt(values.get("world-generation.min-y"))>Integer.parseInt(values.get("world-generation.max-y")))throw new IllegalArgumentException("min-y > max-y");
            if(Integer.parseInt(values.get("world-generation.min-vein-size"))>Integer.parseInt(values.get("world-generation.max-vein-size")))throw new IllegalArgumentException("min-vein-size > max-vein-size");
            if(values.get("texture").isEmpty()==values.get("model").isEmpty())throw new IllegalArgumentException("Choose exactly one block texture or model");
        }
        byte[] changed=y.saveToString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        write(file.resolveSibling(file.getFileName()+".gui-backup"),before);write(file,changed);
        try{return plugin.reloadForApi().thenApply(result->result.success()?result:restore(file,before,changed,result));}
        catch(Exception ex){return CompletableFuture.completedFuture(restore(file,before,changed,new ReloadResult(false,true,String.valueOf(ex.getMessage()))));}
    }
    public CompletableFuture<ReloadResult> reload()throws Exception{main();return plugin.reloadForApi();}
    public List<String> assets(String category)throws Exception{
        main();Path root=DataLayout.asset(plugin.getDataFolder().toPath(),category);Path realRoot=root.toRealPath();
        String extension=category.equals("models")||category.equals("block-models")?".json":".png";
        try(var paths=Files.walk(root)){
            var result=new ArrayList<String>();
            for(Path p:paths.filter(Files::isRegularFile).toList()){
                if(!p.toRealPath().startsWith(realRoot))continue;
                String name=root.relativize(p).toString().replace('\\','/');
                if(name.endsWith(extension))result.add(name);
            }
            return result.stream().sorted().toList();
        }
    }
    public String status(){main();return "Items: "+entries(Kind.ITEM).size()+" | Blocks: "+blocks.count()+" | Reload: "+plugin.isReloading()+" | "+blocks.apiStatus();}
    public void backup(){main();blocks.apiBackup();}
}
