package ua.minecrafttogether;

import java.io.IOException;
import java.nio.file.*;
import static ua.minecrafttogether.ViewportManager.Layout;

/** Atomic single-writer messages in the existing ephemeral local session. */
final class DisplayProtocol {
    record Update(long revision, DisplaySettings settings) {
        Update { if(revision<=0 || settings==null) throw new IllegalArgumentException("Invalid revision"); }
    }
    private final SessionTicket ticket;
    DisplayProtocol(SessionTicket ticket) { this.ticket=ticket; }
    private void write(String name,String payload) throws IOException {
        if(!Files.isRegularFile(ticket.directory().resolve("host"))) throw new IOException("Session closed");
        Path tmp=Files.createTempFile(ticket.directory(),"status-",".tmp");
        try {
            Files.writeString(tmp,ticket.nonce()+"\n"+payload+"\n");
            try {Files.move(tmp,ticket.directory().resolve(name),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,ticket.directory().resolve(name),StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(tmp);}
    }
    private String[] read(String name) throws IOException {
        Path file=ticket.directory().resolve(name);
        if(!Files.isRegularFile(file)) return null;
        if(Files.size(file)>1024) throw new IOException("Invalid display message");
        var lines=Files.readAllLines(file);
        if(lines.size()!=2 || !ticket.nonce().equals(lines.getFirst())) throw new IOException("Wrong display session");
        return lines.get(1).split(" ",-1);
    }
    void publish(Update u) throws IOException {
        var s=u.settings();
        write("display",u.revision()+" "+s.layout()+" "+s.first()+" "+s.second()+" "+s.gap());
    }
    Update latest() throws IOException {
        var v=read("display");
        if(v==null) return null;
        try {
            if(v.length!=5) throw new IllegalArgumentException();
            return new Update(Long.parseLong(v[0]),new DisplaySettings(Layout.valueOf(v[1]),Integer.parseInt(v[2]),Integer.parseInt(v[3]),Integer.parseInt(v[4])));
        } catch(IllegalArgumentException e){throw new IOException("Invalid display update",e);}
    }
    void acknowledge(long revision,boolean success) throws IOException {
        if(revision<=0) throw new IllegalArgumentException();
        write("display-ack",revision+" "+success);
    }
    boolean rejected(long revision) throws IOException {return Boolean.FALSE.equals(acknowledgement(revision));}
    Boolean acknowledgement(long revision) throws IOException {
        var v=read("display-ack");
        if(v==null) return null;
        try {
            if(v.length!=2 || (!v[1].equals("true")&&!v[1].equals("false"))) throw new IllegalArgumentException();
            return Long.parseLong(v[0])==revision?Boolean.valueOf(v[1]):null;
        } catch(IllegalArgumentException e){throw new IOException("Invalid display acknowledgement",e);}
    }
}
