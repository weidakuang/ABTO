package com.abto.gametest;

/** Independent fixture table: do not call the production rank evaluator. */
final class OrderTestRules {
    private static final int[][] COMPACT={{0,1,2},{4,5,3},{7,6,8}};
    private static final int[][] TILED={{5,1,3,4},{8,12,13,10},{11,14,15,9},{7,0,2,6}};
    static int rank(int x,int z,int version){
        if(version==3)return TILED[x&3][z&3];
        boolean compact=version==2;
        int a=(x%3+3)%3,b=(z%3+3)%3;
        return compact?COMPACT[a][b]:a*3+b;
    }
    static int version(net.minecraft.server.level.ServerLevel level){
        var generator=level.getChunkSource().getGenerator();
        return generator instanceof com.abto.minecraft.TiledNoiseGenerator?3:generator instanceof com.abto.minecraft.CompactOrderedNoiseGenerator?2:1;
    }
    static String codec(){return Boolean.getBoolean("abto.auditColumnOrder")?"abto:ordered_noise_v5":Boolean.getBoolean("abto.auditWideOrder")?"abto:ordered_noise_v4":Boolean.getBoolean("abto.auditTiledOrder")?"abto:ordered_noise_v3":Boolean.getBoolean("abto.auditCompactOrder")?"abto:ordered_noise_v2":"abto:ordered_noise_v1";}
}
