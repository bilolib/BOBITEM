package dev.bilolib.bobitem.config;
import org.bukkit.configuration.ConfigurationSection;
import java.util.*;
/** Reject wrong YAML types instead of silently substituting defaults. */
public final class StrictYaml {
    private StrictYaml() {}
    private static Object value(ConfigurationSection s,String key,Object fallback){
        Object v=s.get(key); if(v==null&&!s.contains(key))return fallback; return v;
    }
    private static IllegalArgumentException bad(ConfigurationSection s,String k,String type){return new IllegalArgumentException(s.getCurrentPath()+"."+k+" must be "+type);}
    public static boolean bool(ConfigurationSection s,String k,boolean fallback){Object v=value(s,k,fallback);if(v instanceof Boolean x)return x;throw bad(s,k,"true or false");}
    public static String string(ConfigurationSection s,String k,String fallback){Object v=value(s,k,fallback);if(v==null&&fallback==null&&!s.contains(k))return null;if(v instanceof String x)return x;throw bad(s,k,"a string");}
    public static double number(ConfigurationSection s,String k,double fallback){Object v=value(s,k,fallback);if(v instanceof Number n&&Double.isFinite(n.doubleValue()))return n.doubleValue();throw bad(s,k,"a finite number");}
    public static int integer(ConfigurationSection s,String k,int fallback){double n=number(s,k,fallback);if(n==Math.rint(n)&&n>=Integer.MIN_VALUE&&n<=Integer.MAX_VALUE)return (int)n;throw bad(s,k,"an integer");}
    public static List<String> strings(ConfigurationSection s,String k,List<String> fallback){Object v=value(s,k,fallback);if(v instanceof List<?> list&&list.stream().allMatch(x->x instanceof String))return list.stream().map(x->(String)x).toList();throw bad(s,k,"a list of strings");}
    public static void core(ConfigurationSection s){
        sections(s,"resource-pack","resource-pack.hosting","auto-items","auto-blocks","block-engine","explosion","item-interactions");
        for(String k:List.of("resource-pack.hosting.enabled","resource-pack.required","auto-items.enabled","auto-items.watch","auto-blocks.enabled","auto-blocks.watch","block-engine.extended-slots","block-engine.mining-debug","block-engine.native-placement-bridge","block-engine.durable-writes","explosion.tnt-drops","item-interactions.protect-crafting","item-interactions.protect-anvil"))if(s.contains(k))bool(s,k,false);
        for(String k:List.of("resource-pack.namespace","resource-pack.output-zip","resource-pack.description","resource-pack.hosting.bind-address","resource-pack.hosting.public-url","resource-pack.prompt","auto-items.material"))if(s.contains(k))string(s,k,"");
        for(String k:List.of("resource-pack.hosting.port","auto-items.scan-ticks","block-engine.cache-chunks"))if(s.contains(k))integer(s,k,0);
        int port=integer(s,"resource-pack.hosting.port",8080);if(port<1||port>65535)throw bad(s,"resource-pack.hosting.port","1..65535");
        int chunks=integer(s,"block-engine.cache-chunks",256);if(chunks<16||chunks>4096)throw bad(s,"block-engine.cache-chunks","16..4096");
        if(integer(s,"auto-items.scan-ticks",20)<1)throw bad(s,"auto-items.scan-ticks","positive");
    }
    public static void sections(ConfigurationSection s,String... keys){for(String k:keys)if(s.contains(k)&&!s.isConfigurationSection(k))throw bad(s,k,"a mapping");}
}
