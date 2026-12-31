package com.abto.gametest;

import java.io.IOException;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import com.google.common.collect.ImmutableList;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.SurfaceRules;

/** Compare output, evaluation order and exceptions with untransformed native class files. */
public final class SurfaceSequenceParityTest {
    private static final String ROOT=SurfaceRules.class.getName();
    private static final class Originals extends ClassLoader {
        Originals(){super(SurfaceSequenceParityTest.class.getClassLoader());}
        @Override protected synchronized Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
            if(!name.equals(ROOT)&&!name.startsWith(ROOT+"$"))return super.loadClass(name,resolve);
            var type=findLoadedClass(name);
            if(type==null)try(var in=getParent().getResourceAsStream(name.replace('.','/')+".class")){
                if(in==null)throw new ClassNotFoundException(name);
                var bytes=in.readAllBytes();type=defineClass(name,bytes,0,bytes.length);
            }catch(IOException error){throw new ClassNotFoundException(name,error);}
            if(resolve)resolveClass(type);return type;
        }
    }
    private static final ThreadLocal<List<Integer>> TRACE=new ThreadLocal<>();
    private static final class ProbeFailure extends RuntimeException {}
    private record Fixture(Object instance,Method apply,List<Object> rules){}
    private static Fixture fixture(ClassLoader loader,int count,boolean immutable)throws Exception{
        var api=loader.loadClass(ROOT+"$SurfaceRule");var type=loader.loadClass(ROOT+"$SequenceRule");
        var rules=new ArrayList<Object>();
        for(int i=0;i<count;i++){
            int id=i;
            rules.add(Proxy.newProxyInstance(loader,new Class<?>[]{api},(proxy,method,args)->{
                if(!method.getName().equals("tryApply"))throw new AssertionError(method);
                TRACE.get().add(id);
                int x=(int)args[0],y=(int)args[1],z=(int)args[2];
                if(id==3&&Math.floorMod(x,127)==0)throw new ProbeFailure();
                int value=Math.floorMod(x*31+y*17-z*13+id*7,19);
                return value==0?Blocks.STONE.defaultBlockState():value==1?Blocks.AIR.defaultBlockState():null;
            }));
        }
        var constructor=type.getDeclaredConstructor(List.class);constructor.setAccessible(true);
        var apply=type.getDeclaredMethod("tryApply",int.class,int.class,int.class);apply.setAccessible(true);
        return new Fixture(constructor.newInstance(immutable?ImmutableList.copyOf(rules):rules),apply,rules);
    }
    private static Object evaluate(Fixture fixture,int x,int y,int z)throws Exception{
        try{return fixture.apply.invoke(fixture.instance,x,y,z);}
        catch(InvocationTargetException error){if(error.getCause() instanceof ProbeFailure)return ProbeFailure.class;throw error;}
    }
    public static void run()throws Exception{
        var production=SurfaceSequenceParityTest.class.getClassLoader();var original=new Originals();
        var optimized=fixture(production,7,true);var oracle=fixture(original,7,true);
        var field=optimized.instance.getClass().getDeclaredField("abto$rules");field.setAccessible(true);
        if(field.get(optimized.instance)==null||Arrays.stream(oracle.instance.getClass().getDeclaredFields()).anyMatch(f->f.getName().equals("abto$rules")))
            throw new AssertionError("surface iteration not active or original oracle transformed");
        var futures=new ArrayList<Future<?>>();
        try(var workers=Executors.newFixedThreadPool(8)){
            for(int worker=0;worker<8;worker++){
                int index=worker;
                futures.add(workers.submit(()->{
                    try{
                        for(int count:new int[]{0,1,2,7,32,61}){
                            var left=fixture(production,count,true);var right=fixture(original,count,true);
                            for(int n=0;n<1024;n++){
                                int x=n-512+index*2048,y=(n*17)%384-64,z=~x;
                                var a=new ArrayList<Integer>();TRACE.set(a);var av=evaluate(left,x,y,z);
                                var b=new ArrayList<Integer>();TRACE.set(b);var bv=evaluate(right,x,y,z);
                                if(av!=bv||!a.equals(b))throw new AssertionError("surface rule result/order/exception mismatch");
                            }
                        }
                        return null;
                    }finally{TRACE.remove();}
                }));
            }
            for(var future:futures)future.get(30,TimeUnit.SECONDS);
        }
        var left=fixture(production,7,false);var right=fixture(original,7,false);
        if(field.get(left.instance)!=null)throw new AssertionError("mutable list copied");
        for(int n=0;n<7;n++){
            left.rules.removeFirst();right.rules.removeFirst();
            var a=new ArrayList<Integer>();TRACE.set(a);var av=evaluate(left,n,12,-n);
            var b=new ArrayList<Integer>();TRACE.set(b);var bv=evaluate(right,n,12,-n);
            if(av!=bv||!a.equals(b))throw new AssertionError("mutable list fallback differs");
        }
        TRACE.remove();
        System.out.println("ABTO_SURFACE_SEQUENCE_PASS comparisons=49159 workers=8 original_class_files=true order_and_exceptions=true mutable_fallback=true");
    }
}
