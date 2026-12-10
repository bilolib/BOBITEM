package dev.bilolib.bobitem.pack;

import dev.bilolib.bobitem.config.DataLayout;

import com.google.gson.*;
import dev.bilolib.bobitem.BobItem;
import dev.bilolib.bobitem.item.ItemDefinition;
import dev.bilolib.bobitem.block.BlockDefinition;
import dev.bilolib.bobitem.block.PackBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Collection;
import java.util.Locale;
import javax.imageio.ImageIO;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class ResourcePackGenerator {
    private static final String NAMESPACE = "bobitem";
    private final BobItem plugin;
    private Path zipPath;

    public ResourcePackGenerator(BobItem plugin) {
        this.plugin = plugin;
    }

    @FunctionalInterface public interface BeforeCommit {void run() throws IOException;}
    public record Settings(Path root,String namespace,String description,String zipName) {}
    public Settings settings(){return new Settings(plugin.getDataFolder().toPath(),plugin.getConfig().getString("resource-pack.namespace",NAMESPACE),plugin.getConfig().getString("resource-pack.description","BobItem generated pack"),plugin.getConfig().getString("resource-pack.output-zip","bobitem-resourcepack.zip"));}
    public static final class Built implements AutoCloseable {
        private final Path root,output,temp,nextZip;
        private Built(Path root,Path output,Path temp,Path nextZip){this.root=root;this.output=output;this.temp=temp;this.nextZip=nextZip;}
        public Path zip(){return temp;}
        public void close() throws IOException {try{Files.deleteIfExists(temp);}finally{deleteDirectory(output);}}
    }
    /** Only immutable settings and definitions; safe on a worker, no live Bukkit access. */
    public Built build(Settings settings,Collection<ItemDefinition> definitions,Collection<BlockDefinition> blocks) throws IOException {
        String namespace=settings.namespace();
        if (!namespace.matches("[a-z0-9_.-]+") || namespace.equals(".") || namespace.equals("..")) {
            throw new IOException("Invalid resource-pack namespace: " + namespace);
        }

        Path root = settings.root();
        var fingerprint=AssetFingerprint.capture(root,true,true);
        Path output = Files.createTempDirectory(DataLayout.pack(root), "pack-stage-");
        Path temp=null;boolean success=false;
        try {

        JsonObject pack = new JsonObject();
        pack.addProperty("description",
                settings.description());
        JsonArray min = new JsonArray();
        min.add(97);
        min.add(1);
        JsonArray max = new JsonArray();
        max.add(97);
        max.add(1);
        pack.add("min_format", min);
        pack.add("max_format", max);
        JsonObject packRoot = new JsonObject();
        packRoot.add("pack", pack);
        writeJson(output.resolve("pack.mcmeta"), packRoot);

        Path assets = output.resolve("assets").resolve(namespace);
        for (ItemDefinition definition : definitions) {
            String id = definition.id();
            Path sourceTexture = DataLayout.asset(root,"items").resolve(definition.texture()).normalize();
            Path itemsDir = assets.resolve("items");
            Path modelsDir = assets.resolve("models/item");
            Path texturesDir = assets.resolve("textures/item");
            Files.createDirectories(itemsDir);
            Files.createDirectories(modelsDir);
            Files.createDirectories(texturesDir);

            if (!sourceTexture.startsWith(DataLayout.asset(root,"items").normalize())
                    || !Files.isRegularFile(sourceTexture)) {
                throw new IOException("Texture not found or invalid path: items/" + definition.texture()
                        + " (item: " + id + ")");
            }

            String extension = getExtension(sourceTexture.getFileName().toString());
            if (!extension.equals("png")) {
                throw new IOException("Only PNG textures are supported: " + sourceTexture);
            }
            if(!sourceTexture.toRealPath().startsWith(DataLayout.asset(root,"items").toRealPath()))throw new IOException("Unsafe texture: "+sourceTexture);
            copyTexture(sourceTexture,texturesDir.resolve(id + ".png"));

            JsonObject itemDefinition = new JsonObject();
            JsonObject modelRef = new JsonObject();
            modelRef.addProperty("type", "minecraft:model");
            modelRef.addProperty("model", namespace + ":item/" + id);
            itemDefinition.add("model", modelRef);
            // Write the dispatch after its target models have been staged.

            if (definition.type().equals("2d")) {
                JsonObject model = new JsonObject();
                model.addProperty("parent", definition.material().name().endsWith("_SWORD")
                        || definition.material().name().endsWith("_PICKAXE")
                        || definition.material().name().endsWith("_AXE")
                        || definition.material().name().endsWith("_SHOVEL")
                        || definition.material().name().endsWith("_HOE")
                        ? "minecraft:item/handheld" : "minecraft:item/generated");
                JsonObject textures = new JsonObject();
                textures.addProperty("layer0", namespace + ":item/" + id);
                model.add("textures", textures);
                if (definition.material().name().equals("SHIELD")) model.add("display", ShieldModels.display(false));
                writeJson(modelsDir.resolve(id + ".json"), model);
            } else {
                Path sourceModel = DataLayout.asset(root,"models")
                        .resolve(definition.model()).normalize();
                Path modelRoot = DataLayout.asset(root,"models").normalize();
                if (!sourceModel.startsWith(modelRoot) || !Files.isRegularFile(sourceModel)) {
                    throw new IOException("3D model not found or invalid path: models/" + definition.model()
                            + " (item: " + id + ")");
                }
                if(!sourceModel.toRealPath().startsWith(modelRoot.toRealPath()))throw new IOException("Unsafe model: "+sourceModel);
                JsonElement parsed;
                try {
                    parsed = JsonParser.parseString(Files.readString(sourceModel, StandardCharsets.UTF_8));
                } catch (JsonParseException exception) {
                    throw new IOException("Invalid model JSON: " + sourceModel, exception);
                }
                if (!parsed.isJsonObject()) {
                    throw new IOException("Model JSON root must be an object: " + sourceModel);
                }
                JsonObject model = parsed.getAsJsonObject();
                JsonObject textures = model.getAsJsonObject("textures");
                if (textures == null || textures.size() == 0) {
                    throw new IOException("Missing 'textures' section in 3D model: " + sourceModel);
                }
                rewriteTextures(textures,DataLayout.asset(root,"items"),sourceTexture,texturesDir,namespace,id);
                writeJson(modelsDir.resolve(id + ".json"), model);
            }
            if (!definition.armorTexture().isEmpty()) {
                String layer = EquipmentAssets.layer(definition.material().name());
                Path source = EquipmentAssets.safeAsset(DataLayout.asset(root,"armor"), definition.armorTexture(), "png");
                copyTexture(source, assets.resolve("textures/entity/equipment/" + layer + "/armor/" + id + ".png"));
                writeJson(assets.resolve("equipment/armor/" + id + ".json"), ShieldModels.equipment(namespace, id, layer));
            }
            if (definition.material().name().equals("SHIELD")) {
                String blockingId = "_bobitem_shield/" + id;
                if (!definition.shieldBlockingModel().isEmpty()) {
                    Path source = EquipmentAssets.safeAsset(DataLayout.asset(root,"models"), definition.shieldBlockingModel(), "json");
                    JsonObject model;
                    try { model = JsonParser.parseString(Files.readString(source)).getAsJsonObject(); }
                    catch (RuntimeException ex) { throw new IOException("Invalid blocking model: " + source, ex); }
                    JsonObject textures = model.getAsJsonObject("textures");
                    if (textures == null || textures.size() == 0) throw new IOException("Missing textures in blocking model: " + source);
                    copyTexture(sourceTexture, texturesDir.resolve(blockingId + ".png"));
                    rewriteTextures(textures, DataLayout.asset(root,"items"), sourceTexture, texturesDir, namespace, blockingId);
                    writeJson(modelsDir.resolve(blockingId + ".json"), model);
                    itemDefinition.add("model", ShieldModels.condition(namespace, id, blockingId));
                } else if (definition.type().equals("2d")) {
                    JsonObject model = new JsonObject();
                    model.addProperty("parent", "minecraft:item/generated");
                    JsonObject textures = new JsonObject();
                    textures.addProperty("layer0", namespace + ":item/" + id);
                    model.add("textures", textures);
                    model.add("display", ShieldModels.display(true));
                    writeJson(modelsDir.resolve(blockingId + ".json"), model);
                    itemDefinition.add("model", ShieldModels.condition(namespace, id, blockingId));
                }
            }
            writeJson(itemsDir.resolve(id + ".json"), itemDefinition);
        }

        PackBuilder.writeAssets(root, output, blocks);
        // Preserve the notices for bundled artwork in every distributed resource pack.
        for (String name : java.util.List.of("BobItem-LICENSE.txt", "WardenTools-LICENSE.txt")) {
            Path notice = output.resolve("licenses").resolve(name);
            Files.createDirectories(notice.getParent());
            try (var stream = ResourcePackGenerator.class.getResourceAsStream("/licenses/" + name)) {
                if (stream == null) throw new IOException("Missing bundled license: " + name);
                Files.copy(stream, notice);
            }
        }
        String zipName = settings.zipName();
        if (!zipName.matches("[a-zA-Z0-9_.-]+\\.zip")) throw new IOException("output-zip must be a ZIP filename");
        Path nextZip = DataLayout.pack(root).resolve(zipName);
        temp = Files.createTempFile(DataLayout.pack(root), "bobitem-pack-", ".tmp");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temp))) {
            try (var paths = Files.walk(output)) {
                paths.filter(Files::isRegularFile).sorted().forEach(path -> {
                    String entryName = output.relativize(path).toString().replace('\\', '/');
                    try {
                        ZipEntry entry = new ZipEntry(entryName);
                        entry.setTime(0L); // Identical content = identical ZIP hash
                        zip.putNextEntry(entry);
                        Files.copy(path, zip);
                        zip.closeEntry();
                    } catch (IOException exception) {
                        throw new ZipWriteException(exception);
                    }
                });
            } catch (ZipWriteException exception) {
                throw exception.ioException;
            }
        }
        if(!fingerprint.equals(AssetFingerprint.capture(root,true,true)))throw new IOException("Assets changed while building; retry after files are stable");
        success=true;return new Built(root,output,temp,nextZip);
        } finally {if(!success){try{if(temp!=null)Files.deleteIfExists(temp);}finally{deleteDirectory(output);}}}
    }
    /** Main-thread short publication step. Existing live package is not touched during build. */
    public Path install(Built built,BeforeCommit beforeCommit) throws IOException {
        Path root=built.root,output=built.output,temp=built.temp,nextZip=built.nextZip;
        Path destination = DataLayout.pack(root).resolve("generated-resourcepack");
        Path backup = DataLayout.pack(root).resolve("generated-resourcepack.previous");
        if(Files.exists(backup)){
            if(!Files.exists(destination))Files.move(backup,destination);
            else throw new IOException("Recover or remove "+backup+" before rebuilding");
        }
        beforeCommit.run(); // failed publication may leave new slot reservations, never remaps old ones
        if(Files.exists(destination))Files.move(destination,backup);
        try {
            Files.move(output,destination);
            try{Files.move(temp,nextZip,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,nextZip,StandardCopyOption.REPLACE_EXISTING);}
        }catch(IOException ex){deleteDirectory(destination);if(Files.exists(backup))Files.move(backup,destination);throw ex;}
        zipPath=nextZip;
        if(!Files.exists(backup))return null;
        // Rename the old directory out of the publication path; worker removes it later.
        try{
            Path retired=DataLayout.pack(root).resolve("pack-retired-"+java.util.UUID.randomUUID());
            Files.move(backup,retired);return retired;
        }catch(IOException ex){plugin.getLogger().warning("Old pack backup cleanup requires attention: "+ex.getMessage());return null;}
    }
    public static void cleanRetired(Path path)throws IOException{if(path!=null)deleteDirectory(path);}

    private static void copyTexture(Path source,Path dest)throws IOException {
        if(ImageIO.read(source.toFile())==null)throw new IOException("Invalid PNG: "+source);
        Files.createDirectories(dest.getParent());Files.copy(source,dest,StandardCopyOption.REPLACE_EXISTING);
        Path meta=source.resolveSibling(source.getFileName()+".mcmeta");
        if(Files.isRegularFile(meta)){
            if(!meta.toRealPath().startsWith(source.getParent().toRealPath()))throw new IOException("Unsafe texture metadata: "+meta);
            try{if(!JsonParser.parseString(Files.readString(meta)).isJsonObject())throw new IOException("Invalid texture metadata: "+meta);}
            catch(JsonParseException ex){throw new IOException("Invalid texture metadata: "+meta,ex);}
            Files.copy(meta,dest.resolveSibling(dest.getFileName()+".mcmeta"),StandardCopyOption.REPLACE_EXISTING);
        }
    }
    /** Collect exactly the concrete texture references used by pack generation. */
    private static java.util.Set<String> concreteTextureRefs(JsonObject textures,String id)throws IOException {
        java.util.Set<String> refs=new java.util.LinkedHashSet<>();
        for(var entry:textures.entrySet()){
            if(!entry.getValue().isJsonPrimitive()||!entry.getValue().getAsJsonPrimitive().isString())throw new IOException("Invalid texture reference in "+id);
            String value=entry.getValue().getAsString();if(!value.startsWith("#"))refs.add(value);
        }
        if(refs.isEmpty())throw new IOException("3D model has no concrete texture: "+id);
        return refs;
    }

    /** Auxiliary PNGs belonging to an explicit 3D item must not become auto-items. */
    public static java.util.Set<Path> modelTexturePaths(Path root,Path primary,Path model)throws IOException {
        JsonObject textures;
        try {
            textures=JsonParser.parseString(Files.readString(model)).getAsJsonObject().getAsJsonObject("textures");
        } catch(RuntimeException ex) {throw new IOException("Invalid model: "+model,ex);}
        if(textures==null)throw new IOException("Missing textures in model: "+model);
        var refs=concreteTextureRefs(textures,model.toString());
        java.util.Set<Path> paths=new java.util.HashSet<>();
        for(String ref:refs)paths.add((refs.size()==1?primary:TextureAssets.resolve(root,primary,ref)).toRealPath());
        return paths;
    }

    private static void rewriteTextures(JsonObject textures,Path root,Path primary,Path dest,String namespace,String id)throws IOException {
        var refs=concreteTextureRefs(textures,id);
        java.util.Map<String,String> mapped=new java.util.LinkedHashMap<>();int index=0;
        for(String ref:refs){
            Path source=refs.size()==1?primary:TextureAssets.resolve(root,primary,ref);
            if(source.toRealPath().equals(primary.toRealPath())){mapped.put(ref,namespace+":item/"+id);continue;}
            String sub="_bobitem_extra/"+id+"/"+(index++);
            copyTexture(source,dest.resolve(sub+".png"));mapped.put(ref,namespace+":item/"+sub);
        }
        for(var entry:textures.entrySet()){
            String ref=entry.getValue().getAsString();
            if(mapped.containsKey(ref))entry.setValue(new JsonPrimitive(mapped.get(ref)));
            else {
                java.util.Set<String> seen=new java.util.HashSet<>();String target=ref;
                while(target.startsWith("#")){
                    String key=target.substring(1);if(!seen.add(key)||!textures.has(key))throw new IOException("Invalid texture alias "+ref+" in "+id);
                    target=textures.get(key).getAsString();
                }
            }
        }
    }

    public Path getZipPath() {
        return zipPath;
    }

    private static String getExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static void writeJson(Path path, JsonElement json) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(json), StandardCharsets.UTF_8);
    }

    private static void deleteDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted((a, b) -> b.compareTo(a)).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static final class ZipWriteException extends RuntimeException {
        private final IOException ioException;
        private ZipWriteException(IOException exception) {
            super(exception);
            this.ioException = exception;
        }
    }
}
