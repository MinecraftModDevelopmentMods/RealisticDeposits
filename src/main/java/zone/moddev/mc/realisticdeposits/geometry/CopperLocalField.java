package zone.moddev.mc.realisticdeposits.geometry;

import java.util.*;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

/** Captured copper revision 3. Each strike row has its own share of the budget.
 * Visiting a chunk never ranks ore or resolves host columns in the rest of the body.
 * The sole non-local geological decision is which regional anchors qualify. */
public final class CopperLocalField {
    private final DepositDefinition d;
    private final CopperDistrict.Candidate c;
    private final CopperDistrict.Site site;
    private final boolean east,beds;
    private final int y,rows,lanes,phase;
    private final double slope;
    private Set<Long> starts;
    private CopperLocalField(DepositDefinition d,CopperDistrict.Candidate c,CopperDistrict.Site site,int y){
        this.d=d;this.c=c;this.site=site;this.y=y;beds=d.copper().sedimentary();
        double co=Math.cos(c.direction),si=Math.sin(c.direction);
        east=Math.abs(co)>=Math.abs(si);slope=east?si/co:co/si;
        rows=Math.max(1,(int)Math.round(c.strike*(east?Math.abs(co):Math.abs(si))));
        lanes=beds?(c.large?4:2):(c.large?8:3);
        phase=(int)Math.floorMod(c.identity.seed(),(long)rows*lanes);
    }
    static CopperLocalField at(DepositDefinition d,CopperDistrict.Candidate c,CopperDistrict.Site site){
        if(!site.possibleGeome(c.x,c.z))return null;
        int y=site.anchorY(c.x,c.z,c.target,d.minimumY(),d.maximumY(),d.copper().cover());
        return y<d.minimumY()||y>d.maximumY()?null:new CopperLocalField(d,c,site,y);
    }
    boolean couldStartIn(int x,int z){return starts().contains(MinePoint.chunkKey(x,z));}
    Set<Long> starts(){
        if(starts!=null)return starts;
        // Examine horizontal ore footprints, not remote terrain or full bodies.
        // A trace can run along a chunk edge: the centre-line chunk may contain
        // no second zone while its immediate neighbour contains a good pair.
        int cx=c.x>>4,cz=c.z>>4;
        List<Long> nearby=new ArrayList<>();
        for(int x=cx-2;x<=cx+2;x++)for(int z=cz-2;z<=cz+2;z++){
            if(Region.reaches(c,x,z)&&collect(x,z,null))nearby.add(MinePoint.chunkKey(x,z));
        }
        nearby.sort(Comparator.comparingLong((Long k)->{
            long x=((int)(k>>32))*16L+8-c.x,z=((int)(long)k)*16L+8-c.z;return x*x+z*z;
        }).thenComparingLong(k->StableHash.combine(c.identity.seed(),k)));
        Set<Long> keys=new LinkedHashSet<>();
        for(long k:nearby){keys.add(k);if(keys.size()==8)break;}
        for(double f:new double[]{-.22,.22,-.38,.38}){
            int u=(int)Math.round(rows*f),v=(int)Math.round(slope*u);
            int x=(c.x+(east?u:v))>>4,z=(c.z+(east?v:u))>>4;
            if(collect(x,z,null))keys.add(MinePoint.chunkKey(x,z));
        }
        for(long k:nearby){if(keys.size()>=12)break;keys.add(k);}
        return starts=Collections.unmodifiableSet(keys);
    }

