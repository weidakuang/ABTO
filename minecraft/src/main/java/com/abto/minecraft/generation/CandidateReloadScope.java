package com.abto.minecraft.generation;

/** Candidate resource loading must not replace the connected game's static tags/item components. */
public final class CandidateReloadScope {
    private record State(java.util.function.BooleanSupplier live,boolean defer){}
    private static final ThreadLocal<State> ACTIVE=new ThreadLocal<>();
    private CandidateReloadScope() {}
    public static boolean active(){return ACTIVE.get()!=null;}
    public static boolean deferred(){var state=ACTIVE.get();return state!=null&&state.defer();}
    public static void requireOpen(){var state=ACTIVE.get();if(state!=null&&!state.live().getAsBoolean())throw new java.util.concurrent.CancellationException("candidate session ended");}
    public static void run(Runnable action){run(action,()->true);}
    public static void run(Runnable action,java.util.function.BooleanSupplier live){run(action,live,false);}
    public static void run(Runnable action,java.util.function.BooleanSupplier live,boolean defer){var previous=ACTIVE.get();ACTIVE.set(new State(live,defer));try{action.run();}finally{if(previous==null)ACTIVE.remove();else ACTIVE.set(previous);}}
}
