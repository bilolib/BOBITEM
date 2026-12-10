package dev.bilolib.bobitem.block;

import java.util.*;

/** Pure, deterministic, bounded vein planner; no server or disk access. */
final class OrePlanner {
    static final int MAX_PER_CHUNK=256;
    record Cell(int x,int y,int z) {
        List<Cell> neighbors() {
            return List.of(new Cell(x+1,y,z),new Cell(x-1,y,z),new Cell(x,y+1,z),
                new Cell(x,y-1,z),new Cell(x,y,z+1),new Cell(x,y,z-1));
        }
    }
    record Settings(int minY,int maxY,int attempts,int minSize,int maxSize,double chance,double discard) {
        Settings {
            if(minY < -4096 || maxY > 4096 || minY>maxY) throw new IllegalArgumentException("invalid min-y/max-y (-4096..4096)");
            if(attempts<0||attempts>16) throw new IllegalArgumentException("veins-per-chunk must be 0..16");
            if(minSize<1||maxSize>32||minSize>maxSize) throw new IllegalArgumentException("vein sizes must be 1..32 and min <= max");
            if(!Double.isFinite(chance)||chance<0||chance>100) throw new IllegalArgumentException("chance must be 0..100");
            if(!Double.isFinite(discard)||discard<0||discard>1) throw new IllegalArgumentException("discard-on-air-exposure must be 0..1");
        }
    }
    interface Terrain { boolean eligible(Cell p); boolean exposed(Cell p); }
    static List<Cell> plan(long seed,String id,int cx,int cz,int worldMin,int worldMax,Settings s,
                           Terrain terrain,Set<Cell> occupied,int limit) {
        int low=Math.max(worldMin,s.minY()),high=Math.min(worldMax-1,s.maxY());
        if(low>high||limit<=0) return List.of();
        limit=Math.min(limit,MAX_PER_CHUNK);
        Random rng=new Random(mix(seed ^ mix(cx*341873128712L) ^ mix(cz*132897987541L) ^ mix(id.hashCode())));
        Set<Cell> used=new HashSet<>(occupied);
        List<Cell> result=new ArrayList<>();
        int baseX=cx<<4,baseZ=cz<<4;
        for(int a=0;a<s.attempts()&&result.size()<limit;a++) {
            if(rng.nextDouble()*100>=s.chance()) continue;
            int target=Math.min(limit-result.size(),s.minSize()+rng.nextInt(s.maxSize()-s.minSize()+1));
            if(target<s.minSize()) break;
            var start=new Cell(baseX+rng.nextInt(16),low+rng.nextInt(high-low+1),baseZ+rng.nextInt(16));
            List<Cell> frontier=new ArrayList<>(),vein=new ArrayList<>();Set<Cell> visited=new HashSet<>();
            frontier.add(start);visited.add(start);
            while(!frontier.isEmpty()&&vein.size()<target) {
                Cell p=frontier.remove(rng.nextInt(frontier.size()));
                if(used.contains(p)||!terrain.eligible(p)||(s.discard()>0&&terrain.exposed(p)&&rng.nextDouble()<s.discard())) continue;
                vein.add(p);
                for(Cell n:p.neighbors()) if(n.x()>=baseX&&n.x()<baseX+16&&n.z()>=baseZ&&n.z()<baseZ+16&&n.y()>=low&&n.y()<=high&&visited.add(n)) frontier.add(n);
            }
            // Do not emit undersized or disconnected veins when terrain is unsuitable.
            if(vein.size()>=s.minSize()) {used.addAll(vein);result.addAll(vein);}
        }
        return List.copyOf(result);
    }
    private static long mix(long x) {x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;x=(x^(x>>>27))*0x94d049bb133111ebL;return x^(x>>>31);}
}
