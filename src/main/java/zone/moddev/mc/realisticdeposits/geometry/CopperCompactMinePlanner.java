package zone.moddev.mc.realisticdeposits.geometry;

import java.util.*;
import java.util.function.Predicate;
import java.util.function.ToIntBiFunction;
import zone.moddev.mc.realisticdeposits.model.AbandonedMineSettings;

/** Copper-only atomic starter: all excavation and ore faces fit one fresh chunk. */
public final class CopperCompactMinePlanner {
    private static final int[][] STEPS={{1,0},{-1,0},{0,1},{0,-1}};
    private CopperCompactMinePlanner() { }

    /** A fixed preferred chunk is chosen using pure terrain, not generation order. */
    public static Optional<AbandonedMinePlan> preferred(CopperDistrict body,AbandonedMineSettings settings,
            ToIntBiFunction<Integer,Integer> surface,Predicate<AbandonedMinePlan> safe) {
        if(!AbandonedMinePlanner.selected(body,settings))return Optional.empty();
        Map<Long,Integer> masks=new HashMap<>();
        for(int zone=0;zone<body.zones().size();zone++)for(MinePoint p:body.zones().get(zone)) {
            long key=MinePoint.chunkKey(p.x()>>4,p.z()>>4);masks.put(key,masks.getOrDefault(key,0)|(1<<zone));
        }
        List<Long> chunks=new ArrayList<>(masks.keySet());
        chunks.removeIf(key->Integer.bitCount(masks.get(key))<(body.large()?2:1));
        chunks.sort(Comparator.comparingLong((Long key)->{
            long x=((int)(key>>32))*16L+8-body.centerX(),z=((int)(long)key)*16L+8-body.centerZ();return x*x+z*z;
        }).thenComparingLong(key->StableHash.combine(body.identity().seed(),key)));
        for(int i=0;i<Math.min(12,chunks.size());i++) {
            long key=chunks.get(i);Optional<AbandonedMinePlan> plan=inChunk(body,(int)(key>>32),(int)key,surface,safe);
            if(plan.isPresent())return plan;
        }
        return Optional.empty();
    }

