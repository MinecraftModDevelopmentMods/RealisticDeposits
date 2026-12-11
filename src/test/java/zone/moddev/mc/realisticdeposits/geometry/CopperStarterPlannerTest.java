package zone.moddev.mc.realisticdeposits.geometry;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.model.*;

class CopperStarterPlannerTest {
    @Test void workingsRevisionDoesNotChangeOreOrMigrateCapturedRules()throws Exception {
        DepositDefinition current=CopperDistrictTest.definition(0,0);
        assertEquals(2,current.copper().workingsRevision());
        JsonObject json=current.toJson();json.getAsJsonObject("shape").remove("workings_revision");
        DepositDefinition old=DepositCatalogLoader.loadDefinition(json,"old captured workings");
        assertEquals(1,old.copper().workingsRevision());assertFalse(old.toJson().getAsJsonObject("shape").has("workings_revision"));
        assertEquals(CopperDistrictTest.packed(CopperDistrict.plan(current,123,"minecraft:overworld",0,0,CopperDistrictTest.STONE).get().ore()),
                CopperDistrictTest.packed(CopperDistrict.plan(old,123,"minecraft:overworld",0,0,CopperDistrictTest.STONE).get().ore()));
    }
    @Test @Tag("local-heavy") void boundedStarterCoverageDoesNotDeclineForEitherStyleOrTier()throws Exception {
        long[] seeds={3346071746553592696L,741209317L,-893146051L,608145372901L,-2719046037L,49277810623L};
        AbandonedMineSettings enabled=new AbandonedMineSettings(true,1);
        List<String> regressions=new ArrayList<>();
        for(int style=0;style<2;style++)for(double tier:new double[]{0,1}){
            int old=0,current=0;
            for(int i=0;i<64;i++){
                CopperDistrict body=CopperDistrict.plan(CopperDistrictTest.definition(style,tier),seeds[i%6],"minecraft:overworld",-2-i/6,-3,CopperDistrictTest.STONE).get();
                if(CopperCompactMinePlanner.preferred(body,enabled,(x,z)->104,p->true).isPresent())old++;
                Optional<AbandonedMinePlan> next=CopperStarterPlanner.preferred(body,enabled,(x,z)->104,p->true);
                if(!next.isPresent()){System.out.println("NO_STARTER style="+style+" tier="+tier+" case="+i+" seed="+seeds[i%6]);continue;}current++;AbandonedMinePlan plan=next.get();
                assertEquals(1,plan.chunkKeys().size());
                for(Map.Entry<Long,MineBlock> entry:plan.blocks().entrySet()){
                    MinePoint p=MinePoint.unpack(entry.getKey());assertFalse(body.isOreAt(p.x(),p.y(),p.z()));
                    if(entry.getValue()==MineBlock.AIR)assertTrue((p.x()&15)>0&&(p.x()&15)<15&&(p.z()&15)>0&&(p.z()&15)<15);
                }
                assertTrue(CopperCompactMinePlanner.exposedZones(body,plan,p->true)>=(body.large()?2:1));
                assertFalse(CopperStarterPlanner.inChunk(body,plan.entrance().x()>>4,plan.entrance().z()>>4,(x,z)->104,p->false).isPresent());
            }
            System.out.println("COPPER_STARTER_COVERAGE style="+style+" tier="+tier+" old="+old+" current="+current+" total=64");
            if(current<old)regressions.add(style+"/"+tier+" "+old+" -> "+current);
        }
        assertTrue(regressions.isEmpty(),"Copper starter coverage declined: "+regressions);
    }
}
