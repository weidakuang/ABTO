package com.abto.minecraft;

public interface AirCells {
    boolean abto$skipAir(int sea,int lastY);
    interface Fluid {
        int abto$sampleCeiling();
        void abto$clearSchedule();
    }

    boolean abto$lazy();
    void abto$y(int position,double fraction);
    void abto$x(int position,double fraction);
    void abto$z(int position,double fraction);


    void abto$beginVolume(int sea);
    void abto$singleColumn(int x,int z);
    double[] abto$solidSamples();
    net.minecraft.world.level.block.state.BlockState abto$sample(int x,int y,int z);
    interface UpperBound {void abto$corners(double[] output,int offset);boolean abto$negative();boolean abto$weakVein();}

}
