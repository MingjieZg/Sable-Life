package dev.sablelife.client;

import dev.sablelife.boss.BossDesign.Skin;
import static dev.sablelife.boss.BossDesign.Option.*;

/** Animation only. No dependence on the number of frames drawn per tick. */
final class BossMotion {
    float fill,after;
    BossGeometry geometry;
    private float target=-1,from;
    private long changed,last;

    void reset(){target=-1;}
    void update(Skin skin,float progress,long now) {
        float next=Math.clamp(progress,0,1);
        if(target<0 || now<last || now-last>2000) {
            fill=after=from=target=next;
            changed=now;
        }
        if(next!=target) {
            from=next<target ? Math.max(after,fill) : next;
            target=next;
            changed=now;
        }
        fill=skin.on(smooth)?fill+(target-fill)*(float)(1-Math.exp(-(now-last)/100.0)):target;
        if(Math.abs(target-fill)<.0001F) fill=target;
        float elapsed=Math.clamp((now-changed)/(50F*skin.get(trailTicks)),0,1);
        after=skin.on(trail) && from>target?Math.max(fill,from+(target-from)*elapsed):fill;
        last=now;
    }
}
