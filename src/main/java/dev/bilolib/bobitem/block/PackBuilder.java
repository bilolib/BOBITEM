package dev.bilolib.bobitem.block;

import dev.bilolib.bobitem.config.DataLayout;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

public final class PackBuilder {
    private static final String NS = "assets/bobblock/";
    private static final String[] INSTRUMENTS = ("harp basedrum snare hat bass flute bell guitar chime xylophone " +
            "iron_xylophone cow_bell didgeridoo bit banjo pling trumpet trumpet_exposed trumpet_oxidized " +
            "trumpet_weathered zombie skeleton creeper dragon wither_skeleton piglin").split(" ");

    static Path asset(Path root, String name, String suffix) throws IOException {
        if (name == null || !name.matches("[a-z0-9_-]+(?:/[a-z0-9_-]+)*\\." + suffix))
            throw new IOException("Invalid asset path: " + name + " (lowercase only)");
        Path p = root.resolve(name).normalize();
        if (!Files.isRegularFile(p) || !p.toRealPath().startsWith(root.toRealPath()))
            throw new IOException("Missing or unsafe asset: " + p);
        return p;
    }

    public static void writeAssets(Path data, Path stage, Collection<BlockDefinition> definitions) throws IOException {
        copyAssets(DataLayout.asset(data,"blocks"), stage.resolve(NS+"textures/block"), true);
        copyAssets(DataLayout.asset(data,"block-models"), stage.resolve(NS+"models/block"), false);
        Map<Integer,String> slots = new TreeMap<>();
        for (BlockDefinition def : definitions) {
            if (slots.put(def.slot(), def.id()) != null || def.slot()<1 || def.slot()>CarrierSlots.MAX)
                throw new IOException("Invalid or duplicate slot: " + def.slot());
            String modelRef;
            if (def.model() != null) {
                asset(DataLayout.asset(data,"block-models"), def.model(), "json");
                modelRef = "bobblock:block/" + strip(def.model(), ".json");
            } else {
                asset(DataLayout.asset(data,"blocks"), def.texture(), "png");
                modelRef = "bobblock:block/_generated/" + def.id();
                write(stage, NS+"models/block/_generated/"+def.id()+".json",
                    "{\"parent\":\"minecraft:block/cube_all\",\"textures\":{\"all\":\"bobblock:block/"+strip(def.texture(), ".png")+"\"}}");
            }
            // All allocated states point to a generated alias; item and world share the same model.
            write(stage, NS+"models/block/_aliases/"+def.id()+".json", "{\"parent\":\""+modelRef+"\"}");
            write(stage, NS+"items/block/"+def.id()+".json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\""+modelRef+"\"}}");
        }
        if (!slots.isEmpty()) write(stage, "assets/minecraft/blockstates/note_block.json", blockStates(slots));
    }

    static String blockStates(Map<Integer,String> slots) {
        StringJoiner variants = new StringJoiner(",\n", "{\"variants\":{\n", "\n}}\n");
        for (String instrument : INSTRUMENTS) {
            boolean allocated=slots.keySet().stream().anyMatch(slot->CarrierSlots.instrument(slot).equals(instrument));
            if(!allocated){variants.add(variant("instrument="+instrument,"minecraft:block/note_block"));continue;}
            appendInstrument(variants,instrument,slots);
        }
        appendInstrument(variants,"custom_head",slots);
        return variants.toString();
    }
    private static void appendInstrument(StringJoiner variants,String instrument,Map<Integer,String> slots){
        Map<Integer,String> byNote=new HashMap<>();
        slots.forEach((slot,id)->{if(CarrierSlots.instrument(slot).equals(instrument))byNote.put(CarrierSlots.note(slot),id);});
        for(int note=0;note<=24;note++){
            String id=byNote.get(note);
            variants.add(variant("instrument="+instrument+",note="+note,id==null?"minecraft:block/note_block":"bobblock:block/_aliases/"+id));
        }
    }
    private static String variant(String state,String model) { return "\""+state+"\":{\"model\":\""+model+"\"}"; }
    private static String strip(String s,String suffix) { return s.substring(0,s.length()-suffix.length()); }
    private static void write(Path root,String relative,String value) throws IOException {
        Path p=root.resolve(relative); Files.createDirectories(p.getParent()); Files.writeString(p,value,StandardCharsets.UTF_8);
    }
    private static void copyAssets(Path source, Path target, boolean textures) throws IOException {
        Files.createDirectories(target);
        try(var paths=Files.walk(source)) {
            for(Path p:paths.filter(Files::isRegularFile).sorted().toList()) {
                String rel=source.relativize(p).toString().replace('\\','/');
                if(textures && rel.endsWith(".png.mcmeta")) {
                    asset(source,rel.substring(0,rel.length()-7),"png");
                    if(!p.toRealPath().startsWith(source.toRealPath())) throw new IOException("Unsafe asset: "+p);
                } else if(textures && rel.endsWith(".png")) {
                    asset(source,rel,"png");
                    if(ImageIO.read(p.toFile())==null) throw new IOException("Invalid PNG: "+p);
                } else if(!textures && rel.endsWith(".json")) {
                    asset(source,rel,"json");
                    if(rel.startsWith("_aliases/") || rel.startsWith("_generated/")) throw new IOException("Reserved model path: "+rel);
                } else continue;
                Path dest=target.resolve(rel); Files.createDirectories(dest.getParent()); Files.copy(p,dest,StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
    static void deleteTree(Path root) throws IOException {
        if(!Files.exists(root)) return;
        try(var paths=Files.walk(root)) { for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); }
    }
}
