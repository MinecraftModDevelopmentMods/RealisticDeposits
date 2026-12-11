package zone.moddev.mc.realisticdeposits.geometry;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.model.*;

class CopperCompactMinePlannerTest {
    @Test void compactWorkingsAreCapturedWithoutChangingOreOrMigratingOldRules()throws Exception {
        DepositDefinition fresh=CopperDistrictTest.definition(0,0);JsonObject json=fresh.toJson();json.getAsJsonObject("shape").remove("compact_workings");json.getAsJsonObject("shape").remove("workings_revision");
        DepositDefinition previous=DepositCatalogLoader.loadDefinition(json,"previous copper");
        assertFalse(previous.copper().compactWorkings());assertFalse(previous.toJson().getAsJsonObject("shape").has("compact_workings"));
        assertTrue(fresh.copper().compactWorkings());
        CopperDistrict a=CopperDistrict.plan(fresh,123,"minecraft:overworld",0,0,CopperDistrictTest.STONE).get();
        CopperDistrict b=CopperDistrict.plan(previous,123,"minecraft:overworld",0,0,CopperDistrictTest.STONE).get();
        assertEquals(CopperDistrictTest.packed(a.ore()),CopperDistrictTest.packed(b.ore()));
    }
    @Test void smallAndLargeStartersStayAtomicAndPreserveEveryOre()throws Exception {
        for(int style=0;style<2;style++)for(double tier:new double[]{0,1}) {
            boolean found=false;
            for(int seed=1;seed<=16&&!found;seed++) {
                CopperDistrict body=CopperDistrict.plan(CopperDistrictTest.definition(style,tier),seed,"minecraft:overworld",-2,-3,CopperDistrictTest.STONE).get();
                Optional<AbandonedMinePlan> planned=CopperCompactMinePlanner.preferred(body,new AbandonedMineSettings(true,1),(x,z)->104,p->true);
                if(!planned.isPresent())continue;AbandonedMinePlan plan=planned.get();
                assertEquals(1,plan.chunkKeys().size());assertEquals(plan.entrance().x()>>4,plan.landing().x()>>4);assertEquals(plan.entrance().z()>>4,plan.landing().z()>>4);
                for(long key:plan.blocks().keySet()){
                    MinePoint p=MinePoint.unpack(key);assertFalse(body.isOreAt(p.x(),p.y(),p.z()));
                    if(plan.blocks().get(key)==MineBlock.AIR){assertTrue((p.x()&15)>0&&(p.x()&15)<15);assertTrue((p.z()&15)>0&&(p.z()&15)<15);}
                }
                assertTrue(CopperMinePlanner.exposedZones(body,plan)>=(tier==1?2:1));found=true;
                assertFalse(CopperCompactMinePlanner.inChunk(body,plan.entrance().x()>>4,plan.entrance().z()>>4,(x,z)->104,p->false).isPresent());
            }
            assertTrue(found,"No compact layout for style="+style+" large="+tier);
        }
    }
}
