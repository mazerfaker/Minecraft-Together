package ua.minecrafttogether;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;

/** Local seat identity only. Never an authenticated Minecraft account. */
record LocalGuestProfile(String name, UUID localId) {
    LocalGuestProfile {
        if(!validName(name)||localId==null)throw new IllegalArgumentException("Invalid local guest profile");
    }
    static boolean validName(String name){return name!=null&&name.matches("[A-Za-z0-9_]{3,16}");}
    static LocalGuestProfile select(String name,String hostName,LocalGuestProfile old){
        if(!validName(name)||name.equalsIgnoreCase(hostName))throw new IllegalArgumentException("Invalid or duplicate local name");
        return old!=null&&old.name().equalsIgnoreCase(name)?new LocalGuestProfile(name,old.localId()):new LocalGuestProfile(name,UUID.randomUUID());
    }
    static LocalGuestProfile load(Path path)throws IOException{
        if(!Files.exists(path))return null;
        if(Files.size(path)>256)throw new IOException("Invalid local guest file");
        var lines=Files.readAllLines(path);
        if(lines.size()!=2)throw new IOException("Invalid local guest file");
        try{return new LocalGuestProfile(lines.get(0),UUID.fromString(lines.get(1)));}
        catch(IllegalArgumentException e){throw new IOException("Invalid local guest profile",e);}
    }
    void save(Path path)throws IOException{
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path tmp=Files.createTempFile(path.toAbsolutePath().getParent(),"mct-local-guest-",".tmp");
        try{
            Files.writeString(tmp,name+"\n"+localId+"\n");
            try{Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
