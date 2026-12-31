package com.abto.gametest;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.ticks.ProtoChunkTicks;
import net.minecraft.world.ticks.TickPriority;
import net.minecraft.world.ticks.SavedTick;

/** Test-only finite-source rules, using actual native configured features.
 * No reference to ServerLevel is held or returned by the private feature view.
 */
final class NativeFeaturesPrototype {
    record Base(Map<Long,LevelChunkSection[]> chunks,int minY,int height,RegistryAccess registries,boolean skylight,Object context) {
        Base{chunks=Map.copyOf(chunks);}
        Base(Map<Long,LevelChunkSection[]> chunks,int minY,int height,RegistryAccess registries,boolean skylight){this(chunks,minY,height,registries,skylight,new Object());}
        LevelChunkSection[] sections(int x,int z){
            var value=chunks.get(ChunkPos.pack(x,z));if(value==null)throw new IllegalStateException("missing finite base "+x+","+z);return value;
        }
        BlockState get(BlockPos p){
            if(p.getY()<minY||p.getY()>=minY+height)return Blocks.VOID_AIR.defaultBlockState();
            return sections(p.getX()>>4,p.getZ()>>4)[(p.getY()-minY)>>4].getBlockState(p.getX()&15,p.getY()&15,p.getZ()&15);
        }
    }
    record Write(int sourceX,int sourceZ,BlockState state){}
    // Relative intents only: never schedule into the authoritative world's queues.
    record TickIntent(BlockPos pos,Object type,int delay,TickPriority priority){}
    record Result(Map<BlockPos,Write> writes,List<TickIntent> ticks,int successfulTrees,int successfulOres,int privateChunks,long elapsedNanos){}
    record Target(Map<BlockPos,Write> writes,List<TickIntent> ticks){}
    // A target needs sources within two chunks: one for source reach, plus six
    // blocks of leaf-distance support. Those sources need CARVERS bases within
    // three chunks. Neither phase asks for another target's decorated result.
    // Experiment precondition: CARVERS bases contain no leaf-distance blocks
    // or leaf-decay preventers. The GameTest checks this before any assembly.
    static Target assemble(Base base,ChunkPos target,List<Result> sources){
        var merged=new HashMap<BlockPos,Write>();
        for(var source:sources)source.writes.forEach((p,w)->merged.merge(p,w,NativeFeaturesPrototype::winner));
        var distance=new HashMap<BlockPos,Integer>();var pending=new ArrayDeque<BlockPos>();
        for(var e:merged.entrySet())if(e.getValue().state.is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY)){distance.put(e.getKey(),0);pending.add(e.getKey());}
        while(!pending.isEmpty()){
            var p=pending.removeFirst();int next=distance.get(p)+1;if(next>=7)continue;
            for(var direction:Direction.values()){
                var neighbor=p.relative(direction);var value=merged.get(neighbor);
                if(value!=null&&value.state.hasProperty(LeavesBlock.DISTANCE)&&next<distance.getOrDefault(neighbor,7)){
                    distance.put(neighbor,next);pending.addLast(neighbor);
                }
            }
        }
        var result=new HashMap<BlockPos,Write>();
        merged.forEach((p,w)->{
            if(p.getX()>>4!=target.x()||p.getZ()>>4!=target.z())return;
            var state=w.state;if(state.hasProperty(LeavesBlock.DISTANCE))state=state.setValue(LeavesBlock.DISTANCE,distance.getOrDefault(p,7));
            result.put(p,new Write(w.sourceX,w.sourceZ,state));
        });
        // Losing proposals may have scheduled ticks for a block that no longer
        // exists. Resolve against final state, not against source-local state.
        record TickKey(BlockPos pos,Object type){}
        var ticks=new HashMap<TickKey,TickIntent>();
        for(var source:sources)for(var tick:source.ticks){
            var p=tick.pos;if(p.getX()>>4!=target.x()||p.getZ()>>4!=target.z())continue;
            var write=result.get(p);var state=write==null?base.get(p):write.state;
            boolean matches=tick.type instanceof net.minecraft.world.level.block.Block b?state.is(b):state.getFluidState().getType()==tick.type;
            if(matches)ticks.merge(new TickKey(p,tick.type),tick,(a,b)->a.delay<b.delay||(a.delay==b.delay&&a.priority.getValue()<=b.priority.getValue())?a:b);
        }
        var sorted=new ArrayList<>(ticks.values());
        sorted.sort(Comparator.comparingInt(TickIntent::delay).thenComparingInt(t->t.priority.getValue())
            .thenComparingInt(t->t.pos.getY()).thenComparingInt(t->t.pos.getZ()).thenComparingInt(t->t.pos.getX()).thenComparing(NativeFeaturesPrototype::tickType));
        return new Target(Map.copyOf(result),List.copyOf(sorted));
    }
    static String tickType(TickIntent tick){
        return tick.type instanceof net.minecraft.world.level.block.Block b?"block/"+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b)
            :"fluid/"+net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey((net.minecraft.world.level.material.Fluid)tick.type);
    }
    static ProtoChunk materialize(Base base,ChunkPos pos,Target target){
        var blocks=new ArrayList<SavedTick<net.minecraft.world.level.block.Block>>();
        var fluids=new ArrayList<SavedTick<net.minecraft.world.level.material.Fluid>>();
        for(var tick:target.ticks){
            checkTarget(base,pos,tick.pos);
            if(tick.type instanceof net.minecraft.world.level.block.Block b)blocks.add(new SavedTick<>(b,tick.pos,tick.delay,tick.priority));
            else fluids.add(new SavedTick<>((net.minecraft.world.level.material.Fluid)tick.type,tick.pos,tick.delay,tick.priority));
        }
        var chunk=new ProtoChunk(pos,UpgradeData.EMPTY,Arrays.stream(base.sections(pos.x(),pos.z())).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new),
            ProtoChunkTicks.load(blocks),ProtoChunkTicks.load(fluids),LevelHeightAccessor.create(base.minY,base.height),PalettedContainerFactory.create(base.registries),null);
        target.writes.forEach((p,w)->{checkTarget(base,pos,p);chunk.setBlockState(p,w.state,19);});
        Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));return chunk;
    }
    private static void checkTarget(Base base,ChunkPos pos,BlockPos p){
        if(p.getX()>>4!=pos.x()||p.getZ()>>4!=pos.z()||p.getY()<base.minY||p.getY()>=base.minY+base.height)throw new IllegalArgumentException("target write/tick outside private chunk");
    }
    private static int kind(Write w){return w.state.is(BlockTags.LOGS)?2:w.state.is(BlockTags.LEAVES)?1:0;}
    static Write winner(Write a,Write b){
        int order=Integer.compare(kind(a),kind(b));if(order==0)order=Integer.compare(a.sourceX,b.sourceX);if(order==0)order=Integer.compare(a.sourceZ,b.sourceZ);return order>=0?a:b;
    }
    static Result source(Base base,long seed,int x,int z){
        return source(base,seed,x,z,!Boolean.getBoolean("abto.featureMapReads"));
    }
    static Result source(Base base,long seed,int x,int z,boolean indexed){
        long started=System.nanoTime();var scratch=new Scratch(base,seed,x,z,indexed);int trees=0,ores=0;
        var registry=base.registries.lookupOrThrow(Registries.CONFIGURED_FEATURE);
        for(int feature=0;feature<2;feature++){
            var random=RandomSource.create(mix(seed^mix(x)^Long.rotateLeft(mix(z),29)^mix(feature)));
            var definition=registry.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,Identifier.withDefaultNamespace(feature==0?"oak":"birch"))).value();
            int edgeStart=random.nextInt(64);
            for(int search=0;search<64;search++){
                int edge=(edgeStart+search)&63;
                int lx=edge<16?edge:edge<32?15:edge<48?47-edge:0;
                int lz=edge<16?0:edge<32?edge-16:edge<48?15:63-edge;
                int bx=x*16+lx,bz=z*16+lz,y=scratch.height(Heightmap.Types.OCEAN_FLOOR_WG,bx,bz);
                var below=scratch.block(new BlockPos(bx,y-1,bz));
                if(!below.is(Blocks.GRASS_BLOCK)&&!below.is(Blocks.DIRT))continue;
                if(place(definition,scratch,random,new BlockPos(bx,y,bz)))trees++;
                break;
            }
        }
        var ore=registry.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,Identifier.withDefaultNamespace("ore_iron"))).value();
        for(int feature=0;feature<6;feature++){
            var random=RandomSource.create(mix(seed^mix(x)^Long.rotateLeft(mix(z),29)^mix(256+feature)));
            int y=Math.min(base.minY+base.height-8,base.minY+16+feature*16);
            if(place(ore,scratch,random,new BlockPos(x*16+15,y,z*16+random.nextInt(16))))ores++;
        }
        return new Result(scratch.diff(),List.copyOf(scratch.ticks),trees,ores,scratch.chunks.size(),System.nanoTime()-started);
    }
    // Optional narrower contract, checked before publishing any proposal. Never
    // clip a tree or silently omit an unsupported feature's distant writes.
    static Result boundedSource(Base base,long seed,int x,int z){
        var result=source(base,seed,x,z);validateFootprint(result,x,z);return result;
    }
    static void validateFootprint(Result result,int x,int z){
        for(var p:result.writes.keySet())checkFootprint(p,x,z);
        for(var tick:result.ticks)checkFootprint(tick.pos,x,z);
    }
    private static void checkFootprint(BlockPos p,int x,int z){
        long minX=(long)x*16,minZ=(long)z*16;
        if(p.getX()<minX-8||p.getX()>minX+23||p.getZ()<minZ-8||p.getZ()>minZ+23)throw new IllegalStateException("native feature exceeds compact 8-block write/tick reach: "+p+" source="+x+","+z);
    }
    private static boolean place(ConfiguredFeature<?,?> feature,Scratch scratch,RandomSource random,BlockPos origin){
        // These selected feature implementations never consult ChunkGenerator.
        // A future unsupported implementation fails rather than accessing a live one.
        return feature.place(scratch.view,null,random,origin);
    }
    private static long mix(long v){v=(v^(v>>>30))*0xbf58476d1ce4e5b9L;v=(v^(v>>>27))*0x94d049bb133111ebL;return v^(v>>>31);}

    static final class Scratch implements InvocationHandler {
        final Base base;final long seed;final int x,z;final WorldGenLevel view;final RandomSource auxiliaryRandom;
        final Map<Long,ProtoChunk> chunks=new HashMap<>();
        // Source lifetime only, referencing the already frozen base and private
        // copies. No new terrain copies, history, global lookup or disk storage.
        private final ProtoChunk[] localChunks;
        private final LevelChunkSection[][] localSections;
        final List<TickIntent> ticks=new ArrayList<>();
        Scratch(Base base,long seed,int x,int z){
            this(base,seed,x,z,!Boolean.getBoolean("abto.featureMapReads"));
        }
        Scratch(Base base,long seed,int x,int z,boolean indexed){
            this.base=base;this.seed=seed;this.x=x;this.z=z;
            localChunks=indexed?new ProtoChunk[9]:null;
            localSections=indexed?new LevelChunkSection[9][]:null;
            // Shape updates require world randomness. Keep that stream local to
            // this source so neither task order nor authority RNG can affect it.
            auxiliaryRandom=RandomSource.create(mix(seed^mix(x)^Long.rotateLeft(mix(z),29)^0x64df759ac1372b85L));
            view=(WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},this);
        }
        private int index(int cx,int cz){
            long dx=(long)cx-x,dz=(long)cz-z;
            if(dx< -1||dx>1||dz< -1||dz>1)throw new IllegalStateException("native feature exceeded source halo: "+cx+","+cz+" source="+x+","+z);
            return ((int)dx+1)*3+(int)dz+1;
        }
        private void bounds(int cx,int cz){index(cx,cz);}
        private LevelChunkSection[] sections(int slot,int cx,int cz){
            var value=localSections[slot];
            if(value==null)localSections[slot]=value=base.sections(cx,cz);
            return value;
        }
        private ProtoChunk copy(int cx,int cz,LevelChunkSection[] sections){
            return new ProtoChunk(new ChunkPos(cx,cz),UpgradeData.EMPTY,
                Arrays.stream(sections).map(LevelChunkSection::copy).toArray(LevelChunkSection[]::new),new ProtoChunkTicks<>(),new ProtoChunkTicks<>(),
                LevelHeightAccessor.create(base.minY,base.height),PalettedContainerFactory.create(base.registries),null);
        }
        private ProtoChunk chunk(int cx,int cz){
            int slot=index(cx,cz);
            if(localChunks==null)return chunks.computeIfAbsent(ChunkPos.pack(cx,cz),ignored->copy(cx,cz,base.sections(cx,cz)));
            var chunk=localChunks[slot];
            if(chunk==null){
                chunk=copy(cx,cz,sections(slot,cx,cz));
                chunks.put(ChunkPos.pack(cx,cz),chunk);localChunks[slot]=chunk;
            }
            return chunk;
        }
        BlockState block(BlockPos pos){
            int cx=pos.getX()>>4,cz=pos.getZ()>>4,slot=index(cx,cz);
            if(localChunks==null){var copy=chunks.get(ChunkPos.pack(cx,cz));return copy==null?base.get(pos):copy.getBlockState(pos);}
            var copy=localChunks[slot];if(copy!=null)return copy.getBlockState(pos);
            // Keep native copy reads separate: wholly-air sections and out-of-
            // height positions have different semantics in ChunkAccess vs Base.
            if(pos.getY()<base.minY||pos.getY()>=base.minY+base.height)return Blocks.VOID_AIR.defaultBlockState();
            return sections(slot,cx,cz)[(pos.getY()-base.minY)>>4].getBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15);
        }
        int height(Heightmap.Types type,int bx,int bz){
            var pos=new BlockPos.MutableBlockPos();
            for(int y=base.minY+base.height-1;y>=base.minY;y--)if(type.isOpaque().test(block(pos.set(bx,y,bz))))return y+1;
            return base.minY;
        }
        Map<BlockPos,Write> diff(){
            boolean skipUniform=!Boolean.getBoolean("abto.featureFullDiffScan"); // test-only A/B control
            var result=new HashMap<BlockPos,Write>();
            for(var entry:chunks.entrySet()){
                var copy=entry.getValue();var pos=copy.getPos();var original=base.sections(pos.x(),pos.z());
                for(int s=0;s<original.length;s++){
                    var before=original[s];var after=copy.getSection(s);var only=before.getBlockState(0,0,0);
                    // Palette membership is conservative: stale entries merely
                    // fall back to scanning. Do not use hasOnlyAir(), since AIR,
                    // CAVE_AIR and VOID_AIR are different canonical states.
                    if(skipUniform&&!before.maybeHas(state->state!=only)&&!after.maybeHas(state->state!=only))continue;
                    for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                        var value=after.getBlockState(x,y,z);
                        if(value!=before.getBlockState(x,y,z))result.put(new BlockPos(pos.getMinBlockX()+x,base.minY+s*16+y,pos.getMinBlockZ()+z),new Write(this.x,this.z,value));
                    }
                }
                if(!copy.getBlockEntitiesPos().isEmpty())throw new IllegalStateException("unsupported native feature block entities");
            }
            return Map.copyOf(result);
        }
        @SuppressWarnings("unchecked") public Object invoke(Object proxy,Method method,Object[] supplied)throws Throwable {
            Object[] args=supplied==null?new Object[0]:supplied;
            return switch(method.getName()){
                case "toString"->"ABTO private native-feature view";
                case "hashCode"->System.identityHashCode(proxy);
                case "equals"->proxy==args[0];
                case "getSeed"->seed;
                case "getRandom"->auxiliaryRandom;
                case "getMinY"->base.minY;
                case "getHeight"->args.length==0?base.height:height((Heightmap.Types)args[0],(int)args[1],(int)args[2]);
                case "registryAccess"->base.registries;
                case "isClientSide"->false;
                case "getBlockState"->block((BlockPos)args[0]);
                case "getFluidState"->block((BlockPos)args[0]).getFluidState();
                case "isStateAtPosition"->((Predicate<BlockState>)args[1]).test(block((BlockPos)args[0]));
                case "isFluidAtPosition"->((Predicate<net.minecraft.world.level.material.FluidState>)args[1]).test(block((BlockPos)args[0]).getFluidState());
                case "ensureCanWrite"->{var p=(BlockPos)args[0];bounds(p.getX()>>4,p.getZ()>>4);yield p.getY()>=base.minY&&p.getY()<base.minY+base.height;}
                case "hasChunk"->{bounds((int)args[0],(int)args[1]);yield true;}
                case "getChunk"->{if(args[0] instanceof BlockPos p)yield chunk(p.getX()>>4,p.getZ()>>4);yield chunk((int)args[0],(int)args[1]);}
                case "setBlock"->{var p=(BlockPos)args[0];var state=(BlockState)args[1];if(state.hasBlockEntity())throw new IllegalStateException("unsupported feature block entity");chunk(p.getX()>>4,p.getZ()>>4).setBlockState(p,state,(int)args[2]);yield true;}
                case "scheduleTick"->{
                    var p=((BlockPos)args[0]).immutable();bounds(p.getX()>>4,p.getZ()>>4);
                    if(!(args[1] instanceof net.minecraft.world.level.block.Block)&&!(args[1] instanceof net.minecraft.world.level.material.Fluid))throw new IllegalStateException("unsupported tick type");
                    ticks.add(new TickIntent(p,args[1],(int)args[2],args.length==4?(TickPriority)args[3]:TickPriority.NORMAL));yield null;
                }
                // Never return the authority world, entity registry, time or tick queues.
                case "getLevel","getServer","getChunkSource","getLevelData","addFreshEntity"->throw new IllegalStateException("native prototype disallows "+method.getName());
                default->{if(method.isDefault())yield InvocationHandler.invokeDefault(proxy,method,args);throw new IllegalStateException("unsupported native feature access: "+method);}
            };
        }
    }
}
