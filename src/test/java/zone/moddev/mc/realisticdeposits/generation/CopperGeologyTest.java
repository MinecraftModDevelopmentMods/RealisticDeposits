package zone.moddev.mc.realisticdeposits.generation;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class CopperGeologyTest {
    @Test void exactHostsExcludeBuildingFormsAndUnrelatedRareRocks(){
        assertTrue(CopperGeology.permitted("minecraft:stone",1,false));
        assertTrue(CopperGeology.permitted("minecraft:stone",3,false));
        assertFalse(CopperGeology.permitted("minecraft:stone",2,false));
        assertFalse(CopperGeology.permitted("minecraft:stone",4,false));
        for(String rock:new String[]{"serpentinite","saprolitic_rock","lateritic_clay","ferricrete","rock_salt","gypsum","kimberlite","marble","schist","skarn"}){
            assertFalse(CopperGeology.permitted("mineralogy:"+rock,0,false));
            assertFalse(CopperGeology.permitted("mineralogy:"+rock,0,true));
        }
        assertTrue(CopperGeology.permitted("minecraft:sandstone",0,true));
        assertFalse(CopperGeology.permitted("minecraft:sandstone",1,true));
        assertFalse(CopperGeology.permitted("minecraft:sandstone",2,true));
        assertTrue(CopperGeology.permitted("mineralogy:shale",0,true));
        assertFalse(CopperGeology.permitted("mineralogy:shale_brick",0,true));
        assertFalse(CopperGeology.permitted("mineralogy:vein_quartz",1,false));
    }
}
