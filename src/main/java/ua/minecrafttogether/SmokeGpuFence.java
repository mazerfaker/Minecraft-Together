package ua.minecrafttogether;

import com.mojang.blaze3d.buffers.GpuFence;

/** Bounded wait for explicit smoke/probe readbacks, never used in the normal frame loop.
 * Poll with zero timeout to avoid driver/API timeout-unit differences.
 */
final class SmokeGpuFence {
    private SmokeGpuFence(){}
    static boolean await(GpuFence fence){
        long start=System.nanoTime();
        do{
            if(fence.awaitCompletion(0))return true;
            java.util.concurrent.locks.LockSupport.parkNanos(250_000L);
        }while(System.nanoTime()-start<5_000_000_000L&&!Thread.currentThread().isInterrupted());
        return false;
    }
}
