package zone.moddev.mc.realisticdeposits.geometry;

import java.util.*;
import java.util.function.Predicate;
import java.util.function.ToIntBiFunction;
import zone.moddev.mc.realisticdeposits.model.AbandonedMineSettings;

/** Copper-only atomic starter: all excavation and ore faces fit one fresh chunk. */
public final class CopperStarterPlanner {
    private static final int[][] STEPS={{1,0},{-1,0},{0,1},{0,-1}};
    private static final int[] DX={1,0,-1,0},DZ={0,1,0,-1};
    private static final Map<Integer,Header> HEADERS=new LinkedHashMap<Integer,Header>(32,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Integer,Header> e){return size()>2048;}
    };
    private static final Map<Integer,Stencil> DECLINES=new LinkedHashMap<Integer,Stencil>(32,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Integer,Stencil> e){return size()>256;}
    };
    private CopperStarterPlanner() { }

    /** A fixed preferred chunk is chosen using pure terrain, not generation order. */
    public static Optional<AbandonedMinePlan> preferred(CopperDistrict body,AbandonedMineSettings settings,
            ToIntBiFunction<Integer,Integer> surface,Predicate<AbandonedMinePlan> safe) {
        return preferred(body,settings,surface,safe,p->true);
    }
    public static Optional<AbandonedMinePlan> preferred(CopperDistrict body,AbandonedMineSettings settings,
            ToIntBiFunction<Integer,Integer> surface,Predicate<AbandonedMinePlan> safe,Predicate<MinePoint> entranceAllowed) {
        if(!AbandonedMinePlanner.selected(body,settings))return Optional.empty();
        if(body.field!=null){
            Budget budget=new Budget();
            for(long key:body.field.starts()){
                // Failed cheap feasibility checks do not use a path-search
                // slot. The shared limits are still four searched chunks and
                // sixteen terrain-checked layouts for this deposit.
                if(budget.chunks>=4||budget.layouts>=16)break;
                int cx=(int)(key>>32),cz=(int)key;
                Optional<CopperDistrict> local=body.field.slice(cx,cz);
                if(!local.isPresent())continue;
                Optional<AbandonedMinePlan> plan=inChunk(local.get(),cx,cz,surface,safe,budget,entranceAllowed);
                if(plan.isPresent())return plan;
            }
            return Optional.empty();
        }
        Map<Long,Integer> masks=new HashMap<>(),counts=new HashMap<>();
        for(int zone=0;zone<body.zones().size();zone++)for(MinePoint p:body.zones().get(zone)) {
            long key=MinePoint.chunkKey(p.x()>>4,p.z()>>4);masks.put(key,masks.getOrDefault(key,0)|(1<<zone));counts.put(key,counts.getOrDefault(key,0)+1);
        }
        List<Long> chunks=new ArrayList<>(masks.keySet());
        chunks.removeIf(key->Integer.bitCount(masks.get(key))<(body.large()?2:1));
        chunks.sort(Comparator.comparingInt((Long key)->body.large()?counts.get(key):0).thenComparingLong((Long key)->{
            long x=((int)(key>>32))*16L+8-body.centerX(),z=((int)(long)key)*16L+8-body.centerZ();return x*x+z*z;
        }).thenComparingLong(key->StableHash.combine(body.identity().seed(),key)));
        Budget budget=new Budget();
        // Cheap footprint-only rejects do not occupy one of the four preferred
        // path-search chunks. This prevents selecting four impossible chunks
        // while a valid edge face is immediately beside them.
        for(int i=0;i<chunks.size()&&budget.chunks<4;i++) {
            long key=chunks.get(i);Optional<AbandonedMinePlan> plan=inChunk(body,(int)(key>>32),(int)key,surface,safe,budget,entranceAllowed);
            if(plan.isPresent())return plan;
        }
        return Optional.empty();
    }

    /** May try alternatives inside the same preferred chunk, but never writes or loads terrain. */
    public static Optional<AbandonedMinePlan> inChunk(CopperDistrict body,int cx,int cz,
            ToIntBiFunction<Integer,Integer> surface,Predicate<AbandonedMinePlan> safe) {
        return inChunk(body,cx,cz,surface,safe,new Budget(),p->true);
    }
    public static Optional<AbandonedMinePlan> inChunk(CopperDistrict body,int cx,int cz,
            ToIntBiFunction<Integer,Integer> surface,Predicate<AbandonedMinePlan> safe,Predicate<MinePoint> entranceAllowed) {
        return inChunk(body,cx,cz,surface,safe,new Budget(),entranceAllowed);
    }
    private static Optional<AbandonedMinePlan> inChunk(CopperDistrict body,int cx,int cz,
            ToIntBiFunction<Integer,Integer> surface,Predicate<AbandonedMinePlan> safe,Budget budget,Predicate<MinePoint> entranceAllowed) {
        int minX=(cx<<4)+2,maxX=(cx<<4)+13,minZ=(cz<<4)+2,maxZ=(cz<<4)+13;
        Search search=new Search(body,cx,cz);boolean countedChunk=false;
        List<Face> faces=new ArrayList<>();Set<Long> seen=new HashSet<>();
        for(int zone=0;zone<body.zones().size();zone++) {
            int found=0;List<Face> choices=new ArrayList<>();
            for(MinePoint ore:body.zones().get(zone)) {
                if((ore.x()>>4)!=cx||(ore.z()>>4)!=cz)continue;
                for(int[] step:STEPS) {
                    MinePoint p=new MinePoint(ore.x()+step[0],ore.y()-1,ore.z()+step[1]);
                    if(inside(p,minX,maxX,minZ,maxZ)&&p.y()>=9&&p.y()<=100&&!search.blocked[index(p)]&&seen.add(p.packed())){
                        choices.add(new Face(p,zone));found++;break;
                    }
                }
                if(!body.large()&&found>=4)break;
            }
            // A sparse district may expose a different zone at each edge of
            // a chunk. Spatially spread the bounded face set instead of
            // repeatedly searching only the first four central ore points.
            if(body.large()&&choices.size()>16){
                List<Face> spread=new ArrayList<>();spread.add(choices.remove(0));
                while(spread.size()<16){Face best=null;long bestDistance=-1;
                    for(Face choice:choices){long nearest=Long.MAX_VALUE;for(Face selected:spread)nearest=Math.min(nearest,distance(choice.point,selected.point));
                        if(nearest>bestDistance){bestDistance=nearest;best=choice;}
                    }
                    spread.add(best);choices.remove(best);
                }
                choices=spread;
            }
            faces.addAll(choices);
        }
        if(body.large()){
            List<Face> possible=new ArrayList<>(faces);
            faces.removeIf(face->{for(Face other:possible)if(face.zone!=other.zone&&Math.abs(face.point.y()-other.point.y())<=12)return false;return true;});
        }
        if(faces.isEmpty())return Optional.empty();
        faces.sort(Comparator.comparingInt((Face f)->f.point.y()).reversed()
                .thenComparingLong(f->distance(f.point,new MinePoint(body.centerX(),body.centerY(),body.centerZ()))));
        for(Face first:faces)for(int[] away:STEPS)for(int run:new int[]{6,8}) {
            MinePoint landing=new MinePoint(first.point.x()+away[0]*run,first.point.y(),first.point.z()+away[1]*run);
            if(!inside(landing,minX,maxX,minZ,maxZ)||landing.y()<9||landing.y()>100||search.blocked[index(landing)])continue;
            int guess=surface.applyAsInt(landing.x(),landing.z());if(guess<0)continue;
            // Do not spend the path allowance on a landing which cannot fit
            // any ore-preserving decline footprint at a supported surface.
            boolean footprint=false;
            for(int delta=0;delta<=8&&!footprint;delta++)for(int sign:delta==0?new int[]{1}:new int[]{1,-1}){
                int height=guess+delta*sign;if(height<landing.y()+6||height-landing.y()>96||height>245)continue;
                for(int forward=0;forward<4&&!footprint;forward++)for(int turn:new int[]{1,3})for(int span:new int[]{6,8}){
                    Header header=header(height-landing.y(),forward,turn,span);
                    if(!header.fits(landing,cx,cz)||surface.applyAsInt(landing.x()+header.ex,landing.z()+header.ez)!=height)continue;
                    if(!entranceAllowed.test(new MinePoint(landing.x()+header.ex,height,landing.z()+header.ez)))continue;
                    Stencil stencil=stencil(height-landing.y(),forward,turn,span);
                    if(stencil.clear&&stencil.oreFree(search,landing)){footprint=true;break;}
                }
            }
            if(!footprint)continue;
            if(!countedChunk){budget.chunks++;countedChunk=true;}
            if(search.remaining==0)return Optional.empty();
            List<MinePoint> firstGoals=new ArrayList<>();
            for(Face face:faces){long gap=distance(landing,face.point);
                if(face.point.y()==landing.y()&&gap>=6&&gap<=12)firstGoals.add(face.point);
            }
            List<MinePoint> route=search.path(landing,firstGoals);
            if(route==null||!body.large()&&(route.size()<7||route.size()>13))continue;
            if(body.large()) {
                MinePoint reached=route.get(route.size()-1);int firstZone=-1;
                for(Face face:faces)if(face.point.equals(reached)){firstZone=face.zone;break;}
                List<MinePoint> secondGoals=new ArrayList<>();
                for(Face second:faces) {
                    if(firstZone!=second.zone&&Math.abs(reached.y()-second.point.y())<=12)secondGoals.add(second.point);
                }
                List<MinePoint> next=search.path(reached,secondGoals);
                if(next==null)continue;
                List<MinePoint> linked=new ArrayList<>(route);linked.addAll(next.subList(1,next.size()));route=linked;
            }
            for(int delta=0;delta<=8;delta++)for(int sign:delta==0?new int[]{1}:new int[]{1,-1}) {
                int height=guess+delta*sign;if(height<landing.y()+6||height-landing.y()>96||height>245)continue;
                for(int forward=0;forward<4;forward++)for(int turn:new int[]{1,3})for(int span:new int[]{6,8}) {
                    Header header=header(height-landing.y(),forward,turn,span);
                    if(!header.fits(landing,cx,cz)||surface.applyAsInt(landing.x()+header.ex,landing.z()+header.ez)!=height)continue;
                    if(!entranceAllowed.test(new MinePoint(landing.x()+header.ex,height,landing.z()+header.ez)))continue;
                    Stencil stencil=stencil(height-landing.y(),forward,turn,span);
                    if(!stencil.clear||!stencil.fits(landing,cx,cz))continue;
                    MinePoint entrance=new MinePoint(landing.x()+stencil.ex, height, landing.z()+stencil.ez);
                    if(surface.applyAsInt(entrance.x(),entrance.z())!=height||!stencil.oreFree(search,landing))continue;
                    if(budget.layouts>=16)return Optional.empty();
                    Map<Long,MineBlock> blocks=new LinkedHashMap<>();buildRoute(blocks,route);
                    stencil.build(blocks,landing);
                    if(!MineDecline.compact(landing,height,forward,turn,span).hasClearSteps(blocks))continue;
                    AbandonedMinePlan plan;
                    try{plan=new AbandonedMinePlan(body.identity().seed(),entrance,landing,blocks);}
                    catch(IllegalArgumentException oversized){continue;}
                    if(CopperMinePlanner.exposedZones(body,plan)<(body.large()?2:1))continue;
                    if(exposedZones(body,plan,ore->true)<(body.large()?2:1))continue;
                    budget.layouts++;
                    if(safe.test(plan))return Optional.of(plan);
                }
            }
        }
        return Optional.empty();
    }
    public static int exposedZones(CopperDistrict body,AbandonedMinePlan plan,Predicate<MinePoint> actualOre) {
        Set<Long> walkable=new HashSet<>(),reached=new HashSet<>();Deque<MinePoint> queue=new ArrayDeque<>();
        for(Map.Entry<Long,MineBlock> entry:plan.blocks().entrySet())if(entry.getValue()==MineBlock.AIR){
            MinePoint p=MinePoint.unpack(entry.getKey());MineBlock floor=plan.blocks().get(new MinePoint(p.x(),p.y()-1,p.z()).packed());
            if(plan.blocks().get(new MinePoint(p.x(),p.y()+1,p.z()).packed())==MineBlock.AIR&&floor!=null
                &&(floor==MineBlock.PLANKS||floor==MineBlock.COBBLESTONE||floor.name().startsWith("STAIRS_")))walkable.add(p.packed());
        }
        for(int dy=-1;dy<=2;dy++){MinePoint p=new MinePoint(plan.entrance().x(),plan.entrance().y()+dy,plan.entrance().z());if(walkable.contains(p.packed())&&reached.add(p.packed()))queue.add(p);}
        while(!queue.isEmpty()){MinePoint p=queue.remove();for(int[] step:STEPS)for(int dy=-1;dy<=1;dy++){
            MinePoint next=new MinePoint(p.x()+step[0],p.y()+dy,p.z()+step[1]);if(walkable.contains(next.packed())&&reached.add(next.packed()))queue.add(next);
        }}
        int found=0;
        for(List<MinePoint> zone:body.zones()) {
            boolean exposed=false;
            for(MinePoint ore:zone) {
                if(!actualOre.test(ore))continue;
                for(int[] step:STEPS)for(int dy=-1;dy<=0;dy++)if(reached.contains(new MinePoint(ore.x()+step[0],ore.y()+dy,ore.z()+step[1]).packed())){exposed=true;break;}
                if(exposed)break;
            }
            if(exposed)found++;
        }
        return found;
    }
    private static boolean inside(MinePoint p,int minX,int maxX,int minZ,int maxZ){return p.x()>=minX&&p.x()<=maxX&&p.z()>=minZ&&p.z()<=maxZ;}
    private static long distance(MinePoint a,MinePoint b){return Math.abs((long)a.x()-b.x())+Math.abs(a.y()-b.y())+Math.abs((long)a.z()-b.z());}
    private static int index(MinePoint point){return (((point.x()&15)<<4)|(point.z()&15))*128+point.y();}
    private static Stencil stencil(int depth,int forward,int turn,int span){
        int key=(((depth*4+forward)*4+turn)*16+span);Stencil stencil=DECLINES.get(key);
        if(stencil==null){stencil=new Stencil(depth,forward,turn,span);DECLINES.put(key,stencil);}return stencil;
    }
    private static Header header(int depth,int forward,int turn,int span){
        int key=(((depth*4+forward)*4+turn)*16+span);Header h=HEADERS.get(key);
        if(h==null){h=new Header(depth,forward,turn,span);HEADERS.put(key,h);}return h;
    }
    /** Exact horizontal envelope of floors, frames and the one-block AIR margin. */
    private static final class Header {
        int ex,ez,minX,minZ,maxX,maxZ;
        Header(int depth,int forward,int turn,int span){
            int x=0,y=0,z=0;include(x,z,forward);
            while(y<depth){
                for(int run=1;run<=span&&y<depth;run++){
                    x+=DX[forward];z+=DZ[forward];if(run>2&&run%2!=0)y++;
                    include(x,z,forward);
                }
                forward=(forward+turn)%4;
            }
            ex=x;ez=z;
        }
        void include(int x,int z,int direction){int side=(direction+1)%4;
            minX=Math.min(minX,x-Math.abs(DX[side])*2);maxX=Math.max(maxX,x+Math.abs(DX[side])*2);
            minZ=Math.min(minZ,z-Math.abs(DZ[side])*2);maxZ=Math.max(maxZ,z+Math.abs(DZ[side])*2);
        }
        boolean fits(MinePoint p,int cx,int cz){return p.x()+minX>=(cx<<4)&&p.x()+maxX<=(cx<<4)+15&&p.z()+minZ>=(cz<<4)&&p.z()+maxZ<=(cz<<4)+15;}
    }
    private static final class Budget {int layouts,chunks;}
    private static final class Stencil {
        final int[] x,y,z;final MineBlock[] materials;
        final int ex,ez,minX,minZ,maxX,maxZ;final boolean clear;
        Stencil(int depth,int forward,int turn,int span){
            // Packed world Y is unsigned. Build above zero before converting
            // to signed relative offsets so the footing below the landing
            // cannot wrap from -1 to 255 in a cached stencil.
            MineDecline decline=MineDecline.compact(new MinePoint(0,16,0),depth+16,forward,turn,span);
            Map<Long,MineBlock> blocks=new LinkedHashMap<>();decline.build(blocks);
            clear=decline.hasClearSteps(blocks);ex=decline.entrance().x();ez=decline.entrance().z();
            x=new int[blocks.size()];y=new int[x.length];z=new int[x.length];materials=new MineBlock[x.length];
            int left=0,right=0,front=0,back=0,i=0;
            for(Map.Entry<Long,MineBlock> entry:blocks.entrySet()){
                MinePoint p=MinePoint.unpack(entry.getKey());x[i]=p.x();y[i]=p.y()-16;z[i]=p.z();materials[i]=entry.getValue();
                int margin=materials[i]==MineBlock.AIR?1:0;
                left=Math.min(left,p.x()-margin);right=Math.max(right,p.x()+margin);
                front=Math.min(front,p.z()-margin);back=Math.max(back,p.z()+margin);i++;
            }
            minX=left;maxX=right;minZ=front;maxZ=back;
        }
        boolean fits(MinePoint p,int cx,int cz){return p.x()+minX>=(cx<<4)&&p.x()+maxX<=(cx<<4)+15&&p.z()+minZ>=(cz<<4)&&p.z()+maxZ<=(cz<<4)+15;}
        boolean oreFree(Search search,MinePoint p){for(int i=0;i<x.length;i++){
            int height=p.y()+y[i];if(height>=0&&height<128&&search.ore[((((p.x()&15)+x[i])<<4)|((p.z()&15)+z[i]))*128+height])return false;
        }return true;}
        void build(Map<Long,MineBlock> blocks,MinePoint p){for(int i=0;i<x.length;i++)blocks.put(new MinePoint(p.x()+x[i],p.y()+y[i],p.z()+z[i]).packed(),materials[i]);}
    }
    /** Bounded primitive A*: one 2,048-node allowance shared by all paths in a chunk. */
    private static final class Search {
        final boolean[] blocked=new boolean[32768],ore=new boolean[32768];
        int[] costs,parents,stamps,heap,priority,queuedCost;
        final int cx,cz;int remaining=2048,size,stamp;
        Search(CopperDistrict body,int cx,int cz){
            this.cx=cx;this.cz=cz;
            for(MinePoint point:body.oreInChunk(cx,cz)){
                ore[index(point)]=true;
                for(int dy=-3;dy<=1;dy++){
                int y=point.y()+dy;if(y>=0&&y<128)blocked[(((point.x()&15)<<4)|(point.z()&15))*128+y]=true;
                }
            }
        }
        MinePoint point(int n){return new MinePoint((cx<<4)+(n>>11),n&127,(cz<<4)+((n>>7)&15));}
        List<MinePoint> path(MinePoint start,List<MinePoint> targets){
            if(targets.isEmpty())return null;
            if(costs==null){costs=new int[32768];parents=new int[32768];stamps=new int[32768];heap=new int[32768];priority=new int[32768];queuedCost=new int[32768];}
            if(remaining==0)return null;stamp++;size=0;int origin=index(start),allowance=Math.min(remaining,512);
            costs[origin]=0;parents[origin]=-1;stamps[origin]=stamp;push(origin,0,heuristic(start,targets));
            while(size>0&&remaining>0&&allowance>0){
                int node=heap[0],g=queuedCost[0];pop();if(stamps[node]!=stamp||g!=costs[node])continue;
                remaining--;allowance--;boolean goal=false;for(MinePoint target:targets)if(index(target)==node){goal=true;break;}
                if(goal){LinkedList<MinePoint> route=new LinkedList<>();for(int n=node;n>=0;n=parents[n])route.addFirst(point(n));return route;}
                MinePoint p=point(node);
                for(int[] step:STEPS)for(int dy=-1;dy<=1;dy++){
                    int x=(p.x()&15)+step[0],z=(p.z()&15)+step[1],y=p.y()+dy;
                    if(x<2||x>13||z<2||z>13||y<9||y>100||Math.abs(y-start.y())>16)continue;
                    int next=((x<<4)|z)*128+y,cost=g+10+Math.abs(dy)*6;
                    if(blocked[next]||stamps[next]==stamp&&costs[next]<=cost)continue;
                    stamps[next]=stamp;costs[next]=cost;parents[next]=node;
                    push(next,cost,cost+heuristic(point(next),targets));
                }
            }
            return null;
        }
        int heuristic(MinePoint p,List<MinePoint> targets){int best=Integer.MAX_VALUE;
            for(MinePoint target:targets){int horizontal=Math.abs(p.x()-target.x())+Math.abs(p.z()-target.z()),vertical=Math.abs(p.y()-target.y());
                best=Math.min(best,Math.max(horizontal,vertical)*10+vertical*6);
            }return best;
        }
        void push(int node,int cost,int score){
            if(size==heap.length)return;int at=size++;
            while(at>0){int parent=(at-1)/2;if(priority[parent]<=score)break;heap[at]=heap[parent];priority[at]=priority[parent];queuedCost[at]=queuedCost[parent];at=parent;}
            heap[at]=node;priority[at]=score;queuedCost[at]=cost;
        }
        void pop(){
            int node=heap[--size],score=priority[size],cost=queuedCost[size],at=0;
            while(at*2+1<size){int child=at*2+1;if(child+1<size&&priority[child+1]<priority[child])child++;if(priority[child]>=score)break;
                heap[at]=heap[child];priority[at]=priority[child];queuedCost[at]=queuedCost[child];at=child;}
            heap[at]=node;priority[at]=score;queuedCost[at]=cost;
        }
    }
    private static void buildRoute(Map<Long,MineBlock> blocks,List<MinePoint> route) {
        for(MinePoint p:route){blocks.put(new MinePoint(p.x(),p.y()-1,p.z()).packed(),MineBlock.PLANKS);for(int dy=0;dy<=3;dy++)blocks.put(new MinePoint(p.x(),p.y()+dy,p.z()).packed(),MineBlock.AIR);}
        for(int i=1;i<route.size();i++) {
            MinePoint a=route.get(i-1),b=route.get(i);if(a.y()==b.y())continue;
            MinePoint lower=a.y()<b.y()?a:b,higher=a.y()<b.y()?b:a;
            blocks.put(lower.packed(),higher.x()>lower.x()?MineBlock.STAIRS_EAST:higher.x()<lower.x()?MineBlock.STAIRS_WEST:higher.z()>lower.z()?MineBlock.STAIRS_SOUTH:MineBlock.STAIRS_NORTH);
        }
    }
    private static final class Face {final MinePoint point;final int zone;Face(MinePoint p,int zone){point=p;this.zone=zone;}}
}
