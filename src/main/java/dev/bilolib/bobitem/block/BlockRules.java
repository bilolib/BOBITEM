package dev.bilolib.bobitem.block;

import java.util.List;
import java.util.Locale;
import java.util.random.RandomGenerator;

/** Immutable behavior settings. Pure Java so mining and loot math can be tested without Paper. */
public record BlockRules(double hardness, boolean unbreakable, boolean blastProtected,
                         Tool tool, Tier minimumTier, boolean requiresCorrectTool,
                         boolean efficiency, boolean haste, List<Drop> drops,
                         boolean silkTouch, Range experience, boolean allowTop,
                         boolean allowBottom, boolean allowSides, Sounds sounds) {
    public BlockRules { drops = List.copyOf(drops); }
    public enum Tool { ANY, HAND, PICKAXE, AXE, SHOVEL, HOE, SHEARS, SWORD }
    public enum Tier {
        ANY(0,1), WOOD(1,2), GOLD(1,12), STONE(2,4), COPPER(2,5), IRON(3,6), DIAMOND(4,8), NETHERITE(5,9);
        final int level; final double speed;
        Tier(int level,double speed) { this.level=level; this.speed=speed; }
    }
    public record Range(int min,int max) {
        public Range { if(min<0 || max<min || max>10000) throw new IllegalArgumentException("range must be 0 <= min <= max <= 10000"); }
        int roll(RandomGenerator r) { return r.nextInt(min,max+1); }
    }
    public record Drop(String item, Range amount, double chance, boolean fortune) {
        public Drop {
            if(!item.matches("self|(?:minecraft|bobitem|bobblock):[a-z0-9_-]+")) throw new IllegalArgumentException("Invalid drop item: "+item);
            if(!Double.isFinite(chance)||chance<0||chance>100) throw new IllegalArgumentException("chance must be 0-100");
            if(amount.max()>2304) throw new IllegalArgumentException("drop amount must be <= 2304");
        }
        int roll(RandomGenerator r,int level) {
            if(r.nextDouble(100)>=chance) return 0;
            int count=amount.roll(r);
            if(fortune && level>0) count*=Math.max(1,r.nextInt(Math.min(level,255)+2));
            return Math.min(2304,count);
        }
    }
    public record Sounds(String place,String breakSound,String hit,String step,String fall) {}
    public static BlockRules defaults() {
        return new BlockRules(.8,false,true,Tool.ANY,Tier.ANY,false,true,true,
            List.of(new Drop("self",new Range(1,1),100,false)),true,new Range(0,0),true,true,true,new Sounds("","","","",""));
    }
    record Held(Tool tool,Tier tier,boolean empty) {
        static Held from(String material) {
            String m=material.toUpperCase(Locale.ROOT);
            if(m.equals("AIR")||m.equals("CAVE_AIR")||m.equals("VOID_AIR")) return new Held(Tool.HAND,Tier.ANY,true);
            if(m.equals("SHEARS")) return new Held(Tool.SHEARS,Tier.ANY,false);
            for(Tool t:List.of(Tool.PICKAXE,Tool.AXE,Tool.SHOVEL,Tool.HOE,Tool.SWORD)) {
                if(m.endsWith("_"+t.name())) {
                    String prefix=m.substring(0,m.length()-t.name().length()-1);
                    Tier tier=switch(prefix) { case "WOODEN"->Tier.WOOD; case "GOLDEN"->Tier.GOLD; default-> { try { yield Tier.valueOf(prefix); } catch(IllegalArgumentException e) { yield Tier.ANY; } } };
                    if(tier!=Tier.ANY) return new Held(t,tier,false);
                }
            }
            return new Held(Tool.HAND,Tier.ANY,false);
        }
    }
    boolean matches(Held h) { return tool==Tool.ANY || (tool==Tool.HAND?h.empty():tool==h.tool()); }
    boolean correct(Held h) { return matches(h)&&h.tier().level>=minimumTier.level; }
    boolean canLoot(Held h) { return !requiresCorrectTool||correct(h); }
    double progress(Held h,int efficiencyLevel,int hasteLevel,int fatigueLevel,boolean inWater,boolean grounded) {
        return progress(h,efficiencyLevel,hasteLevel,fatigueLevel,inWater?.2:1,grounded,1);
    }
    double progress(Held h,int efficiencyLevel,int hasteLevel,int fatigueLevel,double waterMultiplier,boolean grounded,double breakMultiplier) {
        if(unbreakable) return 0;
        if(hardness==0) return 1;
        double speed=matches(h)?h.tier().speed:1;
        if(matches(h)&&h.tool()==Tool.SHEARS) speed=5;
        if(efficiency&&speed>1&&efficiencyLevel>0) speed+=Math.pow(Math.min(efficiencyLevel,255),2)+1;
        if(haste&&hasteLevel>0) speed*=1+.2*hasteLevel;
        if(fatigueLevel>0) speed*=switch(fatigueLevel) {case 1->.3;case 2->.09;case 3->.0027;default->.00081;};
        speed*=Math.max(0,waterMultiplier)*Math.max(0,breakMultiplier);
        if(!grounded) speed/=5;
        return Math.min(1,speed/hardness/(canLoot(h)?30:100));
    }
}
