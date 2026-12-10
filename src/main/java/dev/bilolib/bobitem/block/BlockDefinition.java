package dev.bilolib.bobitem.block;

public record BlockDefinition(String id, String name, String texture, String model, int slot, BlockRules rules) {
    public BlockDefinition(String id,String name,String texture,String model,int slot) { this(id,name,texture,model,slot,BlockRules.defaults()); }
    String blockState() { return CarrierSlots.state(slot); }
}
