package ua.minecrafttogether;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;

/** Sample vanilla travel on the isolated P2 player, never tick its detached connection. */
final class NativeGuestPhysics {
    static GuestMovement.Step sample(Minecraft c,ClientLevel level,LocalPlayer player,PositionMoveRotation base,GuestMovement.Input input){
        if(!c.isSameThread()||base==null||input==null||player==c.player||player.level()!=level)return null;
        var original=player.position();var velocity=player.getDeltaMovement();
        float yaw0=player.getYRot(),pitch0=player.getXRot();
        boolean ground0=player.onGround(),collision0=player.horizontalCollision;
        double fall0=player.fallDistance;
        var pose0=player.getPose();var keys0=player.input.keyPresses;boolean sprint0=player.isSprinting();
        try{
            var p=base.position();var v=base.deltaMovement();
            if(!p.isFinite()||!v.isFinite())return null;
            player.setPos(p.x,p.y,p.z);player.setDeltaMovement(v);
            boolean sneak=input.sneak();
            var desired=sneak?Pose.CROUCHING:Pose.STANDING;
            if(!level.noBlockCollision(player,player.getDimensions(desired).makeBoundingBox(p).deflate(1.0E-7))){desired=Pose.CROUCHING;sneak=true;}
            player.setPose(desired);
            if(!level.noBlockCollision(player,player.getBoundingBox()))return null;
            boolean sprint=input.sprint()&&!sneak&&input.forward()>.5f&&player.getFoodData().getFoodLevel()>6;
            var keys=new net.minecraft.world.entity.player.Input(input.forward()>0,input.forward()<0,input.strafe()<0,input.strafe()>0,input.jump(),sneak,sprint);
            player.input.keyPresses=keys;player.setSprinting(sprint);
            boolean supported=v.y<=0&&!level.noBlockCollision(player,player.getBoundingBox().move(0,-.0001,0));
            player.setOnGround(supported);player.horizontalCollision=false;player.fallDistance=0;
            float yaw=GuestMovement.wrap(base.yRot()+input.lookX()*7),pitch=Math.max(-90,Math.min(90,base.xRot()+input.lookY()*7));
            player.setYRot(yaw);player.setXRot(pitch);
            if(input.jump()&&supported)player.jumpFromGround();
            double factor=.98*(sneak?player.getAttributeValue(Attributes.SNEAKING_SPEED):1);
            player.travel(new Vec3(-input.strafe()*factor,0,input.forward()*factor));
            var controls=new GuestMovement.Controls(keys,sprint,new ServerboundPlayerCommandPacket(player,ServerboundPlayerCommandPacket.Action.START_SPRINTING),new ServerboundPlayerCommandPacket(player,ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            var step=new GuestMovement.Step(base,new PositionMoveRotation(player.position(),player.getDeltaMovement(),yaw,pitch),player.onGround(),player.horizontalCollision,controls);
            return step.valid()?step:null;
        }finally{
            player.input.keyPresses=keys0;player.setSprinting(sprint0);player.setPose(pose0);
            player.setPos(original.x,original.y,original.z);player.setDeltaMovement(velocity);
            player.setYRot(yaw0);player.setXRot(pitch0);player.setOnGround(ground0);player.horizontalCollision=collision0;player.fallDistance=fall0;
        }
    }
}
