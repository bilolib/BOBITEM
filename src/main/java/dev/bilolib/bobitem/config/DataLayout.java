package dev.bilolib.bobitem.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Central runtime paths. JAR resource names and GUI category IDs stay unchanged. */
public final class DataLayout {
    private DataLayout() {}
    private static final Map<String,String> ASSETS = Map.of(
        "items", "assets/textures/items", "blocks", "assets/textures/blocks",
        "armor", "assets/textures/armor", "models", "assets/models/items",
        "block-models", "assets/models/blocks");
    public static Path asset(Path root,String category) {
        String rel=ASSETS.get(category);
        if(rel==null)throw new IllegalArgumentException("Unknown asset category: "+category);
        return root.resolve(rel);
    }
    public static Path data(Path root){return root.resolve("data");}
    public static Path pack(Path root){return root.resolve("resourcepack");}
    public static Path bundled(Path root,String name) {
        int slash=name.indexOf('/');
        if(slash<0)return root.resolve(name);
        return asset(root,name.substring(0,slash)).resolve(name.substring(slash+1));
    }
    private static boolean exists(Path p){return Files.exists(p,LinkOption.NOFOLLOW_LINKS);}
    private static void directory(Path root,Path dir)throws IOException {
        Path current=root;
        for(Path part:root.relativize(dir)) {
            current=current.resolve(part);
            if(exists(current)) {
                if(!Files.isDirectory(current,LinkOption.NOFOLLOW_LINKS))throw new IOException("Unsafe folder: "+current);
            } else Files.createDirectory(current);
        }
    }
    /** Run before opening SQLite or watchers. Never overwrite a legacy or new file.
     * Interrupted moves resume on next startup; conflicting copies require manual review. */
    public static void prepare(Path root,String zipName,Consumer<String> log)throws IOException {
        root=root.toAbsolutePath().normalize();
        if(!zipName.matches("[a-zA-Z0-9_.-]+\\.zip"))throw new IOException("output-zip must be a ZIP filename");
        Files.createDirectories(root);
        if(Files.isSymbolicLink(root))throw new IOException("Unsafe plugin data directory: "+root);
        Map<Path,Path> moves=new LinkedHashMap<>();
        for(String name:new TreeSet<>(ASSETS.keySet()))moves.put(root.resolve(name),asset(root,name));
        for(String name:List.of("slots.properties","placed-blocks.db","placed-blocks.db-wal","placed-blocks.db-shm","placed-blocks.db-journal","placed-blocks.properties","placed-blocks.startup-backup.db","backups","ore-journal"))moves.put(root.resolve(name),data(root).resolve(name));
        for(String name:new LinkedHashSet<>(List.of("generated-resourcepack","generated-resourcepack.previous","bobitem-resourcepack.zip",zipName)))moves.put(root.resolve(name),pack(root).resolve(name));
        // A conflict anywhere is detected before any legacy data is moved.
        for(var move:moves.entrySet()) {
            Path from=move.getKey(),to=move.getValue();
            for(Path p=to.getParent();!p.equals(root);p=p.getParent()) {
                if(exists(p)&&!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))throw new IOException("Unsafe folder: "+p);
            }
            if(Files.isSymbolicLink(from)||Files.isSymbolicLink(to))throw new IOException("Unsafe migration path: "+from+" -> "+to);
            if(exists(from)&&exists(to))throw new IOException("Folder migration conflict; back up and reconcile both paths: "+from+" and "+to);
        }
        for(var move:moves.entrySet()) {
            Path from=move.getKey(),to=move.getValue();
            if(!exists(from))continue;
            directory(root,to.getParent());
            // Same filesystem rename; no REPLACE_EXISTING, no destructive merge.
            Files.move(from,to);
            log.accept("Moved "+root.relativize(from)+" -> "+root.relativize(to));
        }
        for(String name:ASSETS.keySet())directory(root,asset(root,name));
        directory(root,data(root));directory(root,pack(root));
        flattenWoodenShield(root,log);
    }
    private static void flattenWoodenShield(Path root,Consumer<String> log)throws IOException {
        Path items=asset(root,"items"), folder=items.resolve("wooden_shield");
        if(!exists(folder))return;
        if(!Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS))return;
        Path old=folder.resolve("wooden_buckler_shield_shape.png"), flat=items.resolve(old.getFileName());
        if(exists(old)) {
            if(!Files.isRegularFile(old,LinkOption.NOFOLLOW_LINKS))throw new IOException("Unsafe shield texture: "+old);
            if(exists(flat)) {
                if(!Files.isRegularFile(flat,LinkOption.NOFOLLOW_LINKS)||Files.mismatch(old,flat)!=-1)
                    throw new IOException("Shield texture migration conflict: "+old+" and "+flat);
                Files.delete(old); // identical duplicate only
            } else Files.move(old,flat);
            log.accept("Wooden Shield auxiliary texture moved to "+root.relativize(flat));
        }
        // Do not remove unrelated assets stored in this folder.
        try(var entries=Files.list(folder)) {if(entries.findAny().isPresent())return;}
        Files.delete(folder);
    }
    public static void install(Path root,String name,InputStream stream)throws IOException {
        Path dest=bundled(root,name);
        if(exists(dest))return;
        Path base=root.toAbsolutePath().normalize();
        dest=dest.toAbsolutePath().normalize();
        directory(base,dest.getParent());
        Path temp=Files.createTempFile(dest.getParent(),"example-",".tmp");
        try {
            Files.copy(stream,temp,StandardCopyOption.REPLACE_EXISTING);
            Files.move(temp,dest);
        } finally {Files.deleteIfExists(temp);}
    }
}
