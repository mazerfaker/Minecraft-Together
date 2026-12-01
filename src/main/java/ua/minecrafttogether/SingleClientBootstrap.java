package ua.minecrafttogether;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;
import java.nio.file.Path;

/** Only local profile preparation. No LAN publication, process creation or account changes. */
final class SingleClientBootstrap {
    private Path file;
    private LocalGuestProfile guest;
    private int previous;
    private boolean armed;
    private final LocalSeatLifecycle seat=new LocalSeatLifecycle();
    private Object boundServer;
    private java.util.UUID worldToken;
    private String probeStatus="local_probe_idle";
    private long deadline;
    private LocalPlayerContext.View diagnosticView;
    private final AdmissionGate admission=new AdmissionGate();
    private LocalConnectionProbe connectionProbe;
    private GuestTerrainPreview.Capture preview;
    private String connectionStatus="local_connection_idle";
    private long connectionDeadline;
    private RuntimeSmoke smoke;
    private NativeGuestWorld nativeWorld;
    private String nativeError;
    private LiveSplitRenderer split;
    private boolean splitEnabled,splitVertical=true,layoutPressed,splitPressed,devicePressed;
    private final GuestPadInput pad=new GuestPadInput();
    private int storageCursor=-1;
    private void closeStorage(){
        boolean wasOpen=storageCursor>=0;storageCursor=-1;
        if(connectionProbe!=null){var session=connectionProbe.live();session.inventoryCursor(-1);if(wasOpen&&session.chestPanel()==null){session.clearMotion();session.offerAction(GuestActions.Request.simple(GuestActions.Kind.INVENTORY_CLOSE));}}
    }
    private void suspendMotion(){if(connectionProbe!=null&&storageCursor<0)connectionProbe.live().suspendLocomotion();closeStorage();pad.suspend();}
    private void closeSplit(){
        splitEnabled=false;
        var old=split;split=null;
        try{suspendMotion();}finally{if(old!=null)old.close();}
    }
    private void closeNative(){
        var old=nativeWorld;nativeWorld=null;
        try{closeSplit();}finally{if(old!=null)old.close();}
    }
    private boolean smokeChecked;
    private String connectionStatus(){return connectionStatus;}
    private boolean liveReady(Minecraft c){return connectionProbe!=null&&connectionProbe.live().view()!=null&&local(c)&&!c.getSingleplayerServer().isPublished();}
    void init(){
        file=net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("minecraft-together-local-guest.txt");
        try{guest=LocalGuestProfile.load(file);}catch(Exception e){org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("Local guest profile could not be loaded");}
        ScreenEvent.Init.Post.BUS.addListener(e->{
            var c=Minecraft.getInstance();
            var screen=e.getScreen();
            if(screen instanceof PauseScreen&&local(c)){
                e.addListener(Button.builder(Component.literal("Minecraft Together"),b->open(c)).bounds(4,4,Math.min(132,screen.width-8),20).build());
            }
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(e->tick(Minecraft.getInstance()));
        TickEvent.RenderTickEvent.Post.BUS.addListener(e->renderSplit(Minecraft.getInstance()));
        net.minecraftforge.event.GameShuttingDownEvent.BUS.addListener(e->resetConnection());
    }
    private boolean local(Minecraft c){return c.player!=null&&c.level!=null&&c.getSingleplayerServer()!=null;}
    private void bindWorld(Minecraft c){
        Object server=local(c)?c.getSingleplayerServer():null;
        if(server!=boundServer){
            boundServer=server;worldToken=server==null?null:java.util.UUID.randomUUID();
            probeStatus="local_probe_idle";diagnosticView=null;
            resetConnection();
        }
        seat.bind(worldToken,guest);
    }
    private String status(){return probeStatus;}
    private void resetConnection(){
        closeNative();pad.reset();nativeError=null;
        if(connectionProbe!=null){connectionProbe.cancel();connectionProbe=null;}
        preview=null;
        admission.reset();
        if(guest!=null&&worldToken!=null)admission.verify(AdmissionGate.Step.PROFILE);
        connectionStatus="local_connection_idle";
    }
    private void probeConnection(Minecraft c){
        bindWorld(c);
        if(connectionProbe!=null){connectionProbe.stop();connectionStatus="local_live_stopping";return;}
        if(!local(c)||guest==null||diagnosticView==null||!admission.verified(AdmissionGate.Step.DETACHED_PLAYER)){
            connectionStatus="local_connection_require_context";return;
        }
        var server=c.getSingleplayerServer();
        var listener=c.getConnection();
        if(server==null||server.isPublished()||listener==null){connectionStatus="local_connection_invalid";return;}
        var primary=listener.getConnection();
        try{
            if(primary.channel()==null)throw new IllegalArgumentException();
            var target=LocalEndpointPolicy.target(worldToken,guest.localId(),!server.isPublished(),primary.isMemoryConnection(),primary.channel().remoteAddress(),primary.channel().localAddress());
            preview=null;
            connectionProbe=new LocalConnectionProbe(server,primary,c.player.getUUID(),target,guest,true);
            connectionStatus="local_connection_checking";
            connectionDeadline=System.nanoTime()+50_000_000_000L;
            connectionProbe.start();
        }catch(RuntimeException ex){connectionProbe=null;connectionStatus="local_connection_invalid";}
    }
    private void pollConnection(Minecraft c){
        var probe=connectionProbe;
        if(probe==null)return;
        var phase=probe.live().phase();
        if(phase==GuestLiveSession.Phase.LIVE)connectionStatus="local_live_active";
        if(!local(c)||c.getSingleplayerServer().isPublished()||(phase==GuestLiveSession.Phase.CONNECTING&&System.nanoTime()>=connectionDeadline)){
            probe.cancel();connectionProbe=null;connectionStatus="local_connection_cancelled";return;
        }
        if(!probe.result().isDone())return;
        connectionProbe=null;
        var result=probe.result().getNow(LocalConnectionProbe.Result.FAILED);
        if(result==LocalConnectionProbe.Result.PLAY_VERIFIED){
            // Diagnostic registration is not full client-world readiness; never mark gameplay admitted.
            admission.verify(AdmissionGate.Step.MEMORY_CONNECTION);
            admission.verify(AdmissionGate.Step.LOGIN_CONFIGURATION);
            admission.verify(AdmissionGate.Step.PLAY_PACKET_ROUTER);
            preview=null;
            connectionStatus="local_live_closed";
        }else if(result==LocalConnectionProbe.Result.CONFIGURATION_READY){
            admission.verify(AdmissionGate.Step.MEMORY_CONNECTION);
            admission.verify(AdmissionGate.Step.LOGIN_CONFIGURATION);
            connectionStatus="local_configuration_ready";
            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Guest login/configuration reached server ready and closed; host unchanged; no player admitted");
        }else connectionStatus=switch(result){
            case HOST_CHANGED,INVALID_ENDPOINT -> "local_connection_invalid";
            case CONFIGURATION_REJECTED -> "local_configuration_rejected";
            case CONFIGURATION_UNSUPPORTED -> "local_configuration_unsupported";
            case CONFIGURATION_TIMEOUT -> "local_configuration_timeout";
            case PLAY_INCOMPLETE -> "local_play_incomplete";
            case CANCELLED -> "local_connection_cancelled";
            case PEER_NOT_SEEN -> "local_connection_not_seen";
            case CLOSE_NOT_CONFIRMED -> "local_connection_close_failed";
            default -> "local_connection_failed";
        };
    }
    private void probe(Minecraft c){
        bindWorld(c);
        var server=c.getSingleplayerServer();
        if(!local(c)||server==null||guest==null){probeStatus="local_probe_save_first";return;}
        if(server.isPublished()){probeStatus="local_probe_lan";return;}
        if(connectionProbe!=null||seat.phase()==LocalSeatLifecycle.Phase.CHECKING)return;
        final var request=seat.begin();
        final var hostId=c.player.getUUID();
        resetConnection();probeStatus="local_probe_checking";diagnosticView=null;
        deadline=System.nanoTime()+10_000_000_000L;
        server.execute(()->{
            var report=server.isPublished()?LocalPlayerProbe.Report.error(LocalPlayerProbe.Result.LAN_OPEN):LocalPlayerProbe.run(server,hostId,request.worldToken(),request.profile());
            var result=report.result();
            c.execute(()->{
                bindWorld(c);
                if(seat.complete(request,result==LocalPlayerProbe.Result.DETACHED_VERIFIED)){
                    diagnosticView=report.view();
                    probeStatus=switch(result){
                        case DETACHED_VERIFIED -> "local_probe_verified";
                        case HOST_MISSING -> "local_probe_host";
                        case LAN_OPEN -> "local_probe_lan";
                        case COLLISION -> "local_probe_collision";
                        case TRANSPORT_FAILED -> "local_probe_transport_failed";
                        default -> "local_probe_failed";
                    };
                    if(diagnosticView!=null){admission.verify(AdmissionGate.Step.DETACHED_PLAYER);org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Detached seat packet round-trip verified; no player admitted");}
                }
            });
        });
    }
    private void open(Minecraft c){
        if(!local(c))return;
        bindWorld(c);
        String host=c.player.getName().getString();
        c.setScreen(new LocalGuestScreen(c.screen,guest==null?"Player2":guest.name(),host,value->{
            try{if(connectionProbe!=null)return false;var next=LocalGuestProfile.select(value,host,guest);next.save(file);guest=next;seat.reset();bindWorld(c);resetConnection();probeStatus="local_probe_idle";diagnosticView=null;return true;}
            catch(Exception ex){return false;}
        },()->probe(c),this::status,()->probeConnection(c),this::connectionStatus,() -> liveReady(c),()->{if(liveReady(c)){splitEnabled=true;splitVertical=true;c.setScreen(null);}}));
    }
    private void updateNative(Minecraft c){
        if(!liveReady(c)){closeNative();return;}
        var session=connectionProbe.live();var view=session.view();
        if(view==null)return;
        try{
            if(nativeWorld==null||nativeWorld.session()!=session){
                closeNative();var seed=session.nativeSeed();if(seed==null)return;
                nativeWorld=new NativeGuestWorld(c,session,seed,guest);
            }
            nativeWorld.tick(view);
        }catch(Exception|LinkageError ex){
            nativeError=ex.toString();
            org.slf4j.LoggerFactory.getLogger("Minecraft Together").error("[MCT-SC] Native terrain bridge failed",ex);
            try{closeNative();}finally{if(connectionProbe!=null)connectionProbe.stop();}
        }
    }
    private void suspendPending(){if(connectionProbe!=null&&storageCursor<0)connectionProbe.live().suspendLocomotion();closeStorage();}
    private void renderSplit(Minecraft c){
        if(!splitEnabled||nativeWorld==null||!liveReady(c)||c.screen!=null)return;
        try{
            if(split==null)split=new LiveSplitRenderer(nativeWorld);
            split.render(c,connectionProbe.live().view(),splitVertical,smoke!=null);
        }catch(RuntimeException|LinkageError e){nativeError=e.toString();org.slf4j.LoggerFactory.getLogger("Minecraft Together").error("[MCT-SC] Split compositor failed",e);try{closeSplit();}catch(RuntimeException|LinkageError cleanup){e.addSuppressed(cleanup);org.slf4j.LoggerFactory.getLogger("Minecraft Together").error("[MCT-SC] Split cleanup failed",cleanup);}}
    }
    private void tick(Minecraft c){
        bindWorld(c);pollConnection(c);updateNative(c);
        if(!smokeChecked){smokeChecked=true;smoke=createSmoke(c);}
        if(smoke!=null){smoke.tick(c);return;}
        if(seat.phase()==LocalSeatLifecycle.Phase.CHECKING&&System.nanoTime()>=deadline){seat.reset();seat.bind(worldToken,guest);probeStatus="local_probe_timeout";diagnosticView=null;resetConnection();}
        if(!local(c)||c.screen!=null){armed=false;suspendMotion();return;}
        boolean toggle=GLFW.glfwGetKey(c.getWindow().handle(),GLFW.GLFW_KEY_F6)==GLFW.GLFW_PRESS;
        boolean layout=GLFW.glfwGetKey(c.getWindow().handle(),GLFW.GLFW_KEY_F7)==GLFW.GLFW_PRESS;
        if(toggle&&!splitPressed&&liveReady(c)){if(splitEnabled)closeSplit();else splitEnabled=true;}
        if(layout&&!layoutPressed&&splitEnabled)splitVertical=!splitVertical;
        splitPressed=toggle;layoutPressed=layout;
        boolean choose=GLFW.glfwGetKey(c.getWindow().handle(),GLFW.GLFW_KEY_F8)==GLFW.GLFW_PRESS;
        if(choose&&!devicePressed&&splitEnabled){suspendMotion();pad.cycle();c.gui.setOverlayMessage(Component.literal("P2 gamepad: "+(pad.device()<0?"none":pad.device()+1)),false);}
        devicePressed=choose;
        if(splitEnabled&&nativeWorld!=null&&liveReady(c)&&GLFW.glfwGetWindowAttrib(c.getWindow().handle(),GLFW.GLFW_FOCUSED)==GLFW.GLFW_TRUE){
            var input=pad.poll();
            if(input!=null){
                var session=connectionProbe.live();var view=session.view();int edges=pad.takeEdges();
                var bar=session.hotbar();GuestActions.Request action=null;
                var openMenu=session.chestPanel();
                if(openMenu!=null){
                    closeStorage();session.suspendLocomotion();
                    if((edges&(64|32))!=0)action=GuestActions.Request.simple(GuestActions.Kind.CHEST_CLOSE);
                    else{int dx=((edges&256)!=0?1:0)-((edges&128)!=0?1:0),dy=((edges&4)!=0?1:0)-((edges&512)!=0?1:0);session.chestNavigate(dx,dy);
                        var activeMenu=session.chestPanel();
                        if(activeMenu!=null){int menuId=activeMenu.snapshot().id,slot=activeMenu.cursor();
                            if((edges&1024)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_PICKUP,menuId,slot);
                            else if((edges&2048)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_HALF,menuId,slot);
                            else if((edges&8)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_QUICK,menuId,slot);
                            else if((edges&16)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_HOTBAR,menuId,slot);
                        }
                        if(action==null&&bar!=null&&(edges&3)!=0)action=GuestActions.Request.select(Math.floorMod(bar.selected()+((edges&1)!=0?-1:1),9));}
                    if(action!=null)session.offerAction(action);
                }else{
                if((edges&32)!=0){if(storageCursor>=0)closeStorage();else if(session.inventory()!=null&&session.personalMenu()!=null){storageCursor=9;session.clearMotion();session.inventoryCursor(storageCursor);}edges=0;}
                if(storageCursor>=0){
                    session.suspendLocomotion();
                    if((edges&64)!=0){closeStorage();edges=0;pad.suspend();}
                    else{
                        int dx=((edges&256)!=0?1:0)-((edges&128)!=0?1:0),dy=((edges&4)!=0?1:0)-((edges&512)!=0?1:0);
                        storageCursor=GuestInventory.navigateMenu(storageCursor,dx,dy);session.inventoryCursor(storageCursor);
                        if((edges&1024)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_PICKUP,0,storageCursor);
                        else if((edges&2048)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_HALF,0,storageCursor);
                        else if((edges&8)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_QUICK,0,storageCursor);
                        else if((edges&16)!=0)action=GuestActions.Request.menu(GuestActions.Kind.MENU_HOTBAR,0,storageCursor);
                        else if(bar!=null&&(edges&3)!=0)action=GuestActions.Request.select(Math.floorMod(bar.selected()+((edges&1)!=0?-1:1),9));
                    }
                }else if((edges&32)==0){
                    var step=nativeWorld.planMove(view,input);if(step!=null)session.offerMotion(step);
                    session.holdCombat(pad.attackHeld());
                    if(bar!=null&&(edges&3)!=0)action=GuestActions.Request.select(Math.floorMod(bar.selected()+((edges&1)!=0?-1:1),9));
                    else if((edges&4)!=0)action=GuestActions.Request.simple(GuestActions.Kind.DROP);
                    else if((edges&16)!=0)action=nativeWorld.useAction(view);
                }
                if(action!=null)session.offerAction(action);
                }
            }
            else suspendPending();
        }else suspendMotion();
        int mask=0;
        try(var stack=MemoryStack.stackPush()){
            var state=GLFWGamepadState.malloc(stack);
            for(int id=0;id<16;id++)if(GLFW.glfwJoystickIsGamepad(id)&&GLFW.glfwGetGamepadState(id,state)&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_START)==GLFW.GLFW_PRESS)mask|=1<<id;
        }
        if(armed&&(mask&~previous)!=0){suspendMotion();open(c);armed=false;}
        else armed=true;
        previous=mask;
    }

    /** CI only, opt-in marker in a fresh isolated game directory. Never runs in ordinary sessions. */
    private final class RuntimeSmoke {
        private int stage;
        private long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(180);
        private long liveSince,firstSequence;
        private int deltaBaseline;
        private net.minecraft.core.BlockPos changed;
        private net.minecraft.world.level.block.state.BlockState expectedChange;
        private java.util.concurrent.CompletableFuture<Boolean> serverChange;
        private boolean finished;
        private int reconnectPhase,reopenCount,layoutFrames;
        private long stableSince;
        private java.util.UUID stabilizationHost;
        private Object stabilizationWorld;
        private GuestLiveSession firstSession;
        private LiveSplitRenderer releasedRenderer;
        private NativeGuestWorld releasedWorld;
        private record MotionSample(net.minecraft.world.phys.Vec3 p1,float yaw1,net.minecraft.world.phys.Vec3 p2,float yaw2,boolean sprint2,boolean sneak2,boolean water2,boolean ladder2,float eye2,float health2,float health1,boolean ground2){}
        private java.util.concurrent.CompletableFuture<MotionSample> motionSample;
        private MotionSample motionStart;
        private long lastSample,moveStart;
        private int moveTicks;
        private java.util.concurrent.CompletableFuture<net.minecraft.core.BlockPos> jumpFixture;
        private MotionSample jumpStart;
        private double jumpPeak,serverJumpPeak;
        private int jumpPhase,modePhase;
        private MotionSample modeStart;
        private long modeLog;
        private double walkSpeed,sprintSpeed,sneakSpeed;
        private java.util.concurrent.CompletableFuture<net.minecraft.core.BlockPos> environmentFixture;
        private MotionSample environmentStart,environmentHost;
        private net.minecraft.core.BlockPos environmentAt;
        private int environmentPhase,fallPhase;
        private java.util.concurrent.CompletableFuture<net.minecraft.core.BlockPos> glassFixture;
        private int glassBaseline;
        private boolean glassRequested;
        private int lightPhase,clockBaseline;
        private int weatherPhase,weatherBaseline,lightningBaseline,snowBaseline,audioBaseline;
        private java.util.concurrent.CompletableFuture<Boolean> snowFixture;
        private void prepareSnowWeather(Minecraft c,int guest){
            var server=c.getSingleplayerServer();snowBaseline=nativeWorld.biomeRevision();audioBaseline=nativeWorld.weatherAudioRevision();snowFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                if(server.isPublished())throw new IllegalStateException("Snow fixture must be private");
                var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==guest).findFirst().orElseThrow();
                var level=p2.level();var center=p2.chunkPosition();
                var snow=level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS);
                var chunks=new java.util.ArrayList<net.minecraft.world.level.chunk.LevelChunk>();
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                    var chunk=level.getChunk(center.x()+dx,center.z()+dz);
                    chunk.fillBiomesFromNoise((x,y,z,sampler)->snow,net.minecraft.world.level.biome.Climate.empty());chunks.add(chunk);
                }
                var packet=net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket.forChunks(chunks);
                p2.connection.send(packet);
                // Test a real guest-only weather packet outside the host's audible range.
                var pos=p2.position();var owner=server.getPlayerList().getPlayers().stream().filter(v->v!=p2).findFirst().orElseThrow();
                var away=pos.subtract(owner.position()).normalize();var source=pos.add(away.scale(8));
                var event=net.minecraft.sounds.SoundEvent.createFixedRangeEvent(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft","entity.lightning_bolt.thunder"),12f);
                p2.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(event),net.minecraft.sounds.SoundSource.WEATHER,source.x,source.y,source.z,1f,1f,1234L));
                snowFixture.complete(true);
            }catch(Exception e){snowFixture.completeExceptionally(e);}});
        }
        private java.util.concurrent.CompletableFuture<Integer> lightningFixture;
        private void spawnWeatherLightning(Minecraft c,int guest){
            var server=c.getSingleplayerServer();lightningBaseline=nativeWorld.entities().lightningRevision();
            lightningFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                if(server.isPublished())throw new IllegalStateException("Lightning fixture must be private");
                var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==guest).findFirst().orElseThrow();
                var bolt=net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(p2.level(),net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                if(bolt==null)throw new IllegalStateException("Lightning fixture creation");
                bolt.setVisualOnly(true);var pos=p2.position().add(0,0,5);bolt.setPos(pos.x,pos.y,pos.z);
                if(!p2.level().addFreshEntity(bolt))throw new IllegalStateException("Lightning fixture admission");
                lightningFixture.complete(bolt.getId());
            }catch(Exception e){lightningFixture.completeExceptionally(e);}});
        }
        private long weatherLog;
        private java.util.concurrent.CompletableFuture<Boolean> weatherFixture;
        private void setWeather(Minecraft c,boolean rain,boolean thunder){
            var server=c.getSingleplayerServer();weatherBaseline=nativeWorld.weatherRevision();weatherFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                if(server.isPublished())throw new IllegalStateException("Weather fixture must be private");
                server.setWeatherParameters(rain?0:6000,rain?6000:0,rain,thunder);
                weatherFixture.complete(true);
            }catch(Exception e){weatherFixture.completeExceptionally(e);}});
        }
        private java.util.concurrent.CompletableFuture<net.minecraft.world.entity.Mob> animalFixture;
        private java.util.concurrent.CompletableFuture<Boolean> animalChange;
        private net.minecraft.world.phys.Vec3 animalStart;
        private int animalPhase;
        private long remoteLog;
        private record ExtraEntities(net.minecraft.world.entity.item.ItemEntity item,net.minecraft.world.entity.Mob zombie){}
        private java.util.concurrent.CompletableFuture<ExtraEntities> extraFixture;
        private java.util.concurrent.CompletableFuture<Boolean> extraChange;
        private int extraPhase;
        private NativeGuestEntities.AnimationSample zombieAnimationStart,itemAnimationStart;
        private NativeGuestEntities.ModelSample itemFrameStart;
        private net.minecraft.world.phys.Vec3 zombieStart;
        private void moveAnimationFixture(Minecraft c,ExtraEntities fixture){
            extraChange=new java.util.concurrent.CompletableFuture<>();c.getSingleplayerServer().execute(()->{try{var mob=fixture.zombie();mob.setPos(mob.getX()+.9,mob.getY(),mob.getZ());extraChange.complete(true);}catch(Exception e){extraChange.completeExceptionally(e);}});
        }
        private long extraLog;
        private void prepareExtraEntities(Minecraft c,int guest){
            var server=c.getSingleplayerServer();extraFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==guest).findFirst().orElseThrow();
                if(server.isPublished())throw new IllegalStateException("Entity fixture must be private");
                var level=p2.level();var at=p2.position();
                var item=new net.minecraft.world.entity.item.ItemEntity(level,at.x+2,at.y+.3,at.z,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND,3),0,0,0);
                item.setNoGravity(true);item.setNeverPickUp();
                var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                if(zombie==null)throw new IllegalStateException("Zombie fixture");
                zombie.setNoAi(true);zombie.setNoGravity(true);zombie.setPos(at.x-2,at.y,at.z);
                if(!level.addFreshEntity(item)||!level.addFreshEntity(zombie))throw new IllegalStateException("Entity fixture admission");
                extraFixture.complete(new ExtraEntities(item,zombie));
            }catch(Exception e){extraFixture.completeExceptionally(e);}});
        }
        private void changeExtraEntities(Minecraft c,ExtraEntities fixture,boolean remove){
            extraChange=new java.util.concurrent.CompletableFuture<>();c.getSingleplayerServer().execute(()->{try{
                if(remove){fixture.item().discard();fixture.zombie().discard();}
                else fixture.item().setItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD,5));
                extraChange.complete(true);
            }catch(Exception e){extraChange.completeExceptionally(e);}});
        }
        private java.util.concurrent.CompletableFuture<MotionSample> remoteHostSample;
        private void sampleRemoteHost(Minecraft c,int guest){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();remoteHostSample=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==guest).findFirst().orElseThrow();
                if(p1==null||p1==p2)throw new IllegalStateException("Remote player fixture");
                remoteHostSample.complete(new MotionSample(p1.position(),p1.getYRot(),p2.position(),p2.getYRot(),p2.isSprinting(),p2.isShiftKeyDown(),p2.isInWater(),p2.onClimbable(),p2.getEyeHeight(),p2.getHealth(),p1.getHealth(),p2.onGround()));
            }catch(Exception e){remoteHostSample.completeExceptionally(e);}});
        }
        private void prepareAnimal(Minecraft c,int entity){
            var server=c.getSingleplayerServer();animalFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();var level=p2.level();
                var cow=net.minecraft.world.entity.EntityType.COW.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);if(cow==null)throw new IllegalStateException("Native animal fixture");
                cow.setNoAi(true);cow.setNoGravity(true);var pos=p2.position().add(0,0,3);cow.setPos(pos.x,pos.y,pos.z);if(!level.addFreshEntity(cow))throw new IllegalStateException("Native animal admission");animalFixture.complete(cow);
            }catch(Exception e){animalFixture.completeExceptionally(e);}});
        }
        private void changeAnimal(Minecraft c,net.minecraft.world.entity.Mob animal,boolean remove){
            animalChange=new java.util.concurrent.CompletableFuture<>();c.getSingleplayerServer().execute(()->{try{if(remove)animal.discard();else animal.setPos(animal.getX()+1,animal.getY(),animal.getZ());animalChange.complete(true);}catch(Exception e){animalChange.completeExceptionally(e);}});
        }
        private java.util.concurrent.CompletableFuture<Boolean> clockFixture;
        private LiveSplitRenderer.LightingSample dayLighting;
        private void setLightingClock(Minecraft c,long ticks){
            var server=c.getSingleplayerServer();clockBaseline=nativeWorld.clockRevision();clockFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var clock=server.overworld().dimensionType().defaultClock().orElseThrow();server.clockManager().setTotalTicks(clock,ticks);clockFixture.complete(true);}catch(Exception e){clockFixture.completeExceptionally(e);}});
        }
        private int luminance(int rgb){return (rgb>>16&255)+(rgb>>8&255)+(rgb&255);}
        private void prepareGlass(Minecraft c,int entity){
            var server=c.getSingleplayerServer();glassBaseline=nativeWorld.revision();glassFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                var at=p2.blockPosition();var level=p2.level();
                for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(Math.abs(x)==1||Math.abs(z)==1)for(int h=1;h<=2;h++)level.setBlockAndUpdate(at.offset(x,h,z),net.minecraft.world.level.block.Blocks.RED_STAINED_GLASS.defaultBlockState());
                glassFixture.complete(at);
            }catch(Exception e){glassFixture.completeExceptionally(e);}});
        }
        private java.util.concurrent.CompletableFuture<net.minecraft.core.BlockPos> fallFixture;
        private java.util.concurrent.CompletableFuture<Boolean> platformRemoved;
        private MotionSample fallStart;
        private double standEye,crouchEye;
        private long fallLog;
        private void prepareFall(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();fallFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Fall fixture");
                var level=p2.level();var at=p2.blockPosition().offset(p2.getX()>=p1.getX()?8:-8,0,0);
                for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
                    level.setBlockAndUpdate(at.offset(x,-1,z),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    for(int h=0;h<=9;h++)level.setBlockAndUpdate(at.offset(x,h,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(at.offset(x,5,z),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                }
                // CI setup only: teleport to a supported platform, never simulate the fall server-side.
                p2.connection.teleport(at.getX()+.5,at.getY()+6,at.getZ()+.5,p2.getYRot(),0);
                fallFixture.complete(at);
            }catch(Exception e){fallFixture.completeExceptionally(e);}});
        }
        private void removePlatform(Minecraft c,net.minecraft.core.BlockPos at){
            var server=c.getSingleplayerServer();var key=c.level.dimension();platformRemoved=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var level=server.getLevel(key);for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)level.setBlockAndUpdate(at.offset(x,5,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());platformRemoved.complete(true);}catch(Exception e){platformRemoved.completeExceptionally(e);}});
        }
        private double environmentPeak;
        private long environmentLog;
        private void prepareEnvironment(Minecraft c,int entity,boolean ladder){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();environmentFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Environment fixture");
                var level=p2.level();
                // Disposable CI world only: confine water in a stone basin away from P1.
                // Only P2 is repositioned for setup; measured ascent stays packet-driven.
                if(!ladder){
                    int sign=p2.getX()>=p1.getX()?1:-1;
                    int y=jumpFixture.join().getY()+1;
                    environmentAt=new net.minecraft.core.BlockPos(p1.getBlockX()+sign*12,y,p1.getBlockZ());
                }
                var at=java.util.Objects.requireNonNull(environmentAt);
                if(Math.hypot(at.getX()+.5-p1.getX(),at.getZ()+.5-p1.getZ())<9)throw new IllegalStateException("Environment fixture too close to P1");
                for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
                    level.setBlockAndUpdate(at.offset(x,-1,z),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    for(int h=0;h<5;h++){
                        boolean wall=Math.abs(x)==2||Math.abs(z)==2;
                        level.setBlockAndUpdate(at.offset(x,h,z),(wall?net.minecraft.world.level.block.Blocks.STONE:net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
                    }
                }
                if(!ladder){
                    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)for(int h=0;h<4;h++)
                        level.setBlockAndUpdate(at.offset(x,h,z),net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
                }else{
                    for(int h=0;h<4;h++){
                        var b=at.above(h);
                        level.setBlockAndUpdate(b.south(),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                        level.setBlockAndUpdate(b,net.minecraft.world.level.block.Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING,net.minecraft.core.Direction.NORTH));
                    }
                }
                p2.connection.teleport(at.getX()+.5,at.getY(),at.getZ()+.5,p2.getYRot(),p2.getXRot());
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Isolated environment fixture: ladder={}, center={}, P1={}, P2={}",ladder,at,p1.position(),p2.position());
                environmentFixture.complete(at);
            }catch(Exception e){environmentFixture.completeExceptionally(e);}});
        }
        private long jumpLog;
        private void prepareJump(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();jumpFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Jump fixture");
                var floor=p2.blockPosition().below();var level=p2.level();
                for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
                    level.setBlockAndUpdate(floor.offset(x,0,z),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    for(int y=1;y<=4;y++)level.setBlockAndUpdate(floor.offset(x,y,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
                jumpFixture.complete(floor);
            }catch(Exception e){jumpFixture.completeExceptionally(e);}});
        }
        private java.util.concurrent.CompletableFuture<Integer> inventoryFixture;
        private record InventorySample(int selected,int count){}
        private java.util.concurrent.CompletableFuture<InventorySample> inventoryVerified;
        private int lastServerCount=-1,lastServerSlot=-1;
        private int hostSlot,hostCount,inventoryStage;
        private long inventoryCheck;
        private java.util.concurrent.CompletableFuture<Boolean> actionSent;
        private long inventoryLog;
        private boolean fixtureLogged;
        private java.util.concurrent.CompletableFuture<net.minecraft.core.BlockPos> miningFixture;
        private java.util.concurrent.CompletableFuture<Boolean> miningObserved;
        private net.minecraft.core.BlockPos miningPos;
        private java.util.concurrent.CompletableFuture<net.minecraft.world.entity.Mob> combatFixture;
        private java.util.concurrent.CompletableFuture<Boolean> combatObserved;
        private net.minecraft.world.entity.Mob testMob;
        private float testMobHealth;
        private long combatCheck,combatLog;
        private int combatEntity;
        private java.util.concurrent.CompletableFuture<Integer> storageFixture;
        private java.util.concurrent.CompletableFuture<StorageSample> storageObserved;
        private int storagePhase,hostStorage;
        private java.util.concurrent.CompletableFuture<net.minecraft.world.phys.BlockHitResult> chestFixture;
        private java.util.concurrent.CompletableFuture<Boolean> chestAction,chestServer;
        private int chestPhase,menuGoldBaseline;
        private int menuItemCount(GuestChest.Snapshot snapshot,net.minecraft.world.item.Item item,int from,int to){int n=0;for(int i=from;i<to;i++){var stack=snapshot.item(i);if(stack.is(item))n+=stack.getCount();}return n;}
        private long chestCheck;
        private net.minecraft.core.BlockPos chestPos;
        private java.util.concurrent.CompletableFuture<net.minecraft.world.phys.BlockHitResult> craftFixture;
        private java.util.concurrent.CompletableFuture<Boolean> craftAction,craftServer;
        private int craftPhase,plankBaseline;
        private java.util.concurrent.CompletableFuture<net.minecraft.world.phys.BlockHitResult> furnaceFixture;
        private java.util.concurrent.CompletableFuture<Boolean> furnaceAction,furnaceServer;
        private int furnacePhase,ironBaseline;
        private int personalPhase,personalPlanks;
        private java.util.concurrent.CompletableFuture<Boolean> personalFixture,personalAction,personalServer;
        private long personalCheck,personalLog;
        private void preparePersonal(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();personalFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Personal inventory fixture");
                if(p2.containerMenu!=p2.inventoryMenu){personalFixture.complete(false);return;}
                p2.getInventory().setItem(3,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG,1));
                p2.getInventory().setItem(4,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET,1));
                personalPlanks=inventoryCount(p2.getInventory(),net.minecraft.world.item.Items.OAK_PLANKS);p2.inventoryMenu.broadcastFullState();personalFixture.complete(true);
            }catch(Exception e){personalFixture.completeExceptionally(e);}});
        }
        private long furnaceCheck;
        private void prepareFurnace(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();furnaceFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Furnace fixture unavailable");
                if(p2.containerMenu!=p2.inventoryMenu){furnaceFixture.complete(null);return;}
                var pos=chestPos;p2.level().setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState());
                p2.getInventory().setItem(3,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAW_IRON,1));
                p2.getInventory().setItem(4,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL,1));p2.inventoryMenu.broadcastChanges();
                ironBaseline=inventoryCount(p2.getInventory(),net.minecraft.world.item.Items.IRON_INGOT);
                furnaceFixture.complete(new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0,.49,0),net.minecraft.core.Direction.UP,pos,false));
            }catch(Exception e){furnaceFixture.completeExceptionally(e);}});
        }
        private long craftCheck;
        private int inventoryCount(net.minecraft.world.entity.player.Inventory inv,net.minecraft.world.item.Item item){int count=0;for(int i=0;i<36;i++){var stack=inv.getItem(i);if(stack.is(item))count+=stack.getCount();}return count;}
        private void prepareCraft(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();craftFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Craft fixture unavailable");
                if(p2.containerMenu!=p2.inventoryMenu){craftFixture.complete(null);return;}
                var pos=chestPos;var level=p2.level();level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState());
                p2.getInventory().setItem(3,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG,1));p2.inventoryMenu.broadcastChanges();
                plankBaseline=inventoryCount(p2.getInventory(),net.minecraft.world.item.Items.OAK_PLANKS);
                craftFixture.complete(new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0,.49,0),net.minecraft.core.Direction.UP,pos,false));
            }catch(Exception e){craftFixture.completeExceptionally(e);}});
        }
        private java.util.concurrent.CompletableFuture<Boolean> storageSent;
        private long storageCheck,storageLog;
        private boolean storageServerOK;
        private record StorageSample(net.minecraft.world.item.ItemStack storage,net.minecraft.world.item.ItemStack hotbar){}
        private StorageSample lastStorageSample;
        private void prepareInventory(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();inventoryFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Inventory fixture unavailable");
                hostSlot=p1.getInventory().getSelectedSlot();hostCount=p1.getInventory().getItem(3).getCount();
                p2.getInventory().setItem(3,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,3));p2.inventoryMenu.broadcastChanges();inventoryFixture.complete(3);
            }catch(Exception e){inventoryFixture.completeExceptionally(e);}});
        }
        private void verifyInventory(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();var answer=new java.util.concurrent.CompletableFuture<InventorySample>();inventoryVerified=answer;inventoryCheck=System.nanoTime();
            server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1.getInventory().getSelectedSlot()!=hostSlot||p1.getInventory().getItem(3).getCount()!=hostCount)throw new IllegalStateException("P1 inventory changed");
                answer.complete(new InventorySample(p2.getInventory().getSelectedSlot(),p2.getInventory().getItem(3).getCount()));
            }catch(Exception e){answer.completeExceptionally(e);}});
        }
        private void prepareMining(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();miningFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(server.isPublished()||p2.getUUID().equals(owner))throw new IllegalStateException("Invalid mining fixture");
                var eye=p2.getEyePosition();var direction=p2.getViewVector(1f);var level=p2.level();
                var pos=net.minecraft.core.BlockPos.containing(eye.add(direction.scale(2.5)));
                for(double t=.6;t<2.5;t+=.2){var clear=net.minecraft.core.BlockPos.containing(eye.add(direction.scale(t)));if(!clear.equals(pos)&&!clear.equals(p2.blockPosition()))level.setBlockAndUpdate(clear,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
                level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
                miningFixture.complete(pos);
            }catch(Exception e){miningFixture.completeExceptionally(e);}});
        }
        private void prepareCombat(Minecraft c,int entity){
            var server=c.getSingleplayerServer();combatFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(server.isPublished()||p2.getUUID().equals(c.player.getUUID()))throw new IllegalStateException("Invalid combat fixture");
                var eye=p2.getEyePosition();var dir=p2.getViewVector(1f);var level=p2.level();var at=eye.add(dir.scale(1.8));
                var mob=net.minecraft.world.entity.EntityType.COW.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                if(mob==null)throw new IllegalStateException("Cow fixture failed");
                mob.setNoAi(true);mob.setNoGravity(true);mob.setPos(at.x,at.y-.7,at.z);
                // Disposable CI world only. Make the aim corridor and target volume
                // reproducible independently of random terrain; never clear support
                // blocks below the guest or mutate damage/attack state.
                int floor=p2.blockPosition().getY();
                for(double t=.25;t<=2.2;t+=.1){
                    var pos=net.minecraft.core.BlockPos.containing(eye.add(dir.scale(t)));
                    if(pos.getY()>=floor)level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
                var box=mob.getBoundingBox();
                for(int x=(int)Math.floor(box.minX);x<=(int)Math.floor(box.maxX);x++)
                    for(int y=Math.max(floor,(int)Math.floor(box.minY));y<=(int)Math.floor(box.maxY);y++)
                        for(int z=(int)Math.floor(box.minZ);z<=(int)Math.floor(box.maxZ);z++)
                            level.setBlockAndUpdate(new net.minecraft.core.BlockPos(x,y,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                testMobHealth=mob.getHealth();combatEntity=entity;
                if(!level.addFreshEntity(mob))throw new IllegalStateException("Cow admission failed");
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Combat fixture spawned id={}, eye={}, cow={}, target={}, sight={}",mob.getId(),eye,mob.position(),GuestCombat.sample(p2,server.getTickCount()),p2.hasLineOfSight(mob));
                combatFixture.complete(mob);
            }catch(Exception e){combatFixture.completeExceptionally(e);}});
        }
        private void prepareChest(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();chestFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Chest fixture unavailable");
                var level=p2.level();var eye=p2.getEyePosition();var pos=net.minecraft.core.BlockPos.containing(eye.add(p2.getViewVector(1f).scale(2.5)));
                chestPos=pos;
                level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
                if(!(level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest))throw new IllegalStateException("Chest fixture missing");
                level.setBlockAndUpdate(pos.above(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                chest.setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD,6));chest.setChanged();
                chestFixture.complete(new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0,.49,0),net.minecraft.core.Direction.UP,pos,false));
            }catch(Exception e){chestFixture.completeExceptionally(e);}});
        }
        private void prepareStorage(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var owner=c.player.getUUID();storageFixture=new java.util.concurrent.CompletableFuture<>();
            server.execute(()->{try{
                var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished())throw new IllegalStateException("Storage fixture unavailable");
                hostStorage=p1.getInventory().getItem(9).getCount();
                // Use items not produced by the preceding dirt mining/cobblestone drop/cow attack.
                // Natural item pickups remain enabled; unrelated pickups must not contaminate these stacks.
                p2.getInventory().setItem(9,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_INGOT,4));
                p2.getInventory().setItem(3,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND,2));
                p2.inventoryMenu.broadcastChanges();storageFixture.complete(4);
            }catch(Exception e){storageFixture.completeExceptionally(e);}});
        }
        private void sampleMotion(Minecraft c,int entity){
            var server=c.getSingleplayerServer();var hostId=c.player.getUUID();
            var result=new java.util.concurrent.CompletableFuture<MotionSample>();motionSample=result;
            server.execute(()->{try{
                var p1=server.getPlayerList().getPlayer(hostId);
                var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                if(p1==null||p1==p2||server.isPublished()||!p2.connection.getConnection().isMemoryConnection())throw new IllegalStateException("Invalid motion sample");
                result.complete(new MotionSample(p1.position(),p1.getYRot(),p2.position(),p2.getYRot(),p2.isSprinting(),p2.isShiftKeyDown(),p2.isInWater(),p2.onClimbable(),p2.getEyeHeight(),p2.getHealth(),p1.getHealth(),p2.onGround()));
            }catch(Exception e){result.completeExceptionally(e);}});
            lastSample=System.nanoTime();
        }
        private double horizontal(net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
        private void next(int value,int seconds){stage=value;deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(seconds);}
        private void fail(Minecraft c,String detail){
            if(finished)return;finished=true;
            if(connectionProbe!=null)connectionProbe.cancel();
            org.slf4j.LoggerFactory.getLogger("Minecraft Together").error("MCT_RUNTIME_SMOKE_FAIL stage={} detail={}",stage,detail);
            c.stop();
        }
        void tick(Minecraft c){
            if(finished)return;
            try{
                if(nativeError!=null){fail(c,nativeError);return;}
                if(System.nanoTime()>=deadline){fail(c,"timeout; "+probeStatus+" / "+connectionStatus);return;}
                switch(stage){
                    case 0 -> {
                        if(!(c.screen instanceof net.minecraft.client.gui.screens.TitleScreen))return;
                        if(local(c))throw new IllegalStateException("Existing world");
                        var saves=c.gameDirectory.toPath().resolve("saves");
                        if(java.nio.file.Files.isDirectory(saves)){
                            try(var entries=java.nio.file.Files.list(saves)){if(entries.findAny().isPresent())throw new IllegalStateException("Non-empty saves directory");}
                        }
                        net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(c,()->{});
                        next(1,90);
                    }
                    case 1 -> {
                        if(!(c.screen instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen create))return;
                        create.getUiState().setName("MCT disposable runtime smoke");
                        create.getUiState().setSeed("12345");
                        var method=create.getClass().getDeclaredMethod("onCreate");
                        method.setAccessible(true);method.invoke(create);
                        next(2,150);
                    }
                    case 2 -> {
                        if(!local(c)||c.screen!=null)return;
                        if(c.getSingleplayerServer().isPublished())throw new IllegalStateException("LAN");
                        guest=LocalGuestProfile.select("MCTSmokeGuest",c.player.getName().getString(),null);
                        seat.reset();bindWorld(c);
                        probe(c);next(3,20);
                    }
                    case 3 -> {
                        if("local_probe_checking".equals(probeStatus))return;
                        if(diagnosticView==null){fail(c,probeStatus);return;}
                        probeConnection(c);next(4,75);
                    }
                    case 4 -> {
                        if(connectionProbe==null){fail(c,connectionStatus);return;}
                        if(!liveReady(c))return;
                        var session=connectionProbe.live();
                        var view=session.view();
                        if(view==null)return;
                        NativeRenderProbe.run(c,view);
                        NativeClientLevelProbe.run(c,session.nativeSeed(),guest);
                        firstSequence=view.sequence();liveSince=System.nanoTime();next(5,45);
                    }
                    case 5 -> {
                        if(!liveReady(c)){fail(c,connectionStatus);return;}
                        var view=connectionProbe.live().view();
                        if(view==null||nativeWorld==null||nativeWorld.loadedCount()<4||nativeWorld.lightUpdates()<4)return;
                        if(changed==null){
                            int vertices=nativeWorld.compileTerrain();
                            if(vertices<=0||nativeWorld.gpuPixels()<64){fail(c,"No native GPU terrain pixels");return;}
                            changed=nativeWorld.testSample();
                            if(changed==null){fail(c,"No native sample");return;}
                            expectedChange=nativeWorld.blockAt(changed).is(net.minecraft.world.level.block.Blocks.STONE)?net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState():net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
                            deltaBaseline=nativeWorld.blockUpdates();
                            var server=c.getSingleplayerServer();var key=c.level.dimension();
                            serverChange=new java.util.concurrent.CompletableFuture<>();
                            server.execute(()->{try{serverChange.complete(server.getLevel(key).setBlockAndUpdate(changed,expectedChange));}catch(Exception e){serverChange.completeExceptionally(e);}});
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native terrain mesh: {} vertices, {} imported chunks, {} light updates",vertices,nativeWorld.imports(),nativeWorld.lightUpdates());
                        }
                        if(serverChange.isDone()&&!serverChange.join()){fail(c,"Server block change rejected");return;}
                        if(changed!=null){splitEnabled=true;if(split!=null&&split.verifiedVertical())splitVertical=false;}
                        if(serverChange.isDone()&&nativeWorld.blockUpdates()>deltaBaseline&&nativeWorld.blockAt(changed).equals(expectedChange)&&System.nanoTime()-liveSince>=java.util.concurrent.TimeUnit.SECONDS.toNanos(12)&&view.sequence()>=firstSequence+3&&split!=null&&split.verifiedBoth()){
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Real server block delta reached persistent native guest world");
                            sampleMotion(c,view.state().entityId());next(7,25);
                        }
                    }
                    case 7 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var view=session.view();if(view==null)return;
                        if(motionStart==null){if(motionSample==null||!motionSample.isDone())return;motionStart=motionSample.join();motionSample=null;moveStart=System.nanoTime();}
                        if(motionSample!=null&&motionSample.isDone()){
                            var actual=motionSample.join();motionSample=null;
                            if(horizontal(actual.p1(),motionStart.p1())>.10||Math.abs(GuestMovement.wrap(actual.yaw1()-motionStart.yaw1()))>1)throw new IllegalStateException("P1 motion changed during P2 input");
                            if(horizontal(actual.p2(),motionStart.p2())>=.5&&Math.abs(GuestMovement.wrap(actual.yaw2()-motionStart.yaw2()))>=4&&horizontal(actual.p2(),view.state().pose().position())<.35){
                                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] P2 vanilla movement verified on server: displacement={}, yaw delta={}, P1 unchanged",horizontal(actual.p2(),motionStart.p2()),GuestMovement.wrap(actual.yaw2()-motionStart.yaw2()));
                                session.clearMotion();prepareInventory(c,view.state().entityId());next(8,45);return;
                            }
                        }
                        // Synthetic axis input uses exactly the ordinary collision planner and packet path.
                        // Choose a clear direction away from the initial point rather than moving the server entity directly.
                        var pos=view.state().pose().position();
                        boolean enough=horizontal(pos,motionStart.p2())>=.9&&Math.abs(GuestMovement.wrap(view.state().pose().yRot()-motionStart.yaw2()))>=6;
                        if(!enough){
                            float look=Math.abs(GuestMovement.wrap(view.state().pose().yRot()-motionStart.yaw2()))<12?.7f:0;
                            GuestMovement.Step best=null;double score=-1;
                            for(float[] axis:new float[][]{{0,1},{1,0},{-1,0},{0,-1}}){
                                var step=nativeWorld.planMove(view,new GuestMovement.Input(axis[0],axis[1],look,0,false));
                                if(step!=null){double s=horizontal(step.next().position(),motionStart.p2());if(s>score){score=s;best=step;}}
                            }
                            if(best!=null&&session.offerMotion(best))moveTicks++;
                        }
                        if(motionSample==null&&moveTicks>0&&System.nanoTime()-lastSample>250_000_000L)sampleMotion(c,view.state().entityId());
                    }
                    case 8 -> {
                        if(!liveReady(c)){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var view=session.view();var bar=session.hotbar();
                        if(view==null||bar==null||!inventoryFixture.isDone())return;
                        inventoryFixture.join();
                        var logger=org.slf4j.LoggerFactory.getLogger("Minecraft Together");
                        if(!fixtureLogged){fixtureLogged=true;logger.info("[MCT-SC] Inventory fixture ready; awaiting guest packet count");}
                        if(System.nanoTime()-inventoryLog>=2_000_000_000L){
                            inventoryLog=System.nanoTime();
                            logger.info("[MCT-SC] Inventory smoke phase={}, guestSelected={}, guestCount={}, serverSelected={}, serverCount={}, actionPending={}",inventoryStage,bar.selected(),bar.count(3),lastServerSlot,lastServerCount,actionSent!=null&&!actionSent.isDone());
                        }
                        if(inventoryStage==0&&bar.count(3)==3){
                            if(actionSent==null)actionSent=session.offerTrackedAction(GuestActions.Request.select(3));
                            if(actionSent!=null&&actionSent.isDone()){
                                boolean sent=actionSent.join();actionSent=null;if(sent){inventoryStage=1;logger.info("[MCT-SC] Guest select packet dispatched");}
                            }
                        }
                        if(inventoryStage==1&&bar.selected()==3){
                            if(inventoryVerified==null&&System.nanoTime()-inventoryCheck>250_000_000L)verifyInventory(c,view.state().entityId());
                            if(inventoryVerified!=null&&inventoryVerified.isDone()){
                                var sample=inventoryVerified.join();inventoryVerified=null;lastServerCount=sample.count();lastServerSlot=sample.selected();
                                if(sample.selected()==3&&sample.count()==3){inventoryStage=2;logger.info("[MCT-SC] Server confirmed guest selection; P1 unchanged");}
                            }
                        }
                        if(inventoryStage==2){
                            if(actionSent==null)actionSent=session.offerTrackedAction(GuestActions.Request.simple(GuestActions.Kind.DROP));
                            if(actionSent!=null&&actionSent.isDone()){
                                boolean sent=actionSent.join();actionSent=null;if(sent){inventoryStage=3;logger.info("[MCT-SC] Guest drop packet dispatched");}
                            }
                        }
                        if(inventoryStage==3){
                            // Sample the actual server even when the guest HUD is stale.
                            if(inventoryVerified==null&&System.nanoTime()-inventoryCheck>250_000_000L)verifyInventory(c,view.state().entityId());
                            if(inventoryVerified!=null&&inventoryVerified.isDone()){
                                var sample=inventoryVerified.join();inventoryVerified=null;
                                if(sample.count()!=lastServerCount||sample.selected()!=lastServerSlot)logger.info("[MCT-SC] Server inventory after drop: selected={}, count={}",sample.selected(),sample.count());
                                lastServerCount=sample.count();lastServerSlot=sample.selected();
                                if(sample.selected()!=3||sample.count()<2||sample.count()>3)throw new IllegalStateException("Unexpected server inventory after single drop");
                                if(sample.count()==2&&bar.selected()==3&&bar.count(3)==2){
                                    logger.info("[MCT-SC] P2 hotbar slot 3 selected and vanilla drop verified: 3 -> 2, guest inventory synchronized, P1 unchanged");
                                    prepareMining(c,view.state().entityId());next(9,45);
                                }
                            }
                        }
                    }
                    case 9 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var view=session.view();
                        if(view==null||!miningFixture.isDone())return;
                        miningPos=miningFixture.join();
                        session.holdCombat(true);
                        if(miningObserved==null&&System.nanoTime()-combatCheck>250_000_000L){
                            combatCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<Boolean>();miningObserved=answer;
                            var server=c.getSingleplayerServer();var key=c.level.dimension();
                            server.execute(()->{try{answer.complete(server.getLevel(key).getBlockState(miningPos).isAir());}catch(Exception e){answer.completeExceptionally(e);}});
                        }
                        if(miningObserved!=null&&miningObserved.isDone()){
                            boolean broken=miningObserved.join();miningObserved=null;
                            if(broken){
                                session.holdCombat(false);
                                if(nativeWorld.blockAt(miningPos).isAir()){
                                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] P2 vanilla mining verified: actual server block removed and guest block synchronized");
                                    prepareCombat(c,view.state().entityId());next(10,30);
                                }
                            }
                        }
                    }
                    case 10 -> {
                        if(!liveReady(c)){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();
                        if(!combatFixture.isDone())return;
                        testMob=combatFixture.join();session.holdCombat(true);
                        if(combatObserved==null&&System.nanoTime()-combatCheck>250_000_000L){
                            combatCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<Boolean>();combatObserved=answer;
                            var server=c.getSingleplayerServer();boolean report=System.nanoTime()-combatLog>=2_000_000_000L;if(report)combatLog=System.nanoTime();
                            server.execute(()->{try{
                                var guest=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==combatEntity).findFirst().orElseThrow();
                                if(report)org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Combat smoke target={}, cowId={}, health={}/{}, eye={}, cow={}, sight={}, removed={}",GuestCombat.sample(guest,server.getTickCount()),testMob.getId(),testMob.getHealth(),testMobHealth,guest.getEyePosition(),testMob.position(),guest.hasLineOfSight(testMob),testMob.isRemoved());
                                answer.complete(testMob.getHealth()<testMobHealth);
                            }catch(Exception e){answer.completeExceptionally(e);}});
                        }
                        if(combatObserved!=null&&combatObserved.isDone()){
                            boolean hurt=combatObserved.join();combatObserved=null;
                            if(hurt){
                                session.holdCombat(false);
                                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] P2 vanilla mob attack verified: server cow health decreased");
                                prepareStorage(c,session.view().state().entityId());next(11,40);
                            }
                        }
                    }
                    case 11 -> {
                        if(!liveReady(c)){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var inv=session.inventory();var bar=session.hotbar();
                        if(!storageFixture.isDone()||inv==null||bar==null)return;
                        storageFixture.join();session.inventoryCursor(9);
                        if(System.nanoTime()-storageLog>=2_000_000_000L){
                            storageLog=System.nanoTime();
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Storage smoke phase={}, selected={}, storage9={}, hotbar3={}, serverSwap={}, pending={}",storagePhase,bar.selected(),inv.count(9),bar.count(3),storageServerOK,storageSent!=null&&!storageSent.isDone());
                        }
                        if(storagePhase==0){
                            // The fixture counts gate admission only, never consumption of
                            // the dispatch receipt: server updates can arrive before the
                            // render thread sees that the future has completed.
                            if(storageSent==null&&inv.count(9)==4&&bar.count(3)==2&&bar.selected()==3&&nativeWorld!=null&&nativeWorld.vanillaInventory().matches(9,3,net.minecraft.world.item.Items.GOLD_INGOT,4,net.minecraft.world.item.Items.DIAMOND,2)){
                                storageSent=session.offerTrackedAction(GuestActions.Request.swapStorage(9));
                                if(storageSent!=null)org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Guest storage swap queued exactly once");
                            }
                            if(storageSent!=null&&storageSent.isDone()){
                                boolean sent=storageSent.join();storageSent=null;
                                if(sent){
                                    storagePhase=1;
                                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Guest storage swap dispatched; verifying server independently");
                                }else if(inv.count(9)!=4||bar.count(3)!=2){
                                    throw new IllegalStateException("Storage changed despite rejected dispatch");
                                }
                            }
                        }
                        if(storagePhase==1){
                            if(storageObserved==null&&System.nanoTime()-storageCheck>250_000_000L){
                                storageCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<StorageSample>();storageObserved=answer;
                                var server=c.getSingleplayerServer();var owner=c.player.getUUID();int entity=session.view().state().entityId();
                                server.execute(()->{try{
                                    var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                                    if(p1==null||p1.getInventory().getItem(9).getCount()!=hostStorage||p1.getInventory().getSelectedSlot()!=hostSlot||p1.getInventory().getItem(3).getCount()!=hostCount)throw new IllegalStateException("P1 inventory changed during swap");
                                    var a=p2.getInventory().getItem(9);var b=p2.getInventory().getItem(3);
                                    answer.complete(new StorageSample(a.copy(),b.copy()));
                                }catch(Exception e){answer.completeExceptionally(e);}});
                            }
                            if(storageObserved!=null&&storageObserved.isDone()){
                                var sample=storageObserved.join();storageObserved=null;
                                var a=sample.storage();var b=sample.hotbar();
                                if(lastStorageSample==null||!net.minecraft.world.item.ItemStack.matches(a,lastStorageSample.storage())||!net.minecraft.world.item.ItemStack.matches(b,lastStorageSample.hotbar())){
                                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Actual server storage9={}, hotbar3={}",a,b);
                                    lastStorageSample=sample;
                                }
                                boolean ok=a.is(net.minecraft.world.item.Items.DIAMOND)&&a.getCount()==2&&b.is(net.minecraft.world.item.Items.GOLD_INGOT)&&b.getCount()==4;
                                if(ok&&!storageServerOK)org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Server confirmed storage/hotbar item identities and counts; P1 unchanged");
                                storageServerOK=ok;
                                if(ok&&inv.count(9)==2&&bar.count(3)==4&&session.inventoryPanel()!=null&&nativeWorld!=null&&nativeWorld.vanillaInventory().matches(9,3,net.minecraft.world.item.Items.DIAMOND,2,net.minecraft.world.item.Items.GOLD_INGOT,4)){
                                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Real server swap and native P2 menu contents confirmed; starting vanilla GUI extraction");
                                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] P2 real storage/hotbar swap verified: server item types and guest counts synchronized, P1 unchanged");
                                    next(12,20);
                                }
                            }
                        }
                    }
                    case 12 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();
                        nativeWorld.vanillaInventory().verifyNativeScreen();
                        if(split==null)throw new IllegalStateException("Split unavailable for native inventory");
                        split.requestInventoryReadback();next(13,30);
                    }
                    case 13 -> {
                        if(!liveReady(c)||split==null){fail(c,connectionStatus);return;}
                        if(!split.inventoryVerified())return;
                        connectionProbe.live().inventoryCursor(-1);prepareChest(c,connectionProbe.live().view().state().entityId());next(14,40);
                    }
                    case 14 -> {
                        if(!liveReady(c)||split==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();if(!chestFixture.isDone())return;var hit=chestFixture.join();var panel=session.chestPanel();
                        if(chestPhase==0){
                            if(chestAction==null)chestAction=session.offerTrackedAction(GuestActions.Request.use(hit));
                            if(chestAction!=null&&chestAction.isDone()){if(!chestAction.join())throw new IllegalStateException("Chest open dispatch rejected");chestAction=null;chestPhase=1;}
                        }else if(chestPhase==1&&panel!=null&&panel.snapshot().item(0).is(net.minecraft.world.item.Items.EMERALD)&&panel.snapshot().item(0).getCount()==6){
                            split.requestChestReadback();chestPhase=2;
                        }else if(chestPhase==2&&split.chestVerified()){
                            if(chestAction==null)chestAction=session.offerTrackedAction(GuestActions.Request.chestSwap(0));
                            if(chestAction!=null&&chestAction.isDone()){if(!chestAction.join())throw new IllegalStateException("Chest swap rejected");chestAction=null;chestPhase=3;}
                        }else if(chestPhase==3&&panel!=null&&panel.snapshot().item(0).is(net.minecraft.world.item.Items.GOLD_INGOT)&&panel.snapshot().item(0).getCount()==4&&session.hotbar().count(3)==6&&nativeWorld.vanillaInventory().chestMatches(0,net.minecraft.world.item.Items.GOLD_INGOT,4)){
                            if(chestServer==null&&System.nanoTime()-chestCheck>250_000_000L){
                                chestCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<Boolean>();chestServer=answer;var server=c.getSingleplayerServer();var owner=c.player.getUUID();int entity=session.view().state().entityId();
                                server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                                    var a=p2.containerMenu.getSlot(0).getItem();var b=p2.getInventory().getItem(3);
                                    if(p1==null||p1.containerMenu!=p1.inventoryMenu||p1.getInventory().getItem(3).getCount()!=hostCount)throw new IllegalStateException("P1 container changed");
                                    answer.complete(p2.containerMenu instanceof net.minecraft.world.inventory.ChestMenu&&a.is(net.minecraft.world.item.Items.GOLD_INGOT)&&a.getCount()==4&&b.is(net.minecraft.world.item.Items.EMERALD)&&b.getCount()==6);
                                }catch(Exception e){answer.completeExceptionally(e);}});
                            }
                            if(chestServer!=null&&chestServer.isDone()){boolean ok=chestServer.join();chestServer=null;if(ok){org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Real vanilla chest swap verified on server, native menu and P1 unchanged");menuGoldBaseline=menuItemCount(panel.snapshot(),net.minecraft.world.item.Items.GOLD_INGOT,27,63);chestPhase=6;}}
                        }else if(chestPhase>=6&&chestPhase<=13){
                            if(panel==null)return;
                            var snap=panel.snapshot();var gold=net.minecraft.world.item.Items.GOLD_INGOT;
                            if(chestAction!=null){
                                if(!chestAction.isDone())return;
                                if(!chestAction.join())throw new IllegalStateException("Advanced menu action rejected phase="+chestPhase);
                                chestAction=null;chestPhase++;
                            }
                            switch(chestPhase){
                                case 6 -> {if(snap.item(1).isEmpty()&&snap.item(2).isEmpty()&&snap.carried().isEmpty())chestAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_HALF,snap.id,0));}
                                case 7 -> {if(snap.item(0).is(gold)&&snap.item(0).getCount()==2&&snap.carried().is(gold)&&snap.carried().getCount()==2&&nativeWorld.vanillaInventory().chestCarriedMatches(gold,2)){chestAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_HALF,snap.id,1));}}
                                case 8 -> {if(snap.item(1).is(gold)&&snap.item(1).getCount()==1&&snap.carried().is(gold)&&snap.carried().getCount()==1)chestAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_PICKUP,snap.id,2));}
                                case 9 -> {if(snap.item(2).is(gold)&&snap.item(2).getCount()==1&&snap.carried().isEmpty())chestAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_QUICK,snap.id,2));}
                                case 10 -> {
                                    if(!snap.item(2).isEmpty()||!snap.carried().isEmpty()||menuItemCount(snap,gold,27,63)!=menuGoldBaseline+1||!nativeWorld.vanillaInventory().chestCarriedEmpty())return;
                                    if(chestServer==null&&System.nanoTime()-chestCheck>250_000_000L){
                                        chestCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<Boolean>();chestServer=answer;var server=c.getSingleplayerServer();var owner=c.player.getUUID();int entity=session.view().state().entityId();
                                        server.execute(()->{try{
                                            var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();var menu=p2.containerMenu;
                                            if(p1==null||p1.containerMenu!=p1.inventoryMenu||p1.getInventory().getItem(3).getCount()!=hostCount||p1.getInventory().getItem(9).getCount()!=hostStorage)throw new IllegalStateException("P1 changed during advanced menu");
                                            var a=menu.getSlot(0).getItem();var b=menu.getSlot(1).getItem();
                                            answer.complete(menu instanceof net.minecraft.world.inventory.ChestMenu&&a.is(gold)&&a.getCount()==2&&b.is(gold)&&b.getCount()==1&&menu.getSlot(2).getItem().isEmpty()&&menu.getCarried().isEmpty()&&inventoryCount(p2.getInventory(),gold)==menuGoldBaseline+1);
                                        }catch(Exception e){answer.completeExceptionally(e);}});
                                    }
                                    if(chestServer!=null&&chestServer.isDone()){boolean ok=chestServer.join();chestServer=null;if(ok){org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Advanced vanilla menu verified: split 4 into 2+2, place one, move cursor remainder, quick transfer one to inventory, exact conservation and P1 unchanged");chestPhase=4;}}
                                }
                                default -> throw new IllegalStateException("Advanced menu phase "+chestPhase);
                            }
                        }else if(chestPhase==4){
                            if(chestAction==null)chestAction=session.offerTrackedAction(GuestActions.Request.simple(GuestActions.Kind.CHEST_CLOSE));
                            if(chestAction!=null&&chestAction.isDone()){if(!chestAction.join())throw new IllegalStateException("Chest close rejected");chestAction=null;chestPhase=5;}
                        }else if(chestPhase==5&&panel==null){prepareCraft(c,session.view().state().entityId());next(15,45);}
                    }
                    case 15 -> {
                        if(!liveReady(c)||split==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();if(!craftFixture.isDone())return;var hit=craftFixture.join();if(hit==null){prepareCraft(c,session.view().state().entityId());return;}var panel=session.chestPanel();
                        if(craftPhase==0){
                            if(craftAction==null)craftAction=session.offerTrackedAction(GuestActions.Request.use(hit));
                            if(craftAction!=null&&craftAction.isDone()){if(!craftAction.join())throw new IllegalStateException("Craft open rejected");craftAction=null;craftPhase=1;}
                        }else if(craftPhase==1&&panel!=null&&panel.snapshot().crafting()&&panel.snapshot().item(40).is(net.minecraft.world.item.Items.OAK_LOG)){
                            craftAction=session.offerTrackedAction(GuestActions.Request.chestSwap(1));if(craftAction!=null)craftPhase=2;
                        }else if(craftPhase==2){
                            if(!craftAction.isDone())return;if(!craftAction.join())throw new IllegalStateException("Craft input rejected");craftAction=null;craftPhase=3;
                        }else if(craftPhase==3&&panel!=null&&panel.snapshot().crafting()&&panel.snapshot().item(1).is(net.minecraft.world.item.Items.OAK_LOG)&&panel.snapshot().item(0).is(net.minecraft.world.item.Items.OAK_PLANKS)&&panel.snapshot().item(0).getCount()==4&&nativeWorld.vanillaInventory().craftMatches(0,net.minecraft.world.item.Items.OAK_PLANKS,4)){
                            split.requestCraftReadback();craftPhase=4;
                        }else if(craftPhase==4&&split.craftVerified()){
                            craftAction=session.offerTrackedAction(GuestActions.Request.chestSwap(0));if(craftAction!=null)craftPhase=5;
                        }else if(craftPhase==5){
                            if(!craftAction.isDone())return;if(!craftAction.join())throw new IllegalStateException("Craft result rejected");craftAction=null;craftPhase=6;
                        }else if(craftPhase==6&&panel!=null&&panel.snapshot().item(0).isEmpty()&&panel.snapshot().item(1).isEmpty()){
                            int projected=0;for(int i=10;i<46;i++){var stack=panel.snapshot().item(i);if(stack.is(net.minecraft.world.item.Items.OAK_PLANKS))projected+=stack.getCount();}
                            if(projected!=plankBaseline+4)return;
                            if(craftServer==null&&System.nanoTime()-craftCheck>250_000_000L){
                                craftCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<Boolean>();craftServer=answer;var server=c.getSingleplayerServer();var owner=c.player.getUUID();int entity=session.view().state().entityId();
                                server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                                    if(p1==null||p1.containerMenu!=p1.inventoryMenu||p1.getInventory().getItem(3).getCount()!=hostCount||p1.getInventory().getItem(9).getCount()!=hostStorage)throw new IllegalStateException("P1 changed during craft");
                                    answer.complete(p2.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu&&p2.containerMenu.getSlot(0).getItem().isEmpty()&&p2.containerMenu.getSlot(1).getItem().isEmpty()&&inventoryCount(p2.getInventory(),net.minecraft.world.item.Items.OAK_PLANKS)==plankBaseline+4);
                                }catch(Exception e){answer.completeExceptionally(e);}});
                            }
                            if(craftServer!=null&&craftServer.isDone()){boolean ok=craftServer.join();craftServer=null;if(ok){org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Real vanilla crafting verified: oak log consumed, 4 oak planks delivered to P2, P1 unchanged");craftPhase=7;}}
                        }else if(craftPhase==7){
                            craftAction=session.offerTrackedAction(GuestActions.Request.simple(GuestActions.Kind.CHEST_CLOSE));if(craftAction!=null)craftPhase=8;
                        }else if(craftPhase==8){
                            if(!craftAction.isDone())return;if(!craftAction.join())throw new IllegalStateException("Craft close rejected");craftAction=null;craftPhase=9;
                        }else if(craftPhase==9&&panel==null){prepareFurnace(c,session.view().state().entityId());next(16,70);}
                    }
                    case 16 -> {
                        if(!liveReady(c)||split==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();if(!furnaceFixture.isDone())return;var hit=furnaceFixture.join();if(hit==null){prepareFurnace(c,session.view().state().entityId());return;}
                        var panel=session.chestPanel();var bar=session.hotbar();
                        if(furnaceAction!=null){if(!furnaceAction.isDone())return;if(!furnaceAction.join())throw new IllegalStateException("Furnace action rejected phase="+furnacePhase);furnaceAction=null;furnacePhase++;}
                        switch(furnacePhase){
                            case 0 -> furnaceAction=session.offerTrackedAction(GuestActions.Request.use(hit));
                            case 1 -> {if(panel!=null&&panel.snapshot().furnace()&&panel.snapshot().item(33).is(net.minecraft.world.item.Items.RAW_IRON)&&bar!=null&&bar.selected()==3)furnaceAction=session.offerTrackedAction(GuestActions.Request.chestSwap(0));}
                            case 2 -> {if(panel!=null&&panel.snapshot().item(0).is(net.minecraft.world.item.Items.RAW_IRON))furnaceAction=session.offerTrackedAction(GuestActions.Request.select(4));}
                            case 3 -> {if(panel!=null&&bar!=null&&bar.selected()==4&&panel.snapshot().item(34).is(net.minecraft.world.item.Items.COAL))furnaceAction=session.offerTrackedAction(GuestActions.Request.chestSwap(1));}
                            case 4 -> {if(panel!=null&&panel.snapshot().furnace()&&nativeWorld.vanillaInventory().furnaceProgress()){split.requestFurnaceReadback();furnacePhase=5;}}
                            case 5 -> {if(split.furnaceVerified()&&panel!=null&&panel.snapshot().item(2).is(net.minecraft.world.item.Items.IRON_INGOT)&&panel.snapshot().item(2).getCount()==1&&nativeWorld.vanillaInventory().furnaceMatches(2,net.minecraft.world.item.Items.IRON_INGOT,1))furnaceAction=session.offerTrackedAction(GuestActions.Request.chestSwap(2));}
                            case 6 -> {
                                if(panel==null||!panel.snapshot().item(0).isEmpty()||!panel.snapshot().item(1).isEmpty()||!panel.snapshot().item(2).isEmpty())return;
                                int projected=0;for(int i=3;i<39;i++){var stack=panel.snapshot().item(i);if(stack.is(net.minecraft.world.item.Items.IRON_INGOT))projected+=stack.getCount();}
                                if(projected!=ironBaseline+1)return;
                                if(furnaceServer==null&&System.nanoTime()-furnaceCheck>250_000_000L){
                                    furnaceCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<Boolean>();furnaceServer=answer;var server=c.getSingleplayerServer();var owner=c.player.getUUID();int entity=session.view().state().entityId();
                                    server.execute(()->{try{
                                        var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                                        if(p1==null||p1.containerMenu!=p1.inventoryMenu||p1.getInventory().getItem(3).getCount()!=hostCount||p1.getInventory().getItem(9).getCount()!=hostStorage)throw new IllegalStateException("P1 changed during smelting");
                                        answer.complete(p2.containerMenu instanceof net.minecraft.world.inventory.FurnaceMenu&&p2.containerMenu.getSlot(0).getItem().isEmpty()&&p2.containerMenu.getSlot(1).getItem().isEmpty()&&p2.containerMenu.getSlot(2).getItem().isEmpty()&&inventoryCount(p2.getInventory(),net.minecraft.world.item.Items.IRON_INGOT)==ironBaseline+1);
                                    }catch(Exception e){answer.completeExceptionally(e);}});
                                }
                                if(furnaceServer!=null&&furnaceServer.isDone()){boolean ok=furnaceServer.join();furnaceServer=null;if(ok){org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Real vanilla smelting verified: raw iron and coal consumed, iron ingot delivered to P2, P1 unchanged");furnacePhase=7;}}
                            }
                            case 7 -> furnaceAction=session.offerTrackedAction(GuestActions.Request.simple(GuestActions.Kind.CHEST_CLOSE));
                            case 8 -> {if(panel==null){preparePersonal(c,session.view().state().entityId());next(17,45);}}
                            default -> throw new IllegalStateException("Furnace phase");
                        }
                    }
                    case 17 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();if(!personalFixture.isDone())return;if(!personalFixture.join()){preparePersonal(c,session.view().state().entityId());return;}
                        session.inventoryCursor(1);var menu=session.personalMenu();if(menu==null)return;
                        var iron=net.minecraft.world.item.Items.IRON_HELMET;var log=net.minecraft.world.item.Items.OAK_LOG;var planks=net.minecraft.world.item.Items.OAK_PLANKS;
                        if(System.nanoTime()-personalLog>=2_000_000_000L){personalLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Personal smoke phase={}, helmet={}, input={}, result={}, hotbar3={}, hotbar4={}, carried={}, pending={}",personalPhase,menu.item(5),menu.item(1),menu.item(0),menu.item(39),menu.item(40),menu.carried(),personalAction!=null);}
                        if(personalAction!=null){if(!personalAction.isDone())return;if(!personalAction.join())throw new IllegalStateException("Personal click rejected phase="+personalPhase);personalAction=null;personalPhase++;}
                        switch(personalPhase){
                            case 0 -> {if(menu.item(40).is(iron)&&menu.item(39).is(log)&&menu.item(5).isEmpty())personalAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_QUICK,0,40));}
                            case 1 -> {if(menu.item(5).is(iron)&&nativeWorld.vanillaInventory().personalMatches(5,iron,1))personalAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_PICKUP,0,39));}
                            case 2 -> {if(menu.carried().is(log)&&menu.item(39).isEmpty())personalAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_PICKUP,0,1));}
                            case 3 -> {if(menu.item(1).is(log)&&menu.item(0).is(planks)&&menu.item(0).getCount()==4&&nativeWorld.vanillaInventory().personalMatches(0,planks,4))personalAction=session.offerTrackedAction(GuestActions.Request.menu(GuestActions.Kind.MENU_QUICK,0,0));}
                            case 4 -> {
                                if(!menu.item(0).isEmpty()||!menu.item(1).isEmpty()||!menu.carried().isEmpty()||!nativeWorld.vanillaInventory().personalCarriedEmpty())return;
                                int n=0;for(int i=9;i<45;i++){var stack=menu.item(i);if(stack.is(planks))n+=stack.getCount();}if(n!=personalPlanks+4)return;
                                if(personalServer==null&&System.nanoTime()-personalCheck>250_000_000L){personalCheck=System.nanoTime();var answer=new java.util.concurrent.CompletableFuture<Boolean>();personalServer=answer;
                                    var server=c.getSingleplayerServer();var owner=c.player.getUUID();int entity=session.view().state().entityId();
                                    server.execute(()->{try{var p1=server.getPlayerList().getPlayer(owner);var p2=server.getPlayerList().getPlayers().stream().filter(v->v.getId()==entity).findFirst().orElseThrow();
                                        if(p1==null||p1.containerMenu!=p1.inventoryMenu||p1.getInventory().getItem(3).getCount()!=hostCount||p1.getInventory().getItem(9).getCount()!=hostStorage)throw new IllegalStateException("P1 changed during personal inventory");
                                        answer.complete(p2.containerMenu==p2.inventoryMenu&&p2.inventoryMenu.getSlot(5).getItem().is(iron)&&p2.inventoryMenu.getSlot(0).getItem().isEmpty()&&p2.inventoryMenu.getSlot(1).getItem().isEmpty()&&p2.inventoryMenu.getCarried().isEmpty()&&inventoryCount(p2.getInventory(),planks)==personalPlanks+4);
                                    }catch(Exception e){answer.completeExceptionally(e);}});}
                                if(personalServer!=null&&personalServer.isDone()){boolean ok=personalServer.join();personalServer=null;if(ok){org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native personal inventory verified: helmet equipped, 2x2 recipe log -> 4 planks, empty cursor and P1 unchanged");personalPhase=5;}}
                            }
                            case 5 -> personalAction=session.offerTrackedAction(GuestActions.Request.simple(GuestActions.Kind.INVENTORY_CLOSE));
                            case 6 -> {session.inventoryCursor(-1);session.clearMotion();motionSample=null;prepareJump(c,session.view().state().entityId());next(18,30);}
                            default -> throw new IllegalStateException("Personal phase");
                        }
                    }
                    case 18 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var view=session.view();if(view==null||!jumpFixture.isDone())return;
                        var floor=jumpFixture.join();double floorY=floor.getY()+1;
                        if(!nativeWorld.blockAt(floor).is(net.minecraft.world.level.block.Blocks.STONE)||!nativeWorld.blockAt(floor.above()).isAir()||!nativeWorld.blockAt(floor.above(3)).isAir())return;
                        var pos=view.state().pose().position();MotionSample sample=null;
                        if(motionSample!=null&&motionSample.isDone()){sample=motionSample.join();motionSample=null;}
                        if(motionSample==null&&System.nanoTime()-lastSample>80_000_000L)sampleMotion(c,view.state().entityId());
                        if(jumpPhase==0){
                            if(sample!=null&&Math.abs(sample.p2().y-floorY)<.03&&Math.abs(pos.y-floorY)<.03&&Math.abs(view.state().pose().deltaMovement().y)<.12){jumpStart=sample;jumpPhase=1;}
                        }else if(jumpPhase==2){
                            jumpPeak=Math.max(jumpPeak,pos.y-jumpStart.p2().y);
                            if(sample!=null){serverJumpPeak=Math.max(serverJumpPeak,sample.p2().y-jumpStart.p2().y);
                                if(horizontal(sample.p1(),jumpStart.p1())>.10||Math.abs(GuestMovement.wrap(sample.yaw1()-jumpStart.yaw1()))>1)throw new IllegalStateException("P1 changed during P2 jump");
                                if(jumpPeak>.75&&serverJumpPeak>.65&&Math.abs(sample.p2().y-floorY)<.03&&Math.abs(pos.y-floorY)<.03&&view.state().pose().deltaMovement().y<=0){
                                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native travel jump and landing verified: client peak={}, server peak={}, P1 unchanged",jumpPeak,serverJumpPeak);
                                    session.clearMotion();motionSample=null;modeStart=sample;next(19,25);return;
                                }
                            }
                        }
                        var step=nativeWorld.planMove(view,new GuestMovement.Input(0,0,0,0,jumpPhase==1));
                        if(step!=null&&session.offerMotion(step)&&jumpPhase==1&&step.next().position().y>pos.y+.2)jumpPhase=2;
                        if(System.nanoTime()-jumpLog>2_000_000_000L){jumpLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native physics smoke phase={}, y={}, floor={}, localPeak={}, serverPeak={}, step={}",jumpPhase,pos.y,floorY,jumpPeak,serverJumpPeak,step!=null);}
                    }
                    case 19 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var view=session.view();if(view==null)return;
                        var pos=view.state().pose().position();var base=view.state().pose();
                        MotionSample sample=null;if(motionSample!=null&&motionSample.isDone()){sample=motionSample.join();motionSample=null;}
                        if(motionSample==null&&System.nanoTime()-lastSample>80_000_000L)sampleMotion(c,view.state().entityId());
                        if(sample!=null&&(horizontal(sample.p1(),modeStart.p1())>.10||Math.abs(GuestMovement.wrap(sample.yaw1()-modeStart.yaw1()))>1))throw new IllegalStateException("P1 changed during movement modes");
                        if(modePhase==0){
                            var walk=nativeWorld.planMove(view,new GuestMovement.Input(0,1,0,0,false));
                            var sprint=nativeWorld.planMove(view,new GuestMovement.Input(0,1,0,0,false,true,false));
                            var sneak=nativeWorld.planMove(view,new GuestMovement.Input(0,1,0,0,false,false,true));
                            if(walk==null||sprint==null||sneak==null)return;
                            walkSpeed=horizontal(walk.next().position(),pos);sprintSpeed=horizontal(sprint.next().position(),pos);sneakSpeed=horizontal(sneak.next().position(),pos);
                            if(walkSpeed<.05||sprintSpeed<=walkSpeed*1.15||sneakSpeed>=walkSpeed*.65||sneakSpeed<=0)throw new IllegalStateException("Native movement ratios "+walkSpeed+"/"+sprintSpeed+"/"+sneakSpeed);
                            modePhase=1;
                        }else if(modePhase==1&&sample!=null&&sample.sprint2()&&!sample.sneak2()){modePhase=2;}
                        else if(modePhase==2&&sample!=null&&sample.sneak2()&&!sample.sprint2()){modePhase=3;}
                        else if(modePhase==3&&sample!=null&&!sample.sneak2()&&!sample.sprint2()){
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native movement modes verified: walk={}, sprint={}, sneak={}, authoritative sprint/shift/release, P1 unchanged",walkSpeed,sprintSpeed,sneakSpeed);
                            session.clearMotion();motionSample=null;environmentHost=sample;environmentStart=sample;prepareEnvironment(c,view.state().entityId(),false);next(20,45);return;
                        }
                        // Move only while establishing sprint. Crouch and release can be stationary.
                        var input=new GuestMovement.Input(0,modePhase==1?1:0,0,0,false,modePhase==1,modePhase==2);
                        var step=nativeWorld.planMove(view,input);
                        if(step!=null)session.offerMotion(step);
                        if(System.nanoTime()-modeLog>2_000_000_000L){modeLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Movement modes phase={}, server sprint={}, shift={}, step={}",modePhase,sample==null?"pending":sample.sprint2(),sample==null?"pending":sample.sneak2(),step!=null);}
                    }
                    case 20 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var view=session.view();if(view==null||!environmentFixture.isDone())return;
                        var at=environmentFixture.join();var pos=view.state().pose().position();
                        boolean ladder=environmentPhase>=2;
                        var expected=ladder?net.minecraft.world.level.block.Blocks.LADDER:net.minecraft.world.level.block.Blocks.WATER;
                        if(!nativeWorld.blockAt(at).is(expected)||!nativeWorld.blockAt(at.above(2)).is(expected))return;
                        MotionSample sample=null;if(motionSample!=null&&motionSample.isDone()){sample=motionSample.join();motionSample=null;}
                        if(motionSample==null&&System.nanoTime()-lastSample>80_000_000L)sampleMotion(c,view.state().entityId());
                        if(sample!=null&&(horizontal(sample.p1(),environmentHost.p1())>.10||Math.abs(GuestMovement.wrap(sample.yaw1()-environmentHost.yaw1()))>1||sample.health1()!=environmentHost.health1()))
                            throw new IllegalStateException("P1 changed during environment movement: phase="+environmentPhase+", start="+environmentHost.p1()+", actual="+sample.p1()+", horizontal="+horizontal(sample.p1(),environmentHost.p1())+", yaw="+GuestMovement.wrap(sample.yaw1()-environmentHost.yaw1())+", health="+environmentHost.health1()+"->"+sample.health1());
                        boolean centered=Math.abs(pos.x-at.getX()-.5)<.15&&Math.abs(pos.z-at.getZ()-.5)<.15;
                        if((environmentPhase==0||environmentPhase==2)&&!centered)return;
                        if(environmentPhase==0&&sample!=null&&sample.water2()&&Math.abs(sample.p2().x-at.getX()-.5)<.15&&Math.abs(sample.p2().z-at.getZ()-.5)<.15){environmentStart=sample;environmentPhase=1;}
                        else if(environmentPhase==1&&sample!=null&&sample.water2()&&sample.p2().y-environmentStart.p2().y>.65&&pos.y-environmentStart.p2().y>.65){
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native water ascent verified: server rise={}, P1 unchanged",sample.p2().y-environmentStart.p2().y);
                            session.clearMotion();motionSample=null;environmentStart=sample;environmentPhase=2;prepareEnvironment(c,view.state().entityId(),true);return;
                        }else if(environmentPhase==2&&sample!=null&&sample.ladder2()&&!sample.water2()&&Math.abs(sample.p2().x-at.getX()-.5)<.15&&Math.abs(sample.p2().z-at.getZ()-.5)<.15&&Math.abs(pos.y-at.getY())<.08&&Math.abs(sample.p2().y-at.getY())<.08){
                            environmentStart=sample;environmentPhase=3;
                        }else if(environmentPhase==3&&sample!=null&&sample.ladder2()&&!sample.water2()&&sample.p2().y-environmentStart.p2().y>1.45&&pos.y-environmentStart.p2().y>1.45){
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native ladder climb verified beyond normal jump: server rise={}, P1 unchanged",sample.p2().y-environmentStart.p2().y);
                            session.clearMotion();motionSample=null;fallStart=sample;prepareFall(c,view.state().entityId());next(21,45);return;
                        }
                        var step=nativeWorld.planMove(view,new GuestMovement.Input(0,0,0,0,environmentPhase==1||environmentPhase==3));
                        if(step!=null)session.offerMotion(step);
                        if(System.nanoTime()-environmentLog>2_000_000_000L){environmentLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Environment smoke phase={}, y={}, floor={}, water={}, ladder={}, step={}",environmentPhase,pos.y,at.getY(),sample==null?"pending":sample.water2(),sample==null?"pending":sample.ladder2(),step!=null);}
                    }
                    case 21 -> {
                        if(!liveReady(c)||nativeWorld==null){fail(c,connectionStatus);return;}
                        var session=connectionProbe.live();var view=session.view();if(view==null||!fallFixture.isDone())return;
                        var at=fallFixture.join();var pos=view.state().pose().position();double top=at.getY()+6,bottom=at.getY();
                        if(!nativeWorld.blockAt(at.below()).is(net.minecraft.world.level.block.Blocks.STONE))return;
                        if(fallPhase<3&&!nativeWorld.blockAt(at.above(5)).is(net.minecraft.world.level.block.Blocks.STONE))return;
                        if(fallPhase>=3&&(platformRemoved==null||!platformRemoved.isDone()||!platformRemoved.join()||!nativeWorld.blockAt(at.above(5)).isAir()))return;
                        MotionSample sample=null;if(motionSample!=null&&motionSample.isDone()){sample=motionSample.join();motionSample=null;}
                        if(motionSample==null&&System.nanoTime()-lastSample>80_000_000L)sampleMotion(c,view.state().entityId());
                        if(sample!=null&&(horizontal(sample.p1(),fallStart.p1())>.10||Math.abs(GuestMovement.wrap(sample.yaw1()-fallStart.yaw1()))>1||sample.health1()!=fallStart.health1()))throw new IllegalStateException("P1 changed during fall/camera: start="+fallStart.p1()+", actual="+sample.p1()+", yaw="+GuestMovement.wrap(sample.yaw1()-fallStart.yaw1())+", health="+fallStart.health1()+"->"+sample.health1());
                        double eye=view.frame().y()-pos.y;
                        boolean atTop=Math.abs(pos.y-top)<.03&&Math.abs(pos.x-at.getX()-.5)<.1&&Math.abs(pos.z-at.getZ()-.5)<.1;
                        if(fallPhase==0&&atTop&&sample!=null&&Math.abs(sample.p2().y-top)<.03&&sample.ground2()&&!sample.sneak2()&&Math.abs(eye-sample.eye2())<.03){standEye=eye;fallPhase=1;}
                        else if(fallPhase==1&&atTop&&sample!=null&&sample.sneak2()&&standEye-eye>.2&&Math.abs(eye-sample.eye2())<.03){crouchEye=eye;fallPhase=2;}
                        else if(fallPhase==2&&atTop&&sample!=null&&!sample.sneak2()&&sample.ground2()&&Math.abs(eye-standEye)<.03&&Math.abs(eye-sample.eye2())<.03){
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native camera eye heights verified: standing={}, crouching={}, restored={}, server matches",standEye,crouchEye,eye);
                            fallStart=sample;session.clearMotion();motionSample=null;removePlatform(c,at);fallPhase=3;return;
                        }else if(fallPhase==3&&sample!=null&&sample.ground2()&&Math.abs(sample.p2().y-bottom)<.03&&Math.abs(pos.y-bottom)<.03&&sample.health2()<fallStart.health2()&&sample.health2()>0&&session.hotbar()!=null&&Math.abs(session.hotbar().health()-sample.health2())<.01){
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native fall damage verified: drop={}, server health {} -> {}, HUD health synchronized, P1 unchanged",top-bottom,fallStart.health2(),sample.health2());
                            session.clearMotion();motionSample=null;prepareGlass(c,view.state().entityId());next(22,30);return;
                        }
                        if(fallPhase==0&&!atTop)return;
                        var step=nativeWorld.planMove(view,new GuestMovement.Input(0,0,0,0,false,false,fallPhase==1));
                        if(step!=null)session.offerMotion(step);
                        if(System.nanoTime()-fallLog>2_000_000_000L){fallLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Fall/camera smoke phase={}, y={}, eye={}, serverHealth={}, step={}",fallPhase,pos.y,eye,sample==null?"pending":sample.health2(),step!=null);}
                    }
                    case 22 -> {
                        if(!liveReady(c)||nativeWorld==null||split==null){fail(c,connectionStatus);return;}
                        if(!glassFixture.isDone())return;var at=glassFixture.join();
                        if(!glassRequested){
                            if(nativeWorld.revision()<=glassBaseline)return;
                            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(Math.abs(x)==1||Math.abs(z)==1)for(int h=1;h<=2;h++)if(!nativeWorld.blockAt(at.offset(x,h,z)).is(net.minecraft.world.level.block.Blocks.RED_STAINED_GLASS))return;
                            split.requestTranslucentReadback(nativeWorld.revision());glassRequested=true;
                        }
                        if(split.translucentVerified()){setLightingClock(c,6000);next(23,35);}
                    }
                    case 23 -> {
                        if(!liveReady(c)||nativeWorld==null||split==null){fail(c,connectionStatus);return;}
                        if(!clockFixture.isDone()||!clockFixture.join()||nativeWorld.clockRevision()<=clockBaseline)return;
                        if(lightPhase==0){split.requestLightingSample(nativeWorld.clockRevision());lightPhase=1;}
                        else if(lightPhase==1&&split.lightingSample()!=null){
                            dayLighting=split.lightingSample();setLightingClock(c,18000);lightPhase=2;
                        }else if(lightPhase==2){split.requestLightingSample(nativeWorld.clockRevision());lightPhase=3;}
                        else if(lightPhase==3&&split.lightingSample()!=null){
                            var night=split.lightingSample();
                            if(dayLighting.factor()<=night.factor()+.15f||luminance(dayLighting.skyPixel())<=luminance(night.skyPixel())+40||luminance(night.blockPixel())<=luminance(night.darkPixel())+40||dayLighting.sky()==night.sky())throw new IllegalStateException("Native day/night lighting mismatch: day="+dayLighting+", night="+night);
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native guest lightmap and sky verified: day={}, night={}, block light retained",dayLighting,night);
                            var sun=split.daySky();var moon=split.nightSky();
                            if(sun==null||moon==null||sun.changed()<64||moon.changed()<64||sun.bright()<16||moon.bright()<16||moon.stars()<=sun.stars())throw new IllegalStateException("Native celestial GPU mismatch: day="+sun+", night="+moon);
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native SkyRenderer celestial GPU verified: day={}, night={}; P1 target restored",sun,moon);
                            prepareAnimal(c,connectionProbe.live().view().state().entityId());next(24,30);
                        }
                    }
                    case 24 -> {
                        if(!liveReady(c)||nativeWorld==null||split==null){fail(c,connectionStatus);return;}
                        if(!animalFixture.isDone())return;var animal=animalFixture.join();int id=animal.getId();var pos=nativeWorld.entities().position(id);
                        if(animalPhase==0&&pos!=null){int pixels=split.verifyAnimal(id);if(pixels<128)throw new IllegalStateException("Native cow GPU pixels="+pixels);animalStart=pos;changeAnimal(c,animal,false);animalPhase=1;org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native cow entity GPU verified: id={}, pixels={}",id,pixels);}
                        else if(animalPhase==1&&animalChange.isDone()&&animalChange.join()&&pos!=null&&Math.abs(pos.x-animalStart.x-1)<.02){changeAnimal(c,animal,true);animalPhase=2;}
                        else if(animalPhase==2&&animalChange.isDone()&&animalChange.join()&&pos==null){org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native cow packet movement/removal verified");sampleRemoteHost(c,connectionProbe.live().view().state().entityId());next(25,30);}
                    }
                    case 25 -> {
                        if(!liveReady(c)||nativeWorld==null||split==null){fail(c,connectionStatus);return;}
                        if(!remoteHostSample.isDone())return;
                        var sample=remoteHostSample.join();int id=c.player.getId();var uuid=c.player.getUUID();
                        var pos=nativeWorld.entities().position(id);
                        if(nativeWorld.entities().remoteMatches(id,uuid)&&pos!=null&&pos.distanceToSqr(sample.p1())<.04){
                            var host=c.player;var hostWorld=c.level;var hostPos=host.position();
                            int pixels=split.verifyRemotePlayer(id);
                            if(pixels<128||c.player!=host||c.level!=hostWorld||!host.position().equals(hostPos))throw new IllegalStateException("Remote player GPU / host isolation: "+pixels);
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native remote P1 model verified: entity={}, pixels={}, server position error={}, independent RemotePlayer, P1 unchanged",id,pixels,pos.distanceTo(sample.p1()));
                            prepareExtraEntities(c,connectionProbe.live().view().state().entityId());next(26,35);return;
                        }
                        if(System.nanoTime()-remoteLog>2_000_000_000L){remoteLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Remote player smoke: id={}, detached={}, position={}, server={}",id,nativeWorld.entities().remoteMatches(id,uuid),pos,sample.p1());}
                    }
                    case 26 -> {
                        if(!liveReady(c)||nativeWorld==null||split==null){fail(c,connectionStatus);return;}
                        if(!extraFixture.isDone())return;
                        var fixture=extraFixture.join();int item=fixture.item().getId(),zombie=fixture.zombie().getId();
                        var entities=nativeWorld.entities();
                        if(extraPhase==0&&entities.itemMatches(item,net.minecraft.world.item.Items.DIAMOND,3)&&entities.typeMatches(zombie,net.minecraft.world.entity.EntityType.ZOMBIE)){
                            int itemPixels=split.verifyEntity(item),zombiePixels=split.verifyEntity(zombie);
                            if(itemPixels<32||zombiePixels<128)throw new IllegalStateException("Native item/zombie GPU: "+itemPixels+"/"+zombiePixels);
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native dropped item and zombie GPU verified: diamond pixels={}, zombie pixels={}",itemPixels,zombiePixels);
                            changeExtraEntities(c,fixture,false);extraPhase=1;
                        }else if(extraPhase==1&&extraChange.isDone()&&extraChange.join()&&entities.itemMatches(item,net.minecraft.world.item.Items.EMERALD,5)){
                            int pixels=split.verifyEntity(item);if(pixels<32)throw new IllegalStateException("Updated emerald model GPU: "+pixels);
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native item metadata updated from diamond x3 to emerald x5, GPU pixels={}",pixels);
                            zombieAnimationStart=entities.animation(zombie);itemAnimationStart=entities.animation(item);itemFrameStart=split.sampleEntity(item);zombieStart=entities.position(zombie);
                            moveAnimationFixture(c,fixture);extraPhase=2;
                        }else if(extraPhase==2&&extraChange.isDone()&&extraChange.join()){
                            var z=entities.animation(zombie);var a=entities.animation(item);var pos=entities.position(zombie);
                            if(z!=null&&a!=null&&pos!=null&&Math.abs(pos.x-zombieStart.x-.9)<.02&&z.intermediate()>zombieAnimationStart.intermediate()&&z.peakWalk()>.05f&&z.walkPosition()>zombieAnimationStart.walkPosition()&&a.ticks()-itemAnimationStart.ticks()>=8){
                                var current=split.sampleEntity(item);
                                if(current.pixels()>=32&&current.hash()!=itemFrameStart.hash()){
                                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native visual animations verified: intermediate steps={}, walk speed={}, walk phase delta={}, item age delta={}, distinct item GPU frames",z.intermediate()-zombieAnimationStart.intermediate(),z.peakWalk(),z.walkPosition()-zombieAnimationStart.walkPosition(),a.ticks()-itemAnimationStart.ticks());
                                    changeExtraEntities(c,fixture,true);extraPhase=3;
                                }
                            }
                        }else if(extraPhase==3&&extraChange.isDone()&&extraChange.join()&&entities.position(item)==null&&entities.position(zombie)==null){
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native item and zombie removal verified");
                            setWeather(c,false,false);next(27,75);return;
                        }
                        if(System.nanoTime()-extraLog>2_000_000_000L){extraLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Extra entity smoke phase={}, item={}, zombie={}",extraPhase,entities.position(item),entities.position(zombie));}
                    }
                    case 27 -> {
                        if(!liveReady(c)||nativeWorld==null||split==null){fail(c,"Weather guest lost");return;}
                        if(!weatherFixture.isDone()||!weatherFixture.join())return;
                        var level=nativeWorld.weatherLevel();var host=c.level;
                        if(host==null||!host.dimension().equals(level.dimension())){fail(c,"Weather dimension mismatch");return;}
                        float rain=level.getRainLevel(1),thunder=level.getThunderLevel(1);
                        if(System.nanoTime()-weatherLog>2_000_000_000L){weatherLog=System.nanoTime();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Weather phase={}, P1 rain/thunder={}/{}, P2 rain/thunder={}/{}, packet revision={}",weatherPhase,host.getRainLevel(1),host.getThunderLevel(1),rain,thunder,nativeWorld.weatherRevision());}
                        if(Math.abs(rain-host.getRainLevel(1))>.06f||Math.abs(thunder-host.getThunderLevel(1))>.06f)return;
                        var frame=connectionProbe.live().view().frame();
                        var eye=new net.minecraft.world.phys.Vec3(frame.x(),frame.y(),frame.z());
                        if(weatherPhase==0&&rain<.01f&&thunder<.01f){
                            int cloud=split.verifyWeather(c,eye,true),dry=split.verifyWeather(c,eye,false);
                            if(cloud<16||dry!=0){fail(c,"Weather cloud/clear GPU sample: "+cloud+"/"+dry);return;}
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native cloud GPU pixels={}, clear precipitation pixels={}",cloud,dry);
                            setWeather(c,true,false);weatherPhase=1;
                        }else if(weatherPhase==1&&nativeWorld.weatherRevision()>weatherBaseline&&rain>.95f&&thunder<.05f){
                            int pixels=split.verifyWeather(c,eye,false);
                            if(pixels<16){fail(c,"No native precipitation GPU pixels: "+pixels);return;}
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native precipitation GPU pixels={}, P1/P2 rain synchronized",pixels);
                            prepareSnowWeather(c,connectionProbe.live().view().state().entityId());weatherPhase=4;
                        }else if(weatherPhase==4&&snowFixture!=null&&snowFixture.isDone()&&snowFixture.join()&&nativeWorld.biomeRevision()>snowBaseline&&rain>.95f){
                            int pixels=split.verifyWeather(c,eye,false);
                            if(pixels<16||split.snowColumns()<1)return;
                            if(nativeWorld.weatherAudioRevision()<=audioBaseline)return;
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native snow GPU pixels={}, snow columns={}, rain columns={}, guest-only weather sound started",pixels,split.snowColumns(),split.rainColumns());
                            setWeather(c,true,true);weatherPhase=2;
                        }else if(weatherPhase==2&&nativeWorld.weatherRevision()>weatherBaseline&&rain>.95f&&thunder>.95f){
                            if(lightningFixture==null){
                                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] P1/P2 thunder synchronized");
                                spawnWeatherLightning(c,connectionProbe.live().view().state().entityId());return;
                            }
                            if(!lightningFixture.isDone())return;
                            int id=lightningFixture.join();var entities=nativeWorld.entities();
                            if(entities.lightningRevision()<=lightningBaseline||!entities.typeMatches(id,net.minecraft.world.entity.EntityType.LIGHTNING_BOLT))return;
                            int pixels=split.verifyEntity(id);
                            int base=0xFF203040,flash=nativeWorld.lightningSkyColor(base);
                            if(pixels<16||!entities.lightningFlash()||(!c.options.hideLightningFlash().get()&&flash==base)){fail(c,"Lightning model/flash GPU: "+pixels);return;}
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native lightning packet and model GPU verified: id={}, pixels={}, guest flash={}",id,pixels,flash!=base);
                            setWeather(c,false,false);weatherPhase=3;
                        }else if(weatherPhase==3&&nativeWorld.weatherRevision()>weatherBaseline&&rain<.01f&&thunder<.01f){
                            int dry=split.verifyWeather(c,eye,false);if(dry!=0){fail(c,"Precipitation persists after clear");return;}
                            if(nativeWorld.entities().position(lightningFixture.join())!=null||nativeWorld.entities().lightningFlash())return;
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Weather clear/rain/thunder/clear GPU and synchronization verified");
                            var perf=split.performance();
                            if(perf.rebuilds()<1||perf.uniformWrites()<1||perf.uniformSkips()<1||perf.lightmapWrites()<1||perf.lightmapSkips()<1){fail(c,"Missing optimization counters: "+perf);return;}
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Render optimization counters: {}",perf);
                            stabilizationHost=c.player.getUUID();stabilizationWorld=c.level;
                            firstSession=connectionProbe.live();releasedWorld=nativeWorld;
                            releasedRenderer=split;closeSplit();
                            if(!releasedRenderer.resourcesReleased()){fail(c,"Initial renderer resources retained");return;}
                            connectionProbe.stop();next(28,45);return;
                        }
                    }
                    case 28 -> {
                        if(connectionProbe!=null)return;
                        if(!"local_live_closed".equals(connectionStatus)||nativeWorld!=null||split!=null||!firstSession.bridge().isDrainedAndClosed()){fail(c,"First guest teardown incomplete: "+connectionStatus);return;}
                        if(!local(c)||!c.player.getUUID().equals(stabilizationHost)||c.level!=stabilizationWorld){fail(c,"Host changed during teardown");return;}
                        probeConnection(c);next(29,90);
                    }
                    case 29 -> {
                        if(!local(c)||!c.player.getUUID().equals(stabilizationHost)||c.level!=stabilizationWorld){fail(c,"Host changed on reconnect");return;}
                        if(!liveReady(c)||nativeWorld==null||nativeWorld.loadedCount()<4)return;
                        if(nativeWorld==releasedWorld||connectionProbe.live()==firstSession){fail(c,"Reused closed guest session");return;}
                        if(reconnectPhase==0){splitEnabled=true;splitVertical=true;reconnectPhase=1;return;}
                        if(split==null||split.frames()<5)return;
                        if(reconnectPhase==1){
                            if(!split.verifiedVertical())return;
                            layoutFrames=split.frames();splitVertical=false;reconnectPhase=2;return;
                        }
                        if(reconnectPhase==2){
                            if(!split.verifiedBoth()||split.frames()<layoutFrames+5)return;
                            releasedRenderer=split;closeSplit();
                            if(!releasedRenderer.resourcesReleased()||!liveReady(c)){fail(c,"Split toggle teardown");return;}
                            reopenCount++;splitEnabled=true;splitVertical=true;reconnectPhase=3;return;
                        }
                        if(reconnectPhase==3){
                            if(split==releasedRenderer||!split.verifiedVertical())return;
                            layoutFrames=split.frames();stableSince=System.nanoTime();reconnectPhase=4;return;
                        }
                        if(reconnectPhase==4&&System.nanoTime()-stableSince>=20_000_000_000L&&split.frames()>=layoutFrames+20){
                            if(nativeWorld.loadedCount()>121||split.performance().meshes()>100){fail(c,"Guest resource bound exceeded");return;}
                            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Stabilization verified: guest reconnect, new detached world, both layouts, renderer reopen={}, 20s endurance, frames={}, chunks={}, meshes={}, P1 retained",reopenCount,split.frames()-layoutFrames,nativeWorld.loadedCount(),split.performance().meshes());
                            releasedRenderer=split;closeSplit();
                            if(!releasedRenderer.resourcesReleased()){fail(c,"Final renderer resources retained");return;}
                            connectionProbe.stop();next(6,30);return;
                        }
                    }
                    case 6 -> {
                        if(connectionProbe!=null)return;
                        if(!"local_live_closed".equals(connectionStatus)||!local(c)){fail(c,connectionStatus);return;}
                        finished=true;
                        org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("MCT_RUNTIME_SMOKE_PASS live guest >=12s, frames advanced, native GPU targets cleared/resized, native HUD GPU output, native ClientLevel chunk isolation, native terrain mesh GPU draw/readback, both perspective split layouts, server block delta and real P2 movement and hotbar/drop with P1 unchanged, real P2 mining and mob attack, storage/hotbar swap, native LocalPlayer inventory and vanilla InventoryScreen extraction and actual GPU output with P1/P2 composition, native chest open/render/swap/close, real crafting recipe and GPU output, real furnace smelting and GPU output, advanced menu split/pickup/quick move and conservation, personal native equipment and 2x2 crafting, native travel jump/landing and server peak, native sprint/sneak and authoritative release, water ascent and ladder climb, native camera eye heights and real fall damage, translucent terrain GPU output, native lightmap day/night and sky, native SkyRenderer celestial GPU output, native cow model GPU and packet movement/removal, native remote P1 model and identity, dropped item metadata GPU and zombie GPU/removal, native visual interpolation/walk/item animation, native clouds and precipitation GPU, clear/rain/thunder/clear synchronization, native lightning model and guest flash/cleanup, native snow biome GPU and guest-only weather sound dispatch, render optimization counters, reconnect and renderer reopen and 20s endurance, guest removed and P1 retained");
                        c.stop();
                    }
                    default -> fail(c,"unknown stage");
                }
            }catch(Exception|LinkageError e){fail(c,e.toString());}
        }
    }
    private RuntimeSmoke createSmoke(Minecraft c){
        try{
            String token=System.getenv("MCT_RUNTIME_SMOKE_TOKEN");
            if(!"true".equals(System.getenv("GITHUB_ACTIONS"))||token==null||token.length()<16)return null;
            var marker=c.gameDirectory.toPath().resolve(".mct-runtime-smoke");
            if(!java.nio.file.Files.isRegularFile(marker)||!token.equals(java.nio.file.Files.readString(marker).trim()))return null;
            return new RuntimeSmoke();
        }catch(Exception ex){return null;}
    }
}
