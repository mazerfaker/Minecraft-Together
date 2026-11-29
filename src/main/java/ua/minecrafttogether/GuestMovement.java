package ua.minecrafttogether;

import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/** Bounded experimental standing-player movement using guest block collisions.
 * The existing vanilla server validates every movement packet. No direct entity movement.
 */
final class GuestMovement {
    record Input(float strafe,float forward,float lookX,float lookY,boolean jump,boolean sprint,boolean sneak){
        Input(float strafe,float forward,float lookX,float lookY,boolean jump){this(strafe,forward,lookX,lookY,jump,false,false);}
        Input modes(boolean sprint,boolean sneak){return new Input(strafe,forward,lookX,lookY,jump,sprint,sneak);}
        Input{
            strafe=ControllerAxes.normalize(strafe);forward=ControllerAxes.normalize(forward);
            lookX=ControllerAxes.normalize(lookX);lookY=ControllerAxes.normalize(lookY);
        }
        static Input pad(float lx,float ly,float rx,float ry,boolean jump){
            return new Input(ControllerAxes.deadZone(lx,.20f),-ControllerAxes.deadZone(ly,.20f),
                ControllerAxes.deadZone(rx,.20f),ControllerAxes.deadZone(ry,.20f),jump);
        }
        boolean neutral(){return strafe==0&&forward==0&&lookX==0&&lookY==0&&!jump&&!sprint&&!sneak;}
    }
    record Controls(net.minecraft.world.entity.player.Input keys,boolean sprinting,float eyeHeight,net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket startSprint,net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket stopSprint){}
    record Step(PositionMoveRotation base,PositionMoveRotation next,boolean ground,boolean horizontalCollision,Controls controls){
        Step(PositionMoveRotation base,PositionMoveRotation next,boolean ground,boolean horizontalCollision){this(base,next,ground,horizontalCollision,null);}
        Step{Objects.requireNonNull(base);Objects.requireNonNull(next);}
        boolean valid(){
            var p=next.position();var delta=p.subtract(base.position());var v=next.deltaMovement();
            return (controls==null||Float.isFinite(controls.eyeHeight())&&controls.eyeHeight()>.1f&&controls.eyeHeight()<2f)&&finite(p)&&finite(v)&&Math.abs(p.x)<30_000_000&&Math.abs(p.z)<30_000_000&&Math.abs(p.y)<4096
                &&Math.hypot(delta.x,delta.z)<=.750001&&Math.abs(delta.y)<=4.000001
                &&Math.hypot(v.x,v.z)<=.750001&&Math.abs(v.y)<=4.000001&&Float.isFinite(next.yRot())&&Float.isFinite(next.xRot())
                &&Math.abs(next.xRot())<=90&&Math.abs(wrap(next.yRot()-base.yRot()))<=8.001
                &&Math.abs(next.xRot()-base.xRot())<=8.001;
        }
        ServerboundMovePlayerPacket.PosRot packet(){
            if(!valid())throw new IllegalStateException("Invalid movement step");
            var p=next.position();
            return new ServerboundMovePlayerPacket.PosRot(p.x,p.y,p.z,next.yRot(),next.xRot(),ground,horizontalCollision);
        }
    }
    private static boolean finite(Vec3 p){return Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
    static float wrap(float angle){return (float)(angle-360.0*Math.floor((angle+180.0)/360.0));}
    static AABB box(Vec3 p){return new AABB(p.x-.3,p.y,p.z-.3,p.x+.3,p.y+1.8,p.z+.3);}
    /** Small swept axis increments; binary refine final contact. No unloaded space traversal. */
    private static double clip(AABB box,double delta,int axis,Predicate<AABB> clear){
        if(delta==0)return 0;
        int steps=Math.max(1,(int)Math.ceil(Math.abs(delta)/.04));double reached=0;
        for(int i=1;i<=steps;i++){
            double next=delta*i/steps;
            if(clear.test(offset(box,next,axis))){reached=next;continue;}
            double lo=reached,hi=next;
            for(int n=0;n<10;n++){
                double mid=(lo+hi)*.5;
                if(clear.test(offset(box,mid,axis)))lo=mid;else hi=mid;
            }
            return lo;
        }
        return reached;
    }
    private static AABB offset(AABB box,double v,int axis){return box.move(axis==0?v:0,axis==1?v:0,axis==2?v:0);}
    static Step step(PositionMoveRotation base,Input input,Predicate<AABB> clear){
        if(base==null||!finite(base.position())||!finite(base.deltaMovement())||!Float.isFinite(base.yRot())||!Float.isFinite(base.xRot()))return null;
        var p=base.position();var box=box(p);
        if(!clear.test(box))return null;
        float yaw=wrap(base.yRot()+input.lookX()*7),pitch=Math.max(-90,Math.min(90,base.xRot()+input.lookY()*7));
        double magnitude=Math.max(1,Math.hypot(input.strafe(),input.forward()));
        double angle=Math.toRadians(yaw);
        double dx=(Math.cos(angle)*input.strafe()-Math.sin(angle)*input.forward())*.20/magnitude;
        double dz=(Math.sin(angle)*input.strafe()+Math.cos(angle)*input.forward())*.20/magnitude;
        boolean grounded=!clear.test(box.move(0,-.05,0));
        double vy=grounded?(input.jump()?.42:-.08):Math.max(-.75,Math.min(.42,(base.deltaMovement().y-.08)*.98));
        double y=clip(box,vy,1,clear);box=box.move(0,y,0);
        double x=clip(box,dx,0,clear);box=box.move(x,0,0);
        double z=clip(box,dz,2,clear);box=box.move(0,0,z);
        boolean onGround=vy<=0&&!clear.test(box.move(0,-.035,0));
        boolean hit=Math.abs(dx-x)>1e-4||Math.abs(dz-z)>1e-4;
        double velocityY=Math.abs(y-vy)>1e-4?0:vy;
        var next=new PositionMoveRotation(p.add(x,y,z),new Vec3(x,velocityY,z),yaw,pitch);
        var result=new Step(base,next,onGround,hit);
        return result.valid()?result:null;
    }
}
