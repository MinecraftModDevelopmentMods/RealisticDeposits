package zone.moddev.mc.realisticdeposits.geometry;

import java.util.*;
import java.util.function.ToIntBiFunction;
import zone.moddev.mc.realisticdeposits.model.AbandonedMineSettings;

/** A bounded worked section, routed beside mineralisation rather than through it. */
public final class CopperMinePlanner {
    private static final int[][] STEPS={{1,0},{-1,0},{0,1},{0,-1}};
    private CopperMinePlanner(){}
    public static Optional<AbandonedMinePlan> plan(CopperDistrict body,AbandonedMineSettings settings,ToIntBiFunction<Integer,Integer> surface){
        if(!AbandonedMinePlanner.selected(body,settings))return Optional.empty();
        List<MinePoint> faces=new ArrayList<>();List<Integer> zones=new ArrayList<>();
        for(int zone=0;zone<body.zones().size();zone++){
            List<MinePoint> ore=new ArrayList<>(body.zones().get(zone));
            ore.sort(Comparator.comparingLong(p->distance(p,new MinePoint(body.centerX(),body.centerY(),body.centerZ()))));
            for(int i=0;i<Math.min(6,ore.size());i++){
                MinePoint p=ore.get(i);
                for(int[] step:STEPS){MinePoint face=new MinePoint(p.x()+step[0],p.y()-1,p.z()+step[1]);
                    if(clear(body,face)){faces.add(face);zones.add(zone);break;}}
            }
        }
        int searches=0;
        for(int a=0;a<Math.min(24,faces.size())&&searches<48;a++){
            MinePoint face=faces.get(a),landing=null;
            for(int[] step:STEPS)if(body.isOreAt(face.x()+step[0],face.y()+1,face.z()+step[1])){
                landing=new MinePoint(face.x()-step[0]*8,face.y(),face.z()-step[1]*8);break;
            }
            if(landing==null||!clear(body,landing))continue;
            List<MinePoint> approach=path(body,landing,face);searches++;if(approach==null)continue;
            List<MinePoint> route=approach;
            if(body.large()){
                route=null;
                for(int b=0;b<faces.size();b++){
                    if(zones.get(a).equals(zones.get(b))||distance(landing,faces.get(b))>72)continue;
                    if(searches++>=48)break;
                    List<MinePoint> continuation=path(body,face,faces.get(b));
                    if(continuation!=null){route=new ArrayList<>(approach);route.addAll(continuation.subList(1,continuation.size()));break;}
                }
                if(route==null)continue;
            }else{
                MinePoint end=new MinePoint(landing.x()+8,landing.y(),landing.z());
                List<MinePoint> extension=path(body,landing,end);if(extension!=null)route=extension;
            }
            int guess=surface.applyAsInt(landing.x(),landing.z());
            for(int delta=-8;delta<=8;delta++){
                int height=guess+delta;if(height<landing.y()+6||height-landing.y()>96||height>245)continue;
                MineDecline decline=MineDecline.plan(landing,height,body.identity().seed());
                if(surface.applyAsInt(decline.entrance().x(),decline.entrance().z())!=height)continue;
                Map<Long,MineBlock> blocks=new LinkedHashMap<>();buildRoute(blocks,route);decline.build(blocks);
                boolean intersects=false;for(long position:blocks.keySet()){MinePoint p=MinePoint.unpack(position);if(body.isOreAt(p.x(),p.y(),p.z())){intersects=true;break;}}
                if(intersects)continue;
                try{
                    AbandonedMinePlan plan=new AbandonedMinePlan(body.identity().seed(),decline.entrance(),landing,blocks);
                    if(exposedZones(body,plan)>=(body.large()?2:1))return Optional.of(plan);
                }catch(IllegalArgumentException oversized){/* Try another bounded starter route. */}
            }
        }
        return Optional.empty();
    }
    private static long distance(MinePoint a,MinePoint b){return Math.abs((long)a.x()-b.x())+Math.abs(a.y()-b.y())+Math.abs((long)a.z()-b.z());}
    private static boolean clear(CopperDistrict body,MinePoint p){
        if(p.y()<9||p.y()>100)return false;
        for(int dy=-1;dy<=3;dy++)if(body.isOreAt(p.x(),p.y()+dy,p.z()))return false;return true;
    }
    private static List<MinePoint> path(CopperDistrict body,MinePoint start,MinePoint end){
        PriorityQueue<Node> open=new PriorityQueue<>(Comparator.comparingLong(n->n.cost+distance(n.point,end)*10));
        Map<Long,Integer> best=new HashMap<>();open.add(new Node(start,null,0));int visited=0;
        while(!open.isEmpty()&&visited++<8192){
            Node n=open.remove();long key=n.point.packed();if(best.getOrDefault(key,Integer.MAX_VALUE)<=n.cost)continue;best.put(key,n.cost);
            if(key==end.packed()){LinkedList<MinePoint> result=new LinkedList<>();for(Node p=n;p!=null;p=p.parent)result.addFirst(p.point);return result;}
            for(int[] step:STEPS)for(int dy:new int[]{0,-1,1}){
                MinePoint p=new MinePoint(n.point.x()+step[0],n.point.y()+dy,n.point.z()+step[1]);
                if(Math.abs(p.x()-start.x())>56||Math.abs(p.z()-start.z())>56||Math.abs(p.y()-start.y())>16||!clear(body,p))continue;
                if(best.getOrDefault(p.packed(),Integer.MAX_VALUE)>n.cost+10+Math.abs(dy)*6)open.add(new Node(p,n,n.cost+10+Math.abs(dy)*6));
            }
        }return null;
    }
    private static void buildRoute(Map<Long,MineBlock> blocks,List<MinePoint> route){
        for(MinePoint p:route){blocks.put(new MinePoint(p.x(),p.y()-1,p.z()).packed(),MineBlock.PLANKS);
            for(int dy=0;dy<=3;dy++)blocks.put(new MinePoint(p.x(),p.y()+dy,p.z()).packed(),MineBlock.AIR);}
        for(int i=1;i<route.size();i++){
            MinePoint a=route.get(i-1),b=route.get(i);if(a.y()==b.y())continue;
            MinePoint lower=a.y()<b.y()?a:b,higher=a.y()<b.y()?b:a;
            MineBlock stair=higher.x()>lower.x()?MineBlock.STAIRS_EAST:higher.x()<lower.x()?MineBlock.STAIRS_WEST:
                higher.z()>lower.z()?MineBlock.STAIRS_SOUTH:MineBlock.STAIRS_NORTH;
            blocks.put(lower.packed(),stair);
        }
    }
    public static int exposedZones(CopperDistrict body,AbandonedMinePlan plan){
        int found=0;
        for(List<MinePoint> zone:body.zones()){
            boolean exposed=false;for(MinePoint ore:zone){for(int[] step:STEPS){
                MineBlock block=plan.blocks().get(new MinePoint(ore.x()+step[0],ore.y(),ore.z()+step[1]).packed());
                if(block==MineBlock.AIR){exposed=true;break;}}
                if(exposed)break;}
            if(exposed)found++;
        }return found;
    }
    private static final class Node{final MinePoint point;final Node parent;final int cost;Node(MinePoint p,Node parent,int cost){point=p;this.parent=parent;this.cost=cost;}}
}