    private Optional<CopperDistrict> make(List<List<MinePoint>> zones){
        List<MinePoint> ore=new ArrayList<>();for(List<MinePoint> zone:zones)ore.addAll(zone);
        return ore.isEmpty()?Optional.empty():Optional.of(new CopperDistrict(c.identity,ore,zones,c.strike,d.copper().cover(),c.large,c.x,y,c.z,c.direction,this));
    }
    private List<List<MinePoint>> emptyZones(){
        List<List<MinePoint>> result=new ArrayList<>();for(int i=0;i<lanes;i++)result.add(new ArrayList<>());return result;
    }
    // Sum of the discrete triangular profile over the first count rows.
    // Both the dry-run footprint and generated slice use this same integral.
    private static long triangular(int n){return (long)n*(n+1)/2;}
    private long corePrefix(int count){
        int h=(rows+1)/2;
        return count<=h?triangular(count):triangular(h)+triangular(rows-h)-triangular(rows-count);
    }
    Optional<CopperDistrict> slice(int cx,int cz){
        List<List<MinePoint>> zones=emptyZones();
        collect(cx,cz,zones);return make(zones);
    }
    Optional<CopperDistrict> whole(){
        // Operator preview, tests and legacy-style explicit workings only; not the default placement path.
        List<List<MinePoint>> zones=emptyZones();int r=d.copper().radius();
        for(int cx=(c.x-r)>>4;cx<=(c.x+r)>>4;cx++)
            for(int cz=(c.z-r)>>4;cz<=(c.z+r)>>4;cz++)collect(cx,cz,zones);
        return make(zones);
    }
    private boolean collect(int cx,int cz,List<List<MinePoint>> result){
        int major=(east?cx:cz)<<4,minor=(east?cz:cx)<<4;
        int origin=east?c.x:c.z,other=east?c.z:c.x;
        int start=Math.max(0,major-origin+rows/2),end=Math.min(rows,major+16-origin+rows/2);
        if(start>=end)return false;
        int min=d.minimumY(),max=d.maximumY(),cover=d.copper().cover();
        int bands=Math.max(1,Math.min(beds?5:4,(max-min-2)/Math.max(1,lanes-1)));
        int intervals=rows*lanes;
        boolean mapped=site.mappedStrata();
        int heel=Math.max(1,rows/8);
        long units=mapped?(corePrefix(rows)+(long)rows*heel)*lanes:intervals;
        long roll=mapped?Math.floorMod(c.identity.seed(),units):phase;
        Placement fit=null;List<int[]> missed=null;
        for(int row=start;row<end;row++){
            int u=row-rows/2;double t=(row+.5)/rows*2-1;
            int axis=other+(int)Math.round(slope*u);
            if(axis+c.width/2+9<minor||axis-c.width/2-9>minor+15)continue;
            long weight=mapped?heel+Math.min(row+1,rows-row):1;
            long prefix=mapped?(corePrefix(row)+(long)row*heel)*lanes:(long)row*lanes;
            for(int lane=0;lane<lanes;lane++){
                int index=row*lanes+lane;
                long at=prefix+lane*weight;
                int n=(int)(((at+weight)*c.budget+roll)/units-(at*c.budget+roll)/units);
                if(n==0)continue;
                long hash=StableHash.combine(c.identity.seed(),index);
                double offset=lane-(lanes-1)*.5;
                double wave=Math.sin(u/(beds?26.0:19.0)+lane*.81+(phase%97)*.07);
                int seam=axis+(int)Math.round(offset/lanes*c.width*(beds?.42:.65*t)+wave*(beds?2:3));
                int band=Math.min(max-1-(lanes-1)*bands,Math.max(min+1,
                        y-(lanes-1)*bands/2+(int)Math.round(Math.sin(u/27.0+(phase%77)*.1)*(beds?1.5:3)+u*(beds?.026:.05))));
                int level=Math.max(min,Math.min(max,band+lane*bands));
                // Widen thick ribbons before adding another layer. A sparse outer
                // halo and row-specific phase break up otherwise regular edges.
                int depth=Math.min(3,Math.max(1,(n+Math.max(3,c.width/5)-1)/Math.max(3,c.width/5)));
                int slots=(n+depth-1)/depth;
                if(seam+slots/2+3<minor||seam-slots/2-3>minor+15)continue;
                for(int k=0;k<n;k++){
                    int col=k/depth;
                    int across=seam+col-slots/2;
                    if((hash&7)==0&&(col==0||col==slots-1))across+=col==0?-2:2;
                    if(across<minor||across>minor+15||Math.abs(across-axis)>c.width/2+8)continue;
                    // The initial cell owns its chunk before any host fitting.
                    // In lookahead mode, use the very same ribbon arithmetic
                    // without consulting elevation, geology or other chunks.
                    if(result==null)return true;
                    int py=level+(k%depth)-(depth/2);
                    // A mapped contact can dip away from the anchor. Relocate
                    // a target only to the same allowed host and this same
                    // chunk/ribbon. Never increase its row quota. Unstratified
                    // stone has no mapped contact to follow.
                    if(fit==null)fit=new Placement(origin,minor);
                    if(!fit.place(u,axis,across,py,result.get(lane))&&fit.mapped){
                        if(missed==null)missed=new ArrayList<>();
                        missed.add(new int[]{row,across-axis,py,lane});
                    }
                }
            }
        }
        // A mapped host may pinch out across a single row. Let an unfilled
        // position follow its own band up to six blocks along strike, after
        // every row has had first claim on its own hosts. Never import quotas
        // from other chunks or fill world-space obstruction losses.
        if(missed!=null)for(int[] m:missed){
            for(int step=1;step<=12;step++){
                int row=m[0]+(step%2==0?step/2:-(step+1)/2);
                if(row<start||row>=end)continue;
                int u=row-rows/2,axis=other+(int)Math.round(slope*u);
                if(fit.place(u,axis,axis+m[1],m[2],result.get(m[3])))break;
            }
        }
        return false;
    }

