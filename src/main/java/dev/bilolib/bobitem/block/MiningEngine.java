package dev.bilolib.bobitem.block;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import java.util.*;

/** Align the native carrier break speed on server AND client, rather than
 * running a competing timer and cancelling the client's completed break.
 * Only this plugin's transient modifier is installed/removed. */
final class MiningEngine implements Listener {
    private final BlockEngine engine;
    private final NamespacedKey key;
    private final Map<UUID,State> active=new HashMap<>();
    private BukkitTask task;
    private record State(double baseline,double factor,double baseValue,Set<AttributeModifier> external) {}
    MiningEngine(BlockEngine engine) {
        this.engine=engine;this.key=new NamespacedKey(engine.plugin(),"carrier_mining_speed");
    }
    void start() { task=Bukkit.getScheduler().runTaskTimer(engine.plugin(),this::refresh,1L,1L); }
    void close() { if(task!=null)task.cancel();reset(); }
    void reset() { for(Player p:Bukkit.getOnlinePlayers())clear(p);active.clear(); }
    private void clear(Player p) {
        active.remove(p.getUniqueId());
        var a=p.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if(a!=null&&a.getModifier(key)!=null)a.removeModifier(key);
    }
    private static double attribute(Player p,Attribute attr,double fallback){var a=p.getAttribute(attr);return a==null?fallback:a.getValue();}
    private static int effect(Player p,PotionEffectType type){var e=p.getPotionEffect(type);return e==null?0:e.getAmplifier()+1;}
    private Block target(Player p) {
        double reach=Math.min(64,attribute(p,Attribute.BLOCK_INTERACTION_RANGE,4.5));
        if(reach<=0)return null;
        var eye=p.getEyeLocation();
        var hit=p.getWorld().rayTraceBlocks(eye,eye.getDirection(),reach,FluidCollisionMode.NEVER,true);
        return hit==null?null:hit.getHitBlock();
    }
    private void refresh() {
        for(Player p:Bukkit.getOnlinePlayers()) {
            if(p.getGameMode()!=GameMode.SURVIVAL||p.isDead()) {if(active.containsKey(p.getUniqueId()))clear(p);continue;}
            // Pre-arm when the player looks at a custom carrier, before the
            // first attack, so even a fast axe sees the corrected client speed.
            tune(p,target(p),false);
        }
    }
    private void tune(Player p,Block b,boolean trace) {
        if(p.getGameMode()!=GameMode.SURVIVAL||p.isDead()||b==null||b.getType()!=Material.NOTE_BLOCK) {if(active.containsKey(p.getUniqueId()))clear(p);return;}
        BlockDefinition def=engine.definition(b);
        if(def==null){
            if(trace&&debug()){
                String stored=engine.store().get(b);
                if(stored!=null)engine.plugin().getLogger().warning("Mining carrier mismatch: player="+p.getName()+" stored="+stored+" pos="+PlacedStore.Pos.of(b)+" actual="+b.getBlockData().getAsString());
            }
            if(active.containsKey(p.getUniqueId()))clear(p);return;
        }
        AttributeInstance a=p.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if(a==null){clear(p);return;}
        UUID id=p.getUniqueId();State old=active.get(id);
        Set<AttributeModifier> external=new HashSet<>(a.getModifiers());
        external.removeIf(m->m.getKey().equals(key));
        var installed=a.getModifier(key);
        // Re-read the true effective baseline if another plugin, equipment or
        // an external command changes this attribute. Never overwrite base value.
        boolean recalc=old==null||Double.compare(old.baseValue(),a.getBaseValue())!=0||!old.external().equals(external)
                ||(installed==null&&!MiningScale.same(old.factor(),1))
                ||(installed!=null&&(!MiningScale.same(installed.getAmount()+1,old.factor())||old.factor()==0&&!def.rules().unbreakable()));
        if(recalc&&installed!=null){a.removeModifier(key);installed=null;}
        double baseline=recalc?a.getValue():old.baseline();
        var rules=def.rules();var tool=p.getInventory().getItemInMainHand();
        double desired=rules.progress(BlockRules.Held.from(tool.getType().name()),tool.getEnchantmentLevel(Enchantment.EFFICIENCY),effect(p,PotionEffectType.HASTE),effect(p,PotionEffectType.MINING_FATIGUE),p.isInWater()?attribute(p,Attribute.SUBMERGED_MINING_SPEED,.2):1,p.isOnGround(),baseline);
        double observed=b.getBreakSpeed(p);
        // Keep zero progress for protected blocks, but do not override a
        // zero baseline imposed by another plugin to make mining possible.
        double factor=rules.unbreakable()?0:baseline<=0?1:MiningScale.factor(desired,observed,a.getValue(),baseline);
        if(MiningScale.same(factor,1))factor=1;
        if(installed!=null&&!MiningScale.same(installed.getAmount()+1,factor)){a.removeModifier(key);installed=null;}
        if(installed==null&&factor!=1)a.addTransientModifier(new AttributeModifier(key,factor-1,AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        active.put(id,new State(baseline,factor,a.getBaseValue(),Set.copyOf(external)));
        if(trace&&debug())engine.plugin().getLogger().info("Mining start: player="+p.getName()+" block="+def.id()+" pos="+PlacedStore.Pos.of(b)+" tool="+tool.getType()+" desired/tick="+desired+" carrier/tick="+observed+" adjusted/tick="+b.getBreakSpeed(p)+" factor="+factor+" harvest="+rules.canLoot(BlockRules.Held.from(tool.getType().name())));
    }
    private boolean debug(){return engine.plugin().getConfig().getBoolean("block-engine.mining-debug",false);}
    @EventHandler(priority=EventPriority.MONITOR)
    public void attack(PlayerInteractEvent e){
        if(e.getHand()!=null&&e.getHand()!=EquipmentSlot.HAND)return;
        if(e.getAction()==Action.LEFT_CLICK_BLOCK) {
            // Runs before the native server calculates its first damage tick.
            if(e.isCancelled()||e.useItemInHand()==Event.Result.DENY){clear(e.getPlayer());return;}
            tune(e.getPlayer(),e.getClickedBlock(),true);
        } else if(e.getAction()==Action.LEFT_CLICK_AIR)clear(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void damage(BlockDamageEvent e){
        var def=engine.definition(e.getBlock());if(def==null)return;
        if(def.rules().unbreakable()){e.setCancelled(true);return;}
        // Do not create a second timer, cancel lower tiers, or manufacture a
        // synthetic break. The native break event handles loot independently.
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void damageResult(BlockDamageEvent e){
        var def=engine.definition(e.getBlock());
        if(def!=null&&debug())engine.plugin().getLogger().info("Mining damage: player="+e.getPlayer().getName()+" block="+def.id()+" cancelled="+e.isCancelled()+" instant="+e.getInstaBreak());
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void breakResult(BlockBreakEvent e){
        var def=engine.definition(e.getBlock());
        if(def!=null&&debug())engine.plugin().getLogger().info("Mining break: player="+e.getPlayer().getName()+" block="+def.id()+" tool="+e.getPlayer().getInventory().getItemInMainHand().getType()+" cancelled="+e.isCancelled()+" drops="+e.isDropItems()+" xp="+e.getExpToDrop());
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void abort(BlockDamageAbortEvent e){if(active.containsKey(e.getPlayer().getUniqueId()))clear(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void slot(PlayerItemHeldEvent e){clear(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void swap(PlayerSwapHandItemsEvent e){clear(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){clear(e.getPlayer());}
    @EventHandler public void world(PlayerChangedWorldEvent e){clear(e.getPlayer());}
    @EventHandler public void death(PlayerDeathEvent e){clear(e.getEntity());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e){clear(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void mode(PlayerGameModeChangeEvent e){clear(e.getPlayer());}
}
