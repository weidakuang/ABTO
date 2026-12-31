package com.abto.core;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServerLoadPolicyTest {
    @Test void dedicatedCeilingsLeaveClientDefaultsAlone(){
        var requested=RuntimeOptions.defaults();var policy=ServerLoadPolicy.from(new Properties(),new Properties(),10);
        assertEquals(ServerLoadPolicy.defaults(10),policy);
        var server=policy.constrain(requested);
        assertEquals(4,server.generationThreads());assertEquals(1,server.codecThreads());
        assertEquals(4,requested.generationThreads());assertEquals(2,requested.codecThreads());
        assertEquals(requested.transferWindow(),server.transferWindow());assertTrue(server.parallelGeneration());
        var smaller=new RuntimeOptions(true,true,1,1,1,3000,8);
        assertEquals(smaller,policy.constrain(smaller));
    }
    @Test void automaticCeilingScalesDownAndPreservesExplicitOperatorLimits(){
        int[] processors={1,2,3,4,6,8,10,32,128};
        int[] expected={1,1,1,2,3,4,4,4,4};
        for(int i=0;i<processors.length;i++){
            assertEquals(expected[i],ServerLoadPolicy.defaults(processors[i]).generationCeiling());
            var file=new Properties();file.setProperty("server-generation-ceiling"," AUTO ");
            assertEquals(expected[i],ServerLoadPolicy.from(file,new Properties(),processors[i]).generationCeiling());
        }
        var file=new Properties();file.setProperty("server-generation-ceiling","2");
        assertEquals(2,ServerLoadPolicy.from(file,new Properties(),32).generationCeiling());
        var overrides=new Properties();overrides.setProperty("abto.server.generationCeiling","auto");
        assertEquals(4,ServerLoadPolicy.from(file,overrides,10).generationCeiling());
        file.setProperty("server-generation-ceiling","auto");overrides.setProperty("abto.server.generationCeiling","1");
        assertEquals(1,ServerLoadPolicy.from(file,overrides,10).generationCeiling());
        assertThrows(IllegalArgumentException.class,()->ServerLoadPolicy.defaults(0));
    }
    @Test void operatorsCanChooseHigherCeilingsOrDisableAdaptation(){
        var file=new Properties();file.setProperty("server-generation-ceiling","3");file.setProperty("server-target-mspt","30");
        var overrides=new Properties();overrides.setProperty("abto.server.generationCeiling","8");overrides.setProperty("abto.server.adaptiveGeneration","false");
        var policy=ServerLoadPolicy.from(file,overrides);
        assertEquals(new ServerLoadPolicy(8,1,false,30),policy);
        assertEquals(4,policy.constrain(RuntimeOptions.defaults()).generationThreads());
    }
    @Test void invalidSettingsFailInsteadOfSilentlyRemovingLimits(){
        for(String setting:new String[]{"server-generation-ceiling=0","server-generation-ceiling=17","server-codec-ceiling=3","server-target-mspt=9","server-target-mspt=46","server-adaptive-generation=treu"}){
            var pair=setting.split("=");var file=new Properties();file.setProperty(pair[0],pair[1]);
            assertThrows(IllegalArgumentException.class,()->ServerLoadPolicy.from(file,new Properties()));
        }
    }
}
