/*
 * The MIT License (MIT)
 *
 * Copyright (c) 2021-2026 ishland
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package com.abto.minecraft.density;

import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.concurrent.atomic.LongAdder;
import com.abto.minecraft.mixin.RangeChoiceAccess;
import com.abto.minecraft.mixin.IntervalSelectAccess;
import com.abto.minecraft.mixin.FindTopSurfaceAccess;
import com.abto.minecraft.mixin.NoiseDensityAccess;
import com.abto.minecraft.mixin.Cache2DAccess;
import com.abto.minecraft.mixin.CacheOnceAccess;
import com.abto.minecraft.mixin.InterpolationContextAccess;
import com.abto.minecraft.mixin.ShiftDensityAccess;
import com.abto.minecraft.mixin.ShiftedNoiseAccess;
import com.abto.minecraft.mixin.GradientDensityAccess;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

/** Bounded arithmetic/branch/noise compiler. Native noise sampling, caches and bulk order remain.
 * Inspired by C2ME's DFC binary JVM emitters; this is not the complete upstream compiler.
 */
public final class DensityCompiler {
    private DensityCompiler() {}
    private static final int MAX_TEMPLATES=256,MAX_NODES=512;
    private static final Map<TemplateKey,Evaluation> TEMPLATES=new LinkedHashMap<>(32,.75f,true);
    private static final String DF=Type.getInternalName(DensityFunction.class),FC=Type.getInternalName(DensityFunction.FunctionContext.class),CP=Type.getInternalName(DensityFunction.ContextProvider.class);
    private static final String EVAL=Type.getInternalName(Evaluation.class),SELF=Type.getInternalName(DensityCompiler.class)+"$Expression",SCRATCH=Type.getInternalName(Scratch.class);
    private static final String SINGLE="([L"+DF+";L"+FC+";)D",BULK="([D[L"+DF+";L"+CP+";)V";
    private static final LongAdder compiled=new LongAdder(),bound=new LongAdder(),ranges=new LongAdder(),noiseNodes=new LongAdder(),intervals=new LongAdder(),surfaces=new LongAdder(),interpolators=new LongAdder();
    public static long compiledTemplates(){return compiled.sum();}
    public static long boundFunctions(){return bound.sum();}
    public static long boundRangeNodes(){return ranges.sum();}
    public static long boundNoiseNodes(){return noiseNodes.sum();}
    public static long boundIntervalNodes(){return intervals.sum();}
    public static long boundSurfaceNodes(){return surfaces.sum();}
    public static long boundInterpolatorNodes(){return interpolators.sum();}
    private static final LongAdder interpolationArrays=new LongAdder();
    public static void recordInterpolatorArrayBinding(){interpolationArrays.increment();}
    public static long boundInterpolatorArrays(){return interpolationArrays.sum();}
    private static final LongAdder caches2D=new LongAdder();
    public static long boundCache2DNodes(){return caches2D.sum();}
    private static final LongAdder cachesOnce=new LongAdder();
    public static long boundCacheOnceNodes(){return cachesOnce.sum();}
    private static final LongAdder fixedBounds=new LongAdder();
    public static long boundFixedLimits(){return fixedBounds.sum();}
    public interface Evaluation {
        double compute(DensityFunction[] functions,DensityFunction.FunctionContext context);
        void fill(double[] output,DensityFunction[] functions,DensityFunction.ContextProvider provider);
    }
    private sealed interface TemplateKey permits Node,UnaryTemplate {}
    private record UnaryTemplate(Node root) implements TemplateKey {}
    private record Node(String op,Node left,Node right,long bits,int binding,int bound,Node third,long extra) implements TemplateKey {
        Node(String op,Node left,Node right,long bits,int binding,int bound){this(op,left,right,bits,binding,bound,null,0);}
    }
    private record Function(DensityFunction original,DensityFunction[] functions,Evaluation evaluation) implements DensityFunction {
        @Override public double compute(FunctionContext context){return evaluation.compute(functions,context);}
        @Override public void fillArray(double[] output,ContextProvider provider){
            int mark=Scratch.mark();try{evaluation.fill(output,functions,provider);}finally{Scratch.rewind(mark);}
        }
        @Override public DensityFunction mapChildren(Visitor visitor){return original.mapChildren(visitor);}
        @Override public double minValue(){return original.minValue();}
        @Override public double maxValue(){return original.maxValue();}
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec(){return original.codec();}
    }
    /** A typed, instance-bound sampler field for generated scalar code. Native bulk
     * calls still receive the original function, preserving context-provider behavior.
     */
    public static final class NoiseBinding implements DensityFunction {
        public final NoiseHolder noise;
        private final DensityFunction original;
        private NoiseBinding(DensityFunction original,NoiseHolder noise){this.original=original;this.noise=noise;}
        public double compute(FunctionContext context){return original.compute(context);}
        public void fillArray(double[] output,ContextProvider provider){original.fillArray(output,provider);}
        public DensityFunction mapChildren(Visitor visitor){return original.mapChildren(visitor);}
        public double minValue(){return original.minValue();}public double maxValue(){return original.maxValue();}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return original.codec();}
    }
    private static final LongAdder noiseLeafSamples=new LongAdder();
    public static long executedNoiseLeafSamples(){return noiseLeafSamples.sum();}
    /** Small native noise operands occur at cache/interpolator construction boundaries.
     * Compile their scalar entry without altering native fill/provider identities.
     * Separate record keeps the default Function.compute free of experiment checks.
     */
    private record NoiseLeafFunction(DensityFunction original,DensityFunction[] functions,Evaluation evaluation) implements DensityFunction {
        public double compute(FunctionContext context){noiseLeafSamples.increment();return evaluation.compute(functions,context);}
        public void fillArray(double[] output,ContextProvider provider){original.fillArray(output,provider);}
        public DensityFunction mapChildren(Visitor visitor){return original.mapChildren(visitor);}
        public double minValue(){return original.minValue();}public double maxValue(){return original.maxValue();}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return original.codec();}
    }
    /** Only the actual owner provider may use the fast scalar entry in bulk.
     * Arbitrary providers still see the original native function identity.
     */
    public static final class InterpolatorBinding implements DensityFunction {
        private final DensityFunction original;
        private final CompiledInterpolator fast;
        private InterpolatorBinding(DensityFunction original){this.original=original;this.fast=(CompiledInterpolator)original;}
        public double compute(FunctionContext context){return fast.abto$computeInterpolated(context);}
        public void fillArray(double[] output,ContextProvider provider){
            if(fast.abto$canFillInterpolated(provider))provider.fillAllDirectly(output,this);
            else original.fillArray(output,provider);
        }
        public DensityFunction mapChildren(Visitor visitor){return original.mapChildren(visitor);}
        public double minValue(){return original.minValue();}public double maxValue(){return original.maxValue();}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return original.codec();}
    }
    /** Public for independent parity tests; callers must supply a generation worker. */
    public static DensityFunction compile(DensityFunction input) {
        return compile(input,Boolean.getBoolean("abto.experimentalCache2DCompiler"));
    }
    /** Explicit immutable option for isolated comparisons; no global flag mutation. */
    public static DensityFunction compile(DensityFunction input,boolean compileCache2D) {
        return compile(input,compileCache2D,Boolean.getBoolean("abto.experimentalFixedDensityBounds"));
    }
    public static DensityFunction compile(DensityFunction input,boolean compileCache2D,boolean compileFixedBounds) {
        return compile(input,compileCache2D,compileFixedBounds,Boolean.getBoolean("abto.experimentalCacheOnceCompiler"));
    }
    public static DensityFunction compile(DensityFunction input,boolean compileCache2D,boolean compileFixedBounds,boolean compileCacheOnce) {
        return compile(input,compileCache2D,compileFixedBounds,compileCacheOnce,Boolean.getBoolean("abto.experimentalBulkUnary"));
    }
    /** The extra option is part of the template key; opposite modes cannot share generated fill code. */
    public static DensityFunction compile(DensityFunction input,boolean compileCache2D,boolean compileFixedBounds,boolean compileCacheOnce,boolean fuseBulkUnary) {
        return compile(input,compileCache2D,compileFixedBounds,compileCacheOnce,fuseBulkUnary,Boolean.getBoolean("abto.experimentalNoiseLeafCompiler"));
    }
    public static DensityFunction compile(DensityFunction input,boolean compileCache2D,boolean compileFixedBounds,boolean compileCacheOnce,boolean fuseBulkUnary,boolean compileNoiseLeaves) {
        if(input instanceof Function||input instanceof NoiseLeafFunction||SplineCompiler.isCompiled(input))return input;
        if(input instanceof DensityFunctions.Spline spline)return SplineCompiler.compile(spline);
        var parser=new Parser(compileCache2D,compileFixedBounds,compileCacheOnce);Node root;
        try{root=parser.parse(input,0);}catch(TooLarge ignored){return input;}
        boolean noiseLeaf=parser.operations<3&&compileNoiseLeaves&&parser.noises>0;
        if(parser.operations<3&&!noiseLeaf)return input;
        Evaluation code;
        TemplateKey key=fuseBulkUnary?new UnaryTemplate(root):root;
        synchronized(TEMPLATES){
            code=TEMPLATES.get(key);
            if(code==null){
                code=generate(root,fuseBulkUnary);TEMPLATES.put(key,code);compiled.increment();
                if(TEMPLATES.size()>MAX_TEMPLATES)TEMPLATES.remove(TEMPLATES.keySet().iterator().next());
            }
        }
        var functions=parser.bindings.toArray(DensityFunction[]::new);
        bound.increment();ranges.add(parser.ranges);noiseNodes.add(parser.noises);intervals.add(parser.intervals);surfaces.add(parser.surfaces);interpolators.add(parser.interpolators);caches2D.add(parser.caches2D);cachesOnce.add(parser.cachesOnce);fixedBounds.add(parser.fixedBounds);return noiseLeaf?new NoiseLeafFunction(input,functions,code):new Function(input,functions,code);
    }
    public static boolean isCompiled(DensityFunction function){return function instanceof Function||function instanceof NoiseLeafFunction||SplineCompiler.isCompiled(function);}
    private static final class TooLarge extends RuntimeException {}
    private static final class Parser {
        private final boolean compileCache2D,compileFixedBounds,compileCacheOnce;
        Parser(boolean compileCache2D,boolean compileFixedBounds,boolean compileCacheOnce){
            this.compileCache2D=compileCache2D;this.compileFixedBounds=compileFixedBounds;this.compileCacheOnce=compileCacheOnce;
            this.stableLimits=compileFixedBounds?new IdentityHashMap<>():null;
        }
        private final List<DensityFunction> bindings=new ArrayList<>();
        private final IdentityHashMap<DensityFunction,Integer> indices=new IdentityHashMap<>();
        private final IdentityHashMap<DensityFunction,Boolean> stableLimits;
        int nodes,operations,ranges,noises,intervals,surfaces,interpolators,caches2D,cachesOnce,fixedBounds,limitVisits;
        /** Exact native types only: a custom bound may change, throw or have side effects.
         * Cached record bounds are immutable even when the record's operand is not.
         * Delegating wrappers require a recursively proven immutable operand.
         * This parser-local proof retains no world graph after compilation.
         */
        boolean stableLimits(DensityFunction value,int depth){
            if(depth>64)return false;
            Boolean known=stableLimits.get(value);if(known!=null)return known;
            if(++limitVisits>MAX_NODES)return false;
            stableLimits.put(value,false);
            boolean stable;
            if(value instanceof Function f)stable=stableLimits(f.original,depth+1);
            else stable=switch(value.getClass().getName()){
                case "net.minecraft.world.level.levelgen.DensityFunctions$Constant",
                     "net.minecraft.world.level.levelgen.DensityFunctions$Clamp",
                     "net.minecraft.world.level.levelgen.DensityFunctions$Mapped",
                     "net.minecraft.world.level.levelgen.DensityFunctions$Ap2",
                     "net.minecraft.world.level.levelgen.DensityFunctions$MulOrAdd"->true;
                case "net.minecraft.world.level.levelgen.DensityFunctions$RangeChoice"->
                    value instanceof RangeChoiceAccess r&&stableLimits(r.abto$whenInRange(),depth+1)&&stableLimits(r.abto$whenOutOfRange(),depth+1);
                case "net.minecraft.world.level.levelgen.DensityFunctions$Marker"->
                    value instanceof DensityFunctions.MarkerOrMarked marker&&
                        ((marker.type()!=null&&((Enum<?>)marker.type()).name().equals("BlendDensity"))||stableLimits(marker.wrapped(),depth+1));
                case "net.minecraft.world.level.levelgen.NoiseChunk$Cache2D",
                     "net.minecraft.world.level.levelgen.NoiseChunk$CacheOnce",
                     "net.minecraft.world.level.levelgen.NoiseChunk$CacheAllInCell",
                     "net.minecraft.world.level.levelgen.NoiseChunk$FlatCache",
                     "net.minecraft.world.level.levelgen.NoiseChunk$NoiseInterpolator"->
                    value instanceof DensityFunctions.MarkerOrMarked marker&&stableLimits(marker.wrapped(),depth+1);
                default->false;
            };
            stableLimits.put(value,stable);return stable;
        }
        int bind(DensityFunction value){return indices.computeIfAbsent(value,key->{bindings.add(key);return bindings.size()-1;});}
        int noiseBinding(DensityFunction value,DensityFunction.NoiseHolder noise){int id=bind(value);if(!(bindings.get(id) instanceof NoiseBinding))bindings.set(id,new NoiseBinding(value,noise));return id;}
        Node constant(double value){if(++nodes>MAX_NODES)throw new TooLarge();return new Node("CONST",null,null,Double.doubleToRawLongBits(value),0,0);}
        Node parse(DensityFunction value,int depth){
            if(++nodes>MAX_NODES||depth>64)throw new TooLarge();
            if(value instanceof Function f)value=f.original;
            else if(value instanceof NoiseLeafFunction f)value=f.original;
            if(value instanceof DensityFunctions.Spline spline){
                var compiled=SplineCompiler.compile(spline);
                if(compiled!=spline)operations+=3;
                return new Node("LEAF",null,null,0,bind(compiled),0);
            }
            String type=value.getClass().getName();
            if(compileCacheOnce&&value instanceof CacheOnceAccess cache&&type.equals("net.minecraft.world.level.levelgen.NoiseChunk$CacheOnce")){
                operations++;cachesOnce++;
                return new Node("CACHE_ONCE",parse(cache.abto$onceInput(),depth+1),null,0,bind(value),0);
            }
            if(compileCache2D&&value instanceof Cache2DAccess cache&&type.equals("net.minecraft.world.level.levelgen.NoiseChunk$Cache2D")){
                operations++;caches2D++;
                return new Node("CACHE_2D",parse(cache.abto$cacheInput(),depth+1),null,0,bind(value),0);
            }
            if(value instanceof CompiledInterpolator&&type.equals("net.minecraft.world.level.levelgen.NoiseChunk$NoiseInterpolator")){
                operations++;interpolators++;
                int id=bind(value);if(!(bindings.get(id) instanceof InterpolatorBinding))bindings.set(id,new InterpolatorBinding(value));
                return new Node("INTERPOLATOR",null,null,0,id,0);
            }
            if(type.equals("net.minecraft.world.level.levelgen.DensityFunctions$Constant"))return new Node("CONST",null,null,Double.doubleToRawLongBits(value.minValue()),0,0);
            if(value instanceof NoiseDensityAccess noise){
                operations++;noises++;
                return new Node("NOISE",null,null,Double.doubleToRawLongBits(noise.abto$xzScale()),noiseBinding(value,noise.abto$noise()),0,null,Double.doubleToRawLongBits(noise.abto$yScale()));
            }
            if(value instanceof ShiftDensityAccess shift){
                operations++;noises++;
                String kind=type.endsWith("$ShiftA")?"SHIFT_A":type.endsWith("$ShiftB")?"SHIFT_B":"SHIFT";
                return new Node(kind,null,null,0,noiseBinding(value,shift.abto$offsetNoise()),0);
            }
            if(value instanceof ShiftedNoiseAccess noise){
                operations++;noises++;
                return new Node("SHIFTED",parse(noise.abto$shiftX(),depth+1),parse(noise.abto$shiftY(),depth+1),Double.doubleToRawLongBits(noise.abto$xzScale()),noiseBinding(value,noise.abto$noise()),0,parse(noise.abto$shiftZ(),depth+1),Double.doubleToRawLongBits(noise.abto$yScale()));
            }
            if(value instanceof GradientDensityAccess gradient){
                operations++;
                return new Node("GRADIENT",constant(gradient.abto$fromY()),constant(gradient.abto$toY()),Double.doubleToRawLongBits(gradient.abto$toValue()),bind(value),0,constant(gradient.abto$fromValue()),0);
            }
            if(value instanceof FindTopSurfaceAccess surface&&surface.abto$cellHeight()>0){
                operations+=3;surfaces++;
                return new Node("TOP",parse(surface.abto$upperBound(),depth+1),parse(surface.abto$density(),depth+1),surface.abto$lowerBound(),bind(value),0,null,surface.abto$cellHeight());
            }
            if(value instanceof RangeChoiceAccess range){
                operations++;ranges++;
                return new Node("RANGE",parse(range.abto$input(),depth+1),parse(range.abto$whenInRange(),depth+1),
                    Double.doubleToRawLongBits(range.abto$minInclusive()),0,0,parse(range.abto$whenOutOfRange(),depth+1),Double.doubleToRawLongBits(range.abto$maxExclusive()));
            }
            if(value instanceof IntervalSelectAccess select){
                var thresholds=select.abto$thresholds();var functions=select.abto$functions();
                boolean ordered=thresholds.size()>0&&thresholds.size()<=64&&functions.size()==thresholds.size()+1;
                for(int i=1;ordered&&i<thresholds.size();i++)ordered=Double.compare(thresholds.getDouble(i-1),thresholds.getDouble(i))<=0;
                // Native codec requires ordered thresholds. Preserve the linear
                // native path for malformed/directly constructed mod expressions.
                if(ordered){
                    operations++;intervals++;
                    Node input=parse(select.abto$input(),depth+1);
                    Node choices=parse(functions.getLast(),depth+1);
                    for(int i=thresholds.size()-1;i>=0;i--){
                        if(++nodes>MAX_NODES)throw new TooLarge();
                        choices=new Node("INTERVAL_CASE",parse(functions.get(i),depth+1),choices,Double.doubleToRawLongBits(thresholds.getDouble(i)),0,0);
                    }
                    return new Node("INTERVAL",input,choices,0,0,0);
                }
            }
            if(value instanceof DensityFunctions.TwoArgumentSimpleFunction pair&&(type.endsWith("DensityFunctions$Ap2")||type.endsWith("DensityFunctions$MulOrAdd"))){
                operations++;
                if(type.endsWith("$MulOrAdd")){
                    // Vanilla evaluates input FIRST and does NOT short-circuit multiplication by zero.
                    double constant=pair.argument1().minValue();
                    return new Node("C"+pair.type().name(),parse(pair.argument2(),depth+1),null,Double.doubleToRawLongBits(constant),0,0);
                }
                String op=pair.type().name();
                Node left=parse(pair.argument1(),depth+1),right=parse(pair.argument2(),depth+1);
                if(compileFixedBounds&&(op.equals("MIN")||op.equals("MAX"))&&stableLimits(pair.argument2(),0)){
                    double limit=op.equals("MIN")?pair.argument2().minValue():pair.argument2().maxValue();
                    fixedBounds++;
                    return new Node(op,left,right,Double.doubleToRawLongBits(limit),0,-1);
                }
                return new Node(op,left,right,0,0,bind(pair.argument2()));
            }
            if(type.equals("net.minecraft.world.level.levelgen.DensityFunctions$Mapped")||type.equals("net.minecraft.world.level.levelgen.DensityFunctions$Clamp")){
                String op=type.endsWith("$Clamp")?"CLAMP":mapped(value.codec());
                if(op!=null){
                    DensityFunction[] child={null};value.mapChildren(input->{if(child[0]!=null)throw new IllegalStateException("unary density shape changed");child[0]=input;return input;});
                    operations++;return new Node(op,parse(Objects.requireNonNull(child[0]),depth+1),null,0,bind(value),0);
                }
            }
            return new Node("LEAF",null,null,0,bind(value),0);
        }
    }
    private static final Map<KeyDispatchDataCodec<?>,String> MAPPED_CODECS=mappedCodecs();
    private static Map<KeyDispatchDataCodec<?>,String> mappedCodecs(){
        var map=new IdentityHashMap<KeyDispatchDataCodec<?>,String>();var value=DensityFunctions.constant(.37);
        map.put(value.abs().codec(),"ABS");map.put(value.square().codec(),"SQUARE");map.put(value.cube().codec(),"CUBE");
        map.put(value.halfNegative().codec(),"HALF_NEGATIVE");map.put(value.quarterNegative().codec(),"QUARTER_NEGATIVE");
        map.put(value.invert().codec(),"INVERT");map.put(value.squeeze().codec(),"SQUEEZE");return map;
    }
    private static String mapped(KeyDispatchDataCodec<?> codec){return MAPPED_CODECS.get(codec);}
    private static Evaluation generate(Node root,boolean fuseBulkUnary){
        try{
            // Packaged Forge separates ASM from the transformed game/mod loader.
            // Frame merges must resolve native owners and our accessor interfaces
            // through the same loader that will define this hidden expression.
            var writer=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS){
                @Override protected ClassLoader getClassLoader(){return DensityCompiler.class.getClassLoader();}
            };
            writer.visit(V17,ACC_PUBLIC|ACC_FINAL,SELF,null,"java/lang/Object",new String[]{EVAL});
            var constructor=writer.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);constructor.visitCode();constructor.visitVarInsn(ALOAD,0);constructor.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);constructor.visitInsn(RETURN);constructor.visitMaxs(0,0);constructor.visitEnd();
            var single=writer.visitMethod(ACC_PUBLIC,"compute",SINGLE,null,null);single.visitCode();new Scalar(single,1,2,3).emit(root);single.visitInsn(DRETURN);single.visitMaxs(0,0);single.visitEnd();
            var methods=new LinkedHashMap<Node,Integer>();collect(root,methods);
            var fill=writer.visitMethod(ACC_PUBLIC,"fill",BULK,null,null);fill.visitCode();callFill(fill,methods.get(root),1);fill.visitInsn(RETURN);fill.visitMaxs(0,0);fill.visitEnd();
            for(var item:methods.entrySet())bulk(writer,item.getKey(),item.getValue(),methods,fuseBulkUnary);
            writer.visitEnd();
            // Weak hidden classes can be unloaded after their bounded template and active worlds retire.
            var lookup=MethodHandles.lookup().defineHiddenClass(writer.toByteArray(),true);
            return (Evaluation)lookup.lookupClass().getDeclaredConstructor().newInstance();
        }catch(ReflectiveOperationException error){throw new IllegalStateException("density compilation failed",error);}
    }
    private static void collect(Node node,Map<Node,Integer> methods){if(methods.containsKey(node))return;if(!node.op.equals("INTERVAL_CASE"))methods.put(node,methods.size());if(node.left!=null)collect(node.left,methods);if(node.right!=null)collect(node.right,methods);if(node.third!=null)collect(node.third,methods);}
    private static void binding(MethodVisitor m,int slot,int id){m.visitVarInsn(ALOAD,slot);m.visitLdcInsn(id);m.visitInsn(AALOAD);}
    private static void bound(MethodVisitor m,int slot,int id,boolean min){binding(m,slot,id);m.visitMethodInsn(INVOKEINTERFACE,DF,min?"minValue":"maxValue","()D",true);}
    // C2ME MinShort/MaxShort emit constant limits. Unknown ABTO operands keep the
    // native bound call at its original scalar/bulk position, including empty fills.
    private static void binaryBound(MethodVisitor m,int slot,Node node){
        if(node.bound<0)m.visitLdcInsn(Double.longBitsToDouble(node.bits));
        else bound(m,slot,node.bound,node.op.equals("MIN"));
    }
    private static void callFill(MethodVisitor m,int id,int outputSlot){m.visitVarInsn(ALOAD,0);m.visitVarInsn(ALOAD,outputSlot);m.visitVarInsn(ALOAD,2);m.visitVarInsn(ALOAD,3);m.visitMethodInsn(INVOKESPECIAL,SELF,"fill"+id,BULK,false);}
    private static final class Scalar {
        final MethodVisitor m;final int leaves,context;int next;
        Scalar(MethodVisitor m,int leaves,int context,int next){this.m=m;this.leaves=leaves;this.context=context;this.next=next;}
        int local(){int id=next;next+=2;return id;}
        void emit(Node n){
            if(n.op.equals("CONST")){m.visitLdcInsn(Double.longBitsToDouble(n.bits));return;}
            if(n.op.equals("LEAF")){binding(m,leaves,n.binding);m.visitVarInsn(ALOAD,context);m.visitMethodInsn(INVOKEINTERFACE,DF,"compute","(L"+FC+";)D",true);return;}
            if(n.op.equals("INTERPOLATOR")){binding(m,leaves,n.binding);m.visitTypeInsn(CHECKCAST,Type.getInternalName(InterpolatorBinding.class));m.visitVarInsn(ALOAD,context);m.visitMethodInsn(INVOKEVIRTUAL,Type.getInternalName(InterpolatorBinding.class),"compute","(L"+FC+";)D",false);return;}
            if(n.op.equals("CACHE_2D")){cache2D(n);return;}
            if(n.op.equals("CACHE_ONCE")){cacheOnce(n);return;}
            if(sample(n)) {noise(n);return;}
            if(n.op.equals("TOP")){top(n);return;}
            if(n.op.equals("GRADIENT")){
                coordinate("Y");emit(n.left);emit(n.right);emit(n.third);m.visitLdcInsn(Double.longBitsToDouble(n.bits));
                m.visitMethodInsn(INVOKESTATIC,Type.getInternalName(Mth.class),"clampedMap","(DDDDD)D",false);return;
            }
            emit(n.left);int value=local();m.visitVarInsn(DSTORE,value);
            if(n.op.equals("RANGE")){range(n,value);return;}
            if(n.op.equals("INTERVAL")){interval(n,value);return;}
            if(n.right==null){unary(m,n,value,leaves);return;}
            var skip=new Label();var end=new Label();
            if(!n.op.equals("ADD")){
                m.visitVarInsn(DLOAD,value);
                if(n.op.equals("MUL")){m.visitInsn(DCONST_0);m.visitInsn(DCMPL);m.visitJumpInsn(IFEQ,skip);}
                else{binaryBound(m,leaves,n);m.visitInsn(n.op.equals("MIN")?DCMPG:DCMPL);m.visitJumpInsn(n.op.equals("MIN")?IFLT:IFGT,skip);}
            }
            m.visitVarInsn(DLOAD,value);emit(n.right);binary(m,n.op);m.visitJumpInsn(GOTO,end);m.visitLabel(skip);
            if(n.op.equals("MUL"))m.visitInsn(DCONST_0);else m.visitVarInsn(DLOAD,value);
            m.visitLabel(end);
        }
        void coordinate(String axis){m.visitVarInsn(ALOAD,context);m.visitMethodInsn(INVOKEINTERFACE,FC,"block"+axis,"()I",true);m.visitInsn(I2D);}
        // C2ME CacheLikeNode's hit/miss + compiled delegate layout, adapted to
        // native 26.2 state ordering. Use a key comparison, not a NaN sentinel;
        // every raw double remains a valid cached result. Publish the key BEFORE
        // computing the child, including failure and reentrant evaluation.
        void cache2D(Node n){
            String access=Type.getInternalName(Cache2DAccess.class);int cache=local(),position=local(),value=local();
            binding(m,leaves,n.binding);m.visitTypeInsn(CHECKCAST,access);m.visitVarInsn(ASTORE,cache);
            m.visitVarInsn(ALOAD,context);m.visitMethodInsn(INVOKEINTERFACE,FC,"blockX","()I",true);
            m.visitVarInsn(ALOAD,context);m.visitMethodInsn(INVOKEINTERFACE,FC,"blockZ","()I",true);
            m.visitMethodInsn(INVOKESTATIC,Type.getInternalName(net.minecraft.world.level.ChunkPos.class),"pack","(II)J",false);m.visitVarInsn(LSTORE,position);
            m.visitVarInsn(ALOAD,cache);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$cachePosition","()J",true);m.visitVarInsn(LLOAD,position);m.visitInsn(LCMP);
            var miss=new Label();var end=new Label();m.visitJumpInsn(IFNE,miss);
            m.visitVarInsn(ALOAD,cache);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$cacheValue","()D",true);m.visitJumpInsn(GOTO,end);
            m.visitLabel(miss);m.visitVarInsn(ALOAD,cache);m.visitVarInsn(LLOAD,position);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$cachePosition","(J)V",true);
            emit(n.left);m.visitVarInsn(DSTORE,value);m.visitVarInsn(ALOAD,cache);m.visitVarInsn(DLOAD,value);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$cacheValue","(D)V",true);
            m.visitVarInsn(DLOAD,value);m.visitLabel(end);
        }
        /** C2ME cache hit/miss + compiled delegate layout with native 26.2
         * counter publication. Array hits precede scalar hits; misses publish the
         * scalar counter before child evaluation, including reentry and failure.
         * No NaN sentinel. The child is emitted once even for nested caches.
         */
        void cacheOnce(Node n){
            String access=Type.getInternalName(CacheOnceAccess.class),state=Type.getInternalName(InterpolationContextAccess.class);
            int cache=local(),owner=local(),array=local(),same=local(),counter=local(),value=local();
            binding(m,leaves,n.binding);m.visitTypeInsn(CHECKCAST,access);m.visitVarInsn(ASTORE,cache);
            m.visitVarInsn(ALOAD,cache);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$onceOwner","()Lnet/minecraft/world/level/levelgen/NoiseChunk;",true);m.visitVarInsn(ASTORE,owner);
            m.visitInsn(ICONST_0);m.visitVarInsn(ISTORE,same);
            var evaluate=new Label();var scalar=new Label();var miss=new Label();var end=new Label();
            m.visitVarInsn(ALOAD,context);m.visitVarInsn(ALOAD,owner);m.visitJumpInsn(IF_ACMPNE,evaluate);
            m.visitInsn(ICONST_1);m.visitVarInsn(ISTORE,same);
            m.visitVarInsn(ALOAD,owner);m.visitTypeInsn(CHECKCAST,state);m.visitVarInsn(ASTORE,owner);
            m.visitVarInsn(ALOAD,cache);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$onceArray","()[D",true);m.visitVarInsn(ASTORE,array);
            m.visitVarInsn(ALOAD,array);m.visitJumpInsn(IFNULL,scalar);
            m.visitVarInsn(ALOAD,cache);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$onceArrayCounter","()J",true);
            m.visitVarInsn(ALOAD,owner);m.visitMethodInsn(INVOKEINTERFACE,state,"abto$arrayInterpolationCounter","()J",true);m.visitInsn(LCMP);m.visitJumpInsn(IFNE,scalar);
            m.visitVarInsn(ALOAD,array);m.visitVarInsn(ALOAD,owner);m.visitMethodInsn(INVOKEINTERFACE,state,"abto$arrayIndex","()I",true);m.visitInsn(DALOAD);m.visitJumpInsn(GOTO,end);
            m.visitLabel(scalar);
            m.visitVarInsn(ALOAD,owner);m.visitMethodInsn(INVOKEINTERFACE,state,"abto$interpolationCounter","()J",true);m.visitVarInsn(LSTORE,counter);
            m.visitVarInsn(ALOAD,cache);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$onceCounter","()J",true);m.visitVarInsn(LLOAD,counter);m.visitInsn(LCMP);m.visitJumpInsn(IFNE,miss);
            m.visitVarInsn(ALOAD,cache);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$onceValue","()D",true);m.visitJumpInsn(GOTO,end);
            m.visitLabel(miss);m.visitVarInsn(ALOAD,cache);m.visitVarInsn(LLOAD,counter);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$onceCounter","(J)V",true);
            m.visitLabel(evaluate);emit(n.left);m.visitVarInsn(DSTORE,value);
            var result=new Label();m.visitVarInsn(ILOAD,same);m.visitJumpInsn(IFEQ,result);
            m.visitVarInsn(ALOAD,cache);m.visitVarInsn(DLOAD,value);m.visitMethodInsn(INVOKEINTERFACE,access,"abto$onceValue","(D)V",true);
            m.visitLabel(result);m.visitVarInsn(DLOAD,value);m.visitLabel(end);
        }
        // Adapted from C2ME FindTopSurfaceNodeBytecodeEmitter. Keep the native
        // 26.2 inclusive final sample and immutable SinglePointContext per step.
        void top(Node n){
            emit(n.left);m.visitLdcInsn((double)n.extra);m.visitInsn(DDIV);
            m.visitMethodInsn(INVOKESTATIC,Type.getInternalName(Mth.class),"floor","(D)I",false);
            m.visitLdcInsn((int)n.extra);m.visitInsn(IMUL);int y=local(),point=local();m.visitVarInsn(ISTORE,y);
            var loop=new Label();var lower=new Label();var found=new Label();var end=new Label();
            m.visitVarInsn(ILOAD,y);m.visitLdcInsn((int)n.bits);m.visitJumpInsn(IF_ICMPLE,lower);
            m.visitLabel(loop);m.visitVarInsn(ILOAD,y);m.visitLdcInsn((int)n.bits);m.visitJumpInsn(IF_ICMPLT,lower);
            String single=Type.getInternalName(DensityFunction.SinglePointContext.class);
            m.visitTypeInsn(NEW,single);m.visitInsn(DUP);
            m.visitVarInsn(ALOAD,context);m.visitMethodInsn(INVOKEINTERFACE,FC,"blockX","()I",true);
            m.visitVarInsn(ILOAD,y);
            m.visitVarInsn(ALOAD,context);m.visitMethodInsn(INVOKEINTERFACE,FC,"blockZ","()I",true);
            m.visitMethodInsn(INVOKESPECIAL,single,"<init>","(III)V",false);m.visitVarInsn(ASTORE,point);
            var nested=new Scalar(m,leaves,point,next);nested.emit(n.right);next=nested.next;
            m.visitInsn(DCONST_0);m.visitInsn(DCMPL);m.visitJumpInsn(IFGT,found);
            m.visitVarInsn(ILOAD,y);m.visitLdcInsn((int)n.extra);m.visitInsn(ISUB);m.visitVarInsn(ISTORE,y);m.visitJumpInsn(GOTO,loop);
            m.visitLabel(found);m.visitVarInsn(ILOAD,y);m.visitInsn(I2D);m.visitJumpInsn(GOTO,end);
            m.visitLabel(lower);m.visitLdcInsn((double)n.bits);m.visitLabel(end);
        }
        void scaled(String axis,double scale){coordinate(axis);m.visitLdcInsn(scale);m.visitInsn(DMUL);}
        void noise(Node n){
            binding(m,leaves,n.binding);m.visitTypeInsn(CHECKCAST,Type.getInternalName(NoiseBinding.class));
            m.visitFieldInsn(GETFIELD,Type.getInternalName(NoiseBinding.class),"noise",Type.getDescriptor(DensityFunction.NoiseHolder.class));
            switch(n.op){
                case "NOISE"->{scaled("X",Double.longBitsToDouble(n.bits));scaled("Y",Double.longBitsToDouble(n.extra));scaled("Z",Double.longBitsToDouble(n.bits));}
                case "SHIFTED"->{
                    scaled("X",Double.longBitsToDouble(n.bits));emit(n.left);m.visitInsn(DADD);
                    scaled("Y",Double.longBitsToDouble(n.extra));emit(n.right);m.visitInsn(DADD);
                    scaled("Z",Double.longBitsToDouble(n.bits));emit(n.third);m.visitInsn(DADD);
                }
                case "SHIFT"->{scaled("X",.25);scaled("Y",.25);scaled("Z",.25);}
                case "SHIFT_A"->{scaled("X",.25);m.visitInsn(DCONST_0);scaled("Z",.25);}
                case "SHIFT_B"->{scaled("Z",.25);scaled("X",.25);m.visitInsn(DCONST_0);}
                default->throw new IllegalArgumentException(n.op);
            }
            m.visitMethodInsn(INVOKEVIRTUAL,Type.getInternalName(DensityFunction.NoiseHolder.class),"getValue","(DDD)D",false);
            if(n.op.startsWith("SHIFT")&&!n.op.equals("SHIFTED")){m.visitLdcInsn(4.0);m.visitInsn(DMUL);}
        }
        void range(Node n,int value){
            var outside=new Label();var end=new Label();
            m.visitVarInsn(DLOAD,value);m.visitLdcInsn(Double.longBitsToDouble(n.bits));m.visitInsn(DCMPL);m.visitJumpInsn(IFLT,outside);
            m.visitVarInsn(DLOAD,value);m.visitLdcInsn(Double.longBitsToDouble(n.extra));m.visitInsn(DCMPG);m.visitJumpInsn(IFGE,outside);
            // C2ME's branch emitter layout, with vanilla's call semantics retained:
            // even if a branch equals the input, evaluate it again (mutable caches).
            emit(n.right);m.visitJumpInsn(GOTO,end);m.visitLabel(outside);emit(n.third);m.visitLabel(end);
        }
        void interval(Node n,int value){
            var choices=new ArrayList<Node>();Node cursor=n.right;
            while(cursor.op.equals("INTERVAL_CASE")){choices.add(cursor);cursor=cursor.right;}
            var end=new Label();intervalSearch(choices,cursor,value,0,choices.size(),end);m.visitLabel(end);
        }
        // C2ME IntervalSelectNodeBytecodeEmitter's balanced comparison layout.
        // DCMPG sends NaN to the final branch, just like vanilla's linear '<'.
        void intervalSearch(List<Node> choices,Node last,int value,int from,int to,Label end){
            if(from==to){emit(from==choices.size()?last:choices.get(from).left);m.visitJumpInsn(GOTO,end);return;}
            int mid=(from+to-1)>>>1;var greater=new Label();
            m.visitVarInsn(DLOAD,value);m.visitLdcInsn(Double.longBitsToDouble(choices.get(mid).bits));m.visitInsn(DCMPG);m.visitJumpInsn(IFGE,greater);
            intervalSearch(choices,last,value,from,mid,end);m.visitLabel(greater);intervalSearch(choices,last,value,mid+1,to,end);
        }
    }
    private static boolean sample(Node n){return switch(n.op){case "NOISE","SHIFT","SHIFT_A","SHIFT_B","SHIFTED"->true;default->false;};}
    private static void binary(MethodVisitor m,String op){
        switch(op){case "ADD"->m.visitInsn(DADD);case "MUL"->m.visitInsn(DMUL);case "MIN","MAX"->m.visitMethodInsn(INVOKESTATIC,"java/lang/Math",op.toLowerCase(Locale.ROOT),"(DD)D",false);default->throw new IllegalArgumentException(op);}
    }
    private static void unary(MethodVisitor m,Node n,int value,int leaves){
        m.visitVarInsn(DLOAD,value);
        switch(n.op){
            case "CADD","CMUL"->{m.visitLdcInsn(Double.longBitsToDouble(n.bits));m.visitInsn(n.op.equals("CADD")?DADD:DMUL);}
            case "ABS"->m.visitMethodInsn(INVOKESTATIC,"java/lang/Math","abs","(D)D",false);
            case "SQUARE","CUBE"->{m.visitVarInsn(DLOAD,value);m.visitInsn(DMUL);if(n.op.equals("CUBE")){m.visitVarInsn(DLOAD,value);m.visitInsn(DMUL);}}
            case "INVERT"->{m.visitInsn(POP2);m.visitInsn(DCONST_1);m.visitVarInsn(DLOAD,value);m.visitInsn(DDIV);}
            case "HALF_NEGATIVE","QUARTER_NEGATIVE"->{
                m.visitInsn(POP2);m.visitVarInsn(DLOAD,value);m.visitInsn(DCONST_0);m.visitInsn(DCMPL);var positive=new Label();var end=new Label();m.visitJumpInsn(IFGT,positive);
                m.visitVarInsn(DLOAD,value);m.visitLdcInsn(n.op.equals("HALF_NEGATIVE")?.5:.25);m.visitInsn(DMUL);m.visitJumpInsn(GOTO,end);m.visitLabel(positive);m.visitVarInsn(DLOAD,value);m.visitLabel(end);
            }
            case "CLAMP"->{bound(m,leaves,n.binding,true);bound(m,leaves,n.binding,false);m.visitMethodInsn(INVOKESTATIC,Type.getInternalName(Mth.class),"clamp","(DDD)D",false);}
            case "SQUEEZE"->{
                m.visitLdcInsn(-1.0);m.visitLdcInsn(1.0);m.visitMethodInsn(INVOKESTATIC,Type.getInternalName(Mth.class),"clamp","(DDD)D",false);m.visitVarInsn(DSTORE,value);
                m.visitVarInsn(DLOAD,value);m.visitLdcInsn(2.0);m.visitInsn(DDIV);m.visitVarInsn(DLOAD,value);m.visitVarInsn(DLOAD,value);m.visitInsn(DMUL);m.visitVarInsn(DLOAD,value);m.visitInsn(DMUL);m.visitLdcInsn(24.0);m.visitInsn(DDIV);m.visitInsn(DSUB);
            }
            default->throw new IllegalArgumentException(n.op);
        }
    }
    private static final LongAdder bulkUnaryFills=new LongAdder();
    public static long executedBulkUnaryFills(){return bulkUnaryFills.sum();}
    /** Actual execution counter for native-path activation tests, not just compiled-template counts. */
    public static void recordBulkUnaryFill(){bulkUnaryFills.increment();}
    private static boolean pureUnary(Node node){
        return node.left!=null&&node.right==null&&switch(node.op){
            case "CADD","CMUL","ABS","SQUARE","CUBE","INVERT","HALF_NEGATIVE","QUARTER_NEGATIVE","CLAMP","SQUEEZE"->true;
            default->false;
        };
    }
    /** Only fuse pure native transformations. Provider calls, branches, mutable caches,
     * native slice counters and leaf array identities stay inside the original input fill.
     * Evaluate each point from innermost to outermost without algebraic reassociation.
     */
    private static void fusedUnary(MethodVisitor m,Node outer,Map<Node,Integer> methods){
        var chain=new ArrayList<Node>();Node input=outer;
        while(pureUnary(input)){chain.add(input);input=input.left;}
        m.visitMethodInsn(INVOKESTATIC,Type.getInternalName(DensityCompiler.class),"recordBulkUnaryFill","()V",false);
        callFill(m,methods.get(input),1);
        m.visitInsn(ICONST_0);m.visitVarInsn(ISTORE,4);
        var loop=new Label();var end=new Label();m.visitLabel(loop);
        m.visitVarInsn(ILOAD,4);m.visitVarInsn(ALOAD,1);m.visitInsn(ARRAYLENGTH);m.visitJumpInsn(IF_ICMPGE,end);
        m.visitVarInsn(ALOAD,1);m.visitVarInsn(ILOAD,4);m.visitInsn(DALOAD);m.visitVarInsn(DSTORE,5);
        for(int i=chain.size()-1;i>=0;i--){unary(m,chain.get(i),5,2);m.visitVarInsn(DSTORE,5);}
        m.visitVarInsn(ALOAD,1);m.visitVarInsn(ILOAD,4);m.visitVarInsn(DLOAD,5);m.visitInsn(DASTORE);
        m.visitIincInsn(4,1);m.visitJumpInsn(GOTO,loop);m.visitLabel(end);
    }
    private static void bulk(ClassWriter writer,Node n,int id,Map<Node,Integer> methods,boolean fuseBulkUnary){
        var m=writer.visitMethod(ACC_PRIVATE,"fill"+id,BULK,null,null);m.visitCode();
        if(fuseBulkUnary&&pureUnary(n)&&pureUnary(n.left))fusedUnary(m,n,methods);
        else if(n.op.equals("LEAF")||n.op.equals("INTERPOLATOR")||n.op.equals("CACHE_2D")||n.op.equals("CACHE_ONCE")||sample(n)||n.op.equals("GRADIENT")||n.op.equals("TOP")){binding(m,2,n.binding);m.visitVarInsn(ALOAD,1);m.visitVarInsn(ALOAD,3);m.visitMethodInsn(INVOKEINTERFACE,DF,"fillArray","([DL"+CP+";)V",true);}
        else if(n.op.equals("CONST")){m.visitVarInsn(ALOAD,1);m.visitLdcInsn(Double.longBitsToDouble(n.bits));m.visitMethodInsn(INVOKESTATIC,"java/util/Arrays","fill","([DD)V",false);}
        else{
            callFill(m,methods.get(n.left),1);
            if(n.op.equals("ADD")){
                m.visitVarInsn(ALOAD,1);m.visitInsn(ARRAYLENGTH);m.visitMethodInsn(INVOKESTATIC,SCRATCH,"borrow","(I)[D",false);m.visitVarInsn(ASTORE,7);callFill(m,methods.get(n.right),7);
            }
            if(n.op.equals("MIN")||n.op.equals("MAX")){binaryBound(m,2,n);m.visitVarInsn(DSTORE,9);}
            m.visitInsn(ICONST_0);m.visitVarInsn(ISTORE,4);var loop=new Label();var finish=new Label();m.visitLabel(loop);
            m.visitVarInsn(ILOAD,4);m.visitVarInsn(ALOAD,1);m.visitInsn(ARRAYLENGTH);m.visitJumpInsn(IF_ICMPGE,finish);
            m.visitVarInsn(ALOAD,1);m.visitVarInsn(ILOAD,4);m.visitInsn(DALOAD);m.visitVarInsn(DSTORE,5);
            m.visitVarInsn(ALOAD,1);m.visitVarInsn(ILOAD,4);
            if(n.op.equals("RANGE")||n.op.equals("INTERVAL")){
                m.visitVarInsn(ALOAD,3);m.visitVarInsn(ILOAD,4);m.visitMethodInsn(INVOKEINTERFACE,CP,"forIndex","(I)L"+FC+";",true);m.visitVarInsn(ASTORE,8);
                var scalar=new Scalar(m,2,8,11);if(n.op.equals("RANGE"))scalar.range(n,5);else scalar.interval(n,5);
            }
            else if(n.right==null)unary(m,n,5,2);
            else if(n.op.equals("ADD")){m.visitVarInsn(DLOAD,5);m.visitVarInsn(ALOAD,7);m.visitVarInsn(ILOAD,4);m.visitInsn(DALOAD);m.visitInsn(DADD);}
            else{
                var skip=new Label();var end=new Label();m.visitVarInsn(DLOAD,5);
                if(n.op.equals("MUL")){m.visitInsn(DCONST_0);m.visitInsn(DCMPL);m.visitJumpInsn(IFEQ,skip);}
                else{m.visitVarInsn(DLOAD,9);m.visitInsn(n.op.equals("MIN")?DCMPG:DCMPL);m.visitJumpInsn(n.op.equals("MIN")?IFLT:IFGT,skip);}
                m.visitVarInsn(ALOAD,3);m.visitVarInsn(ILOAD,4);m.visitMethodInsn(INVOKEINTERFACE,CP,"forIndex","(I)L"+FC+";",true);m.visitVarInsn(ASTORE,8);
                m.visitVarInsn(DLOAD,5);new Scalar(m,2,8,11).emit(n.right);binary(m,n.op);m.visitJumpInsn(GOTO,end);m.visitLabel(skip);
                if(n.op.equals("MUL"))m.visitInsn(DCONST_0);else m.visitVarInsn(DLOAD,5);m.visitLabel(end);
            }
            m.visitInsn(DASTORE);m.visitIincInsn(4,1);m.visitJumpInsn(GOTO,loop);m.visitLabel(finish);
            if(n.op.equals("ADD")){m.visitVarInsn(ALOAD,7);m.visitMethodInsn(INVOKESTATIC,SCRATCH,"release","([D)V",false);}
        }
        m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();
    }
    /** Temporary arithmetic buffers only; no terrain/results or world references retained. */
    public static final class Scratch {
        private static final ThreadLocal<Scratch> LOCAL=ThreadLocal.withInitial(Scratch::new);
        private final ArrayList<double[]> active=new ArrayList<>(),free=new ArrayList<>();
        public static int mark(){return LOCAL.get().active.size();}
        public static double[] borrow(int size){
            var state=LOCAL.get();double[] value=null;
            for(int i=state.free.size()-1;i>=0;i--)if(state.free.get(i).length==size){value=state.free.remove(i);break;}
            if(value==null)value=new double[size];state.active.add(value);return value;
        }
        public static void release(double[] value){var state=LOCAL.get();if(state.active.removeLast()!=value)throw new IllegalStateException("density scratch order");state.recycle(value);}
        private void recycle(double[] value){if(value.length<=4096&&free.size()<8)free.add(value);}
        public static void rewind(int mark){var state=LOCAL.get();while(state.active.size()>mark)state.recycle(state.active.removeLast());}
    }
}
