package ua.minecrafttogether;

import java.io.IOException;
import java.nio.file.*;

/** Optional cap only; never raises the player's existing graphics limits. */
enum PerformancePreset {
    OFF(0,0), BALANCED(60,10), LIGHT(45,6), MINIMUM(30,4);
    final int fps,chunks;
    PerformancePreset(int fps,int chunks){this.fps=fps;this.chunks=chunks;}
    PerformancePreset next(){var all=values();return all[(ordinal()+1)%all.length];}
    int capFps(int current){return this==OFF?current:Math.min(current,fps);}
    int capChunks(int current){return this==OFF?current:Math.min(current,chunks);}
    static PerformancePreset load(Path file)throws IOException{
        return Files.exists(file)?valueOf(Files.readString(file).strip()):OFF;
    }
    void save(Path file)throws IOException{
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp=Files.createTempFile(file.toAbsolutePath().getParent(),"mct-perf-",".tmp");
        try{
            Files.writeString(tmp,name()+"\n");
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
