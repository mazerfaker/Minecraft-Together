package ua.minecrafttogether;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

/**
 * Explicit development probe, only on the integrated server thread.
 * Never calls placeNewPlayer, addNewPlayer, tick, save, or changes authentication.
 * The detached object must never enter the world until a complete client connection exists.
 */
final class LocalPlayerProbe {
    enum Result { DETACHED_VERIFIED, HOST_MISSING, LAN_OPEN, COLLISION, NOT_ISOLATED, TRANSPORT_FAILED, FAILED }
    record Report(Result result,LocalPlayerContext.View view){
        static Report error(Result result){return new Report(result,null);}
    }
    static Report run(MinecraftServer server,UUID hostId,UUID worldToken,LocalGuestProfile guest){
        if(!server.isSameThread())return Report.error(Result.FAILED);
        var list=server.getPlayerList();
        var host=list.getPlayer(hostId);
        if(host==null)return Report.error(Result.HOST_MISSING);
        // Restrict the experiment to a world with only its local host.
        if(list.getPlayers().size()!=1)return Report.error(Result.LAN_OPEN);
        if(list.getPlayer(guest.localId())!=null||list.getPlayers().stream().anyMatch(p->p.getName().getString().equalsIgnoreCase(guest.name())))return Report.error(Result.COLLISION);
        try{
            // This is a local, randomly generated identity, not an authenticated account.
            var candidate=new ServerPlayer(server,host.level(),new GameProfile(guest.localId(),guest.name()),host.clientInformation());
            boolean isolated=candidate!=host&&candidate.getUUID().equals(guest.localId())
                &&candidate.getInventory()!=host.getInventory()
                &&candidate.getEnderChestInventory()!=host.getEnderChestInventory()
                &&candidate.level()==host.level()
                &&list.getPlayer(guest.localId())==null
                &&list.getPlayers().size()==1;
            if(!isolated)return Report.error(Result.NOT_ISOLATED);
            try{
                var food=candidate.getFoodData();
                var view=LocalPlayerContext.probe(worldToken,guest.localId(),candidate.getX(),candidate.getY(),candidate.getZ(),candidate.getYRot(),candidate.getXRot(),candidate.getHealth(),food.getFoodLevel(),food.getSaturationLevel(),candidate.getInventory().getSelectedSlot());
                // No retained ServerPlayer reference, no registration, no tick or explicit save.
                return new Report(Result.DETACHED_VERIFIED,view);
            }catch(RuntimeException e){
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] Local packet probe failed: {}",e.getClass().getSimpleName());
                return Report.error(Result.TRANSPORT_FAILED);
            }
        }catch(RuntimeException e){
            org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] Detached player probe failed: {}",e.getClass().getSimpleName());
            return Report.error(Result.FAILED);
        }
    }
}
