package ua.minecrafttogether;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;

/** Sample vanilla travel on the isolated P2 player, never tick its detached connection. */
final class NativeGuestPhysics {
    static GuestMovement.Step sample(Minecraft c,ClientLevel level,LocalPlayer player,PositionMoveRotation base,GuestMovement.Input input){
        if(!c.isSameThread()||base==null||input==null||player==c.player||player.level()!=level)return null;
        var original=player.position();var velocity=player.getDeltaMovement();
        float yaw0=player.getYRot(),pitch0=player.getXRot();
        boolean ground0=player.onGround(),collision0=player.horizontalCollision;
        double fall0=player.fallDistance;
        try{
            var p=base.position();var v=base.deltaMovement();
            if(!p.isFinite()||!v.isFinite())return null;
            player.setPos(p.x,p.y,p.z);player.setDeltaMovement(v);
            if(!level.noBlockCollision(player,player.getBoundingBox()))return null;
            boolean supported=v.y<=0&&!level.noBlockCollision(player,player.getBoundingBox().move(0,-.0001,0));
            player.setOnGround(supported);player.horizontalCollision=false;player.fallDistance=0;
            float yaw=GuestMovement.wrap(base.yRot()+input.lookX()*7),pitch=Math.max(-90,Math.min(90,base.xRot()+input.lookY()*7));
            player.setYRot(yaw);player.setXRot(pitch);
            if(input.jump()&&supported)player.jumpFromGround();
            player.travel(new Vec3(-input.strafe()*.98,0,input.forward()*.98));
            var step=new GuestMovement.Step(base,new PositionMoveRotation(player.position(),player.getDeltaMovement(),yaw,pitch),player.onGround(),player.horizontalCollision);
            return step.valid()?step:null;
        }finally{
            player.setPos(original.x,original.y,original.z);player.setDeltaMovement(velocity);
            player.setYRot(yaw0);player.setXRot(pitch0);player.setOnGround(ground0);player.horizontalCollision=collision0;player.fallDistance=fall0;
        }
    }
}
