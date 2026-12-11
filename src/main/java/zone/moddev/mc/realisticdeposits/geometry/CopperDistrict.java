package zone.moddev.mc.realisticdeposits.geometry;

import java.util.*;
import zone.moddev.mc.realisticdeposits.model.*;

/** Immutable host-fitted copper positions. Neither planning nor slicing reads generated chunks. */
public final class CopperDistrict implements MineableDepositBody {
    public interface Site {
        boolean acceptsGeome(int x,int z);
        default boolean possibleGeome(int x,int z){return acceptsGeome(x,z);}
        /** True only when positions can be fitted to mapped, enabled physical rock. */
        default boolean mappedStrata(){return false;}
        boolean eligible(int x,int y,int z,int cover);
        default int anchorY(int x,int z,int target,int minimum,int maximum,int cover){return target;}
        default int horizon(int x,int z,int target,int cover){return target;}
        /** Closest unused eligible host in one bounded, local mineralised interval (rev 3 only). */
        default int localLevel(int x,int z,int target,int lo,int hi,int cover,BitSet used){
            for(int n=0;n<=Math.max(target-lo,hi-target);n++){
                int y=target+n;if(y<=hi&&y>=lo&&(used==null||!used.get(y))&&eligible(x,y,z,cover))return y;
                y=target-n;if(n>0&&y>=lo&&y<=hi&&(used==null||!used.get(y))&&eligible(x,y,z,cover))return y;
            }
            return -1;
        }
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
    final CopperLocalField field;
    private final double direction;
    private CopperDistrict(DepositIdentity identity,List<MinePoint> ore,List<List<MinePoint>> zones,
            int strike,int cover,boolean large,int cx,int cy,int cz,double direction){
        this(identity,ore,zones,strike,cover,large,cx,cy,cz,direction,null);
    }
    CopperDistrict(DepositIdentity identity,List<MinePoint> ore,List<List<MinePoint>> zones,
            int strike,int cover,boolean large,int cx,int cy,int cz,double direction,CopperLocalField field){
        this.field=field;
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
    public static Optional<CopperDistrict> plan(DepositDefinition d,long seed,String dimension,int rx,int rz,Site site){
        return plan(d,seed,dimension,rx,rz,site,0);
    }
    public static Optional<CopperDistrict> plan(DepositDefinition d,long seed,String dimension,int rx,int rz,Site site,int index){
        if(index>0&&d.copper().limited(site.candidateSites(d.copper())))
            return region(d,seed,dimension,rx,rz,site).stream().filter(b->b.identity().candidateIndex()==index).findFirst();
        Candidate candidate=candidate(d,seed,dimension,rx,rz,index,site.candidateSites(d.copper()));
        return candidate==null?Optional.empty():fitCandidate(d,candidate,site);
    }
    /** Candidate attempts are fallbacks, not permission to stack every fit in an already rich region. */
    public static List<CopperDistrict> region(DepositDefinition d,long seed,String dimension,int rx,int rz,Site site){
        if(d.copper().revision()==3)return new CopperLocalField.Region(d,seed,dimension,rx,rz,site).whole();
        List<CopperDistrict> fitted=new ArrayList<>();int sites=site.candidateSites(d.copper());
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
        if(!site.possibleGeome(c.x,c.z))return false;
        for(int attempt=0;attempt<4;attempt++){
            int desired=d.minimumY()+Math.floorMod(c.target-d.minimumY()+attempt*23,d.maximumY()-d.minimumY()+1);
            int y=site.anchorY(c.x,c.z,desired,d.minimumY(),d.maximumY(),d.copper().cover());
            if(y>=d.minimumY()&&y<=d.maximumY())return true;
        }
        return false;
    }
    /**
     * A read-only, demand-driven index over the same ordered, capped region as
     * region(). Only a candidate reaching this chunk needs its actual body;
     * earlier bodies matter solely when they could exhaust a cap. Results do
     * not depend on which chunk first asked. Never cap by discovery order.
     */
    public static final class RegionIndex {
        private final DepositDefinition definition;
        private final Site site;
        private final Candidate[] headers;
        private final int[] box;
        private final byte[] anchors, fits; // 0 unknown, 1 absent, 2 present
        private final int fitCap,attemptCap;
        private final Map<Integer,CopperDistrict> recent=new LinkedHashMap<Integer,CopperDistrict>(16,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<Integer,CopperDistrict> e){return size()>fitCap;}
        };
        private int end;
        public RegionIndex(DepositDefinition d,long seed,String dimension,int rx,int rz,Site site){
            definition=d;this.site=site;int n=site.candidateSites(d.copper());
            fitCap=d.copper().maximumFittedSites(n);attemptCap=d.copper().maximumFitAttempts(n);
            headers=new Candidate[n];box=new int[n*4];anchors=new byte[n];fits=new byte[n];end=n;
            for(int i=0;i<n;i++){headers[i]=candidate(d,seed,dimension,rx,rz,i,n);
                if(headers[i]!=null)headers[i].chunkBounds(box,4*i);}
        }
        private boolean anchored(int i){
            if(anchors[i]==0)anchors[i]=(byte)(headers[i]!=null&&anchorAvailable(definition,headers[i],site)?2:1);
            return anchors[i]==2;
        }
        private CopperDistrict body(int i){
            if(fits[i]==1||!anchored(i))return null;
            CopperDistrict b=recent.get(i);
            if(b==null){
                b=fitCandidate(definition,headers[i],site).orElse(null);
                fits[i]=(byte)(b==null?1:2);if(b!=null)recent.put(i,b);
            }
            return b;
        }
        private boolean permitted(int i){
            if(i<Math.min(fitCap,attemptCap))return true;
            int attempts=0,possible=0;
            for(int j=0;j<i;j++)if(anchored(j)){
                if(++attempts==attemptCap){end=Math.min(end,j+1);return false;}
                if(fits[j]!=1)possible++;
            }
            if(possible<fitCap)return true;
            int accepted=0;
            for(int j=0;j<i;j++)if(anchors[j]==2&&fits[j]!=1){
                if(fits[j]==2||body(j)!=null){
                    if(++accepted==fitCap){end=Math.min(end,j+1);return false;}
                }else if(--possible<fitCap)return true;
            }
            return true;
        }
        public List<CopperDistrict> inChunk(int cx,int cz){
            return inChunk(cx,cz,false);
        }
        /** Compact workings need an actual planned ore cell in the target chunk.
         * Do not apply this restriction to older workings that can start outside it. */
        public List<CopperDistrict> oreInChunk(int cx,int cz){
            return inChunk(cx,cz,true);
        }
        private List<CopperDistrict> inChunk(int cx,int cz,boolean oreOnly){
            List<CopperDistrict> result=new ArrayList<>();
            for(int i=0;i<end;i++){
                int k=4*i;if(headers[i]==null||cx<box[k]||cx>box[k+1]||cz<box[k+2]||cz>box[k+3])continue;
                if(oreOnly&&(fits[i]==1||!anchored(i)||!recent.containsKey(i)&&!maySupplyChunk(definition,headers[i],site,cx,cz)))continue;
                CopperDistrict b=body(i);
                if(b!=null&&(oreOnly?!b.oreInChunk(cx,cz).isEmpty():b.bounds.intersectsChunk(cx,cz))&&permitted(i))result.add(b);
            }
            return result;
        }
    }
    /** Necessary (not sufficient) condition for the full ranked fit to put ore in
     * this chunk. The inverse rotation bounds are expanded for integer rounding;
     * all four orientations and bands remain possible. A negative answer is
     * local only: it is never recorded as a failed regional fit. */
    private static boolean maySupplyChunk(DepositDefinition d,Candidate c,Site site,int cx,int cz){
        boolean beds=d.copper().sedimentary();
        int count=beds?(c.large?4:2):(c.large?8:3);
        int min=d.minimumY(),max=d.maximumY(),cover=d.copper().cover();
        double dx=(cx<<4)+7.5-c.x,dz=(cz<<4)+7.5-c.z;
        for(int a=0;a<4;a++){
            int desired=min+Math.floorMod(c.target-min+a*23,max-min+1);
            int y=site.anchorY(c.x,c.z,desired,min,max,cover);if(y<min||y>max)continue;
            Random r=new Random(c.identity.seed()^0x6D34CFEA1L);
            double direction=c.direction+a*.17;
            for(int zone=0;zone<count;zone++){
                double bearing=beds?direction:direction+(zone-count*.5)*.13;
                double co=Math.cos(bearing),si=Math.sin(bearing),phase=r.nextDouble()*6.28;
                int vertical=beds?(zone-count/2)*(4+r.nextInt(9)):(int)Math.round((zone/(double)(count-1)-.5)*(c.large?32:8));
                int width=beds?c.width/2:Math.max(3,c.width/8);
                double shift=beds?0:(zone/(double)(count-1)-.5)*c.width*.65;
                double middle=dx*co+dz*si,side=-dx*si+dz*co;
                // Every rounded point in a 16x16 chunk is within 8*sqrt(2)
                // on either projected axis of the unrounded chunk centre.
                int last=Math.min(c.strike/2,(int)Math.ceil(middle+12));
                for(int u=Math.max(-c.strike/2,(int)Math.floor(middle-12));u<=last;u++){
                    int cross=(int)Math.floor(width*Math.sqrt(Math.max(0,1-Math.pow(u/(c.strike*.51),2))));
                    double bend=Math.sin(u/(beds?45.0:23.0)+phase)*(beds?2:3);
                    int py=y+vertical+(int)Math.round(Math.sin(u/38.0+phase)*(beds?2:5)+(beds?u*.035:u*.08));
                    int hi=Math.min(cross,(int)Math.ceil(side-shift-bend+12));
                    for(int v=Math.max(-cross,(int)Math.floor(side-shift-bend-12));v<=hi;v++){
                        int px=c.x+(int)Math.round(co*u-si*(v+shift+bend)),pz=c.z+(int)Math.round(si*u+co*(v+shift+bend));
                        if((px>>4)!=cx||(pz>>4)!=cz)continue;
                        for(int yy=Math.max(min,py-1);yy<=Math.min(max,py+1);yy++){
                            int h=beds?site.horizon(px,pz,yy,cover):yy;
                            if(h>=min&&h<=max&&site.eligible(px,h,pz,cover))return true;
                        }
                    }
                }
            }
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
        return new Candidate(id,(int)lx,target,(int)lz,strike,width,budget,large,direction,settings.revision()==3);
    }
    private static int gcd(int a,int b){while(b!=0){int next=a%b;a=b;b=next;}return a;}
    public static Optional<CopperDistrict> fitCandidate(DepositDefinition d,Candidate candidate,Site site){
        if(d.copper().revision()==3){
            CopperLocalField field=CopperLocalField.at(d,candidate,site);
            return field==null?Optional.empty():field.whole();
        }
        int lx=candidate.x,lz=candidate.z,target=candidate.target,strike=candidate.strike,width=candidate.width,budget=candidate.budget;
        DepositIdentity id=candidate.identity;boolean large=candidate.large;double direction=candidate.direction;
        CopperSettings settings=d.copper();if(!site.possibleGeome(lx,lz))return Optional.empty();
        // Same candidate, dimensions and budget for every fit attempt. Never turn a failed large find into a small one.
        for(int attempt=0;attempt<4;attempt++){
            int desired=d.minimumY()+Math.floorMod(target-d.minimumY()+attempt*23,d.maximumY()-d.minimumY()+1);
            int y=site.anchorY(lx,lz,desired,d.minimumY(),d.maximumY(),settings.cover());
            if(y<d.minimumY()||y>d.maximumY())continue;
            Optional<CopperDistrict> body=fit(d,id,site,lx,y,lz,strike,width,budget,large,direction+attempt*.17);
            if(body.isPresent())return body;
        }
        return Optional.empty();
    }
    public static final class Candidate {
        public final DepositIdentity identity;
        public final int x,target,z,strike,width,budget;
        public final boolean large;public final double direction;
        final boolean local;
        Candidate(DepositIdentity id,int x,int y,int z,int strike,int width,int budget,boolean large,double direction,boolean local){
            this.local=local;
            identity=id;this.x=x;target=y;this.z=z;this.strike=strike;this.width=width;this.budget=budget;this.large=large;this.direction=direction;
        }
        public boolean intersectsChunk(int cx,int cz){
            int[] b=new int[4];chunkBounds(b,0);return cx>=b[0]&&cx<=b[1]&&cz>=b[2]&&cz<=b[3];
        }
        private void chunkBounds(int[] box,int at){
            if(local){
                int r=(strike+width)/2+10;
                box[at]=(x-r)>>4;box[at+1]=(x+r)>>4;box[at+2]=(z-r)>>4;box[at+3]=(z+r)>>4;return;
            }
            // Union of all four fitting orientations, including every stockwork
            // fan, lateral shift, bend and integer rounding. Never changes the
            // region's accepted-prefix/cap selection.
            double ex=0,ez=0;int count=large?8:3;
            for(int attempt=0;attempt<4;attempt++)for(int zone=0;zone<count;zone++){
                double bearing=direction+attempt*.17+(zone-count*.5)*.13;
                double side=Math.max(width/2.0+2,Math.max(3,width/8)+width*.325+3);
                ex=Math.max(ex,Math.abs(Math.cos(bearing))*strike/2.0+Math.abs(Math.sin(bearing))*side+1);
                ez=Math.max(ez,Math.abs(Math.sin(bearing))*strike/2.0+Math.abs(Math.cos(bearing))*side+1);
            }
            // Sedimentary orientation has no fan; include it explicitly.
            for(int attempt=0;attempt<4;attempt++){
                double bearing=direction+attempt*.17,side=width/2.0+2;
                ex=Math.max(ex,Math.abs(Math.cos(bearing))*strike/2.0+Math.abs(Math.sin(bearing))*side+1);
                ez=Math.max(ez,Math.abs(Math.sin(bearing))*strike/2.0+Math.abs(Math.cos(bearing))*side+1);
            }
            box[at]=((int)Math.ceil(x-ex))>>4;box[at+1]=((int)Math.floor(x+ex))>>4;
            box[at+2]=((int)Math.ceil(z-ez))>>4;box[at+3]=((int)Math.floor(z+ez))>>4;
        }
    }
    private static Optional<CopperDistrict> fit(DepositDefinition d,DepositIdentity id,Site site,int x,int y,int z,
            int strike,int width,int budget,boolean large,double direction){
        boolean beds=d.copper().sedimentary();int count=beds?(large?4:2):(large?8:3);
        TreeSet<Cell> candidates=new TreeSet<>(CELL_ORDER);
        Map<Long,Cell> representatives=new HashMap<>();double previous=-1;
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
                double bend=Math.sin(u/(beds?45.0:23.0)+phase)*(beds?2:3);
                int py=y+vertical+(int)Math.round(Math.sin(u/38.0+phase)*(beds?2:5)+(beds?u*.035:u*.08));
                double ribbonCenter=beds?Math.sin(u/27.0+phase)*halfWidth*.32:0;
                for(int v=-cross;v<=cross;v++){
                    int px=x+(int)Math.round(cosine*u-sine*(v+shift+bend));
                    int pz=z+(int)Math.round(sine*u+cosine*(v+shift+bend));
                    for(int dy=-1;dy<=1;dy++){
                        int yy=py+dy;if(yy<d.minimumY()||yy>d.maximumY())continue;
                        // Irregular rich ribbons are prioritised over a genuinely sparse outer halo.
                        double ribbon=beds?Math.abs(v-ribbonCenter)/Math.max(1,halfWidth):Math.abs(v)/(double)Math.max(1,halfWidth);
                        double base=ribbon+Math.abs(dy)*.16;if(base>limit)continue;
                        long hash=StableHash.combine(id.seed(),new MinePoint(px,yy,pz).packed());
                        double score=base+StableHash.unit(hash)*.12;if(score<=previous||score>limit)continue;
                        // Once K unique eligible positions exist, no cell later
                        // than the worst representative can enter the result.
                        // Compare the ORIGINAL Y, not the fitted horizon Y.
                        if(candidates.size()==budget&&compare(score,zone,px,yy,pz,candidates.last())>=0)continue;
                        int fittedY=beds?site.horizon(px,pz,yy,d.copper().cover()):yy;
                        if(fittedY<d.minimumY()||fittedY>d.maximumY()||!site.eligible(px,fittedY,pz,d.copper().cover()))continue;
                        long key=StableHash.mix(new MinePoint(px,fittedY,pz).packed());
                        Cell previousCell=representatives.get(key);
                        Cell cell=new Cell(px,yy,pz,fittedY,zone,score);
                        if(previousCell!=null){
                            if(CELL_ORDER.compare(cell,previousCell)>=0)continue;
                            candidates.remove(previousCell);
                        }
                        candidates.add(cell);representatives.put(key,cell);
                        if(candidates.size()>budget){Cell removed=candidates.pollLast();representatives.remove(StableHash.mix(new MinePoint(removed.x,removed.fittedY,removed.z).packed()));}
                    }
                }
            }
        }
        // Filtering before sorting is equivalent to skipping ineligible cells afterwards,
        // but avoids allocating/sorting the huge rejected host volume of a failed fit.
        if(candidates.size()<budget){previous=limit;continue;}
        List<List<MinePoint>> zones=new ArrayList<>();for(int i=0;i<count;i++)zones.add(new ArrayList<>());
        List<MinePoint> ore=new ArrayList<>(budget);Set<Long> occupied=new HashSet<>();
        for(Cell c:candidates){
            MinePoint point=new MinePoint(c.x,c.fittedY,c.z);if(!occupied.add(StableHash.mix(point.packed())))continue;
            ore.add(point);zones.get(c.zone).add(point);if(ore.size()==budget)break;
        }
        if(ore.size()!=budget){previous=limit;continue;}
        if(zones.stream().filter(v->v.size()>=8).count()<2)return Optional.empty();
        return Optional.of(new CopperDistrict(id,ore,zones,strike,d.copper().cover(),large,x,y,z,direction));
        }
        return Optional.empty();
    }
    private static final class Cell{
        final int x,y,z,fittedY,zone;final double score;
        Cell(int x,int y,int z,int fittedY,int zone,double score){this.x=x;this.y=y;this.z=z;this.fittedY=fittedY;this.zone=zone;this.score=score;}
    }
    private static final Comparator<Cell> CELL_ORDER=(a,b)->compare(a.score,a.zone,a.x,a.y,a.z,b);
    private static int compare(double score,int zone,int x,int y,int z,Cell b){
        int order=Double.compare(score,b.score);if(order!=0)return order;
        order=Integer.compare(zone,b.zone);if(order!=0)return order;
        order=Integer.compare(x,b.x);if(order!=0)return order;
        order=Integer.compare(y,b.y);return order!=0?order:Integer.compare(z,b.z);
    }
    public DepositIdentity identity(){return identity;}
    public List<MinePoint> ore(){return ore;}
    public List<List<MinePoint>> zones(){return zones;}
    public List<MinePoint> oreInChunk(int x,int z){return chunks.getOrDefault(MinePoint.chunkKey(x,z),Collections.emptyList());}
    public boolean large(){return large;}
    public boolean couldStartIn(int x,int z){return field==null||field.couldStartIn(x,z);}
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
