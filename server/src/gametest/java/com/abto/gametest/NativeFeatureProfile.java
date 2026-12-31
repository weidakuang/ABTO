package com.abto.gametest;

import java.nio.file.*;
import java.time.Duration;
import jdk.jfr.*;

/** Opt-in diagnostics for one measured phase, never included in release JARs. */
final class NativeFeatureProfile implements AutoCloseable {
    private final Recording recording;
    private final Path output;
    static NativeFeatureProfile start(int pass){
        return new NativeFeatureProfile(pass==2?System.getProperty("abto.featureJfrDir"):null);
    }
    private NativeFeatureProfile(String directory){
        if(directory==null){recording=null;output=null;return;}
        Recording opened=null;
        try{
            output=Path.of(directory).resolve("fresh-1024.jfr");Files.createDirectories(output.getParent());
            recording=opened=new Recording(Configuration.getConfiguration("profile"));
            recording.setName("abto-fresh-1024");recording.setMaxSize(128L<<20);
            recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(5)).withStackTrace();
            recording.enable("jdk.ThreadPark").withThreshold(Duration.ofMillis(2)).withStackTrace();
            recording.enable("jdk.JavaMonitorEnter").withThreshold(Duration.ofMillis(2)).withStackTrace();
            recording.start();System.out.println("ABTO_FEATURE_PROFILE_START output="+output);
        }catch(Exception error){if(opened!=null)opened.close();throw new IllegalStateException("feature profile start",error);}
    }
    @Override public void close(){
        if(recording==null)return;
        try{recording.stop();recording.dump(output);System.out.println("ABTO_FEATURE_PROFILE_SAVED bytes="+Files.size(output));}
        catch(Exception error){throw new IllegalStateException("feature profile dump",error);}
        finally{recording.close();}
    }
}
