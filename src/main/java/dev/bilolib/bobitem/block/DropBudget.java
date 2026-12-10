package dev.bilolib.bobitem.block;
final class DropBudget {
    static final int MAX_STACKS=4096;
    static int maxItems(BlockRules.Drop d){return d.chance()==0?0:Math.min(2304,d.amount().max()*(d.fortune()?256:1));}
    static int stacks(int count,int stackSize){int size=Math.max(1,stackSize);return (count+size-1)/size;}
    static double yield(double value){return Double.isFinite(value)?Math.max(0,Math.min(1,value)):0;}
}
