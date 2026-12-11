package zone.moddev.mc.realisticdeposits.model;

import com.google.gson.*;

/** Copper-only, revisioned geometry. Existing shapes and fingerprints are unchanged. */
public final class CopperSettings implements DepositShapeSettings {
    private final String type;
    private final IntRange smallOre, largeOre, smallStrike, largeStrike, smallWidth, largeWidth;
    private final double largeChance;
    private final int cover, revision, candidateSites;
    private final Integer unstratifiedSites;
    private final Integer maximumFittedSites;
    private final Integer maximumFitAttempts;
    private final Boolean compactWorkings;
    private final Integer workingsRevision;
    public CopperSettings(String type, IntRange smallOre, IntRange largeOre, IntRange smallStrike,
            IntRange largeStrike, IntRange smallWidth, IntRange largeWidth, double largeChance, int cover, int revision) {
        this(type,smallOre,largeOre,smallStrike,largeStrike,smallWidth,largeWidth,largeChance,cover,revision,1);
    }
    public CopperSettings(String type, IntRange smallOre, IntRange largeOre, IntRange smallStrike,
            IntRange largeStrike, IntRange smallWidth, IntRange largeWidth, double largeChance, int cover, int revision, int candidateSites) {
        this(type,smallOre,largeOre,smallStrike,largeStrike,smallWidth,largeWidth,largeChance,cover,revision,candidateSites,null);
    }
    public CopperSettings(String type, IntRange smallOre, IntRange largeOre, IntRange smallStrike,
            IntRange largeStrike, IntRange smallWidth, IntRange largeWidth, double largeChance, int cover, int revision,
            int candidateSites, Integer unstratifiedSites) {
        this(type,smallOre,largeOre,smallStrike,largeStrike,smallWidth,largeWidth,largeChance,cover,revision,candidateSites,unstratifiedSites,null);
    }
    public CopperSettings(String type, IntRange smallOre, IntRange largeOre, IntRange smallStrike,
            IntRange largeStrike, IntRange smallWidth, IntRange largeWidth, double largeChance, int cover, int revision,
            int candidateSites, Integer unstratifiedSites, Integer maximumFittedSites) {
        this(type,smallOre,largeOre,smallStrike,largeStrike,smallWidth,largeWidth,largeChance,cover,revision,candidateSites,unstratifiedSites,maximumFittedSites,null);
    }
    public CopperSettings(String type, IntRange smallOre, IntRange largeOre, IntRange smallStrike,
            IntRange largeStrike, IntRange smallWidth, IntRange largeWidth, double largeChance, int cover, int revision,
            int candidateSites, Integer unstratifiedSites, Integer maximumFittedSites, Integer maximumFitAttempts) {
        this(type,smallOre,largeOre,smallStrike,largeStrike,smallWidth,largeWidth,largeChance,cover,revision,candidateSites,unstratifiedSites,maximumFittedSites,maximumFitAttempts,null);
    }
    public CopperSettings(String type, IntRange smallOre, IntRange largeOre, IntRange smallStrike,
            IntRange largeStrike, IntRange smallWidth, IntRange largeWidth, double largeChance, int cover, int revision,
            int candidateSites, Integer unstratifiedSites, Integer maximumFittedSites, Integer maximumFitAttempts, Boolean compactWorkings) {
        this(type,smallOre,largeOre,smallStrike,largeStrike,smallWidth,largeWidth,largeChance,cover,revision,candidateSites,
                unstratifiedSites,maximumFittedSites,maximumFitAttempts,compactWorkings,null);
    }
    public CopperSettings(String type, IntRange smallOre, IntRange largeOre, IntRange smallStrike,
            IntRange largeStrike, IntRange smallWidth, IntRange largeWidth, double largeChance, int cover, int revision,
            int candidateSites, Integer unstratifiedSites, Integer maximumFittedSites, Integer maximumFitAttempts, Boolean compactWorkings,Integer workingsRevision) {
        if (!type.equals("copper_stockwork") && !type.equals("copper_stratabound")) throw new IllegalArgumentException("Unknown copper shape");
        if (revision < 1 || revision > 3) throw new IllegalArgumentException("Unsupported copper algorithm revision: "+revision);
        if (candidateSites<1 || candidateSites>128 || revision==1 && candidateSites!=1)
            throw new IllegalArgumentException("Copper candidate_sites must be 1..128; revision 1 has one site");
        if(unstratifiedSites!=null&&(revision<2||unstratifiedSites<1||unstratifiedSites>candidateSites))
            throw new IllegalArgumentException("Copper unstratified_candidate_sites must be 1..candidate_sites in revision 2");
        if(maximumFittedSites!=null&&(revision<2||maximumFittedSites<1||maximumFittedSites>candidateSites))
            throw new IllegalArgumentException("Copper maximum_fitted_sites must be 1..candidate_sites in revision 2");
        if(maximumFitAttempts!=null&&(revision<2||maximumFitAttempts<1||maximumFitAttempts>candidateSites))
            throw new IllegalArgumentException("Copper maximum_fit_attempts must be 1..candidate_sites in revision 2");
        check(smallOre, 50, 2000);check(largeOre,1000,12000);check(smallStrike,24,128);check(largeStrike,64,256);
        check(smallWidth,4,48);check(largeWidth,24,128);
        if (!Double.isFinite(largeChance)||largeChance<0||largeChance>1||cover<8||cover>32) throw new IllegalArgumentException("Invalid copper tier chance/cover");
        this.type=type;this.smallOre=smallOre;this.largeOre=largeOre;this.smallStrike=smallStrike;
        this.largeStrike=largeStrike;this.smallWidth=smallWidth;this.largeWidth=largeWidth;this.largeChance=largeChance;this.cover=cover;
        this.revision=revision;this.candidateSites=candidateSites;this.unstratifiedSites=unstratifiedSites;
        this.maximumFittedSites=maximumFittedSites;
        this.maximumFitAttempts=maximumFitAttempts;
        this.compactWorkings=compactWorkings;
        if(workingsRevision!=null&&(workingsRevision!=1&&workingsRevision!=2||!Boolean.TRUE.equals(compactWorkings)))
            throw new IllegalArgumentException("Copper workings_revision must be 1 or 2 and requires compact_workings");
        this.workingsRevision=workingsRevision;
    }
    private static void check(IntRange range,int min,int max) {
        if(range.minimum()<min||range.maximum()>max) throw new IllegalArgumentException("Copper range outside "+min+".."+max);
    }
    public String type(){return type;}
    public boolean sedimentary(){return type.equals("copper_stratabound");}
    public IntRange ore(boolean large){return large?largeOre:smallOre;}
    public IntRange strike(boolean large){return large?largeStrike:smallStrike;}
    public IntRange width(boolean large){return large?largeWidth:smallWidth;}
    public double largeChance(){return largeChance;}
    public int cover(){return cover;}
    public int revision(){return revision;}
    public int candidateSites(){return candidateSites;}
    public int candidateSites(boolean physical){return !physical&&unstratifiedSites!=null?unstratifiedSites:candidateSites;}
    public int maximumFittedSites(int sites){return maximumFittedSites==null?sites:Math.min(sites,maximumFittedSites);}
    public int maximumFitAttempts(int sites){return maximumFitAttempts==null?sites:Math.min(sites,maximumFitAttempts);}
    public boolean limited(int sites){return maximumFittedSites(sites)<sites||maximumFitAttempts(sites)<sites;}
    public boolean compactWorkings(){return Boolean.TRUE.equals(compactWorkings);}
    public int workingsRevision(){return workingsRevision==null?1:workingsRevision;}
    public int radius(){
        int extent=largeStrike.maximum()+largeWidth.maximum();
        // A pack may configure a long, narrow small strike and a short, rich
        // large body. Only new rules use the corrected lookup envelope.
        if(revision==3)extent=Math.max(extent,smallStrike.maximum()+smallWidth.maximum());
        return extent/2+12;
    }
    public JsonObject toJson(){
        JsonObject json=new JsonObject();json.addProperty("type",type);json.addProperty("algorithm_revision",revision);
        if(revision>=2)json.addProperty("candidate_sites",candidateSites);
        if(unstratifiedSites!=null)json.addProperty("unstratified_candidate_sites",unstratifiedSites);
        if(maximumFittedSites!=null)json.addProperty("maximum_fitted_sites",maximumFittedSites);
        if(maximumFitAttempts!=null)json.addProperty("maximum_fit_attempts",maximumFitAttempts);
        if(compactWorkings!=null)json.addProperty("compact_workings",compactWorkings);
        if(workingsRevision!=null)json.addProperty("workings_revision",workingsRevision);
        json.addProperty("large_chance",largeChance);json.addProperty("surface_cover",cover);
        add(json,"small_ore_blocks",smallOre);add(json,"large_ore_blocks",largeOre);
        add(json,"small_strike_length",smallStrike);add(json,"large_strike_length",largeStrike);
        add(json,"small_width",smallWidth);add(json,"large_width",largeWidth);return json;
    }
    private static void add(JsonObject json,String key,IntRange range){
        JsonArray values=new JsonArray();values.add(new JsonPrimitive(range.minimum()));values.add(new JsonPrimitive(range.maximum()));json.add(key,values);
    }
}
