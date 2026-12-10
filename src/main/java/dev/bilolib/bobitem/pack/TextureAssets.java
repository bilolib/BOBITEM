package dev.bilolib.bobitem.pack;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Resolve Blockbench texture names only inside the configured item asset directory. */
final class TextureAssets {
    static Path resolve(Path root,Path primary,String ref)throws IOException {
        String path=ref.contains(":")?ref.substring(ref.indexOf(':')+1):ref;
        if(!path.matches("[a-z0-9_-]+(?:/[a-z0-9_-]+)*(?:\\.png)?"))throw new IOException("Invalid model texture reference: "+ref);
        if(!path.endsWith(".png"))path+=".png";
        String withoutPrefix=path.replaceFirst("^(item|block|textures/item|textures/block)/","");
        Set<Path> candidates=new LinkedHashSet<>();
        for(String name:List.of(path,withoutPrefix,Path.of(path).getFileName().toString())){
            Path p=root.resolve(name).normalize();
            if(Files.isRegularFile(p)&&p.toRealPath().startsWith(root.toRealPath()))candidates.add(p.toRealPath());
        }
        if(primary.getFileName().toString().equals(Path.of(path).getFileName().toString())&&primary.toRealPath().startsWith(root.toRealPath()))candidates.add(primary.toRealPath());
        if(candidates.size()!=1)throw new IOException((candidates.isEmpty()?"Missing":"Ambiguous")+" model texture: "+ref+" (place matching PNG under items/)");
        return candidates.iterator().next();
    }
}
