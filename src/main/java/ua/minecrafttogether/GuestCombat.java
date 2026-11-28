package ua.minecrafttogether;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;

/** Local-only read-only aim sample; gameplay changes are exclusively vanilla P2 packets. */
final class GuestCombat {
    record Target(BlockPos block,Direction face,int mob,float rate,int tick) {
        static Target miss(int tick){return new Target(null,null,-1,0,tick);}
    }
    static Target sample(ServerPlayer p,int tick){
        var level=p.level();var eye=p.getEyePosition();var dir=p.getViewVector(1f);
        var end=eye.add(dir.scale(4.5));
        var hit=level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        double nearest=Math.min(9.0,eye.distanceToSqr(hit.getLocation()));
        int mob=-1;
        var meleeEnd=eye.add(dir.scale(3.0));
        for(var candidate:level.getEntitiesOfClass(Mob.class,new AABB(eye,meleeEnd).inflate(1),m->m.isAlive()&&m.isPickable())){
            var intersection=candidate.getBoundingBox().clip(eye,meleeEnd);
            if(intersection.isEmpty())continue;
            double d=eye.distanceToSqr(intersection.get());
            if(d<nearest&&p.hasLineOfSight(candidate)){nearest=d;mob=candidate.getId();}
        }
        if(mob>=0)return new Target(null,null,mob,0,tick);
        if(hit.getType()!=HitResult.Type.BLOCK)return Target.miss(tick);
        var pos=hit.getBlockPos();var state=level.getBlockState(pos);
        float rate=state.getDestroyProgress(p,level,pos);
        if(!Float.isFinite(rate)||rate<=0)return Target.miss(tick);
        return new Target(pos,hit.getDirection(),-1,rate,tick);
    }

    private BlockPos mining,completed;
    private Direction face;
    private int startTick=-1,lastTick=-1,lastAttackTick=Integer.MIN_VALUE/2;
    private float progress,lastRate;
    private boolean wasHeld;
    private void dig(Consumer<Packet<?>> out,ServerboundPlayerActionPacket.Action action,BlockPos p,Direction d,java.util.function.IntSupplier seq){
        out.accept(new ServerboundPlayerActionPacket(action,p,d,seq.getAsInt()));
    }
    private void swing(Consumer<Packet<?>> out){out.accept(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));}
    void abort(Consumer<Packet<?>> out,java.util.function.IntSupplier seq){
        if(mining!=null)dig(out,ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,mining,face,seq);
        mining=null;startTick=-1;lastTick=-1;progress=0;
    }
    void tick(boolean held,Target t,Consumer<Packet<?>> out,java.util.function.IntSupplier seq){
        if(!held){abort(out,seq);completed=null;wasHeld=false;return;}
        if(t==null){abort(out,seq);return;}
        if(t.block()==null||!t.block().equals(completed))completed=null;
        if(t.mob()>=0){
            abort(out,seq);
            if(!wasHeld||t.tick()-lastAttackTick>=12){out.accept(new ServerboundAttackPacket(t.mob()));swing(out);lastAttackTick=t.tick();}
        }else if(t.block()!=null&&t.rate()>0){
            if(!t.block().equals(mining)){
                abort(out,seq);
                if(!t.block().equals(completed)){
                    mining=t.block();face=t.face();startTick=t.tick();lastTick=t.tick();lastRate=t.rate();progress=0;
                    dig(out,ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,mining,face,seq);swing(out);
                }
            }else if(t.tick()>lastTick){
                progress+=(t.tick()-lastTick)*Math.min(lastRate,t.rate());lastTick=t.tick();lastRate=t.rate();
                // Leave the server final authority; do not predict or edit blocks.
                if(progress>=1f&&t.tick()-startTick>=2){
                    dig(out,ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,mining,face,seq);
                    completed=mining;mining=null;
                }
            }
        }else{abort(out,seq);if(!wasHeld)swing(out);}
        wasHeld=true;
    }
}
