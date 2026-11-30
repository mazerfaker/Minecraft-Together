package ua.minecrafttogether;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.chunk.*;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.block.state.BlockState;

/** Client-thread owned, persistent native terrain context. No global renderer substitution. */
final class NativeGuestWorld implements AutoCloseable {
    private final Minecraft client;
    private final GuestLiveSession session;
    private final ClientLevel level;
    private final LevelRenderer renderer;
    private final VanillaGuestInventory vanillaInventory;
    VanillaGuestInventory vanillaInventory(){return vanillaInventory;}
    private final FeatureRenderDispatcher features;
    private final NativeGuestEntities entities;
    NativeGuestEntities entities(){return entities;}
    private final Set<ChunkPos> loaded=new HashSet<>();
    private int imports,blockUpdates,lightUpdates,centerX=Integer.MIN_VALUE,centerZ=Integer.MIN_VALUE;
    private boolean closed;
    private int gpuPixels;
    int gpuPixels(){return gpuPixels;}
    int revision(){return imports+blockUpdates+lightUpdates+unloads+biomeRevision;}
    private int unloads,clockRevision,weatherRevision,biomeRevision,weatherAudioRevision;
    int biomeRevision(){return biomeRevision;}
    int weatherAudioRevision(){return weatherAudioRevision;}
    int weatherRevision(){return weatherRevision;}
    private boolean serverRaining;
    boolean serverRaining(){return serverRaining;}
    int clockRevision(){return clockRevision;}
    record Lighting(int sky,net.minecraft.client.renderer.state.LightmapRenderState state){}
    net.minecraft.client.renderer.state.level.SkyRenderState sky(net.minecraft.world.phys.Vec3 eye){
        var state=new net.minecraft.client.renderer.state.level.SkyRenderState();var a=level.environmentAttributes();
        state.skybox=level.dimensionType().skybox();state.skyColor=a.getValue(net.minecraft.world.attribute.EnvironmentAttributes.SKY_COLOR,eye)|0xFF000000;
        state.sunAngle=(float)Math.toRadians(a.getValue(net.minecraft.world.attribute.EnvironmentAttributes.SUN_ANGLE,eye));
        state.moonAngle=(float)Math.toRadians(a.getValue(net.minecraft.world.attribute.EnvironmentAttributes.MOON_ANGLE,eye));
        state.starAngle=(float)Math.toRadians(a.getValue(net.minecraft.world.attribute.EnvironmentAttributes.STAR_ANGLE,eye));
        state.starBrightness=a.getValue(net.minecraft.world.attribute.EnvironmentAttributes.STAR_BRIGHTNESS,eye);
        state.moonPhase=a.getValue(net.minecraft.world.attribute.EnvironmentAttributes.MOON_PHASE,eye);
        state.sunriseAndSunsetColor=a.getValue(net.minecraft.world.attribute.EnvironmentAttributes.SUNRISE_SUNSET_COLOR,eye);
        state.rainBrightness=1-level.getRainLevel(1);state.shouldRenderDarkDisc=eye.y<level.getLevelData().getHorizonHeight(level);
        return state;
    }
    Lighting lighting(net.minecraft.world.phys.Vec3 eye){
        var attrs=level.environmentAttributes();var a=new net.minecraft.client.renderer.state.LightmapRenderState();
        a.needsUpdate=true;a.blockFactor=1.4f;
        a.skyFactor=attrs.getValue(net.minecraft.world.attribute.EnvironmentAttributes.SKY_LIGHT_FACTOR,eye);
        a.blockLightTint=net.minecraft.util.ARGB.vector3fFromRGB24(attrs.getValue(net.minecraft.world.attribute.EnvironmentAttributes.BLOCK_LIGHT_TINT,eye));
        a.skyLightColor=net.minecraft.util.ARGB.vector3fFromRGB24(attrs.getValue(net.minecraft.world.attribute.EnvironmentAttributes.SKY_LIGHT_COLOR,eye));
        a.ambientColor=net.minecraft.util.ARGB.vector3fFromRGB24(attrs.getValue(net.minecraft.world.attribute.EnvironmentAttributes.AMBIENT_LIGHT_COLOR,eye));
        a.brightness=((Double)client.options.gamma().get()).floatValue();
        int sky=attrs.getValue(net.minecraft.world.attribute.EnvironmentAttributes.SKY_COLOR,eye)|0xFF000000;
        return new Lighting(sky,a);
    }
    NativeGuestWorld(Minecraft c,GuestLiveSession session,GuestNativeSeed seed,LocalGuestProfile profile)throws Exception{
        if(!c.isSameThread())throw new IllegalStateException("Wrong thread");
        client=c;this.session=session;
        var spawn=seed.login().commonPlayerSpawnInfo();
        var listener=new ClientPacketListener(c,new Connection(PacketFlow.CLIENTBOUND),NativeClientLevelProbe.cookie(c,new GameProfile(profile.localId(),profile.name())));
        var buffers=new RenderBuffers(1);var state=new GameRenderState();
        features=new FeatureRenderDispatcher(new SubmitNodeStorage(),c.getModelManager(),buffers.bufferSource(),c.getAtlasManager(),buffers.outlineBufferSource(),buffers.crumblingBufferSource(),c.font,state);
        LevelRenderer created=null;
        try{
            created=new LevelRenderer(c,c.getEntityRenderDispatcher(),c.getBlockEntityRenderDispatcher(),buffers,state,features);
            level=new ClientLevel(listener,new ClientLevel.ClientLevelData(Difficulty.NORMAL,seed.login().hardcore(),spawn.isFlat()),spawn.dimension(),spawn.dimensionType(),4,4,created,spawn.isDebug(),spawn.seed(),spawn.seaLevel());
            renderer=created;
            vanillaInventory=new VanillaGuestInventory(c,level,listener);
            entities=new NativeGuestEntities(c,level,buffers,features);
        }catch(RuntimeException|Error ex){if(created!=null)created.close();features.close();throw ex;}
        if(level==c.level||level.getChunkSource()==c.level.getChunkSource()){close();throw new IllegalStateException("Aliased native world");}
    }
    ClientLevel weatherLevel(){return level;}
    int lightningSkyColor(int color){
        // Guest-only visual flash from the actual vanilla spawn packet. Honor the accessibility option.
        if(!entities.lightningFlash()||client.options.hideLightningFlash().get())return color;
        int r=(color>>>16)&255,g=(color>>>8)&255,b=color&255;
        return 0xFF000000|((r+(255-r)*3/5)<<16)|((g+(255-g)*3/5)<<8)|(b+(255-b)*3/5);
    }
    GuestLiveSession session(){return session;}
    int imports(){return imports;}
    int blockUpdates(){return blockUpdates;}
    int lightUpdates(){return lightUpdates;}
    int loadedCount(){return level.getChunkSource().getLoadedChunksCount();}
    BlockState blockAt(BlockPos p){return level.getBlockState(p);}
    private boolean loaded(ChunkPos pos){return level.getChunkSource().getChunk(pos.x(),pos.z(),ChunkStatus.FULL,false)!=null;}
    void tick(GuestLiveSession.View view){
        if(closed||!client.isSameThread()||view==null)throw new IllegalStateException("Native tick unavailable");
        vanillaInventory.sync(session.nativeStacks(),view,session.hotbar());
        vanillaInventory.syncPersonal(session.personalMenu());
        var cache=level.getChunkSource();
        var pos=view.state().pose().position();
        int x=((int)Math.floor(pos.x))>>4,z=((int)Math.floor(pos.z))>>4;
        if(x!=centerX||z!=centerZ){
            centerX=x;centerZ=z;cache.updateViewCenter(x,z);
            for(var it=loaded.iterator();it.hasNext();){var p=it.next();if(Math.abs((long)p.x()-x)>5||Math.abs((long)p.z()-z)>5){cache.drop(p);it.remove();unloads++;}}
        }
        int chunks=0;
        for(int i=0;i<256&&chunks<6;i++){
            var event=session.bridge().poll();if(event==null)break;
            if(event instanceof NativeTerrainBridge.Chunk c){
                chunks++;
                var seed=c.seed();var p=new ChunkPos(seed.x(),seed.z());
                if(Math.abs((long)p.x()-centerX)>5||Math.abs((long)p.z()-centerZ)>5)continue;
                var buf=new FriendlyByteBuf(Unpooled.wrappedBuffer(seed.sections()));
                try{
                    var chunk=cache.replaceWithPacketData(p.x(),p.z(),buf,seed.heightmaps(),output->{});
                    if(chunk==null||buf.isReadable())throw new IllegalStateException("Guest native chunk decode");
                    if(!level.getBlockState(seed.sample()).equals(seed.expected()))throw new IllegalStateException("Guest native block mismatch");
                    loaded.add(p);imports++;
                    var engine=cache.getLightEngine();
                    for(int n=0;n<chunk.getSectionsCount();n++)engine.updateSectionStatus(SectionPos.of(p.x(),level.getMinSectionY()+n,p.z()),chunk.getSection(n).hasOnlyAir());
                    light(c.light());
                }finally{buf.release();}
            }else if(event instanceof NativeTerrainBridge.Forget drop){
                var p=new ChunkPos(drop.x(),drop.z());cache.drop(p);loaded.remove(p);unloads++;
            }else if(event instanceof NativeTerrainBridge.Block b){
                var p=b.pos();var chunk=cache.getChunk(p.getX()>>4,p.getZ()>>4,ChunkStatus.FULL,false);
                if(chunk!=null&&!level.isOutsideBuildHeight(p)){
                    int section=level.getSectionIndex(p.getY());
                    var s=chunk.getSection(section);
                    boolean wasEmpty=s.hasOnlyAir();
                    s.setBlockState(p.getX()&15,p.getY()&15,p.getZ()&15,b.state());
                    if(wasEmpty!=s.hasOnlyAir())cache.getLightEngine().updateSectionStatus(SectionPos.of(p),s.hasOnlyAir());
                    blockUpdates++;
                }
            }else if(event instanceof NativeTerrainBridge.Light l){light(l);}
            else if(event instanceof NativeTerrainBridge.EntityPacket e){entities.accept(e.packet(),view.state().entityId());}
            else if(event instanceof NativeTerrainBridge.Biomes b){
                var p=new ChunkPos(b.x(),b.z());
                if(loaded(p)){
                    var buf=new FriendlyByteBuf(Unpooled.wrappedBuffer(b.data()));
                    try{cache.replaceBiomes(b.x(),b.z(),buf);if(buf.isReadable())throw new IllegalStateException("Guest biome packet trailing bytes");biomeRevision++;}
                    finally{buf.release();}
                    level.environmentAttributes().invalidateTickCache();
                }
            }
            else if(event instanceof NativeTerrainBridge.WeatherSound sound){
                var p=sound.packet();var source=new net.minecraft.world.phys.Vec3(p.getX(),p.getY(),p.getZ());
                // Single shared audio output: do not replay weather audible to P1.
                if(client.player!=null&&client.level!=null&&client.level.dimension().equals(level.dimension())){
                    float range=p.getSound().value().getRange(p.getVolume());
                    double guestDistance=view.state().pose().position().distanceTo(source);
                    if(client.player.position().distanceTo(source)>range&&guestDistance<range&&p.getVolume()>0&&range>0){
                        float volume=(float)(Math.min(1,p.getVolume())*(1-guestDistance/range));
                        var soundInstance=new net.minecraft.client.resources.sounds.SimpleSoundInstance(p.getSound().value().location(),p.getSource(),volume,p.getPitch(),net.minecraft.util.RandomSource.create(p.getSeed()),false,0,net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,0,0,0,true);
                        var result=client.getSoundManager().play(soundInstance);
                        if(result==net.minecraft.client.sounds.SoundEngine.PlayResult.STARTED)weatherAudioRevision++;
                    }
                }
            }
            else if(event instanceof NativeTerrainBridge.Weather w){
                if(w.thunder())level.setThunderLevel(w.level());else level.setRainLevel(w.level());
                if(w.raining()!=null)serverRaining=w.raining();
                weatherRevision++;
                level.environmentAttributes().invalidateTickCache();
            }
            else if(event instanceof NativeTerrainBridge.Time t){
                // The guest wire registry and detached world registry may use distinct holder instances.
                var lookup=level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_CLOCK);
                var clocks=new java.util.HashMap<net.minecraft.core.Holder<net.minecraft.world.clock.WorldClock>,net.minecraft.world.clock.ClockNetworkState>();
                t.clocks().forEach((holder,value)->clocks.put(lookup.getOrThrow(holder.unwrapKey().orElseThrow()),value));
                level.setTimeFromServer(t.gameTime());level.clockManager().handleUpdates(t.gameTime(),clocks);level.environmentAttributes().invalidateTickCache();clockRevision++;
            }
        }
        cache.getLightEngine().runLightUpdates();entities.advanceAnimations();
    }
    private void light(NativeTerrainBridge.Light l){
        var p=new ChunkPos(l.x(),l.z());if(!loaded(p))return;
        var engine=level.getChunkSource().getLightEngine();
        layers(l,LightLayer.SKY,l.sky(),l.emptySky(),l.skyData());
        layers(l,LightLayer.BLOCK,l.block(),l.emptyBlock(),l.blockData());
        engine.setLightEnabled(p,true);lightUpdates++;
    }
    private void layers(NativeTerrainBridge.Light l,LightLayer layer,BitSet data,BitSet empty,List<byte[]> bytes){
        var engine=level.getChunkSource().getLightEngine();int n=0;
        if(data.intersects(empty)||data.cardinality()!=bytes.size()||Math.max(data.length(),empty.length())>engine.getLightSectionCount())throw new IllegalStateException("Invalid native lighting");
        for(int i=0;i<engine.getLightSectionCount();i++){
            if(data.get(i)||empty.get(i))engine.queueSectionData(layer,SectionPos.of(l.x(),engine.getMinLightSection()+i,l.z()),data.get(i)?new DataLayer(bytes.get(n++).clone()):new DataLayer());
        }
    }
    /** Use vanilla model/region/section compiler; require actual nonempty mesh and release native buffers. */
    int compileTerrain(){
        if(closed||!client.isSameThread())throw new IllegalStateException("Native mesh unavailable");
        var model=client.getModelManager();
        var compiler=new SectionCompiler(true,true,model.getBlockStateModelSet(),model.getFluidStateModelSet(),client.getBlockColors(),client.getBlockEntityRenderDispatcher());
        var ordered=new ArrayList<>(loaded);
        ordered.sort(Comparator.comparingLong(p->Math.abs((long)p.x()-centerX)+Math.abs((long)p.z()-centerZ)));
        try(var pack=new SectionBufferBuilderPack()){
            for(var p:ordered){
                var chunk=level.getChunkSource().getChunk(p.x(),p.z(),ChunkStatus.FULL,false);
                if(chunk==null)continue;
                // Start with highest occupied section; do not compile entire world in a single tick.
                for(int i=chunk.getSectionsCount()-1;i>=0;i--){
                    if(chunk.getSection(i).hasOnlyAir())continue;
                    var section=SectionPos.of(p.x(),level.getMinSectionY()+i,p.z());
                    var region=new RenderRegionCache().createRegion(level,section.asLong());
                    if(region==null)continue;
                    var results=compiler.compile(section,region,VertexSorting.DISTANCE_TO_ORIGIN,pack);
                    try{
                        int vertices=results.renderedLayers.values().stream().mapToInt(m->m.drawState().vertexCount()).sum();
                        var solid=results.renderedLayers.get(ChunkSectionLayer.SOLID);
                        if(solid!=null&&solid.drawState().vertexCount()>0){gpuPixels=NativeTerrainDrawProbe.draw(client,solid);return vertices;}
                    }finally{results.release();pack.clearAll();}
                    break;
                }
            }
        }
        return 0;
    }
    List<LiveSplitRenderer.SectionMesh> buildVisibleMeshes(int x,int y,int z,double eyeX,double eyeY,double eyeZ,Map<SectionPos,List<LiveSplitRenderer.SectionMesh>> reusable){
        var sections=new ArrayList<SectionPos>();
        for(var p:loaded){
            if(Math.abs((long)p.x()-x)>2||Math.abs((long)p.z()-z)>2)continue;
            var chunk=level.getChunkSource().getChunk(p.x(),p.z(),ChunkStatus.FULL,false);
            if(chunk==null)continue;
            for(int i=0;i<chunk.getSectionsCount();i++){
                int sy=level.getMinSectionY()+i;
                if(Math.abs((long)sy-y)<=2&&!chunk.getSection(i).hasOnlyAir())sections.add(SectionPos.of(p.x(),sy,p.z()));
            }
        }
        sections.sort(Comparator.comparingLong(s->(long)(s.x()-x)*(s.x()-x)+(long)(s.y()-y)*(s.y()-y)+(long)(s.z()-z)*(s.z()-z)));
        var meshes=new ArrayList<LiveSplitRenderer.SectionMesh>();
        var newlyUploaded=new ArrayList<LiveSplitRenderer.SectionMesh>();
        var model=client.getModelManager();
        var compiler=new SectionCompiler(true,true,model.getBlockStateModelSet(),model.getFluidStateModelSet(),client.getBlockColors(),client.getBlockEntityRenderDispatcher());
        var regions=new RenderRegionCache();
        try(var pack=new SectionBufferBuilderPack()){
            for(var section:sections.subList(0,Math.min(20,sections.size()))){
                var region=regions.createRegion(level,section.asLong());if(region==null)continue;
                var results=compiler.compile(section,region,VertexSorting.byDistance((float)(eyeX-section.x()*16.0),(float)(eyeY-section.y()*16.0),(float)(eyeZ-section.z()*16.0)),pack);
                try{
                    var old=reusable.get(section);
                    if(old!=null)meshes.addAll(old);
                    for(var entry:results.renderedLayers.entrySet()){
                        boolean translucent=entry.getKey()==ChunkSectionLayer.TRANSLUCENT;
                        if(old!=null&&!translucent)continue;
                        var m=LiveSplitRenderer.upload(section,entry.getValue(),translucent);if(m!=null){meshes.add(m);newlyUploaded.add(m);}
                    }
                }finally{results.release();pack.clearAll();}
            }
            return meshes;
        }catch(RuntimeException|Error e){newlyUploaded.forEach(LiveSplitRenderer.SectionMesh::close);throw e;}
    }
    GuestActions.Request useAction(GuestLiveSession.View view){
        if(closed||view==null)return null;
        var pose=view.state().pose();var eye=new net.minecraft.world.phys.Vec3(view.frame().x(),view.frame().y(),view.frame().z());
        double yaw=Math.toRadians(pose.yRot()),pitch=Math.toRadians(pose.xRot());
        var direction=new net.minecraft.world.phys.Vec3(-Math.sin(yaw)*Math.cos(pitch),-Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
        for(double t=0;t<=4.5;t+=.25){var b=BlockPos.containing(eye.add(direction.scale(t)));if(!loaded(new ChunkPos(b.getX()>>4,b.getZ()>>4)))return null;}
        var hit=level.clip(new net.minecraft.world.level.ClipContext(eye,eye.add(direction.scale(4.5)),net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK?GuestActions.Request.use(hit):GuestActions.Request.simple(GuestActions.Kind.USE_AIR);
    }
    GuestMovement.Step planMove(GuestLiveSession.View view,GuestMovement.Input input){
        if(closed||view==null||input==null||!client.isSameThread())return null;
        var base=view.state().pose();var box=GuestMovement.box(base.position()).inflate(1.25,0,1.25);
        int x0=((int)Math.floor(box.minX))>>4,x1=((int)Math.floor(box.maxX))>>4;
        int z0=((int)Math.floor(box.minZ))>>4,z1=((int)Math.floor(box.maxZ))>>4;
        if(box.minY<level.getMinY()||box.maxY>level.getMaxY()+1)return null;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)if(!loaded(new ChunkPos(x,z)))return null;
        return vanillaInventory.planTravel(base,input);
    }
    BlockPos testSample(){
        if(loaded.isEmpty())return null;
        var p=loaded.stream().min(Comparator.comparingLong(v->Math.abs((long)v.x()-centerX)+Math.abs((long)v.z()-centerZ))).orElseThrow();
        return new BlockPos(p.x()*16+8,level.getMinY()+3,p.z()*16+8);
    }
    @Override public void close(){
        if(closed)return;closed=true;
        try{
            for(var p:loaded)level.getChunkSource().drop(p);
            loaded.clear();
            net.minecraftforge.event.ForgeEventFactory.onLevelUnload(level);
        }finally{try{entities.close();}finally{try{vanillaInventory.close();}finally{try{renderer.close();}finally{features.close();}}}}
    }
}