    /** May try alternatives inside the same preferred chunk, but never writes or loads terrain. */
    public static Optional<AbandonedMinePlan> inChunk(CopperDistrict body,int cx,int cz,
            ToIntBiFunction<Integer,Integer> surface,Predicate<AbandonedMinePlan> safe) {
        int minX=(cx<<4)+2,maxX=(cx<<4)+13,minZ=(cz<<4)+2,maxZ=(cz<<4)+13;
        List<Face> faces=new ArrayList<>();Set<Long> seen=new HashSet<>();
        for(int zone=0;zone<body.zones().size();zone++) {
            int found=0;
            for(MinePoint ore:body.zones().get(zone)) {
                if((ore.x()>>4)!=cx||(ore.z()>>4)!=cz)continue;
                for(int[] step:STEPS) {
                    MinePoint p=new MinePoint(ore.x()+step[0],ore.y()-1,ore.z()+step[1]);
                    if(inside(p,minX,maxX,minZ,maxZ)&&clear(body,p)&&seen.add(p.packed())){faces.add(new Face(p,zone));found++;break;}
                }
                if(found>=4)break;
            }
        }
        faces.sort(Comparator.comparingInt((Face f)->f.point.y()).reversed()
                .thenComparingLong(f->distance(f.point,new MinePoint(body.centerX(),body.centerY(),body.centerZ()))));
        int paths=0,layouts=0;
        for(Face first:faces)for(int[] away:STEPS)for(int run:new int[]{6,8}) {
            MinePoint landing=new MinePoint(first.point.x()+away[0]*run,first.point.y(),first.point.z()+away[1]*run);
            if(!inside(landing,minX,maxX,minZ,maxZ)||!clear(body,landing))continue;
            if(paths++>=48)return Optional.empty();
            List<MinePoint> route=path(body,landing,first.point,minX,maxX,minZ,maxZ);
            if(route==null||!body.large()&&(route.size()<7||route.size()>13))continue;
            if(body.large()) {
                List<MinePoint> linked=null;
                for(Face second:faces) {
                    if(first.zone==second.zone||Math.abs(first.point.y()-second.point.y())>12)continue;
                    if(paths++>=48)break;
                    List<MinePoint> next=path(body,first.point,second.point,minX,maxX,minZ,maxZ);
                    if(next!=null){linked=new ArrayList<>(route);linked.addAll(next.subList(1,next.size()));break;}
                }
                if(linked==null)continue;route=linked;
            }
            int guess=surface.applyAsInt(landing.x(),landing.z());if(guess<0)continue;
            for(int delta=0;delta<=8;delta++)for(int sign:delta==0?new int[]{1}:new int[]{1,-1}) {
                int height=guess+delta*sign;if(height<landing.y()+6||height-landing.y()>96||height>245)continue;
                for(int forward=0;forward<4;forward++)for(int turn:new int[]{1,3})for(int span:new int[]{6,8}) {
                    MineDecline decline=MineDecline.compact(landing,height,forward,turn,span);
                    if(surface.applyAsInt(decline.entrance().x(),decline.entrance().z())!=height)continue;
                    Map<Long,MineBlock> blocks=new LinkedHashMap<>();buildRoute(blocks,route);decline.build(blocks);
                    if(!decline.hasClearSteps(blocks))continue;
                    boolean invalid=false;
                    for(long packed:blocks.keySet()) {
                        MinePoint p=MinePoint.unpack(packed);
                        if((p.x()>>4)!=cx||(p.z()>>4)!=cz||body.isOreAt(p.x(),p.y(),p.z())){invalid=true;break;}
                        // The actual-state liquid guard deliberately never reads
                        // neighbouring chunks. Keep all excavated air one block
                        // inside this chunk so every adjacent liquid is checked.
                        if(blocks.get(packed)==MineBlock.AIR&&((p.x()&15)==0||(p.x()&15)==15
                                ||(p.z()&15)==0||(p.z()&15)==15)){invalid=true;break;}
                    }
                    if(invalid)continue;
                    AbandonedMinePlan plan;
                    try{plan=new AbandonedMinePlan(body.identity().seed(),decline.entrance(),landing,blocks);}
                    catch(IllegalArgumentException oversized){continue;}
                    if(CopperMinePlanner.exposedZones(body,plan)<(body.large()?2:1))continue;
                    if(exposedZones(body,plan,ore->true)<(body.large()?2:1))continue;
                    if(layouts++>=128)return Optional.empty();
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
    private static boolean clear(CopperDistrict body,MinePoint p){
        if(p.y()<9||p.y()>100)return false;for(int dy=-1;dy<=3;dy++)if(body.isOreAt(p.x(),p.y()+dy,p.z()))return false;return true;
    }
    private static long distance(MinePoint a,MinePoint b){return Math.abs((long)a.x()-b.x())+Math.abs(a.y()-b.y())+Math.abs((long)a.z()-b.z());}
    private static List<MinePoint> path(CopperDistrict body,MinePoint start,MinePoint end,int minX,int maxX,int minZ,int maxZ) {
        PriorityQueue<Node> open=new PriorityQueue<>(Comparator.comparingLong(n->n.cost+distance(n.point,end)*10));
        // The search is confined to one 16x16 chunk and Y9..100. A dense
        // score array avoids boxed packed-coordinate hash collisions without
        // changing queue order, costs, tie handling or the search bound.
        int[] best=new int[16*16*128];Arrays.fill(best,Integer.MAX_VALUE);
        open.add(new Node(start,null,0));int visited=0;
        while(!open.isEmpty()&&visited++<4096) {
            Node n=open.remove();int at=index(n.point);if(best[at]<=n.cost)continue;best[at]=n.cost;
            if(n.point.packed()==end.packed()){LinkedList<MinePoint> route=new LinkedList<>();for(Node p=n;p!=null;p=p.parent)route.addFirst(p.point);return route;}
            for(int[] step:STEPS)for(int dy:new int[]{0,-1,1}) {
                MinePoint p=new MinePoint(n.point.x()+step[0],n.point.y()+dy,n.point.z()+step[1]);
                if(!inside(p,minX,maxX,minZ,maxZ)||Math.abs(p.y()-start.y())>16||!clear(body,p))continue;
                if(best[index(p)]>n.cost+10+Math.abs(dy)*6)open.add(new Node(p,n,n.cost+10+Math.abs(dy)*6));
            }
        }
        return null;
    }
    private static int index(MinePoint point){return (((point.x()&15)<<4)|(point.z()&15))*128+point.y();}
    private static void buildRoute(Map<Long,MineBlock> blocks,List<MinePoint> route) {
        for(MinePoint p:route){blocks.put(new MinePoint(p.x(),p.y()-1,p.z()).packed(),MineBlock.PLANKS);for(int dy=0;dy<=3;dy++)blocks.put(new MinePoint(p.x(),p.y()+dy,p.z()).packed(),MineBlock.AIR);}
        for(int i=1;i<route.size();i++) {
            MinePoint a=route.get(i-1),b=route.get(i);if(a.y()==b.y())continue;
            MinePoint lower=a.y()<b.y()?a:b,higher=a.y()<b.y()?b:a;
            blocks.put(lower.packed(),higher.x()>lower.x()?MineBlock.STAIRS_EAST:higher.x()<lower.x()?MineBlock.STAIRS_WEST:higher.z()>lower.z()?MineBlock.STAIRS_SOUTH:MineBlock.STAIRS_NORTH);
        }
    }
    private static final class Face {final MinePoint point;final int zone;Face(MinePoint p,int zone){point=p;this.zone=zone;}}
    private static final class Node {final MinePoint point;final Node parent;final int cost;Node(MinePoint p,Node parent,int cost){point=p;this.parent=parent;this.cost=cost;}}
}
