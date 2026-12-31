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
import net.minecraft.util.CubicSpline;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

/** C2ME-style F32 spline methods, adapted to 26.2's coordinate API and native bulk contexts.
 * Templates contain only immutable shapes/constants; world functions remain per-instance bindings.
 */
public final class SplineCompiler {
    private SplineCompiler(){}
    private static final String DF=Type.getInternalName(DensityFunction.class),FC=Type.getInternalName(DensityFunction.FunctionContext.class);
    private static final String SELF=Type.getInternalName(SplineCompiler.class)+"$Expression";
    private static final String SIGNATURE="([L"+DF+";L"+FC+";)F";
    private static final Map<Node,Evaluation> TEMPLATES=new LinkedHashMap<>(32,.75f,true);
    private static final LongAdder templates=new LongAdder(),bindings=new LongAdder();
    public static long compiledTemplates(){return templates.sum();}
    public static long boundFunctions(){return bindings.sum();}
    public interface Evaluation {float compute(DensityFunction[] coordinates,DensityFunction.FunctionContext context);}
    private record Node(int coordinate,int bits,List<Integer> locations,List<Integer> derivatives,List<Node> values){
        boolean constant(){return coordinate<0;}
    }
    private record Function(DensityFunctions.Spline original,DensityFunction[] coordinates,Evaluation evaluation) implements DensityFunction {
        public double compute(FunctionContext context){return evaluation.compute(coordinates,context);}
        // NoiseChunk's fillAllDirectly also advances native interpolation counters.
        // Replacing it with a generic forIndex loop would change cache behavior.
        public void fillArray(double[] output,ContextProvider provider){provider.fillAllDirectly(output,this);}
        public DensityFunction mapChildren(Visitor visitor){return original.mapChildren(visitor);}
        public double minValue(){return original.minValue();}
        public double maxValue(){return original.maxValue();}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){return original.codec();}
    }
    public static boolean isCompiled(DensityFunction function){return function instanceof Function;}
    public static DensityFunction compile(DensityFunctions.Spline original){
        if(original.spline() instanceof CubicSpline.Constant<?>)return original;
        var parser=new Parser();Node root;
        try{root=parser.parse(original.spline(),0);}catch(TooLarge ignored){return original;}
        Evaluation evaluation;
        synchronized(TEMPLATES){
            evaluation=TEMPLATES.get(root);
            if(evaluation==null){
                evaluation=generate(root);TEMPLATES.put(root,evaluation);templates.increment();
                if(TEMPLATES.size()>128)TEMPLATES.remove(TEMPLATES.keySet().iterator().next());
            }
        }
        bindings.increment();return new Function(original,parser.coordinates.toArray(DensityFunction[]::new),evaluation);
    }
    private static final class TooLarge extends RuntimeException {}
    private static final class Parser {
        final IdentityHashMap<DensityFunction,Integer> ids=new IdentityHashMap<>();
        final List<DensityFunction> coordinates=new ArrayList<>();int nodes;
        Node parse(CubicSpline<DensityFunctions.Spline.Coordinate> spline,int depth){
            if(++nodes>512||depth>64)throw new TooLarge();
            if(spline instanceof CubicSpline.Constant<DensityFunctions.Spline.Coordinate> constant)
                return new Node(-1,Float.floatToRawIntBits(constant.value()),List.of(),List.of(),List.of());
            var points=(CubicSpline.Multipoint<DensityFunctions.Spline.Coordinate>)spline;
            if(points.locations().length>128)throw new TooLarge();
            int id=ids.computeIfAbsent(points.coordinate().function(),function->{coordinates.add(function);return coordinates.size()-1;});
            var locations=new ArrayList<Integer>();var derivatives=new ArrayList<Integer>();var values=new ArrayList<Node>();
            for(int i=0;i<points.locations().length;i++){
                locations.add(Float.floatToRawIntBits(points.locations()[i]));derivatives.add(Float.floatToRawIntBits(points.derivatives()[i]));
                values.add(parse(points.values().get(i),depth+1));
            }
            return new Node(id,0,List.copyOf(locations),List.copyOf(derivatives),List.copyOf(values));
        }
    }
    private static void collect(Node node,Map<Node,Integer> methods){
        if(methods.containsKey(node))return;methods.put(node,methods.size());for(var child:node.values)collect(child,methods);
    }
    private static Evaluation generate(Node root){
        try{
            var methods=new LinkedHashMap<Node,Integer>();collect(root,methods);
            var writer=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);
            writer.visit(V17,ACC_PUBLIC|ACC_FINAL,SELF,null,"java/lang/Object",new String[]{Type.getInternalName(Evaluation.class)});
            var init=writer.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);init.visitCode();init.visitVarInsn(ALOAD,0);init.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);init.visitInsn(RETURN);init.visitMaxs(0,0);init.visitEnd();
            var compute=writer.visitMethod(ACC_PUBLIC,"compute",SIGNATURE,null,null);compute.visitCode();call(compute,methods.get(root));compute.visitInsn(FRETURN);compute.visitMaxs(0,0);compute.visitEnd();
            for(var entry:methods.entrySet()){
                var m=writer.visitMethod(ACC_PRIVATE,"spline"+entry.getValue(),SIGNATURE,null,null);m.visitCode();var node=entry.getKey();
                if(node.constant()){m.visitLdcInsn(Float.intBitsToFloat(node.bits));m.visitInsn(FRETURN);}
                else{
                    m.visitVarInsn(ALOAD,1);m.visitLdcInsn(node.coordinate);m.visitInsn(AALOAD);m.visitVarInsn(ALOAD,2);
                    m.visitMethodInsn(INVOKEINTERFACE,DF,"compute","(L"+FC+";)D",true);m.visitInsn(D2F);m.visitVarInsn(FSTORE,3);
                    choose(m,node,methods,0,node.locations.size());
                }
                m.visitMaxs(0,0);m.visitEnd();
            }
            writer.visitEnd();return (Evaluation)MethodHandles.lookup().defineHiddenClass(writer.toByteArray(),true).lookupClass().getDeclaredConstructor().newInstance();
        }catch(ReflectiveOperationException error){throw new IllegalStateException("spline compilation failed",error);}
    }
    private static void call(MethodVisitor m,int method){m.visitVarInsn(ALOAD,0);m.visitVarInsn(ALOAD,1);m.visitVarInsn(ALOAD,2);m.visitMethodInsn(INVOKESPECIAL,SELF,"spline"+method,SIGNATURE,false);}
    /** Inlined native binarySearch(input < locations[i]); NaN selects the last interval. */
    private static void choose(MethodVisitor m,Node node,Map<Node,Integer> methods,int low,int high){
        if(low==high){segment(m,node,methods,low-1);return;}
        int middle=(low+high)>>>1;var below=new Label();
        m.visitVarInsn(FLOAD,3);m.visitLdcInsn(Float.intBitsToFloat(node.locations.get(middle)));m.visitInsn(FCMPG);m.visitJumpInsn(IFLT,below);
        choose(m,node,methods,middle+1,high);m.visitLabel(below);choose(m,node,methods,low,middle);
    }
    private static void segment(MethodVisitor m,Node node,Map<Node,Integer> methods,int index){
        int last=node.values.size()-1;
        if(index<0||index==last){
            int edge=Math.max(0,index);call(m,methods.get(node.values.get(edge)));
            float derivative=Float.intBitsToFloat(node.derivatives.get(edge));
            // Zero derivative must skip 0 * infinity/NaN, matching vanilla linearExtend.
            if(derivative!=0.0f){
                m.visitLdcInsn(derivative);m.visitVarInsn(FLOAD,3);m.visitLdcInsn(Float.intBitsToFloat(node.locations.get(edge)));m.visitInsn(FSUB);m.visitInsn(FMUL);m.visitInsn(FADD);
            }
            m.visitInsn(FRETURN);return;
        }
        float x1=Float.intBitsToFloat(node.locations.get(index)),x2=Float.intBitsToFloat(node.locations.get(index+1));
        float width=x2-x1,d1=Float.intBitsToFloat(node.derivatives.get(index)),d2=Float.intBitsToFloat(node.derivatives.get(index+1));
        // Keep all operations F32 and retain native grouping; no reciprocal or FMA rewrite.
        m.visitVarInsn(FLOAD,3);m.visitLdcInsn(x1);m.visitInsn(FSUB);m.visitLdcInsn(width);m.visitInsn(FDIV);m.visitVarInsn(FSTORE,4);
        call(m,methods.get(node.values.get(index)));m.visitVarInsn(FSTORE,5);
        call(m,methods.get(node.values.get(index+1)));m.visitVarInsn(FSTORE,6);
        m.visitLdcInsn(d1);m.visitLdcInsn(width);m.visitInsn(FMUL);m.visitVarInsn(FLOAD,6);m.visitVarInsn(FLOAD,5);m.visitInsn(FSUB);m.visitInsn(FSUB);m.visitVarInsn(FSTORE,7);
        m.visitLdcInsn(-d2);m.visitLdcInsn(width);m.visitInsn(FMUL);m.visitVarInsn(FLOAD,6);m.visitVarInsn(FLOAD,5);m.visitInsn(FSUB);m.visitInsn(FADD);m.visitVarInsn(FSTORE,8);
        lerp(m,5,6);
        m.visitVarInsn(FLOAD,4);m.visitInsn(FCONST_1);m.visitVarInsn(FLOAD,4);m.visitInsn(FSUB);m.visitInsn(FMUL);lerp(m,7,8);m.visitInsn(FMUL);m.visitInsn(FADD);m.visitInsn(FRETURN);
    }
    private static void lerp(MethodVisitor m,int from,int to){m.visitVarInsn(FLOAD,4);m.visitVarInsn(FLOAD,from);m.visitVarInsn(FLOAD,to);m.visitMethodInsn(INVOKESTATIC,Type.getInternalName(Mth.class),"lerp","(FFF)F",false);}
}