    private final class Placement {
        final int origin,minor,reach,spread;final boolean mapped;
        final BitSet[] used=new BitSet[256],empty=new BitSet[256];
        Placement(int origin,int minor){
            this.origin=origin;this.minor=minor;mapped=site.mappedStrata();
            reach=mapped?(beds?24:20):(beds?12:10);
            spread=mapped?Math.min(12,Math.max(4,c.width/4)):Math.min(8,Math.max(2,c.width/6));
        }
        boolean place(int u,int axis,int across,int py,List<MinePoint> zone){
            // A pack's narrow Y range can put the upper/lower thickness cell
            // just outside that range; cache its query by an offset index.
            int index=py+4;
            for(int j=0;j<=2*spread;j++){
                int v=across+(j%2==0?j/2:-(j+1)/2);
                if(v<minor||v>minor+15||Math.abs(v-axis)>c.width/2+8)continue;
                int px=east?origin+u:v,pz=east?v:origin+u,key=(px&15)*16+(pz&15);
                if(empty[key]!=null&&empty[key].get(index))continue;
                int yy=site.localLevel(px,pz,py,Math.max(d.minimumY(),py-reach),Math.min(d.maximumY(),py+reach),d.copper().cover(),used[key]);
                if(yy<0){
                    if(empty[key]==null)empty[key]=new BitSet();
                    empty[key].set(index);continue;
                }
                if(used[key]==null)used[key]=new BitSet();
                used[key].set(yy);zone.add(new MinePoint(px,yy,pz));return true;
            }
            return false;
        }
    }

