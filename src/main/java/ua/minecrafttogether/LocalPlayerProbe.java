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
    enum Result { DETACHED_VERIFIED, HOST_MISSING, LAN_OPEN, COLLISION, NOT_ISOLATED, FAILED }
    static Result run(MinecraftServer server,UUID hostId,LocalGuestProfile guest){
        if(!server.isSameThread())return Result.FAILED;
        var list=server.getPlayerList();
        var host=list.getPlayer(hostId);
        if(host==null)return Result.HOST_MISSING;
        // Restrict the experiment to a world with only its local host.
        if(list.getPlayers().size()!=1)return Result.LAN_OPEN;
        if(list.getPlayer(guest.localId())!=null||list.getPlayers().stream().anyMatch(p->p.getName().getString().equalsIgnoreCase(guest.name())))return Result.COLLISION;
        try{
            // This is a local, randomly generated identity, not an authenticated account.
            var candidate=new ServerPlayer(server,host.level(),new GameProfile(guest.localId(),guest.name()),host.clientInformation());
            boolean isolated=candidate!=host&&candidate.getUUID().equals(guest.localId())
                &&candidate.getInventory()!=host.getInventory()
                &&candidate.getEnderChestInventory()!=host.getEnderChestInventory()
                &&candidate.level()==host.level()
                &&list.getPlayer(guest.localId())==null
                &&list.getPlayers().size()==1;
            // No retained reference, no registration, no tick or explicit save.
            return isolated?Result.DETACHED_VERIFIED:Result.NOT_ISOLATED;
        }catch(RuntimeException e){
            org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] Detached player probe failed: {}",e.getClass().getSimpleName());
            return Result.FAILED;
        }
    }
}
