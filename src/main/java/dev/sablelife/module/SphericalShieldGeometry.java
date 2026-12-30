package dev.sablelife.module;

import net.minecraft.world.phys.Vec3;

import java.util.*;
import static dev.sablelife.module.PatternGeometry.Stroke;

/** Dual of a subdivided icosahedron. Twelve pentagons close the hexagonal lattice. */
public final class SphericalShieldGeometry {
    private record Edge(Vec3 a, Vec3 b) {}
    private record CellEdge(Side cells, Edge edge) {}
    private record Vertex(long x,long y,long z) implements Comparable<Vertex> {
        Vertex(Vec3 v) { this(Math.round(v.x*1e7),Math.round(v.y*1e7),Math.round(v.z*1e7)); }
        public int compareTo(Vertex v) {
            int c=Long.compare(x,v.x);
            if(c==0)c=Long.compare(y,v.y);
            return c==0?Long.compare(z,v.z):c;
        }
    }
    private record Side(Vertex a,Vertex b) {}
    private static final Map<Integer,List<TemplateEdge>> templates = new HashMap<>();
    private final List<DeployableShieldGeometry.Edge> animation;
    private final List<Stroke> lines;

    public SphericalShieldGeometry(double radius, SphericalShield shape) {
        if (!(radius>=.1 && radius<=32)) throw new IllegalArgumentException("Invalid shield radius");
        if(shape==null){
            // Legacy domes keep their rim, lattice and timed playback.
            lines=List.copyOf(PatternGeometry.strokes(18,10,40,1,radius));
            animation=lines.stream().map(line->new DeployableShieldGeometry.Edge(line,
                    .76*Math.max(0,1-Math.max(line.a().z,line.b().z)/radius))).toList();
            return;
        }
        double half=Math.toRadians(shape.arc()/2);
        if(half<=Math.PI/2){
            // A disk can cover a hemisphere without introducing pentagons.
            var disk=DeployableShieldGeometry.unitDisk(radius*half/shape.cell());
            double extent=0;
            for(var edge:disk)extent=Math.max(extent,Math.max(planar(edge.stroke().a()),planar(edge.stroke().b())));
            double scale=half/extent;
            float width=(float)(radius*scale*disk.getFirst().stroke().width());
            animation=disk.stream().map(edge->new DeployableShieldGeometry.Edge(new Stroke(
                    bend(edge.stroke().a(),scale,radius),bend(edge.stroke().b(),scale,radius),
                    width,PatternGeometry.HONEYCOMB_ALPHA,edge.stroke().cellPhase()),edge.revealAt())).toList();
            lines=animation.stream().map(DeployableShieldGeometry.Edge::stroke).toList();
            return;
        }
        double density=.695*radius/shape.cell();
        // Each of the 30*n² shared edges now has two inset strokes. Skip levels that cannot fit before trimming boundary cells.
        int limit=(int)Math.ceil(3/Math.sin(half/2));
        int frequency=Math.clamp((int)Math.round(density),1,Math.min(7,limit));
        List<TemplateEdge> result;
        do {
            result=clip(template(frequency),half);
            if(result.size()<=270 || frequency==1)break;
            frequency--;
        } while(true);
        float width=(float)(radius*.055/frequency);
        animation=result.stream().map(item->new DeployableShieldGeometry.Edge(new Stroke(
                item.edge.a.scale(radius),item.edge.b.scale(radius),width,PatternGeometry.HONEYCOMB_ALPHA,7*item.angle/half),
                .76*item.angle/half)).toList();
        lines=animation.stream().map(DeployableShieldGeometry.Edge::stroke).toList();
    }

    private static synchronized List<TemplateEdge> template(int frequency) {
        return templates.computeIfAbsent(frequency,SphericalShieldGeometry::build);
    }