    /** Cap anchors in seed order, never discovery order. An anchor does not
     * substitute a different host if a ribbon runs out into barren country. */
    public static final class Region {
        private final DepositDefinition d;private final CopperDistrict.Site site;
        private final CopperDistrict.Candidate[] headers;
        private final CopperLocalField[] fields,shapes;
        private final boolean[] checked;private final byte[] province;private final int cap;
        private int end;
        public Region(DepositDefinition d,long seed,String dimension,int rx,int rz,CopperDistrict.Site site){
            this.d=d;this.site=site;int n=site.candidateSites(d.copper());
            cap=Math.min(d.copper().maximumFittedSites(n),d.copper().maximumFitAttempts(n));
            headers=new CopperDistrict.Candidate[n];fields=new CopperLocalField[n];shapes=new CopperLocalField[n];checked=new boolean[n];province=new byte[n];end=n;
            for(int i=0;i<n;i++)headers[i]=CopperDistrict.candidate(d,seed,dimension,rx,rz,i,n);
        }
        private CopperLocalField field(int i){
            if(!checked[i]){checked[i]=true;if(headers[i]!=null)fields[i]=at(d,headers[i],site);}
            return fields[i];
        }
        private boolean admitted(int i){
            if(i<cap)return true;
            int known=0,possible=0;
            for(int j=0;j<i;j++){
                if(checked[j]){if(fields[j]!=null)known++;continue;}
                if(province[j]==0){CopperDistrict.Candidate h=headers[j];
                    province[j]=(byte)(h!=null&&site.possibleGeome(h.x,h.z)?2:1);}
                if(province[j]==2)possible++;
            }
            if(known>=cap){end=Math.min(end,i);return false;}
            if(known+possible<cap)return true;
            for(int j=0;j<i;j++)if(!checked[j]&&province[j]==2){
                possible--;if(field(j)!=null)known++;
                if(known>=cap){end=Math.min(end,i);return false;}
                if(known+possible<cap)return true;
            }
            return true;
        }
        public List<CopperDistrict> whole(){
            List<CopperDistrict> out=new ArrayList<>();int accepted=0;
            for(int i=0;i<end&&accepted<cap;i++)if(field(i)!=null){accepted++;field(i).whole().ifPresent(out::add);}
            return out;
        }
        private static boolean reaches(CopperDistrict.Candidate c,int cx,int cz){
            double co=Math.cos(c.direction),si=Math.sin(c.direction);
            boolean east=Math.abs(co)>=Math.abs(si);
            double slope=east?si/co:co/si;
            int rows=Math.max(1,(int)Math.round(c.strike*(east?Math.abs(co):Math.abs(si))));
            int delta=((east?cx:cz)<<4)-(east?c.x:c.z),lo=Math.max(-rows/2,delta),hi=Math.min(rows-1-rows/2,delta+15);
            if(lo>hi)return false;
            int a=(int)Math.round(slope*lo),b=(int)Math.round(slope*hi),radius=c.width/2+8;
            int minor=((east?cz:cx)<<4)-(east?c.z:c.x);
            return minor<=Math.max(a,b)+radius&&minor+15>=Math.min(a,b)-radius;
        }
        public List<CopperDistrict> inChunk(int cx,int cz){
            List<CopperDistrict> out=new ArrayList<>();
            for(int i=0;i<end;i++){
                CopperDistrict.Candidate h=headers[i];if(h==null)continue;
                int r=(h.strike+h.width)/2+10;
                if((cx<<4)>h.x+r||(cx<<4)+15<h.x-r||(cz<<4)>h.z+r||(cz<<4)+15<h.z-r)continue;
                if((checked[i]&&fields[i]==null)||!reaches(h,cx,cz))continue;
                if(d.copper().compactWorkings()&&d.copper().workingsRevision()==2){
                    if(province[i]==0)province[i]=(byte)(site.possibleGeome(h.x,h.z)?2:1);
                    if(province[i]==1)continue;
                    CopperLocalField shape=fields[i]!=null?fields[i]:shapes[i];
                    if(shape==null)shapes[i]=shape=new CopperLocalField(d,h,site,0);
                    if(!shape.collect(cx,cz,null))continue;
                }
                if(field(i)==null||!admitted(i))continue;
                if(d.copper().compactWorkings()&&d.copper().workingsRevision()==2)fields[i].slice(cx,cz).ifPresent(out::add);
                else fields[i].whole().ifPresent(out::add); // Explicit older-style layout needs the whole body.
            }
            return out;
        }
    }
}
