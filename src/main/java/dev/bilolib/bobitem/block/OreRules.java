package dev.bilolib.bobitem.block;

import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.configuration.ConfigurationSection;
import java.util.*;

record OreRules(boolean enabled,Set<String> worlds,Set<Material> replace,Set<Biome> biomes,OrePlanner.Settings settings) {
    static OreRules read(ConfigurationSection block) {
        if(!block.contains("world-generation")) return null;
        var s=block.getConfigurationSection("world-generation");
        if(s==null) throw new IllegalArgumentException("world-generation must be a section");
        boolean enabled=dev.bilolib.bobitem.config.StrictYaml.bool(s,"enabled",false);
        var worlds=new LinkedHashSet<>(strings(s,"worlds",List.of("world")));
        if(worlds.stream().anyMatch(String::isBlank)||worlds.isEmpty()) throw new IllegalArgumentException("worlds must contain world names");
        Set<Material> replace=new HashSet<>();
        for(String name:strings(s,"replace",List.of("STONE","DEEPSLATE"))) {
            Material m=Material.matchMaterial(name);
            if(m==null||!m.isBlock()||!m.isSolid()||m==Material.NOTE_BLOCK||m==Material.BEDROCK||m==Material.BARRIER||m==Material.END_PORTAL_FRAME)
                throw new IllegalArgumentException("unsafe or unknown replacement block: "+name);
            // Only ordinary terrain materials are allowed; never replace inventories or structures by default.
            if(!Set.of("STONE","DEEPSLATE","TUFF","GRANITE","DIORITE","ANDESITE","NETHERRACK","BLACKSTONE","BASALT","SMOOTH_BASALT","END_STONE","CALCITE","SANDSTONE","RED_SANDSTONE","DIRT","COARSE_DIRT","GRAVEL","SAND","RED_SAND","TERRACOTTA").contains(m.name()))
                throw new IllegalArgumentException("replacement must be a supported natural terrain material: "+name);
            replace.add(m);
        }
        if(replace.isEmpty()) throw new IllegalArgumentException("replace cannot be empty");
        Set<Biome> biomes=new HashSet<>();var names=strings(s,"biomes",List.of("ALL"));
        if(names.isEmpty()) throw new IllegalArgumentException("biomes cannot be empty");
        if(names.stream().noneMatch(n->n.equalsIgnoreCase("ALL"))) {
            for(String n:names) {
                var key=NamespacedKey.fromString(n.toLowerCase(Locale.ROOT));
                Biome b=key==null?null:Registry.BIOME.get(key);
                if(b==null) throw new IllegalArgumentException("Unknown biome: "+n);
                biomes.add(b);
            }
        }
        var settings=new OrePlanner.Settings(integer(s,"min-y",-64),integer(s,"max-y",16),integer(s,"veins-per-chunk",3),
            integer(s,"min-vein-size",2),integer(s,"max-vein-size",6),number(s,"chance",35),number(s,"discard-on-air-exposure",0.5));
        return enabled?new OreRules(true,Set.copyOf(worlds),Set.copyOf(replace),Set.copyOf(biomes),settings):null;
    }
    boolean matchesWorld(String name) {return worlds.contains(name)||worlds.contains("*");}
    boolean matchesBiome(Biome biome) {return biomes.isEmpty()||biomes.contains(biome);}
    private static List<String> strings(ConfigurationSection s,String k,List<String> defaults) {
        if(!s.contains(k)) return defaults;
        var values=s.getList(k);if(values==null||values.stream().anyMatch(v->!(v instanceof String)))throw new IllegalArgumentException(k+" must be a string list");
        return values.stream().map(v->((String)v).trim()).toList();
    }
    private static double number(ConfigurationSection s,String k,double fallback) {
        Object v=s.get(k,fallback);if(!(v instanceof Number n)||!Double.isFinite(n.doubleValue()))throw new IllegalArgumentException(k+" must be numeric");return n.doubleValue();
    }
    private static int integer(ConfigurationSection s,String k,int fallback) {
        double v=number(s,k,fallback);if(v!=Math.rint(v)||v<Integer.MIN_VALUE||v>Integer.MAX_VALUE)throw new IllegalArgumentException(k+" must be an integer");return (int)v;
    }
}
