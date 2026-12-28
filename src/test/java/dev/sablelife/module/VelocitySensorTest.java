package dev.sablelife.module;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class VelocitySensorTest {
    // The marked face points east, so right is south.
    private static final PhysicsModuleSupport.Frame EAST = new PhysicsModuleSupport.Frame(null,
            Vec3.ZERO, new Quaterniond(), new Vec3(1,0,0), new Vec3(0,0,1), new Vec3(0,1,0));

    @Test void rollingNetDisplacementAndReset() {
        var window = new VelocitySensor.Window();
        var id = java.util.UUID.randomUUID();
        for (int i=0;i<20;i++)
            assertEquals(null,window.push(i,id,Vec3.ZERO,new Vec3(i%2*.2,0,0),20,true));
        assertEquals(Vec3.ZERO,window.push(20,id,Vec3.ZERO,Vec3.ZERO,20,true));
        assertEquals(1.0,window.push(21,id,Vec3.ZERO,new Vec3(1.2,0,0),20,true).x,1e-6);
        assertEquals(null,window.push(23,id,Vec3.ZERO,Vec3.ZERO,20,true));
        assertEquals(null,window.push(24,id,Vec3.ZERO,Vec3.ZERO,1,true));
        assertEquals(null,window.push(25,id,EAST.up(),Vec3.ZERO,1,true));
        assertEquals(null,window.push(26,id,EAST.up(),Vec3.ZERO,1,false));
        assertEquals(null,window.push(27,java.util.UUID.randomUUID(),EAST.up(),Vec3.ZERO,1,true));
    }

    @Test void displacementThresholds() {
        var m=new VirtualModule("velocity_sensor");
        var delta=new Vec3(.3,-2,.4);
        assertEquals(0,VelocitySensor.displacementStrength(m,delta));
        m.edit("dispAxis",1,"");
        assertEquals(15,VelocitySensor.displacementStrength(m,delta));
        m.edit("dispCompare",1,"");
        assertEquals(15,VelocitySensor.displacementStrength(m,delta));
        m.edit("dispAxis",2,"");
        m.edit("dispOutput",1,"");
        m.edit("dispFull",4,"");
        assertEquals(8,VelocitySensor.displacementStrength(m,delta));
        assertEquals(false,m.edit("dispTime",0,""));
        assertEquals(false,m.edit("dispTime",201,""));
        assertEquals(false,m.edit("dispAxis",3,""));
        assertEquals(20,m.value("dispTime"));
    }

    @Test void projectionsAndSignFilter() {
        var m = new VirtualModule("velocity_sensor");
        m.edit("velLimit",0,"");
        m.edit("velOutput",1,"");
        m.edit("velFull",15,"");
        var speed = new Vec3(2,-3,6);
        int[] expected = {7,2,3,6,6,3,2,12};
        for (int axis=0; axis<expected.length; axis++) {
            m.edit("velAxis",axis,"");
            assertEquals(expected[axis],VelocitySensor.strength(m,EAST,speed,12),"axis "+axis);
        }
        m.edit("velAxis",5,"");
        m.edit("velDirection",1,"");
        m.edit("velCompare",1,"");
        m.edit("velLimit",3,"");
        assertEquals(0,VelocitySensor.strength(m,EAST,speed,0));
        m.edit("velDirection",2,"");
        assertEquals(3,VelocitySensor.strength(m,EAST,speed,0));
    }

    @Test void dynamicThresholdRoundingAndSaturation() {
        var m = new VirtualModule("velocity_sensor");
        m.edit("velAxis",7,"");
        m.edit("velLimit",10,"");
        m.edit("velOutput",1,"");
        m.edit("velFull",20,"");
        assertEquals(0,VelocitySensor.strength(m,EAST,Vec3.ZERO,9.99));
        assertEquals(8,VelocitySensor.strength(m,EAST,Vec3.ZERO,10));
        assertEquals(15,VelocitySensor.strength(m,EAST,Vec3.ZERO,100));
        assertEquals(0,VelocitySensor.strength(m,EAST,Vec3.ZERO,Double.NaN));
        m.edit("velCompare",1,"");
        assertEquals(0,VelocitySensor.strength(m,EAST,Vec3.ZERO,0));
        m.edit("velOutput",0,"");
        assertEquals(15,VelocitySensor.strength(m,EAST,Vec3.ZERO,0));
        assertEquals(0,VelocitySensor.strength(m,EAST,Vec3.ZERO,10.01));
    }
}
