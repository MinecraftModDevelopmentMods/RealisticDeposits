package zone.moddev.mc.realisticdeposits.geometry;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

class CopperRegionIndexTest {
    @Test void cappedSelectionIsIndependentOfChunkVisitOrder()throws Exception{
        for(int style=0;style<2;style++)for(int limit:new int[]{1,3,8}){
            JsonObject json=CopperDistrictTest.capturedV2(style,0).toJson(),shape=json.getAsJsonObject("shape");
            shape.addProperty("candidate_sites",8);shape.addProperty("maximum_fitted_sites",limit);
            shape.addProperty("maximum_fit_attempts",limit==8?4:8);
            DepositDefinition d=DepositCatalogLoader.loadDefinition(json,"region index test");
            CopperDistrict.Site site=new CopperDistrict.Site(){
                public boolean acceptsGeome(int x,int z){return (x&3)!=0;}
                public boolean eligible(int x,int y,int z,int cover){return (Math.floorDiv(x,8)&3)!=0;}
            };
            for(int seed:new int[]{41,72}){
                List<CopperDistrict> expected=CopperDistrict.region(d,seed,"minecraft:overworld",-1,0,site);
                CopperDistrict.RegionIndex index=new CopperDistrict.RegionIndex(d,seed,"minecraft:overworld",-1,0,site),
                    sliced=new CopperDistrict.RegionIndex(d,seed,"minecraft:overworld",-1,0,site);
                List<int[]> chunks=new ArrayList<>();for(int x=-12;x<5;x++)for(int z=-4;z<13;z++)chunks.add(new int[]{x,z});
                Collections.shuffle(chunks,new Random(seed));
                for(int[] c:chunks){
                    List<Integer> ids=new ArrayList<>(),actual=new ArrayList<>();
                    for(CopperDistrict b:expected)if(b.bounds().intersectsChunk(c[0],c[1]))ids.add(b.identity().candidateIndex());
                    for(CopperDistrict b:index.inChunk(c[0],c[1]))actual.add(b.identity().candidateIndex());
                    assertEquals(ids,actual);
                    ids.clear();actual.clear();
                    for(CopperDistrict b:expected)if(!b.oreInChunk(c[0],c[1]).isEmpty())ids.add(b.identity().candidateIndex());
                    for(CopperDistrict b:sliced.oreInChunk(c[0],c[1]))if(!b.oreInChunk(c[0],c[1]).isEmpty())actual.add(b.identity().candidateIndex());
                    assertEquals(ids,actual);
                }
            }
        }
    }
}