    private static List<TemplateEdge> build(int n) {
        var vertices=new ArrayList<Vec3>();
        vertices.add(new Vec3(0,0,1));
        vertices.add(new Vec3(0,0,-1));
        for(int i=0;i<10;i++){
            double a=i*Math.PI/5;
            vertices.add(new Vec3(2*Math.cos(a),2*Math.sin(a),i%2==0?1:-1).normalize());
        }
        var sides=new HashMap<Side,Vec3>();
        var out=new ArrayList<CellEdge>();
        for(int i=0;i<12;i++)for(int j=i+1;j<12;j++)for(int k=j+1;k<12;k++){
            Vec3 a=vertices.get(i),b=vertices.get(j),c=vertices.get(k);
            if(a.dot(b)<.4 || a.dot(c)<.4 || b.dot(c)<.4) continue;
            Vec3[][] points=new Vec3[n+1][n+1];
            for(int u=0;u<=n;u++)for(int v=0;v<=n-u;v++)
                points[u][v]=a.scale(n-u-v).add(b.scale(u)).add(c.scale(v)).normalize();
            for(int u=0;u<n;u++)for(int v=0;v<n-u;v++){
                Vec3 p=points[u+1][v],q=points[u][v+1];
                triangle(sides,out,points[u][v],p,q);
                if(u+v+1<n)triangle(sides,out,points[u+1][v+1],p,q);
            }
        }
        // Group the two sides of each shared edge by cell before shrinking.
        // Clip whole cells, including the twelve pentagons that close the sphere.
        var cells=new LinkedHashMap<Vertex,List<Edge>>();
        for(var item:out){
            cells.computeIfAbsent(item.cells.a,k->new ArrayList<>()).add(item.edge);
            cells.computeIfAbsent(item.cells.b,k->new ArrayList<>()).add(item.edge);
        }
        var mesh=new ArrayList<TemplateEdge>();
        cells.forEach((key,edges)->{
            Vec3 center=new Vec3(key.x,key.y,key.z).normalize();
            double angle=Math.acos(Math.clamp(center.z,-1,1));
            var corners=new HashSet<Vec3>();
            for(var edge:edges){corners.add(edge.a);corners.add(edge.b);}
            Vec3 u=corners.iterator().next().cross(center).normalize(), v=center.cross(u);
            var ring=corners.stream().sorted(Comparator.comparingDouble(p->Math.atan2(p.dot(v),p.dot(u))))
                    .map(p->center.lerp(p,DeployableShieldGeometry.INSET).normalize()).toList();
            double lowest=ring.stream().mapToDouble(p->p.z).min().orElseThrow();
            for(int i=0;i<ring.size();i++)
                mesh.add(new TemplateEdge(new Edge(ring.get(i),ring.get((i+1)%ring.size())),lowest,angle));
        });
        return List.copyOf(mesh);
    }

    private record TemplateEdge(Edge edge,double minimumZ,double angle) {}

    private static void triangle(Map<Side,Vec3> sides,List<CellEdge> out,Vec3 a,Vec3 b,Vec3 c) {
        Vec3 center=a.add(b).add(c).normalize();
        Vertex[] vertices={new Vertex(a),new Vertex(b),new Vertex(c)};
        for(int i=0;i<3;i++){
            Vertex x=vertices[i],y=vertices[(i+1)%3];
            Side key=x.compareTo(y)<0?new Side(x,y):new Side(y,x);
            Vec3 adjacent=sides.remove(key);
            if(adjacent==null)sides.put(key,center);
            else out.add(new CellEdge(key,new Edge(adjacent,center)));
        }
    }

    private static List<TemplateEdge> clip(List<TemplateEdge> mesh,double patch) {
        double cut=Math.cos(patch);
        // A cap just below 360° must still leave an opening at the back.
        if(patch<Math.PI)cut=Math.max(cut,mesh.stream().mapToDouble(TemplateEdge::minimumZ).min().orElseThrow()+1e-7);
        var out=new ArrayList<TemplateEdge>();
        for(var item:mesh){
            if(item.minimumZ>=cut-1e-9)out.add(item);
        }
        return out;
    }

    private static double planar(Vec3 v) {
        return Math.hypot(v.x,v.y);
    }

    private static Vec3 bend(Vec3 v,double scale,double radius) {
        return polar(Math.atan2(v.y,v.x),planar(v)*scale,radius);
    }

    private static Vec3 polar(double angle,double theta,double radius){
        double r=radius*Math.sin(theta);
        return new Vec3(r*Math.cos(angle),r*Math.sin(angle),radius*Math.cos(theta));
    }

    public List<Stroke> strokes(double age,int duration,double speed) {
        return strokes(ShieldVisualPacket.timedOpenness(age,duration,speed));
    }

    public List<Stroke> strokes(double openness) {
        return DeployableShieldGeometry.reveal(animation,lines,openness);
    }
}
