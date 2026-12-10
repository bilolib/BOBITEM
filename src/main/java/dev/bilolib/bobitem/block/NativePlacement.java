package dev.bilolib.bobitem.block;

import org.bukkit.GameMode;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.logging.Level;

/** Paper 26.3 bridge: invoke the normal item-use pipeline without activating the note block.
 * The server, not this plugin, handles collision, block state, inventory and BlockPlaceEvent.
 */
final class NativePlacement {
    private final BlockEngine engine;
    private Constructor<?> vec, pos, hit, context;
    private Class<?> direction, hand;
    private Method getHandle, getItemInHand, useOn, getCount, setCount;
    private boolean unavailable;
    NativePlacement(BlockEngine engine) { this.engine=engine; }
    private void initialize(PlayerInteractEvent e) throws ReflectiveOperationException {
        Class<?> player=Class.forName("net.minecraft.world.entity.player.Player");
        Class<?> stack=Class.forName("net.minecraft.world.item.ItemStack");
        Class<?> vector=Class.forName("net.minecraft.world.phys.Vec3");
        Class<?> blockPos=Class.forName("net.minecraft.core.BlockPos");
        Class<?> blockHit=Class.forName("net.minecraft.world.phys.BlockHitResult");
        Class<?> ctx=Class.forName("net.minecraft.world.item.context.UseOnContext");
        direction=Class.forName("net.minecraft.core.Direction");
        hand=Class.forName("net.minecraft.world.InteractionHand");
        vec=vector.getConstructor(double.class,double.class,double.class);
        pos=blockPos.getConstructor(int.class,int.class,int.class);
        hit=blockHit.getConstructor(vector,direction,blockPos,boolean.class);
        context=ctx.getConstructor(player,hand,blockHit);
        getHandle=e.getPlayer().getClass().getMethod("getHandle");
        getItemInHand=player.getMethod("getItemInHand",hand);
        useOn=stack.getMethod("useOn",ctx);
        getCount=stack.getMethod("getCount");
        setCount=stack.getMethod("setCount",int.class);
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private static Object enumConstant(Class<?> type,String name) { return Enum.valueOf((Class)type,name); }
    void place(PlayerInteractEvent e) {
        if(unavailable)return;
        try {
            if(useOn==null)initialize(e);
            var b=e.getClickedBlock();var face=e.getBlockFace();var offset=e.getClickedPosition();
            if(b==null||offset==null||e.getHand()==null)return;
            Object nmsPlayer=getHandle.invoke(e.getPlayer());
            Object nmsHand=enumConstant(hand,e.getHand()==EquipmentSlot.OFF_HAND?"OFF_HAND":"MAIN_HAND");
            Object stack=getItemInHand.invoke(nmsPlayer,nmsHand);
            int count=(int)getCount.invoke(stack);if(count<=0)return;
            Object location=vec.newInstance(b.getX()+offset.getX(),b.getY()+offset.getY(),b.getZ()+offset.getZ());
            Object clicked=pos.newInstance(b.getX(),b.getY(),b.getZ());
            Object result=hit.newInstance(location,enumConstant(direction,face.name()),clicked,false);
            Object ctx=context.newInstance(nmsPlayer,nmsHand,result);
            try { useOn.invoke(stack,ctx); }
            finally { if(e.getPlayer().getGameMode()==GameMode.CREATIVE)setCount.invoke(stack,count); }
        } catch(ReflectiveOperationException|RuntimeException|LinkageError ex) {
            unavailable=true;
            engine.plugin().getLogger().log(Level.WARNING,"Native custom-block placement unavailable; sneak-place remains available. Restart after checking Paper 26.3 compatibility.",ex);
        }
    }
}
