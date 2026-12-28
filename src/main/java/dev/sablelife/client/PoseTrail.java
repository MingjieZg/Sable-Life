package dev.sablelife.client;

import java.util.ArrayDeque;

/** Sample in game time so frame rate does not change trail length. */
final class PoseTrail<T> {
    record Sample<T>(double time,T pose) {}
    private Sample<T> reference;
    private boolean moving;
    // Measure over two game ticks, independent of FPS and the trail sampling rate.
    boolean moving(double now,T pose,java.util.function.ToDoubleBiFunction<T,T> displacement){
        if(reference==null || now<reference.time() || now-reference.time()>10){
            reference=new Sample<>(now,pose);
            frames.clear();
            return moving=false;
        }
        double dt=now-reference.time();
        if(dt>=2){
            double speed=displacement.applyAsDouble(reference.pose(),pose)*20/dt;
            moving=speed>=(moving?.70:1.0);
            reference=new Sample<>(now,pose);
            if(!moving)frames.clear();
        }
        return moving;
    }
    private final ArrayDeque<Sample<T>> frames=new ArrayDeque<>();
    Iterable<Sample<T>> sample(double now,double interval,T pose) {
        if (!frames.isEmpty() && now<frames.getFirst().time()) frames.clear();
        while(!frames.isEmpty() && now-frames.getLast().time()>=5*interval) frames.removeLast();
        if(frames.isEmpty() || now-frames.getFirst().time()>=interval) {
            frames.addFirst(new Sample<>(now,pose));
            if(frames.size()>5)frames.removeLast();
        }
        return frames;
    }
}
