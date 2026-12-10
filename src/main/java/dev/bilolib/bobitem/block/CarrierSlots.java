package dev.bilolib.bobitem.block;

/** Stable carrier assignment. Never reuse retired IDs: old items/chunks may still exist. */
final class CarrierSlots {
    static final int LEGACY_LIMIT=24;
    private static final String[] HEADS={"custom_head","zombie","skeleton","creeper","dragon","wither_skeleton","piglin"};
    static final int MAX=HEADS.length*24;
    static String instrument(int slot){check(slot);return HEADS[(slot-1)/24];}
    static int note(int slot){check(slot);return (slot-1)%24+1;}
    static String selector(int slot){return "instrument="+instrument(slot)+",note="+note(slot);}
    static String state(int slot){return "minecraft:note_block["+selector(slot)+",powered=false]";}
    static void check(int slot){if(slot<1||slot>MAX)throw new IllegalArgumentException("Invalid carrier slot: "+slot);}
    static int next(java.util.Set<Integer> used,int limit){for(int i=1;i<=limit;i++)if(!used.contains(i))return i;return -1;}
}
