package dev.bilolib.bobitem.block;

import dev.bilolib.bobitem.item.CustomItemFactory;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.block.data.type.Piston;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class BlockListener implements Listener {
    private final BlockEngine engine;
    private final NativePlacement placement;
    private record Reward(BlockDefinition def,List<ItemStack> items,int experience) {}
    private final Map<BlockBreakEvent,Reward> rewards=new WeakHashMap<>();
    private record Confirmed(UUID player,Reward reward) {}
    private final Map<PlacedStore.Pos,Confirmed> awaitingDrops=new HashMap<>();
    private final Map<UUID,Long> lastStep=new HashMap<>(),lastHit=new HashMap<>();
    private final Map<UUID,PlacedStore.Pos> hitTargets=new HashMap<>();
    BlockListener(BlockEngine engine) { this.engine=engine;this.placement=new NativePlacement(engine); }
    private boolean custom(Block b) { return engine.definition(b)!=null; }
    private void later(PlacedStore.Pos pos) { engine.queueRepair(pos); }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void validatePlace(BlockPlaceEvent e) {
        if(!e.canBuild()||engine.pendingBreak(PlacedStore.Pos.of(e.getBlockPlaced()))){e.setCancelled(true);return;}
        Block against=e.getBlockAgainst();var support=engine.definition(against);
        if(support!=null) {
            var r=support.rules();int dy=e.getBlockPlaced().getY()-against.getY();
            if((dy>0&&!r.allowTop())||(dy<0&&!r.allowBottom())||(dy==0&&!r.allowSides())) {e.setCancelled(true);return;}
        }
        String id=engine.itemId(e.getItemInHand());
        if(id==null) return;
        if(engine.registry().get(id)==null || e.getBlockPlaced().getType()!=Material.NOTE_BLOCK || e instanceof BlockMultiPlaceEvent) {
            e.setCancelled(true); e.getPlayer().sendMessage("Unknown or invalid BOBBlock item.");
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void placed(BlockPlaceEvent e) {
        if(!e.canBuild()) return;
        Block b=e.getBlockPlaced(); String id=engine.itemId(e.getItemInHand());
        var pos=PlacedStore.Pos.of(b);
        if(id==null) { engine.store().remove(pos); return; }
        var def=engine.registry().get(id);if(def==null)return;
        engine.store().put(b,id);engine.apply(b,def);later(pos);
        engine.sound(b,def.rules().sounds().place(),1f);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void prepareBreak(BlockBreakEvent e) {
        BlockDefinition def;
        try{def=engine.definition(e.getBlock());}catch(IllegalStateException ex){e.setCancelled(true);engine.plugin().getLogger().log(java.util.logging.Level.SEVERE,"Block break rejected: identity storage unavailable",ex);return;}
        if(def==null)return;
        var player=e.getPlayer();var r=def.rules();
        if(engine.pendingBreak(PlacedStore.Pos.of(e.getBlock())) || r.unbreakable()) {e.setCancelled(true);return;}
        var mode=player.getGameMode();
        if(mode!=GameMode.SURVIVAL&&mode!=GameMode.CREATIVE) {e.setCancelled(true);return;}
        ItemStack tool=player.getInventory().getItemInMainHand();
        var held=BlockRules.Held.from(tool.getType().name());
        // Native mining is the sole break clock. Harvest eligibility only controls rewards.
        // Explicitly disable carrier drops for ineligible tools. Do not rely on
        // BlockDropItemEvent firing to suppress a vanilla note-block item.
        if(mode==GameMode.SURVIVAL&&!r.canLoot(held))e.setDropItems(false);
        var items=new ArrayList<ItemStack>();int xp=0;
        if(mode==GameMode.SURVIVAL) {
            if(r.canLoot(held)) {
                if(r.silkTouch()&&tool.getEnchantmentLevel(Enchantment.SILK_TOUCH)>0) {
                    if(e.isDropItems())items.add(engine.item(def,1));
                } else {
                    var rng=ThreadLocalRandom.current();int fortune=tool.getEnchantmentLevel(Enchantment.FORTUNE);
                    if(e.isDropItems()) for(var d:r.drops()) addDrops(items,def,d.item(),d.roll(rng,fortune));
                    xp=r.experience().roll(rng);
                }
            }
        }
        // Keep the native drop event enabled if other plugins allow drops; replace carrier items after actual removal.
        // Native XP is delivered by Paper within the break, not by a next-tick task.
        e.setExpToDrop(xp);
        rewards.put(e,new Reward(def,List.copyOf(items),xp));
    }
    private void addDrops(List<ItemStack> out,BlockDefinition def,String ref,int amount) {
        if(amount<=0)return;
        ItemStack prototype;
        if(ref.equals("self"))prototype=engine.item(def,1);
        else if(ref.startsWith("bobblock:")) {
            var target=engine.registry().get(ref.substring(9));if(target==null)return;prototype=engine.item(target,1);
        } else if(ref.startsWith("bobitem:")) {
            var target=engine.plugin().getItemRegistry().get(ref.substring(8));if(target==null)return;
            prototype=new CustomItemFactory(engine.plugin()).create(target,1);
        } else {
            var material=Material.matchMaterial(ref);if(material==null||!material.isItem()||material.isAir())return;prototype=new ItemStack(material);
        }
        int max=Math.max(1,prototype.getMaxStackSize());
        while(amount>0) {int n=Math.min(amount,max);ItemStack copy=prototype.clone();copy.setAmount(n);out.add(copy);amount-=n;}
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void broken(BlockBreakEvent e) {
        hitTargets.remove(e.getPlayer().getUniqueId());
        Reward reward=rewards.remove(e);if(reward==null||e.isCancelled())return;
        Block b=e.getBlock();var pos=PlacedStore.Pos.of(b);
        if(!engine.beginBreak(pos))return;
        if(e.isDropItems())awaitingDrops.put(pos,new Confirmed(e.getPlayer().getUniqueId(),reward));
        // Creative or suppressed-drop paths may not fire BlockDropItemEvent. Only clean identities here, never pay twice.
        engine.plugin().getServer().getScheduler().runTask(engine.plugin(),()->{
            try {
                awaitingDrops.remove(pos);
                Block live=pos.loadedBlock();if(live!=null&&live.getType()!=Material.NOTE_BLOCK&&reward.def().id().equals(engine.store().get(pos))){engine.store().remove(pos);engine.sound(live,reward.def().rules().sounds().breakSound(),1f); }
            } finally {engine.endBreak(pos);}
        });
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void suppressCarrier(BlockDropItemEvent e){
        var pending=awaitingDrops.get(PlacedStore.Pos.of(e.getBlock()));
        if(pending!=null&&pending.player().equals(e.getPlayer().getUniqueId())&&e.getBlockState().getType()==Material.NOTE_BLOCK)
            e.getItems().removeIf(item->item.getItemStack().getType()==Material.NOTE_BLOCK);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void confirmedDrops(BlockDropItemEvent e){
        var pos=PlacedStore.Pos.of(e.getBlock());var pending=awaitingDrops.get(pos);
        if(pending==null||!pending.player().equals(e.getPlayer().getUniqueId())||e.getBlockState().getType()!=Material.NOTE_BLOCK)return;
        awaitingDrops.remove(pos);
        {
            var reward=pending.reward();var b=e.getBlock();
            if(b.getType()==Material.NOTE_BLOCK||!reward.def().id().equals(engine.store().get(pos)))return;
            engine.store().remove(pos);
            engine.sound(b,reward.def().rules().sounds().breakSound(),1f);
            if(!e.isCancelled())for(ItemStack stack:reward.items())b.getWorld().dropItemNaturally(b.getLocation().add(.5,.5,.5),stack);
        } // next-tick cleanup releases the position lock
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e) {
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK||!custom(e.getClickedBlock()))return;
        // Honor existing protection decisions. Sneak-placement already bypasses note activation.
        if(e.useInteractedBlock()==Event.Result.DENY||e.useItemInHand()==Event.Result.DENY)return;
        var p=e.getPlayer();var item=e.getItem();var def=engine.definition(e.getClickedBlock());
        boolean blockItem=item!=null&&item.getType().isBlock()&&item.getType().isItem();
        if(blockItem&&(p.getGameMode()==GameMode.SURVIVAL||p.getGameMode()==GameMode.CREATIVE)) {
            var r=def.rules();var face=e.getBlockFace();
            boolean allowed=switch(face) {case UP->r.allowTop();case DOWN->r.allowBottom();case NORTH,SOUTH,EAST,WEST->r.allowSides();default->false;};
            if(!allowed) {e.setUseInteractedBlock(Event.Result.DENY);e.setUseItemInHand(Event.Result.DENY);return;}
            if(p.isSneaking())return;
            if(!engine.plugin().getConfig().getBoolean("block-engine.native-placement-bridge",true)){
                e.setUseInteractedBlock(Event.Result.DENY); e.setUseItemInHand(Event.Result.ALLOW); return;
            }
            // Paper's DENY branch returns before native item placement, even with ALLOW.
            // Run the genuine server item placement exactly once; do not manually set blocks.
            e.setUseInteractedBlock(Event.Result.DENY);e.setUseItemInHand(Event.Result.DENY);
            if(!p.hasCooldown(item.getType()))placement.place(e);
        } else {
            e.setUseInteractedBlock(Event.Result.DENY);
        }
        later(PlacedStore.Pos.of(e.getClickedBlock()));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void step(PlayerMoveEvent e) {
        if(e.getTo()==null||e.getFrom().getWorld()!=e.getTo().getWorld())return;
        if(e.getFrom().getX()==e.getTo().getX()&&e.getFrom().getY()==e.getTo().getY()&&e.getFrom().getZ()==e.getTo().getZ())return;
        var p=e.getPlayer();if(!p.isOnGround()||p.getGameMode()==GameMode.SPECTATOR||p.isFlying())return;
        Block floor=e.getTo().clone().subtract(0,.1,0).getBlock();var def=engine.definition(floor);if(def==null)return;
        double dx=e.getTo().getX()-e.getFrom().getX(),dz=e.getTo().getZ()-e.getFrom().getZ(),dy=e.getTo().getY()-e.getFrom().getY();
        if(dx*dx+dz*dz<.0001&&dy>-.1)return;
        long now=System.currentTimeMillis();if(now-lastStep.getOrDefault(p.getUniqueId(),0L)<300)return;
        lastStep.put(p.getUniqueId(),now);
        engine.sound(floor,dy<-.15?def.rules().sounds().fall():def.rules().sounds().step(),.45f);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void startHit(BlockDamageEvent e){
        var p=e.getPlayer();UUID id=p.getUniqueId();hitTargets.remove(id);
        if(p.getGameMode()!=GameMode.SURVIVAL)return;
        var b=e.getBlock();var def=engine.definition(b);
        if(def==null||def.rules().sounds().hit().isEmpty())return;
        hitTargets.put(id,PlacedStore.Pos.of(b));playHit(p.getUniqueId(),b,def);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void stopHit(BlockDamageAbortEvent e){hitTargets.remove(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void hit(PlayerAnimationEvent e){
        var p=e.getPlayer();UUID id=p.getUniqueId();
        if(e.getAnimationType()!=PlayerAnimationType.ARM_SWING||p.getGameMode()!=GameMode.SURVIVAL||!hitTargets.containsKey(id))return;
        if(System.nanoTime()-lastHit.getOrDefault(id,0L)<250_000_000L)return;
        Block block=p.getTargetBlockExact(5);
        if(block==null||!PlacedStore.Pos.of(block).equals(hitTargets.get(id))){hitTargets.remove(id);return;}
        var def=engine.definition(block);if(def!=null)playHit(id,block,def);
    }
    private void playHit(UUID id,Block block,BlockDefinition def){
        long now=System.nanoTime();if(now-lastHit.getOrDefault(id,0L)<250_000_000L)return;
        lastHit.put(id,now);engine.sound(block,def.rules().sounds().hit(),.45f);
    }
    @EventHandler public void quit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();lastStep.remove(id);lastHit.remove(id);hitTargets.remove(id);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void note(NotePlayEvent e) { if(custom(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void physics(BlockPhysicsEvent e) {
        Block b=e.getBlock();
        if(custom(b)) { e.setCancelled(true); later(PlacedStore.Pos.of(b)); }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void redstone(BlockRedstoneEvent e) { if(custom(e.getBlock())) { e.setNewCurrent(e.getOldCurrent()); later(PlacedStore.Pos.of(e.getBlock())); } }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void blockExplosion(BlockExplodeEvent e) { explosion(e.blockList(),e,e.getExplosionResult(),e::getYield,false); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void entityExplosion(EntityExplodeEvent e) { explosion(e.blockList(),e,e.getExplosionResult(),e::getYield,e.getEntity() instanceof TNTPrimed || e.getEntity() instanceof org.bukkit.entity.minecart.ExplosiveMinecart); }
    private void explosion(List<Block> list,Cancellable event,ExplosionResult result,java.util.function.DoubleSupplier yield,boolean tnt) {
        if(result!=ExplosionResult.DESTROY&&result!=ExplosionResult.DESTROY_WITH_DECAY)return;
        // WorldGuard/WorldEdit are soft-dependencies so their normal listeners register first.
        // Per-block loot replacement is not exposed by the native explosion event.
        // Never touch a block missing from the incoming explosion list.
        boolean loot=tnt&&engine.plugin().getConfig().getBoolean("explosion.tnt-drops",true);
        record Target(Block block,PlacedStore.Pos pos,BlockDefinition def) {}
        List<Target> targets=new ArrayList<>();
        for(var it=list.iterator();it.hasNext();){Block b=it.next();var def=engine.definition(b);if(def==null)continue;
            var pos=PlacedStore.Pos.of(b);it.remove();
            if(def.rules().blastProtected()||def.rules().unbreakable()||!engine.beginBreak(pos))continue;
            targets.add(new Target(b,pos,def));
        }
        if(targets.isEmpty())return;
        engine.plugin().getServer().getScheduler().runTask(engine.plugin(),()->{
            try{
                if(event.isCancelled())return;
                Set<Block> nativeTargets=new HashSet<>(list); // reinserted by another listener: don't duplicate its destruction
                var rng=ThreadLocalRandom.current();double chance=DropBudget.yield(yield.getAsDouble());
                for(var target:targets){
                    try{
                        Block live=target.pos().loadedBlock();var def=target.def();
                        if(live==null||nativeTargets.contains(target.block())||engine.definition(live)!=def)continue;
                        List<ItemStack> drops=new ArrayList<>();
                        if(loot&&rng.nextDouble()<chance)for(var d:def.rules().drops())addDrops(drops,def,d.item(),d.roll(rng,0));
                        live.setType(Material.AIR,false);engine.store().remove(target.pos());
                        engine.sound(live,def.rules().sounds().breakSound(),1f);
                        for(var stack:drops)live.getWorld().dropItemNaturally(live.getLocation().add(.5,.5,.5),stack);
                    }catch(RuntimeException ex){engine.plugin().getLogger().log(java.util.logging.Level.SEVERE,"Custom explosion failed at "+target.pos(),ex);}
                }
            }finally{for(var target:targets)engine.endBreak(target.pos());}
        });
    }
    private boolean pistonTouches(List<Block> blocks,BlockFace movement) {
        for(Block b:blocks)if(custom(b)||custom(b.getRelative(movement)))return true;
        return false;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void extend(BlockPistonExtendEvent e) { if(custom(e.getBlock().getRelative(e.getDirection()))||pistonTouches(e.getBlocks(),e.getDirection())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void retract(BlockPistonRetractEvent e) {
        BlockFace facing=e.getBlock().getBlockData() instanceof Piston p?p.getFacing():e.getDirection();
        if(pistonTouches(e.getBlocks(),facing.getOppositeFace()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void burn(BlockBurnEvent e) { if(custom(e.getBlock())) e.setCancelled(true); }
}
