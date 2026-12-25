package dev.sablelife.boss;

import java.util.*;
import org.junit.jupiter.api.Test;
import static dev.sablelife.boss.BossDesign.*;
import static dev.sablelife.boss.BossDesign.Option.*;
import static org.junit.jupiter.api.Assertions.*;

class BossDesignTest {
    @Test void cycleVisibleStylesWithoutRenumberingLegacyDesigns() {
        int[] order = {0, 4, 6, 7, 8, 9, 10, 5, 0};
        for (int i=1; i<order.length; i++) {
            assertEquals(order[i], cycleStyle(order[i-1], 1));
            assertEquals(order[i-1], cycleStyle(order[i], -1));
        }
        for (int old : List.of(1, 2, 3)) {
            assertEquals(4, cycleStyle(old, 1));
            assertEquals(0, cycleStyle(old, -1));
        }
    }

    @Test void legacyNameColorsRemainIndependentByPhase(){
        String legacy="""
            {"version":1,"distance":64,"normal":{"settings":{"style":2,"nameColor":1193046},"layers":{}},"phases":[{"at":50,"skin":{"settings":{},"layers":{}}}]}
            """.strip();
        var old=decode(legacy);
        assertEquals(legacy,old.encode());
        assertEquals(2,old.normal().get(style));
        assertTrue(old.normal().on(nameMode));
        assertFalse(old.select(50,100).on(nameMode));
        var follow=decode(old.skin(100,old.normal().with(nameMode,0)).encode()).normal();
        assertFalse(follow.on(nameMode));
        assertEquals(0x123456,follow.with(nameMode,1).get(nameColor));
        var white=old.normal().with(nameColor,0xffffff);
        assertTrue(decode(old.skin(100,white).encode()).normal().on(nameMode));
        assertFalse(vanilla(2).normal().on(nameMode));
    }

    @Test void shapePhaseRoundTrip(){
        var old=vanilla(3);
        assertEquals(0,decode(old.encode()).normal().get(edge));
        for(int id=CAPSULE;id<=ARC;id++){
            var skin=old.normal().with(style,id).with(edge,1);
            var loaded=decode(old.skin(55,skin).encode());
            assertEquals(skin,loaded.select(55,100));
            assertEquals(old.normal(),loaded.select(56,100));
        }
    }
    @Test void phaseBoundariesAndHealing(){
        var d=vanilla(4);
        var mid=d.normal().with(style,1);
        var low=mid.with(style,3);
        d=d.skin(60,mid).skin(25,low);
        assertEquals(d,decode(d.encode()));
        assertSame(d.normal(),d.select(61,100));
        assertSame(mid,d.select(60,100));
        assertSame(low,d.select(25,100));
        assertSame(low,d.select(0,100));
        assertSame(d.normal(),d.select(100,100));
        assertSame(mid,d.select(100,200));
        assertSame(d.normal(),d.select(1,0));
        assertThrows(IllegalArgumentException.class,()->new BossDesign(1,64,mid,List.of(new Phase(60,low),new Phase(60,mid))));
    }
    @Test void independentProcessesUseTheSameLayerOrder(){
        var d=vanilla(0);
        for(String name:LAYERS.reversed())d=d.skin(100,d.normal().layer(name,Layer.texture("a:"+name)));
        var keys=new java.util.ArrayList<>(LAYERS);
        keys.sort(String::compareTo);
        assertEquals(keys,new java.util.ArrayList<>(d.normal().layers().keySet()));
        assertEquals(d.encode(),decode(d.encode()).encode());
    }
    @Test void boundedFields(){
        var d=vanilla(2);
        assertFalse(d.custom());
        for(var k:Option.values()){
            assertThrows(IllegalArgumentException.class,()->d.normal().with(k,k.max+1));
            assertThrows(IllegalArgumentException.class,()->d.normal().with(k,k.min-1));
            for(int v:new int[]{k.min,k.initial,k.max}){
                var copy=d.skin(100,d.normal().with(k,v));
                assertEquals(copy,decode(copy.encode()));
            }
        }
        assertThrows(IllegalArgumentException.class,()->new BossDesign(1,257,d.normal(),List.of()));
        assertThrows(IllegalArgumentException.class,()->new BossDesign(1,64,d.normal(),Collections.nCopies(9,new Phase(25,d.normal()))));
    }
    @Test void rejectForeignAndAmbiguousData(){
        var raw=vanilla(2).encode();
        for(String invalid:List.of(raw+"{}", raw.replace("64","64.7"),raw.replace("64","\"64\""),
            raw.replace("64","64,\"distance\":5"),raw.replace("64","64,\"owner\":2"),
            "{}","null","[".repeat(9000),"x".repeat(MAX_TEXT+1))) {
            assertThrows(IllegalArgumentException.class,()->decode(invalid));
        }
        for(String id:List.of("abc:../bar","x:/y","a:b/..","a:foo.png","https://host/a","X:a","x:"+"a".repeat(95)))
            assertThrows(IllegalArgumentException.class,()->Layer.texture(id));
        var d=vanilla(0);
        for(String name:LAYERS)d=d.skin(100,d.normal().layer(name,Layer.texture("pack:theme/"+name)));
        assertEquals(d,decode(d.encode()));
    }
}
