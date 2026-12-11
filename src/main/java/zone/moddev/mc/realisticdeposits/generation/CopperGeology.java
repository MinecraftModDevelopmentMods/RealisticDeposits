package zone.moddev.mc.realisticdeposits.generation;

import java.util.*;
import com.google.gson.*;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;
import zone.moddev.mc.orespawn.api.*;
import zone.moddev.mc.realisticdeposits.geometry.*;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

/** Bake enabled raw hosts once; terrain prediction and final exact-state checks share this contract. */
final class CopperGeology implements CopperDistrict.Site {
    final boolean physical;
    private final DepositDefinition definition;
    private final MineTerrainSampler terrain;
    private final CopperPlanningSession session;
    private final GeologySampler sampler;
    private final boolean twoDimensionalBiomes;
    private final Map<Long,Boolean> classifications=new LinkedHashMap<Long,Boolean>(1024,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Long,Boolean> e){return size()>32768;}
    };
    private final Set<IBlockState> allowed=new HashSet<>(), anchors=new HashSet<>(), fines=new HashSet<>();
    private final IdentityHashMap<IBlockState,Integer> flags=new IdentityHashMap<>();
    private int flags(IBlockState state){
        Integer value=flags.get(state);
        if(value==null){
            value=(allowed.contains(state)?1:0)|(anchors.contains(state)?2:0)|(fines.contains(state)?4:0);
            if(state.getBlock()==Blocks.SANDSTONE)value|=8;
            // Third-party noncanonical states retain equality-based classification.
            if(flags.size()>=512)flags.clear();
            flags.put(state,value);
        }
        return value;
    }
    private final Map<Long,Column> columns=new LinkedHashMap<Long,Column>(1024,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Long,Column> e){return size()>32768;}
    };
    CopperGeology(DepositDefinition d,WorldServer world,GeologySampler sampler,JsonObject profile){
        this.definition=d;this.session=CopperPlanningSession.get(world,sampler,profile.toString());this.terrain=session.terrain;
        this.sampler=sampler;physical=LapisGeology.physicalStrata(profile);
        Class<?> biomes=world.provider.getBiomeProvider().getClass();
        twoDimensionalBiomes=biomes==net.minecraft.world.biome.BiomeProvider.class||biomes==net.minecraft.world.biome.BiomeProviderSingle.class;
        if(!physical){
            for(int meta:new int[]{0,1,3,5})allowed.add(Blocks.STONE.getStateFromMeta(meta));
            if(d.copper().sedimentary())allowed.add(Blocks.SANDSTONE.getDefaultState());
            anchors.addAll(allowed);return;
        }
        JsonObject rocks=profile.getAsJsonObject("rocks");
        if(rocks!=null)for(Map.Entry<String,JsonElement> entry:rocks.entrySet())if(entry.getValue().isJsonObject())add(entry.getValue().getAsJsonObject());
        for(JsonObject material:NaturalFormationHosts.materials(profile))add(material);
    }
    private void add(JsonObject rock){
        if(!rock.has("block")||(rock.has("enabled")&&!rock.get("enabled").getAsBoolean())
                ||(rock.has("ore_replaceable")&&!rock.get("ore_replaceable").getAsBoolean()))return;
        String name=rock.get("block").getAsString();int meta=rock.has("metadata")?rock.get("metadata").getAsInt():0;
        if(!permitted(name,meta,definition.copper().sedimentary()))return;
        ResourceLocation id=new ResourceLocation(name);if(!Block.REGISTRY.containsKey(id))return;
        IBlockState state=Block.REGISTRY.getObject(id).getStateFromMeta(meta);allowed.add(state);
        if(name.equals("mineralogy:shale")||name.equals("mineralogy:siltstone"))fines.add(state);
        if(intrusiveAnchor(name,meta)||definition.copper().sedimentary())anchors.add(state);
    }
    static boolean intrusiveAnchor(String id,int meta){
        return ("minecraft:stone".equals(id)&&(meta==1||meta==3))
                ||meta==0&&(id.equals("mineralogy:granite")||id.equals("mineralogy:diorite"));
    }
    static boolean permitted(String id,int meta,boolean sedimentary){
        if(sedimentary)return meta==0&&(id.equals("minecraft:sandstone")||id.equals("mineralogy:shale")||id.equals("mineralogy:siltstone"));
        return intrusiveAnchor(id,meta)||"minecraft:stone".equals(id)&&meta==5||meta==0&&Arrays.asList(
                "mineralogy:andesite","mineralogy:basalt","mineralogy:hornfels","mineralogy:vein_quartz").contains(id);
    }
    private Column column(int x,int z){
        long key=cacheKey(x,z);Column c=columns.get(key);
        if(c==null){
            CopperPlanningSession.Column raw=session.column(x,z,definition.copper().revision()==3);
            if(raw==null)return null;c=new Column(x,z,raw);columns.put(key,c);
        }return c;
    }
    IBlockState expected(int x,int y,int z){Column c=column(x,z);return c==null||c.geology.surfaceY()<0?Blocks.AIR.getDefaultState():c.state(y);}
    boolean actualAllowed(IBlockState actual,int x,int y,int z){return allowed.contains(actual)&&(!physical||actual.equals(expected(x,y,z)));}
    public boolean mappedStrata(){return physical;}
    public int candidateSites(zone.moddev.mc.realisticdeposits.model.CopperSettings settings){return settings.candidateSites(physical);}
    public boolean acceptsGeome(int x,int z){
        if(allowed.isEmpty())return false;
        if(twoDimensionalBiomes){
            // Vanilla's two-dimensional biome providers classify x/z independently
            // of surface Y. Reject unsuitable provinces before allocating terrain
            // primers. Unknown/modded providers keep the original full-height path.
            long key=cacheKey(x,z);Boolean accepted=classifications.get(key);
            if(accepted==null){String id=(session.prediction==null?sampler.sampleColumn(x,z,64).geome():session.prediction.geome(x,z,64)).toString();accepted=!"orespawn:cyano".equals(id)&&definition.geomes().contains(id);classifications.put(key,accepted);}
            if(!accepted)return false;
        }
        Column c=column(x,z);return c!=null&&c.geology.surfaceY()>=0&&!
            "orespawn:cyano".equals(c.geology.geome().toString())&&definition.geomes().contains(c.geology.geome().toString());
    }
    public boolean possibleGeome(int x,int z){
        if(session.prediction==null||!twoDimensionalBiomes)return acceptsGeome(x,z);
        if(allowed.isEmpty())return false;
        long key=cacheKey(x,z);Boolean accepted=classifications.get(key);
        if(accepted==null){String id=session.prediction.geome(x,z,64).toString();accepted=!"orespawn:cyano".equals(id)&&definition.geomes().contains(id);classifications.put(key,accepted);}
        return accepted;
    }
    private boolean contact(Column c,int y){
        if(!physical||!definition.copper().sedimentary())return true;
        if(c.contacts==null)c.contacts=new byte[256];
        if(c.contacts[y]!=0)return c.contacts[y]==1;
        boolean sandstone=false,fine=false;
        for(int py=Math.max(1,y-6);py<=Math.min(254,y+6);py++){
            int bits=flags(c.state(py));if((bits&1)==0)continue;
            sandstone|=(bits&8)!=0;
            fine|=(bits&4)!=0;
            if(sandstone&&fine)break;
        }
        c.contacts[y]=(byte)(sandstone&&fine?1:2);
        return sandstone&&fine;
    }
    public int anchorY(int x,int z,int target,int min,int max,int cover){
        Column c=column(x,z);if(c==null)return -1;
        if(c.noAnchor&&min==definition.minimumY()&&max==definition.maximumY()&&cover==definition.copper().cover())return -1;
        int high=max;
        for(int distance=0;distance<=high-min;distance++){
            for(int side=0;side<(distance==0?1:2);side++){
                int y=target+(side==0?distance:-distance);if(y<min||y>high)continue;
                if((flags(c.state(y))&2)!=0&&contact(c,y)){
                    high=Math.min(high,c.geology.surfaceY()-cover);
                    if(distance<=high-min&&y<=high)return y;
                }
            }
        }
        // Only record the universal absence when the search covered the entire
        // interval. The historical loop can truncate at a low dry surface.
        if(target>=min&&target<=max&&high==max&&min==definition.minimumY()&&max==definition.maximumY()&&cover==definition.copper().cover())c.noAnchor=true;
        return -1;
    }
    public int horizon(int x,int z,int target,int cover){
        if(!physical)return target;
        Column c=column(x,z);if(c==null)return -1;
        boolean cache=target>=0&&target<256&&cover==definition.copper().cover();
        if(cache){
            if(c.horizons==null)c.horizons=new short[256];
            if(c.horizons[target]!=0)return c.horizons[target]-2;
        }
        for(int distance=0;distance<=3;distance++)for(int side=0;side<(distance==0?1:2);side++){
            int y=target+(side==0?distance:-distance);if(eligible(c,y,cover)){if(cache)c.horizons[target]=(short)(y+2);return y;}
        }
        if(cache)c.horizons[target]=1;
        return -1;
    }
    public boolean eligible(int x,int y,int z,int cover){
        if(y<definition.minimumY()||y>definition.maximumY())return false;
        Column c=column(x,z);return c!=null&&eligible(c,y,cover);
    }
    @Override public int localLevel(int x,int z,int target,int lo,int hi,int cover,BitSet used){
        Column c=column(x,z);if(c==null)return -1;
        if(cover!=definition.copper().cover())return CopperDistrict.Site.super.localLevel(x,z,target,lo,hi,cover,used);
        if(c.localHosts==null){c.localHosts=new BitSet(256);
            for(int y=definition.minimumY();y<=definition.maximumY();y++)if(eligible(c,y,cover))c.localHosts.set(y);
        }
        int up=c.localHosts.nextSetBit(Math.max(lo,target)),down=c.localHosts.previousSetBit(Math.min(hi,target));
        while(up>=0&&up<=hi&&used!=null&&used.get(up))up=c.localHosts.nextSetBit(up+1);
        while(down>=lo&&used!=null&&used.get(down))down=c.localHosts.previousSetBit(down-1);
        if(up<0||up>hi)return down>=lo?down:-1;
        return down<lo||up-target<=target-down?up:down;
    }
    private boolean eligible(Column c,int y,int cover){
        return y>=definition.minimumY()&&y<=definition.maximumY()&&(flags(c.state(y))&1)!=0&&contact(c,y)&&c.geology.surfaceY()-y>=cover;
    }
    private static long cacheKey(int x,int z){
        // Bijective 64-bit mixing retains exact coordinate identity while
        // avoiding Long.hashCode's x^z collisions along diagonal transects.
        long value=MinePoint.chunkKey(x,z);value^=value>>>30;value*=0xBF58476D1CE4E5B9L;
        value^=value>>>27;value*=0x94D049BB133111EBL;return value^(value>>>31);
    }
    private final class Column {
        final int x,z;final GeologyColumn geology;final CopperPlanningSession.Column raw;
        IBlockState[] states;byte[] contacts;short[] horizons;boolean noAnchor;BitSet localHosts;
        Column(int x,int z,CopperPlanningSession.Column raw){this.x=x;this.z=z;this.raw=raw;this.geology=raw.geology;}
        IBlockState state(int y){
            if(y<0||y>255)return Blocks.BEDROCK.getDefaultState();
            if(physical)return raw.physicalState(y);
            if(states==null)states=new IBlockState[256];
            IBlockState state=states[y];if(state==null){state=terrain.state(x,y,z);states[y]=state;}return state;
        }
    }
}
