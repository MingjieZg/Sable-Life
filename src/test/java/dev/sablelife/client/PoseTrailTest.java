package dev.sablelife.client;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PoseTrailTest {
    @Test void vibrationDoesNotStartTrail(){
        var trail=new PoseTrail<Double>();
        for(int i=0;i<100;i++)assertFalse(trail.moving(i,.02*Math.sin(i),(a,b)->Math.abs(a-b)));
        assertTrue(trail.moving(100,.2,(a,b)->Math.abs(a-b)));
        assertTrue(trail.moving(102,.28,(a,b)->Math.abs(a-b)));
        assertFalse(trail.moving(104,.283,(a,b)->Math.abs(a-b)));
        assertFalse(trail.moving(120,200.,(a,b)->Math.abs(a-b)));
    }
    @Test void movingMarkAndInterruptedRendering(){
        var trail=new PoseTrail<Double>();
        for(int fps:new int[]{20,60,120}){
            var positions=new ArrayList<Double>();
            for(int i=0;i<fps;i++)trail.sample(20.*i/fps,2,20.*i/fps);
            trail.sample(20,2,20.).forEach(s->positions.add(s.pose()));
            assertEquals(java.util.List.of(20.,18.,16.,14.,12.),positions);
            positions.clear();
            trail.sample(80,2,90.).forEach(s->positions.add(s.pose()));
            assertEquals(java.util.List.of(90.),positions);
        }
    }
}