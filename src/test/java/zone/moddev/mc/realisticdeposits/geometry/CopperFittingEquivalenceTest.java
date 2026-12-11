package zone.moddev.mc.realisticdeposits.geometry;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

class CopperFittingEquivalenceTest {
    @Test void boundedSelectionExactlyMatchesFullSortIncludingFittedDuplicates()throws Exception {
        for(int style=0;style<2;style++)for(double tier:new double[]{0,1})for(int seed=1;seed<=12;seed++){
            DepositDefinition d=CopperDistrictTest.capturedV2(style,tier);
            CopperDistrict.Site site=new CopperDistrict.Site(){
                public boolean acceptsGeome(int x,int z){return true;}
                public int horizon(int x,int z,int y,int cover){return Math.floorDiv(y,3)*3;}
                public boolean eligible(int x,int y,int z,int cover){return Math.floorMod(x*17+y*13+z*23,7)!=0;}
            };
            Optional<CopperDistrict> a=CopperDistrict.plan(d,seed,"minecraft:overworld",-2,-3,site);
            CopperDistrictReference.Site original=new CopperDistrictReference.Site(){
                public boolean acceptsGeome(int x,int z){return site.acceptsGeome(x,z);}
                public int horizon(int x,int z,int y,int cover){return site.horizon(x,z,y,cover);}
                public boolean eligible(int x,int y,int z,int cover){return site.eligible(x,y,z,cover);}
            };
            Optional<CopperDistrictReference> b=CopperDistrictReference.plan(d,seed,"minecraft:overworld",-2,-3,original);
            assertEquals(b.isPresent(),a.isPresent());
            if(a.isPresent()){
                assertEquals(CopperDistrictTest.packed(b.get().ore()),CopperDistrictTest.packed(a.get().ore()));
                assertEquals(b.get().zones().size(),a.get().zones().size());
                for(int i=0;i<a.get().zones().size();i++)assertEquals(CopperDistrictTest.packed(b.get().zones().get(i)),CopperDistrictTest.packed(a.get().zones().get(i)));
                CopperDistrict.Candidate header=CopperDistrict.candidate(d,seed,"minecraft:overworld",-2,-3,0);
                for(MinePoint p:a.get().ore())assertTrue(header.intersectsChunk(p.x()>>4,p.z()>>4));
            }
        }
    }
}
