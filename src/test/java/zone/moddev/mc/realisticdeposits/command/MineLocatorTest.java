package zone.moddev.mc.realisticdeposits.command;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import net.minecraft.nbt.NBTTagCompound;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.generation.MineLocatorPredictions;
import zone.moddev.mc.realisticdeposits.generation.MineWorldData;
import zone.moddev.mc.realisticdeposits.geometry.*;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

class MineLocatorTest {
    static JsonObject json(String file) throws Exception {
        return new JsonParser().parse(new String(Files.readAllBytes(Paths.get(
                "src/main/resources/assets/realisticdeposits/defaults/"+file+".json")),StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("deposits").get(0).getAsJsonObject();
    }
    static DepositDefinition iron() throws Exception { return DepositCatalogLoader.loadDefinition(json("vanilla"),"test"); }
    static MineLocator.Location point(String key,int x,int y,int z) {
        return new MineLocator.Location(key,"iron",key,new MinePoint(x,y,z),null,false);
    }
    static AbandonedMinePlan plan(int x,int y,int z) {
        Map<Long,MineBlock> cells=new LinkedHashMap<>();
        cells.put(new MinePoint(x,y,z).packed(),MineBlock.AIR);
        cells.put(new MinePoint(x,y-1,z).packed(),MineBlock.PLANKS);
        return new AbandonedMinePlan(42,new MinePoint(x,y,z),new MinePoint(x,y-1,z),cells);
    }
    @Test void filtersAcceptAnyResourceAliasAndExactId() throws Exception {
        DepositDefinition d=iron();assertEquals("iron",MineLocator.type(d));
        assertTrue(MineLocator.matches("any",d.id(),"iron"));
        assertTrue(MineLocator.matches("iron",d.id(),"iron"));
        assertTrue(MineLocator.matches(d.id(),d.id(),"iron"));
        assertFalse(MineLocator.matches("gold",d.id(),"iron"));
        assertEquals("realisticdeposits:overworld_diamond_pipes",MineLocator.definitionId(
                "realisticdeposits:overworld_diamond_pipes/pipe_2@minecraft:overworld/-3,-7"));
    }
    @Test void recordedSearchRanksEntrancesNotDepthOrInsertionOrderAndDoesNotWrite() throws Exception {
        MineWorldData data=new MineWorldData("test");DepositDefinition iron=iron();
        data.accept("far",plan(90,30,0),iron);data.accept("near",plan(-12,240,0),iron);
        data.reject("rejected","Water");data.setDirty(false);
        NBTTagCompound before=data.writeToNBT(new NBTTagCompound());
        MineLocator.Location found=MineLocator.recorded(data,"iron",0,0,128);
        assertEquals("near",found.key);assertFalse(found.entranceBuilt);
        assertNull(MineLocator.recorded(data,"gold",0,0,128));
        assertNull(MineLocator.recorded(data,"any",0,0,5));
        assertEquals(before,data.writeToNBT(new NBTTagCompound()));assertFalse(data.isDirty());
        data.sectionHandled("near",-1,0);data.setDirty(false);
        assertTrue(MineLocator.recorded(data,"any",0,0,128).entranceBuilt);assertFalse(data.isDirty());
    }
    @Test void legacyPlansStillExposeTheirFrozenEntrancesAfterReload() {
        MineWorldData original=new MineWorldData("test");String key="realisticdeposits:overworld_iron_formation@minecraft:overworld/-1,-1";
        original.accept(key,plan(-18,75,-33));MineWorldData loaded=new MineWorldData("test");
        loaded.readFromNBT(original.writeToNBT(new NBTTagCompound()));loaded.setDirty(false);
        MineLocator.Location found=MineLocator.recorded(loaded,"iron",0,0,100);
        assertEquals(new MinePoint(-18,75,-33),found.entrance);assertFalse(loaded.isDirty());
    }
    @Test void negativeRegionsUseFloorDivisionAndBoundsStopOnlyAfterTheNearestIsProven() throws Exception {
        MineLocator.Search search=new MineLocator.Search(Collections.singletonList(iron()),-1,-1,64);
        MineLocator.Cell first=search.next();assertEquals(-1,first.x);assertEquals(-1,first.z);
        search.consider(point("z",-2,90,-1));search.consider(point("a",-1,10,-2));
        assertEquals("a",search.best().key);
        // Regions touching the same distance must still be checked for ties.
        MineLocator.Cell next;int remaining=0;
        while((next=search.next())!=null){assertTrue(next.minimumSquared<=1);remaining++;}
        assertTrue(remaining<=3);assertEquals("a",search.best().key);
        assertThrows(IllegalArgumentException.class,()->new MineLocator.Search(Collections.singletonList(iron()),0,0,0));
        assertThrows(IllegalArgumentException.class,()->new MineLocator.Search(Collections.singletonList(iron()),0,0,32769));
    }
    @Test void radiusBoundaryIsInclusiveAndOutsideCandidatesAreNeverReturned() throws Exception {
        MineLocator.Search search=new MineLocator.Search(Collections.singletonList(iron()),0,0,5);
        search.consider(point("outside",6,20,0));assertNull(search.best());
        search.consider(point("edge",3,20,4));assertEquals("edge",search.best().key);
    }
    @Test void emptyAndSmallSpacingSearchesAreBounded() throws Exception {
        assertNull(new MineLocator.Search(Collections.emptyList(),0,0,8192).next());
        JsonObject j=json("vanilla");j.addProperty("region_spacing_chunks",8);
        DepositDefinition d=DepositCatalogLoader.loadDefinition(j,"test");
        assertThrows(IllegalArgumentException.class,()->new MineLocator.Search(Collections.singletonList(d),0,0,32768));
    }
    static JsonObject profile(JsonObject definition,String pattern,boolean enabled) {
        JsonObject settings=new JsonObject();settings.add("definition",definition);
        JsonObject p=new JsonObject();p.addProperty("type",pattern);p.add("settings",settings);
        JsonObject dim=new JsonObject();dim.addProperty("enabled",enabled);dim.addProperty("frequency",1);dim.add("pattern",p);
        JsonObject dimensions=new JsonObject();dimensions.add("minecraft:overworld",dim);
        JsonObject ore=new JsonObject();ore.addProperty("enabled",true);ore.add("dimensions",dimensions);
        JsonObject ores=new JsonObject();ores.add("test:rule",ore);JsonObject root=new JsonObject();root.add("ores",ores);return root;
    }
    @Test void worldRulesAreAuthoritativeAndProfileExtractionDoesNotMutateTheSnapshot() throws Exception {
        JsonObject j=json("emerald");j.addProperty("enabled",false);
        JsonObject p=profile(j,"realisticdeposits:emerald_pockets",true);String before=p.toString();
        List<DepositDefinition> definitions=MineLocatorPredictions.definitions(p);
        assertEquals(1,definitions.size());assertTrue(definitions.get(0).enabled());assertEquals(before,p.toString());
        assertTrue(MineLocatorPredictions.definitions(profile(j,"realisticdeposits:emerald_pockets",false)).isEmpty());
        assertTrue(MineLocatorPredictions.definitions(new JsonObject()).isEmpty());
    }
    @Test void placersAndForeignPatternsAreNotReportedAsUndergroundMines() throws Exception {
        assertTrue(MineLocatorPredictions.definitions(profile(json("gold"),"realisticdeposits:gold_placer",true)).isEmpty());
        assertTrue(MineLocatorPredictions.definitions(profile(json("vanilla"),"othermod:seam",true)).isEmpty());
    }
}
