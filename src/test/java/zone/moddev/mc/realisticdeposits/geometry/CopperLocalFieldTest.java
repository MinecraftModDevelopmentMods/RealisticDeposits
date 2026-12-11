package zone.moddev.mc.realisticdeposits.geometry;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

class CopperLocalFieldTest {
    @Test void brokenMappedHostKeepsQuotaInItsOriginalChunkAndNeverDuplicatesOre()throws Exception{
        DepositDefinition d=CopperDistrictTest.definition(1,0);
        CopperDistrict.Candidate c=CopperDistrict.candidate(d,821,"minecraft:overworld",-3,-4,0);
        boolean east=Math.abs(Math.cos(c.direction))>=Math.abs(Math.sin(c.direction));
        CopperDistrict.Site broken=new CopperDistrict.Site(){
            public boolean mappedStrata(){return true;}
            public boolean acceptsGeome(int x,int z){return true;}
            public boolean eligible(int x,int y,int z,int cover){return Math.floorMod(east?x:z,4)==1;}
        };
        CopperDistrict body=CopperDistrict.fitCandidate(d,c,broken).get();
        CopperDistrict.Site mappedIdeal=new CopperDistrict.Site(){
            public boolean mappedStrata(){return true;}
            public boolean acceptsGeome(int x,int z){return true;}
            public boolean eligible(int x,int y,int z,int cover){return true;}
        };
        CopperDistrict ideal=CopperDistrict.fitCandidate(d,c,mappedIdeal).get();
        assertEquals(c.budget,ideal.ore().size());
        assertTrue(body.ore().size()>=c.budget*.60,"Concentrate along the suitable parts of this band");
        Set<Long> points=new HashSet<>(),checked=new HashSet<>();
        for(MinePoint p:body.ore()){
            assertTrue(points.add(p.packed()));assertTrue(broken.eligible(p.x(),p.y(),p.z(),d.copper().cover()));
            if(checked.add(MinePoint.chunkKey(p.x()>>4,p.z()>>4)))
                assertTrue(body.oreInChunk(p.x()>>4,p.z()>>4).size()<=ideal.oreInChunk(p.x()>>4,p.z()>>4).size());
        }
    }
    @Test void mappedBedCanDipAcrossItsOwnRibbonButDoesNotBecomeGenericStone()throws Exception{
        DepositDefinition d=CopperDistrictTest.definition(1,0);
        CopperDistrict.Candidate c=CopperDistrict.candidate(d,821,"minecraft:overworld",-3,-4,0);
        CopperDistrict.Site dipping=new CopperDistrict.Site(){
            public boolean mappedStrata(){return true;}
            public boolean acceptsGeome(int x,int z){return true;}
            public int anchorY(int x,int z,int target,int low,int high,int cover){return 50;}
            public boolean eligible(int x,int y,int z,int cover){
                return y==50+Math.min(19,Math.max(Math.abs(x-c.x),Math.abs(z-c.z)));
            }
        };
        CopperDistrict deposit=CopperDistrict.fitCandidate(d,c,dipping).get();
        assertTrue(deposit.ore().stream().anyMatch(p->p.y()==69),"Follow the actual dipping host");
        assertTrue(deposit.ore().size()<=c.budget);
        for(MinePoint p:deposit.ore())assertTrue(dipping.eligible(p.x(),p.y(),p.z(),d.copper().cover()));
    }
    @Test void starterProposalsContainNominalOreAreStableAndDoNotReadTerrain()throws Exception{
        DepositDefinition d=CopperDistrictTest.definition(1,1);
        CopperDistrict.Candidate c=CopperDistrict.candidate(d,821,"minecraft:overworld",-3,-4,0);
        CopperDistrict.Site footprintOnly=new CopperDistrict.Site(){
            public boolean acceptsGeome(int x,int z){return true;}
            public boolean eligible(int x,int y,int z,int cover){throw new AssertionError("Starter shortlist sampled terrain");}
        };
        CopperLocalField field=CopperLocalField.at(d,c,footprintOnly);
        Set<Long> keys=field.starts();assertTrue(keys.size()>4&&keys.size()<=12);
        assertEquals(new ArrayList<>(keys),new ArrayList<>(CopperLocalField.at(d,c,footprintOnly).starts()));
        CopperDistrict ideal=CopperDistrict.fitCandidate(d,c,CopperDistrictTest.STONE).get();
        for(long k:keys)assertFalse(ideal.oreInChunk((int)(k>>32),(int)k).isEmpty());
    }
    @Test void packSmallStrikeCanOutreachLargeOnlyInNewRevision()throws Exception{
        JsonObject json=CopperDistrictTest.definition(0,0).toJson(),shape=json.getAsJsonObject("shape");
        for(String[] range:new String[][]{{"small_strike_length","[128,128]"},{"small_width","[48,48]"},
                {"large_strike_length","[64,64]"},{"large_width","[24,24]"}}){
            shape.add(range[0],new com.google.gson.JsonParser().parse(range[1]));
        }
        assertEquals(100,DepositCatalogLoader.loadDefinition(json,"new pack").copper().radius());
        shape.addProperty("algorithm_revision",2);
        assertEquals(56,DepositCatalogLoader.loadDefinition(json,"saved pack").copper().radius());
    }
    @Test void fittedRibbonsFollowAThinHostWithoutInventingOreOutsideIt()throws Exception{
        DepositDefinition d=CopperDistrictTest.definition(1,0);
        CopperDistrict.Candidate c=CopperDistrict.candidate(d,821,"minecraft:overworld",-3,-4,0);
        CopperDistrict.Site thin=new CopperDistrict.Site(){
            public boolean acceptsGeome(int x,int z){return true;}
            public int anchorY(int x,int z,int target,int low,int high,int cover){return 50;}
            public boolean eligible(int x,int y,int z,int cover){return y==52+(Math.floorMod(x+z,24)/8);}
        };
        CopperDistrict deposit=CopperDistrict.fitCandidate(d,c,thin).get();
        assertTrue(deposit.ore().size()>=c.budget*.75,"Thin available seam should be followed");
        assertTrue(deposit.ore().size()<=c.budget);
        for(MinePoint p:deposit.ore())assertTrue(thin.eligible(p.x(),p.y(),p.z(),d.copper().cover()));
    }
    @Test void freshDefaultsOnlyAndIdealBudget()throws Exception {
        for(int style=0;style<2;style++)for(double tier:new double[]{0,1}){
            DepositDefinition d=CopperDistrictTest.definition(style,tier);
            assertEquals(3,d.copper().revision());
            assertEquals(2,CopperDistrictTest.capturedV2(style,tier).copper().revision());
            assertEquals(.25,d.effectiveBackgroundGenerationScale().getAsDouble());
            for(int seed=1;seed<=12;seed++){
                CopperDistrict.Candidate c=CopperDistrict.candidate(d,seed,"minecraft:overworld",-3,-4,0);
                CopperDistrict whole=CopperDistrict.fitCandidate(d,c,CopperDistrictTest.STONE).get();
                assertEquals(c.budget,whole.ore().size(),"budget seed "+seed+" style "+style);
                assertTrue(whole.zones().size()>=2);
            }
        }
    }
    @Test void freshChunkMatchesWholeAtNegativeBoundariesAndNeverChecksRemoteOreHosts()throws Exception {
        for(int style=0;style<2;style++){
            DepositDefinition d=CopperDistrictTest.definition(style,1);
            JsonObject json=d.toJson(),shape=json.getAsJsonObject("shape");
            shape.addProperty("candidate_sites",4);shape.addProperty("unstratified_candidate_sites",4);
            shape.addProperty("maximum_fit_attempts",3);shape.addProperty("maximum_fitted_sites",2);
            d=DepositCatalogLoader.loadDefinition(json,"sliced test");
            final int[] target={0,0}; final boolean[] restrict={false};
            CopperDistrict.Site seam=new CopperDistrict.Site(){
                public boolean acceptsGeome(int x,int z){return (x&1)==0;}
                public boolean eligible(int x,int y,int z,int cover){
                    if(restrict[0]){assertEquals(target[0],x>>4);assertEquals(target[1],z>>4);}
                    return (Math.floorMod(x+z,8)!=1);
                }
            };
            CopperLocalField.Region forward=new CopperLocalField.Region(d,384,"minecraft:overworld",-2,-3,seam);
            Map<Long,Set<String>> expected=new HashMap<>();
            for(CopperDistrict body:forward.whole())for(MinePoint p:body.ore())
                expected.computeIfAbsent(MinePoint.chunkKey(p.x()>>4,p.z()>>4),k->new HashSet<>()).add(body.identity()+":"+p.packed());
            assertFalse(expected.isEmpty());
            List<Long> keys=new ArrayList<>(expected.keySet());Collections.shuffle(keys,new Random(42));
            CopperLocalField.Region reversed=new CopperLocalField.Region(d,384,"minecraft:overworld",-2,-3,seam);
            restrict[0]=true;
            for(long k:keys){
                target[0]=(int)(k>>32);target[1]=(int)k;Set<String> actual=new HashSet<>();
                for(CopperDistrict body:reversed.inChunk(target[0],target[1]))for(MinePoint p:body.ore())
                    assertTrue(actual.add(body.identity()+":"+p.packed()));
                assertEquals(expected.get(k),actual);
            }
        }
    }
}
