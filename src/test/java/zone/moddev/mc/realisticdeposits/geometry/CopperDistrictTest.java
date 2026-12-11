package zone.moddev.mc.realisticdeposits.geometry;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.model.*;

class CopperDistrictTest {
    static DepositDefinition capturedV2(int style,double large)throws Exception{
        JsonObject json=definition(style,large).toJson();
        json.getAsJsonObject("shape").addProperty("algorithm_revision",2);
        return DepositCatalogLoader.loadDefinition(json,"captured revision 2");
    }
    static DepositDefinition definition(int style, double large) throws Exception {
        try (Reader reader = new InputStreamReader(CopperDistrictTest.class.getResourceAsStream(
                "/assets/realisticdeposits/defaults/copper.json"), StandardCharsets.UTF_8)) {
            JsonObject json = new JsonParser().parse(reader).getAsJsonObject().getAsJsonArray("deposits").get(style).getAsJsonObject();
            json.getAsJsonObject("shape").addProperty("large_chance", large);
            return DepositCatalogLoader.loadDefinition(json, "test copper");
        }
    }
    static final CopperDistrict.Site STONE = new CopperDistrict.Site() {
        public boolean acceptsGeome(int x, int z) { return true; }
        public boolean eligible(int x, int y, int z, int cover) { return y >= 8 && y <= 96; }
    };
    @Test void budgetsAndTiersForBothShapes() throws Exception {
        for (int style=0;style<2;style++) for (double tier:new double[]{0,1}) {
            CopperDistrict body=CopperDistrict.plan(definition(style,tier),123,"minecraft:overworld",-2,3,STONE).get();
            assertEquals(tier==1,body.large());
            assertTrue(body.ore().size()>=(tier==1?3000:200));
            assertTrue(body.ore().size()<=(tier==1?9000:600));
            assertEquals(body.ore().size(),body.ore().stream().map(MinePoint::packed).distinct().count());
            assertTrue(body.zones().size()>=2);
        }
    }
    @Test void chunkSlicesAreOrderIndependentAndComplete() throws Exception {
        CopperDistrict a=CopperDistrict.plan(definition(0,1),-987,"minecraft:overworld",-3,-4,STONE).get();
        CopperDistrict b=CopperDistrict.plan(definition(0,1),-987,"minecraft:overworld",-3,-4,STONE).get();
        Set<Long> points=new HashSet<>();
        for(int x=a.bounds().maximumX()>>4;x>=a.bounds().minimumX()>>4;x--)
            for(int z=a.bounds().maximumZ()>>4;z>=a.bounds().minimumZ()>>4;z--)
                for(MinePoint p:a.oreInChunk(x,z)) { assertEquals(x,p.x()>>4);assertEquals(z,p.z()>>4);points.add(p.packed()); }
        assertEquals(a.ore().size(),points.size());
        assertEquals(points,new HashSet<>(packed(b.ore())));
    }
    static List<Long> packed(List<MinePoint> points) { List<Long> result=new ArrayList<>();for(MinePoint p:points)result.add(p.packed());return result; }
    @Test void unsuitableHostsRejectRatherThanDowngradeBudget() throws Exception {
        CopperDistrict.Site none=new CopperDistrict.Site() {
            public boolean acceptsGeome(int x,int z){return true;}
            public boolean eligible(int x,int y,int z,int cover){return false;}
        };
        assertFalse(CopperDistrict.plan(definition(0,1),1,"minecraft:overworld",0,0,none).isPresent());
    }
    @Test void unsuitableGeomeAndWrongDimensionReject() throws Exception {
        CopperDistrict.Site none=new CopperDistrict.Site() {
            public boolean acceptsGeome(int x,int z){return false;}
            public boolean eligible(int x,int y,int z,int cover){throw new AssertionError("Must gate geology first");}
        };
        assertFalse(CopperDistrict.plan(definition(0,0),1,"minecraft:overworld",0,0,none).isPresent());
        assertFalse(CopperDistrict.plan(definition(0,0),1,"minecraft:the_nether",0,0,STONE).isPresent());
    }
    @Test void definitionsRoundTripAndShareOneQuarterPolicy() throws Exception {
        for(int style=0;style<2;style++) {
            DepositDefinition d=definition(style,.2);
            assertTrue(d.isCopper());assertEquals(.25,d.effectiveBackgroundGenerationScale().getAsDouble());
            assertEquals(d.structuralFingerprint(),DepositCatalogLoader.loadDefinition(d.toJson(),"round trip").structuralFingerprint());
            JsonObject altered=d.toJson();altered.addProperty("region_spacing_chunks",4);
            assertEquals(4,DepositCatalogLoader.loadDefinition(altered,"copper spacing").regionSpacingChunks());
        }
    }
    @Test void multipleSitesHaveDistinctStableIdentitiesAndKeepEachBudget() throws Exception {
        DepositDefinition d=definition(0,1);Set<String> keys=new HashSet<>();Set<Long> seeds=new HashSet<>();
        for(int index=0;index<d.copper().candidateSites();index++){
            CopperDistrict.Candidate candidate=CopperDistrict.candidate(d,123,"minecraft:overworld",-2,-3,index);
            assertTrue(keys.add(candidate.identity.toString()));assertTrue(seeds.add(candidate.identity.seed()));
            assertEquals(index,candidate.identity.candidateIndex());
            assertTrue(candidate.x>=-256&&candidate.x<-128);assertTrue(candidate.z>=-384&&candidate.z<-256);
            if(index<4||index==d.copper().candidateSites()-1){
                CopperDistrict b=CopperDistrict.fitCandidate(d,candidate,STONE).get();
                assertTrue(b.ore().size()>=3000&&b.ore().size()<=9000);
                for(MinePoint p:b.ore())assertTrue(candidate.intersectsChunk(p.x()>>4,p.z()>>4));
            }
        }
    }
    @Test void revisionOneAndExistingIdentityRemainUnchanged() throws Exception {
        JsonObject old=definition(0,.2).toJson();old.getAsJsonObject("shape").remove("candidate_sites");
        old.getAsJsonObject("shape").remove("unstratified_candidate_sites");
        old.getAsJsonObject("shape").remove("maximum_fitted_sites");
        old.getAsJsonObject("shape").remove("maximum_fit_attempts");
        old.getAsJsonObject("shape").remove("compact_workings");
        old.getAsJsonObject("shape").remove("workings_revision");
        old.getAsJsonObject("shape").addProperty("algorithm_revision",1);
        DepositDefinition d=DepositCatalogLoader.loadDefinition(old,"old captured copper");
        assertEquals(1,d.copper().candidateSites());assertFalse(d.toJson().getAsJsonObject("shape").has("candidate_sites"));
        DepositIdentity identity=new DepositIdentity(123,"minecraft:overworld",d.id(),-2,-3,d.salt());
        long h=StableHash.combine(123,StableHash.string("minecraft:overworld"));h=StableHash.combine(h,StableHash.string(d.id()));
        h=StableHash.combine(h,-2);h=StableHash.combine(h,-3);h=StableHash.combine(h,d.salt());
        assertEquals(h,identity.seed());assertEquals(d.id()+"@minecraft:overworld/-2,-3",identity.toString());
        CopperDistrict a=CopperDistrict.plan(d,123,"minecraft:overworld",-2,-3,STONE).get();
        old.getAsJsonObject("shape").addProperty("candidate_sites",1);
        CopperDistrict b=CopperDistrict.plan(DepositCatalogLoader.loadDefinition(old,"explicit legacy count"),123,"minecraft:overworld",-2,-3,STONE).get();
        assertEquals(packed(a.ore()),packed(b.ore()));
    }
    @Test void boundedFitsUseAdditionalAttemptsWithoutStackingEveryAcceptedCandidate() throws Exception {
        JsonObject bounded=definition(0,0).toJson();
        bounded.getAsJsonObject("shape").addProperty("maximum_fitted_sites",8);
        DepositDefinition d=DepositCatalogLoader.loadDefinition(bounded,"explicit eight-find bound");
        List<CopperDistrict> a=CopperDistrict.region(d,123,"minecraft:overworld",-2,-3,STONE);
        assertEquals(8,a.size());assertTrue(a.size()<d.copper().candidateSites());
        List<CopperDistrict> b=CopperDistrict.region(d,123,"minecraft:overworld",-2,-3,STONE);
        for(int i=0;i<a.size();i++)assertEquals(packed(a.get(i).ore()),packed(b.get(i).ore()));
        JsonObject earlier=d.toJson();earlier.getAsJsonObject("shape").remove("maximum_fitted_sites");
        earlier.getAsJsonObject("shape").remove("maximum_fit_attempts");
        DepositDefinition legacy=DepositCatalogLoader.loadDefinition(earlier,"uncapped captured revision two");
        assertFalse(legacy.copper().limited(legacy.copper().candidateSites()));
        assertFalse(legacy.toJson().getAsJsonObject("shape").has("maximum_fitted_sites"));
    }
    @Test void optionalUnstratifiedDensityIsCapturedWithoutMigratingEarlierProfiles() throws Exception {
        JsonObject json=definition(0,.2).toJson(),shape=json.getAsJsonObject("shape");
        shape.remove("unstratified_candidate_sites");
        DepositDefinition earlier=DepositCatalogLoader.loadDefinition(json,"earlier revision two");
        assertEquals(earlier.copper().candidateSites(),earlier.copper().candidateSites(false));
        assertFalse(earlier.toJson().getAsJsonObject("shape").has("unstratified_candidate_sites"));
        shape.addProperty("unstratified_candidate_sites",4);
        DepositDefinition current=DepositCatalogLoader.loadDefinition(json,"captured fallback");
        assertEquals(4,current.copper().candidateSites(false));
        assertEquals(current.copper().candidateSites(),current.copper().candidateSites(true));
        assertEquals(current.structuralFingerprint(),DepositCatalogLoader.loadDefinition(current.toJson(),"reload fallback").structuralFingerprint());
        // The smaller count covers the entire region, rather than taking one corner of the physical grid.
        CopperDistrict.Candidate last=CopperDistrict.candidate(current,123,"minecraft:overworld",-2,-3,3,4);
        assertTrue(last.x>=-192&&last.z>=-320);
        assertNull(CopperDistrict.candidate(current,123,"minecraft:overworld",-2,-3,4,4));
        shape.addProperty("unstratified_candidate_sites",129);
        assertThrows(IllegalArgumentException.class,()->DepositCatalogLoader.loadDefinition(json,"invalid fallback"));
    }
    @Test void workingsPreserveEveryPlannedOreAndExposeTheRequiredZones() throws Exception {
        for(int style=0;style<2;style++) {
            boolean found=false;
            for(int seed=1;seed<=12&&!found;seed++) {
                CopperDistrict b=CopperDistrict.plan(definition(style,1),seed,"minecraft:overworld",0,0,STONE).get();
                Optional<AbandonedMinePlan> plan=CopperMinePlanner.plan(b,new AbandonedMineSettings(true,1),(x,z)->104);
                if(!plan.isPresent())continue;
                for(long position:plan.get().blocks().keySet()) {
                    MinePoint p=MinePoint.unpack(position);assertFalse(b.isOreAt(p.x(),p.y(),p.z()));
                }
                assertTrue(CopperMinePlanner.exposedZones(b,plan.get())>=2);found=true;
            }
            assertTrue(found,"No workable large copper example for style "+style);
        }
    }
}
