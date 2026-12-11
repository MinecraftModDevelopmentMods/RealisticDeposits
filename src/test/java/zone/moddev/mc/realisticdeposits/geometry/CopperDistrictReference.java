package zone.moddev.mc.realisticdeposits.geometry;

import java.util.*;
import zone.moddev.mc.realisticdeposits.model.*;

/** Immutable host-fitted copper positions. Neither planning nor slicing reads generated chunks. */
public final class CopperDistrictReference implements MineableDepositBody {
    public interface Site {
        boolean acceptsGeome(int x,int z);
        boolean eligible(int x,int y,int z,int cover);
        default int anchorY(int x,int z,int target,int minimum,int maximum,int cover){return target;}
        default int horizon(int x,int z,int target,int cover){return target;}
        default int candidateSites(CopperSettings settings){return settings.candidateSites();}
    }
    private final DepositIdentity identity;
    private final List<MinePoint> ore;
    private final List<List<MinePoint>> zones;
    private final Map<Long,List<MinePoint>> chunks;
    private final Set<Long> positions;
    private final BlockBounds bounds;
    private final int strike,cover,cx,cy,cz;
    private final boolean large;
    private final double direction;
    private CopperDistrictReference(DepositIdentity identity,List<MinePoint> ore,List<List<MinePoint>> zones,
            int strike,int cover,boolean large,int cx,int cy,int cz,double direction){
        this.identity=identity;this.ore=Collections.unmodifiableList(ore);this.strike=strike;this.cover=cover;
        this.large=large;this.cx=cx;this.cy=cy;this.cz=cz;this.direction=direction;
        List<List<MinePoint>> immutable=new ArrayList<>();
        for(List<MinePoint> zone:zones)if(!zone.isEmpty())immutable.add(Collections.unmodifiableList(zone));
        this.zones=Collections.unmodifiableList(immutable);
        Map<Long,List<MinePoint>> slices=new LinkedHashMap<>();Set<Long> set=new HashSet<>();
        int x0=Integer.MAX_VALUE,z0=x0,y0=255,x1=Integer.MIN_VALUE,z1=x1,y1=0;
        for(MinePoint p:ore){
            set.add(StableHash.mix(p.packed()));slices.computeIfAbsent(MinePoint.chunkKey(p.x()>>4,p.z()>>4),k->new ArrayList<>()).add(p);
            x0=Math.min(x0,p.x());x1=Math.max(x1,p.x());y0=Math.min(y0,p.y());y1=Math.max(y1,p.y());z0=Math.min(z0,p.z());z1=Math.max(z1,p.z());
        }
        slices.replaceAll((k,v)->Collections.unmodifiableList(v));chunks=Collections.unmodifiableMap(slices);
        positions=Collections.unmodifiableSet(set);bounds=new BlockBounds(x0,y0,z0,x1,y1,z1);
    }
    public static Optional<CopperDistrictReference> plan(DepositDefinition d,long seed,String dimension,int rx,int rz,Site site){
        return plan(d,seed,dimension,rx,rz,site,0);
    }
    public static Optional<CopperDistrictReference> plan(DepositDefinition d,long seed,String dimension,int rx,int rz,Site site,int index){
        if(index>0&&d.copper().limited(site.candidateSites(d.copper())))
            return region(d,seed,dimension,rx,rz,site).stream().filter(b->b.identity().candidateIndex()==index).findFirst();
        Candidate candidate=candidate(d,seed,dimension,rx,rz,index,site.candidateSites(d.copper()));
        return candidate==null?Optional.empty():fitCandidate(d,candidate,site);
    }
    /** Candidate attempts are fallbacks, not permission to stack every fit in an already rich region. */
    public static List<CopperDistrictReference> region(DepositDefinition d,long seed,String dimension,int rx,int rz,Site site){
        List<CopperDistrictReference> fitted=new ArrayList<>();int sites=site.candidateSites(d.copper());
        int attempts=0;
        for(int index=0;index<sites&&fitted.size()<d.copper().maximumFittedSites(sites)&&attempts<d.copper().maximumFitAttempts(sites);index++){
            Candidate candidate=candidate(d,seed,dimension,rx,rz,index,sites);
            if(candidate!=null&&anchorAvailable(d,candidate,site)){
                attempts++;fitCandidate(d,candidate,site).ifPresent(fitted::add);
            }
        }
        return Collections.unmodifiableList(fitted);
    }
    private static boolean anchorAvailable(DepositDefinition d,Candidate c,Site site){
        if(!site.acceptsGeome(c.x,c.z))return false;
        for(int attempt=0;attempt<4;attempt++){
            int desired=d.minimumY()+Math.floorMod(c.target-d.minimumY()+attempt*23,d.maximumY()-d.minimumY()+1);
            int y=site.anchorY(c.x,c.z,desired,d.minimumY(),d.maximumY(),d.copper().cover());
            if(y>=d.minimumY()&&y<=d.maximumY())return true;
        }
        return false;
    }
    /** Cheap spatial header; generation must reject non-intersecting headers before expensive host fitting. */
    public static Candidate candidate(DepositDefinition d,long seed,String dimension,int rx,int rz,int index){
        return !d.isCopper()?null:candidate(d,seed,dimension,rx,rz,index,d.copper().candidateSites());
    }
    public static Candidate candidate(DepositDefinition d,long seed,String dimension,int rx,int rz,int index,int sites){
        if(!d.isCopper()||!d.enabled()||!d.dimensions().contains(dimension)||index<0||index>=sites)return null;
        if(sites<1||sites>d.copper().candidateSites())throw new IllegalArgumentException("Invalid effective copper site count");
        DepositIdentity id=new DepositIdentity(seed,dimension,d.id(),rx,rz,d.salt(),index);
        if(StableHash.unit(id.seed()^0x543AF1374F6E29A1L)>=d.selectionChance())return null;
        Random random=new Random(id.seed());int size=d.regionSpacingChunks()*16;
        int columns=(int)Math.ceil(Math.sqrt(sites)),rows=(sites+columns-1)/columns;
        int slot=index;
        if(d.copper().limited(sites)){
            int stride=Math.max(1,(int)(sites*.61803398875));while(gcd(stride,sites)!=1)stride++;
            long base=new DepositIdentity(seed,dimension,d.id(),rx,rz,d.salt()).seed();
            slot=(int)Math.floorMod(index*(long)stride+Math.floorMod(StableHash.mix(base),sites),sites);
        }
        int left=(slot%columns)*size/columns,right=(slot%columns+1)*size/columns;
        int front=(slot/columns)*size/rows,back=(slot/columns+1)*size/rows;
        long lx=(long)rx*size+left+random.nextInt(right-left),lz=(long)rz*size+front+random.nextInt(back-front);
        if(Math.abs(lx)>29_999_500||Math.abs(lz)>29_999_500)return null;
        CopperSettings settings=d.copper();boolean large=StableHash.unit(id.seed()^0x7A88432DF912A1L)<settings.largeChance();
        int strike=settings.strike(large).sample(random),width=settings.width(large).sample(random),budget=settings.ore(large).sample(random);
        int target=d.minimumY()+random.nextInt(d.maximumY()-d.minimumY()+1);
        double direction=random.nextDouble()*Math.PI*2;
        return new Candidate(id,(int)lx,target,(int)lz,strike,width,budget,large,direction);
    }
    private static int gcd(int a,int b){while(b!=0){int next=a%b;a=b;b=next;}return a;}
    public static Optional<CopperDistrictReference> fitCandidate(DepositDefinition d,Candidate candidate,Site site){
        int lx=candidate.x,lz=candidate.z,target=candidate.target,strike=candidate.strike,width=candidate.width,budget=candidate.budget;
        DepositIdentity id=candidate.identity;boolean large=candidate.large;double direction=candidate.direction;
        CopperSettings settings=d.copper();if(!site.acceptsGeome(lx,lz))return Optional.empty();
        // Same candidate, dimensions and budget for every fit attempt. Never turn a failed large find into a small one.
        for(int attempt=0;attempt<4;attempt++){
            int desired=d.minimumY()+Math.floorMod(target-d.minimumY()+attempt*23,d.maximumY()-d.minimumY()+1);
            int y=site.anchorY(lx,lz,desired,d.minimumY(),d.maximumY(),settings.cover());
            if(y<d.minimumY()||y>d.maximumY())continue;
            Optional<CopperDistrictReference> body=fit(d,id,site,lx,y,lz,strike,width,budget,large,direction+attempt*.17);
            if(body.isPresent())return body;
        }
        return Optional.empty();
    }
    public static final class Candidate {
        public final DepositIdentity identity;
        public final int x,target,z,strike,width,budget;
        public final boolean large;public final double direction;
        Candidate(DepositIdentity id,int x,int y,int z,int strike,int width,int budget,boolean large,double direction){
            identity=id;this.x=x;target=y;this.z=z;this.strike=strike;this.width=width;this.budget=budget;this.large=large;this.direction=direction;
        }
        public boolean intersectsChunk(int cx,int cz){int radius=(strike+width)/2+12;
            return x+radius>=(cx<<4)&&x-radius<=(cx<<4)+15&&z+radius>=(cz<<4)&&z-radius<=(cz<<4)+15;}
    }
    private static Optional<CopperDistrictReference> fit(DepositDefinition d,DepositIdentity id,Site site,int x,int y,int z,
            int strike,int width,int budget,boolean large,double direction){
        boolean beds=d.copper().sedimentary();int count=beds?(large?4:2):(large?8:3);
        List<Cell> candidates=new ArrayList<>();double previous=-1;
        // Score bands are exact lower bounds, not a sampling approximation. Once
        // a band contains the complete budget, excluded higher scores cannot win.
        for(double limit:new double[]{.25,.5,Double.POSITIVE_INFINITY}){
        Random random=new Random(id.seed()^0x6D34CFEA1L);
        for(int zone=0;zone<count;zone++){
            double bearing=beds?direction:direction+(zone-count*.5)*.13;
            double cosine=Math.cos(bearing),sine=Math.sin(bearing),phase=random.nextDouble()*6.28;
            int vertical=beds?(zone-count/2)*(4+random.nextInt(9)):(int)Math.round((zone/(double)(count-1)-.5)*(large?32:8));
            int halfWidth=beds?width/2:Math.max(3,width/8);
            double shift=beds?0:(zone/(double)(count-1)-.5)*width*.65;
            for(int u=-strike/2;u<=strike/2;u++){
                double taper=Math.sqrt(Math.max(0,1-Math.pow(u/(strike*.51),2)));
                int cross=(int)Math.floor(halfWidth*taper);
                for(int v=-cross;v<=cross;v++){
                    double bend=Math.sin(u/(beds?45.0:23.0)+phase)*(beds?2:3);
                    int px=x+(int)Math.round(cosine*u-sine*(v+shift+bend));
                    int pz=z+(int)Math.round(sine*u+cosine*(v+shift+bend));
                    int py=y+vertical+(int)Math.round(Math.sin(u/38.0+phase)*(beds?2:5)+(beds?u*.035:u*.08));
                    for(int dy=-1;dy<=1;dy++){
                        int yy=py+dy;if(yy<d.minimumY()||yy>d.maximumY())continue;
                        // Irregular rich ribbons are prioritised over a genuinely sparse outer halo.
                        double ribbon=beds?Math.abs(v-Math.sin(u/27.0+phase)*halfWidth*.32)/Math.max(1,halfWidth):Math.abs(v)/(double)Math.max(1,halfWidth);
                        double base=ribbon+Math.abs(dy)*.16;if(base>limit)continue;
                        long hash=StableHash.combine(id.seed(),new MinePoint(px,yy,pz).packed());
                        double score=base+StableHash.unit(hash)*.12;if(score<=previous||score>limit)continue;
                        int fittedY=beds?site.horizon(px,pz,yy,d.copper().cover()):yy;
                        if(fittedY<d.minimumY()||fittedY>d.maximumY()||!site.eligible(px,fittedY,pz,d.copper().cover()))continue;
                        candidates.add(new Cell(px,yy,pz,fittedY,zone,score));
                    }
                }
            }
        }
        // Filtering before sorting is equivalent to skipping ineligible cells afterwards,
        // but avoids allocating/sorting the huge rejected host volume of a failed fit.
        if(candidates.size()<budget){previous=limit;continue;}
        candidates.sort(Comparator.comparingDouble((Cell c)->c.score).thenComparingInt(c->c.zone)
                .thenComparingInt(c->c.x).thenComparingInt(c->c.y).thenComparingInt(c->c.z));
        List<List<MinePoint>> zones=new ArrayList<>();for(int i=0;i<count;i++)zones.add(new ArrayList<>());
        List<MinePoint> ore=new ArrayList<>(budget);Set<Long> occupied=new HashSet<>();
        for(Cell c:candidates){
            MinePoint point=new MinePoint(c.x,c.fittedY,c.z);if(!occupied.add(StableHash.mix(point.packed())))continue;
            ore.add(point);zones.get(c.zone).add(point);if(ore.size()==budget)break;
        }
        if(ore.size()!=budget){previous=limit;continue;}
        if(zones.stream().filter(v->v.size()>=8).count()<2)return Optional.empty();
        return Optional.of(new CopperDistrictReference(id,ore,zones,strike,d.copper().cover(),large,x,y,z,direction));
        }
        return Optional.empty();
    }
    private static final class Cell{
        final int x,y,z,fittedY,zone;final double score;
        Cell(int x,int y,int z,int fittedY,int zone,double score){this.x=x;this.y=y;this.z=z;this.fittedY=fittedY;this.zone=zone;this.score=score;}
    }
    public DepositIdentity identity(){return identity;}
    public List<MinePoint> ore(){return ore;}
    public List<List<MinePoint>> zones(){return zones;}
    public List<MinePoint> oreInChunk(int x,int z){return chunks.getOrDefault(MinePoint.chunkKey(x,z),Collections.emptyList());}
    public boolean large(){return large;}
    public int cover(){return cover;}
    public int centerX(){return cx;}public int centerY(){return cy;}public int centerZ(){return cz;}
    public int strikeLength(){return strike;}public BlockBounds bounds(){return bounds;}
    public int minimumCandidateYAt(int x,int z){return bounds.minimumY();}
    public int maximumCandidateYAt(int x,int z){return bounds.maximumY();}
    public boolean isOreAt(int x,int y,int z){return positions.contains(StableHash.mix(new MinePoint(x,y,z).packed()));}
    public MinePoint miningRoutePoint(double along,double offset){
        return new MinePoint(cx+(int)Math.round(Math.cos(direction)*along-Math.sin(direction)*offset),cy,
                cz+(int)Math.round(Math.sin(direction)*along+Math.cos(direction)*offset));
    }
}
