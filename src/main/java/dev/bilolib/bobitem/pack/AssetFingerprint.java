package dev.bilolib.bobitem.pack;

import dev.bilolib.bobitem.config.DataLayout;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/** Detect normal file edits during staging. Does not trust live Bukkit state. */
final class AssetFingerprint {
    record Stamp(long size, java.nio.file.attribute.FileTime modified) {}
    static Map<Path,Stamp> capture(Path root,boolean items,boolean blocks)throws IOException {
        Map<Path,Stamp> result=new HashMap<>();
        for(String name:List.of("items","models","armor","blocks","block-models")){
            boolean block=name.equals("blocks")||name.equals("block-models");
            if(block?!blocks:!items)continue;
            Path dir=DataLayout.asset(root,name);if(!Files.isDirectory(dir))continue;
            try(var files=Files.walk(dir)){
                for(Path file:files.filter(Files::isRegularFile).toList()){
                    String n=file.getFileName().toString().toLowerCase(Locale.ROOT);
                    if(n.endsWith(".png")||n.endsWith(".json")||n.endsWith(".png.mcmeta"))stamp(result,file);
                }
            }
        }
        if(items&&Files.isRegularFile(root.resolve("items.yml")))stamp(result,root.resolve("items.yml"));
        if(blocks&&Files.isRegularFile(root.resolve("blocks.yml")))stamp(result,root.resolve("blocks.yml"));
        return Map.copyOf(result);
    }
    private static void stamp(Map<Path,Stamp> result,Path path)throws IOException{
        var a=Files.readAttributes(path,BasicFileAttributes.class);result.put(path,new Stamp(a.size(),a.lastModifiedTime()));
    }
}
