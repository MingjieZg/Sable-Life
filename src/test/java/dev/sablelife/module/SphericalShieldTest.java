package dev.sablelife.module;

import java.util.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SphericalShieldTest {
    @Test void reversibleAnimationAndStableHold(){
        for(float arc:new float[]{0,30,180,270,360}){
            var sphere=new SphericalShieldGeometry(12,arc==0?null:new SphericalShield(arc,.5f));
            assertTrue(sphere.strokes(0).isEmpty());
            var held=sphere.strokes(1);
            assertFalse(held.isEmpty());
            for(var line:held)assertEquals(.9f,line.alpha());
            for(double speed:new double[]{.1,1,8}){
                var opening=sphere.strokes(1,60,speed);
                assertTrue(!opening.isEmpty() && opening.size()<held.size());
                assertEquals(opening,sphere.strokes(59,60,speed));
                assertSame(held,sphere.strokes(20,60,speed));
                assertSame(held,sphere.strokes(40,60,speed));
                assertFalse(sphere.strokes(0,1,speed).isEmpty());
            }
            assertTrue(sphere.strokes(30,30,1).isEmpty());
        }
    }

    @Test void fullSphereHasNoBoundaryOrDuplicatedEdges(){
        for(double radius:new double[]{.1,2,32})for(float cell:new float[]{.1f,.5f,4}){
            var mesh=new SphericalShieldGeometry(radius,new SphericalShield(360,cell)).strokes(1);
            var neighbors=new HashMap<Vec3,Set<Vec3>>();
            for(var edge:mesh){
                assertTrue(neighbors.computeIfAbsent(edge.a(),k->new HashSet<>()).add(edge.b()));
                assertTrue(neighbors.computeIfAbsent(edge.b(),k->new HashSet<>()).add(edge.a()));
            }
            assertTrue(neighbors.size()>=20);
            assertTrue(neighbors.values().stream().allMatch(n->n.size()==2));
            assertTrue(neighbors.keySet().stream().anyMatch(v->v.z<-.7*radius));
            assertTrue(neighbors.keySet().stream().anyMatch(v->v.z>.7*radius));
            int pentagons=0;
            while(!neighbors.isEmpty()){
                var queue=new ArrayDeque<Vec3>();
                queue.add(neighbors.keySet().iterator().next());
                int count=0;
                while(!queue.isEmpty()){
                    var next=neighbors.remove(queue.remove());
                    if(next!=null){count++;queue.addAll(next);}
                }
                assertTrue(count==5 || count==6);
                if(count==5)pentagons++;
            }
            assertEquals(12,pentagons);
        }
    }

    @Test void capRespectsAngleAndBudget(){
        for(double radius:new double[]{.1,2,32})for(float arc:new float[]{5,45,90,180,270,359,360})
            for(float cell:new float[]{.1f,.5f,4}){
                var mesh=new SphericalShieldGeometry(radius,new SphericalShield(arc,cell)).strokes(1);
                assertTrue(mesh.size()>0 && mesh.size()<=270);
                for(var edge:mesh)for(var v:List.of(edge.a(),edge.b())){
                    assertEquals(radius,v.length(),1e-6);
                    assertTrue(v.z>=radius*Math.cos(Math.toRadians(arc/2))-.00001);
                }
            }
    }

    @Test void capsHaveOnlyWholeCellsAndNoAddedRing(){
        for(float angle:new float[]{5,30,90,180,270,359}){
            var mesh=new SphericalShieldGeometry(12,new SphericalShield(angle,.5f)).strokes(1);
            var degree=new HashMap<Vec3,Integer>();
            int rimEdges=0;
            double cut=12*Math.cos(Math.toRadians(angle/2));
            for(var edge:mesh){
                degree.merge(edge.a(),1,Integer::sum);
                degree.merge(edge.b(),1,Integer::sum);
                if(Math.abs(edge.a().z-cut)<1e-6 && Math.abs(edge.b().z-cut)<1e-6)rimEdges++;
            }
            if(angle<=180)assertEquals(0,mesh.size()%6,"Expected six-fold symmetry");
            assertTrue(degree.containsValue(2));
            assertTrue(degree.values().stream().allMatch(n->n==2));
            assertTrue(rimEdges<32);
        }
    }

    @Test void largerCellsReduceCount(){
        assertTrue(new SphericalShieldGeometry(2,new SphericalShield(180,.1f)).strokes(1).size()>
                new SphericalShieldGeometry(2,new SphericalShield(180,2)).strokes(1).size());
    }
}
