package dev.bilolib.bobitem.block;

import org.bukkit.Material;
import static dev.bilolib.bobitem.config.StrictYaml.*;
import org.bukkit.configuration.ConfigurationSection;
import java.util.*;

public final class BlockRuleLoader {
    public static BlockRules read(ConfigurationSection s) {
        sections(s,"properties","mining","experience","silk-touch","placement","sounds","world-generation");
        var d=BlockRules.defaults();
        double hardness=dev.bilolib.bobitem.config.StrictYaml.number(s,"properties.hardness",d.hardness());
        if(!Double.isFinite(hardness)||hardness<0||hardness>10000) throw new IllegalArgumentException("hardness must be 0-10000");
        var tool=enumValue(BlockRules.Tool.class,string(s,"mining.tool","ANY"));
        var tier=enumValue(BlockRules.Tier.class,string(s,"mining.minimum-tier","ANY"));
        if(tier!=BlockRules.Tier.ANY&&(tool==BlockRules.Tool.HAND||tool==BlockRules.Tool.SHEARS)) throw new IllegalArgumentException("This tool has no material tier");
        List<BlockRules.Drop> drops=new ArrayList<>();
        if(!s.contains("drops")) drops.addAll(d.drops());
        else {
            if(!s.isList("drops")) throw new IllegalArgumentException("drops must be a list (use [] for no drops)");
            for(Object entry:s.getList("drops",List.of())) {
                if(!(entry instanceof Map<?,?> m)) throw new IllegalArgumentException("drop must be a map");
                if(!(m.get("item") instanceof String raw))throw new IllegalArgumentException("drop item must be a string");
                String item=raw.toLowerCase(Locale.ROOT);
                var drop=new BlockRules.Drop(item,new BlockRules.Range(integer(m,"min-amount",1),integer(m,"max-amount",1)),number(m,"chance",100),bool(m,"fortune",false));
                if(item.startsWith("minecraft:")) {
                    Material material=Material.matchMaterial(item);
                    if(material==null||!material.isItem()||material.isAir()) throw new IllegalArgumentException("Unknown vanilla drop: "+item);
                }
                drops.add(drop);
            }
            if(drops.size()>64) throw new IllegalArgumentException("Maximum 64 drop entries per block");
        }
        boolean silkEnabled=dev.bilolib.bobitem.config.StrictYaml.bool(s,"silk-touch.enabled",true);
        boolean silkDrop=dev.bilolib.bobitem.config.StrictYaml.bool(s,"silk-touch.drop-self",true);
        return new BlockRules(hardness,dev.bilolib.bobitem.config.StrictYaml.bool(s,"properties.unbreakable",false),dev.bilolib.bobitem.config.StrictYaml.bool(s,"properties.blast-protected",true),tool,tier,
            dev.bilolib.bobitem.config.StrictYaml.bool(s,"mining.requires-correct-tool",tier!=BlockRules.Tier.ANY),dev.bilolib.bobitem.config.StrictYaml.bool(s,"mining.efficiency",true),dev.bilolib.bobitem.config.StrictYaml.bool(s,"mining.haste",true),drops,
            silkEnabled&&silkDrop,
            new BlockRules.Range(dev.bilolib.bobitem.config.StrictYaml.integer(s,"experience.min",0),dev.bilolib.bobitem.config.StrictYaml.integer(s,"experience.max",0)),dev.bilolib.bobitem.config.StrictYaml.bool(s,"placement.allow-top",true),
            dev.bilolib.bobitem.config.StrictYaml.bool(s,"placement.allow-bottom",true),dev.bilolib.bobitem.config.StrictYaml.bool(s,"placement.allow-sides",true),
            new BlockRules.Sounds(sound(s,"place"),sound(s,"break"),sound(s,"hit"),sound(s,"step"),sound(s,"fall")));
    }
    private static String sound(ConfigurationSection s,String key) {
        String name=string(s,"sounds."+key,"").trim();
        if(name.isEmpty()) return "";
        // Accept Bukkit-style names or resource-pack sound event keys.
        if(name.matches("[A-Z0-9_]+")) {
            String n=name.toLowerCase(Locale.ROOT);int first=n.indexOf('_'),last=n.lastIndexOf('_');
            if(first>0&&last>first)name="minecraft:"+n.substring(0,first)+"."+n.substring(first+1,last)+"."+n.substring(last+1);
            else name="minecraft:"+n.replace('_','.');
        }
        if(!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("Invalid sound: "+name);
        return name;
    }
    private static <E extends Enum<E>> E enumValue(Class<E> type,String text) {
        String n=text.toUpperCase(Locale.ROOT);
        if(type==BlockRules.Tier.class) n=switch(n){case "WOODEN"->"WOOD";case "GOLDEN"->"GOLD";default->n;};
        return Enum.valueOf(type,n);
    }
    private static double number(Map<?,?> m,String key,double fallback) {
        Object v=m.get(key); if(v==null)return fallback;
        if(!(v instanceof Number n)||!Double.isFinite(n.doubleValue())) throw new IllegalArgumentException(key+" must be numeric");
        return n.doubleValue();
    }
    private static int integer(Map<?,?> m,String key,int fallback) {
        double v=number(m,key,fallback); if(v!=Math.rint(v)||v<0||v>10000) throw new IllegalArgumentException(key+" must be an integer 0-10000"); return (int)v;
    }
    private static boolean bool(Map<?,?> m,String key,boolean fallback) {
        Object v=m.get(key); if(v==null)return fallback; if(!(v instanceof Boolean b)) throw new IllegalArgumentException(key+" must be true or false"); return b;
    }
}
