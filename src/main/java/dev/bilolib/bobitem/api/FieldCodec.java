package dev.bilolib.bobitem.api;

import java.util.*;

/** Strict input parsing independent of Paper, for editor fields. */
final class FieldCodec {
    static boolean bool(String v){if(!v.equalsIgnoreCase("true")&&!v.equalsIgnoreCase("false"))throw new IllegalArgumentException("Use true or false");return Boolean.parseBoolean(v);}
    static int integer(String v,int min,int max){int n=Integer.parseInt(v);if(n<min||n>max)throw new IllegalArgumentException("Range: "+min+".."+max);return n;}
    static double number(String v,double min,double max){double n=Double.parseDouble(v);if(!Double.isFinite(n)||n<min||n>max)throw new IllegalArgumentException("Range: "+min+".."+max);return n;}
    static String id(String v){if(!v.matches("[a-z0-9_-]{1,64}"))throw new IllegalArgumentException("ID: lowercase letters, digits, _ or - (max 64)");return v;}
    static String asset(String v,String ext){if(v.isEmpty())return v;if(!v.matches("[a-z0-9_./-]+\\."+ext)||v.startsWith("/")||Arrays.asList(v.split("/")).contains(".."))throw new IllegalArgumentException("Invalid asset path");return v;}
    static List<String> list(String v){if(v.isBlank())return List.of();return Arrays.stream(v.split("\\|",-1)).map(String::trim).toList();}
    static List<Map<String,Object>> drops(String v){
        if(v.isBlank()||v.equalsIgnoreCase("none"))return List.of();
        var out=new ArrayList<Map<String,Object>>();
        for(String entry:v.split(";",-1)){
            String[] a=entry.trim().split("\\s+");if(a.length!=5||!a[0].matches("self|(?:minecraft|bobitem|bobblock):[a-z0-9_-]+"))throw new IllegalArgumentException("Drop format: item min max chance fortune; ...");
            int min=integer(a[1],0,2304),max=integer(a[2],min,2304);
            var row=new LinkedHashMap<String,Object>();row.put("item",a[0]);row.put("min-amount",min);row.put("max-amount",max);row.put("chance",number(a[3],0,100));row.put("fortune",bool(a[4]));out.add(row);
        }
        if(out.size()>64)throw new IllegalArgumentException("Maximum 64 drops");return out;
    }
}
