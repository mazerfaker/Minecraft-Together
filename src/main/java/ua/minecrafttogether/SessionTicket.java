package ua.minecrafttogether;

import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.UUID;

/** Per-launch local coordination. No Minecraft credentials are read or passed. */
public record SessionTicket(Path directory, String nonce, long hostPid, int port, long issuedAt) {
    static final String DIR_ENV="MCT_SESSION_DIR", NONCE_ENV="MCT_SESSION_NONCE";
    static final long MAX_WAIT_MS=180_000L;
    private static final String PREFIX="mct-session-";
    public enum State { WAITING, JOINED, LEFT }
    public SessionTicket {
        if(directory==null || nonce==null || !nonce.matches("[0-9a-f-]{36}") || hostPid<=0 || port<1024 || port>65535 || issuedAt<=0)
            throw new IllegalArgumentException("Invalid local session");
    }
    public static SessionTicket create(int port) throws IOException {
        if(port<1024 || port>65535) throw new IllegalArgumentException("Invalid port");
        Path directory=Files.createTempDirectory(PREFIX).toAbsolutePath().normalize();
        var t=new SessionTicket(directory,UUID.randomUUID().toString(),ProcessHandle.current().pid(),port,System.currentTimeMillis());
        try {
            Files.writeString(directory.resolve("host"), t.nonce+"\n"+t.hostPid+"\n"+t.port+"\n"+t.issuedAt+"\n",StandardOpenOption.CREATE_NEW);
            return t;
        } catch(IOException e) {
            Files.deleteIfExists(directory);
            throw e;
        }
    }
    public static SessionTicket read(String path, String expectedNonce) throws IOException {
        if(path==null || expectedNonce==null) throw new IllegalArgumentException("No launch session");
        Path d=Path.of(path).toAbsolutePath().normalize();
        Path temp=Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
        if(d.getFileName()==null || !d.getFileName().toString().startsWith(PREFIX) || Files.isSymbolicLink(d) || !d.toRealPath().getParent().equals(temp))
            throw new IllegalArgumentException("Unexpected session directory");
        var lines=Files.readAllLines(d.resolve("host"));
        if(lines.size()!=4 || !expectedNonce.equals(lines.get(0))) throw new IllegalArgumentException("Invalid session nonce");
        var t=new SessionTicket(d,lines.get(0),Long.parseLong(lines.get(1)),Integer.parseInt(lines.get(2)),Long.parseLong(lines.get(3)));
        if(!t.canJoin()) throw new IllegalArgumentException("Expired local session");
        return t;
    }
    public void writeInputs(InputAssignment inputs) throws IOException {
        if(!inputs.ready())throw new IllegalArgumentException("Two devices required");
        Files.writeString(directory.resolve("inputs"),nonce+"\n"+inputs.first()+"\n"+inputs.second()+"\n",StandardOpenOption.CREATE_NEW);
    }
    public InputAssignment readInputs() throws IOException {
        Path file=directory.resolve("inputs");
        if(Files.size(file)>256)throw new IOException("Invalid input ticket");
        var lines=Files.readAllLines(file);
        if(lines.size()!=3||!nonce.equals(lines.getFirst()))throw new IOException("Invalid input ticket nonce");
        try{
            var a=new InputAssignment(Integer.parseInt(lines.get(1)),Integer.parseInt(lines.get(2)));
            if(!a.ready())throw new IllegalArgumentException();
            return a;
        }catch(IllegalArgumentException e){throw new IOException("Invalid input assignment",e);}
    }
    void writeHostConfig(Path config)throws IOException{
        Files.writeString(directory.resolve("host-config"),config.toRealPath().toString(),StandardOpenOption.CREATE_NEW);
    }
    boolean distinctConfig(Path config)throws IOException{
        Path file=directory.resolve("host-config");
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>8192)return false;
        Path host=Path.of(Files.readString(file));
        return !Files.isSameFile(host,config);
    }
    boolean claim(Path config)throws IOException{
        if(!canJoin()||hostPid==ProcessHandle.current().pid()||!distinctConfig(config))return false;
        try{
            Files.writeString(directory.resolve("claim"),nonce+"\n"+ProcessHandle.current().pid()+"\n",StandardOpenOption.CREATE_NEW);
            return true;
        }catch(FileAlreadyExistsException e){return false;}
    }
    void releaseClaim()throws IOException{
        Path file=directory.resolve("claim");
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))return;
        if(Files.readString(file).equals(nonce+"\n"+ProcessHandle.current().pid()+"\n"))Files.deleteIfExists(file);
    }
    static java.util.List<SessionTicket> discover(Path config)throws IOException{
        var result=new java.util.ArrayList<SessionTicket>();
        Path temp=Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
        try(var dirs=Files.newDirectoryStream(temp,PREFIX+"*")){
            int scanned=0;
            for(Path dir:dirs){
                if(++scanned>256)break;
                try{
                    if(Files.isSymbolicLink(dir)||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))continue;
                    Path host=dir.resolve("host");
                    if(!Files.isRegularFile(host,LinkOption.NOFOLLOW_LINKS)||Files.size(host)>512)continue;
                    var lines=Files.readAllLines(host);
                    if(lines.size()!=4)continue;
                    var ticket=read(dir.toString(),lines.getFirst());
                    if(ticket.hostPid()!=ProcessHandle.current().pid()&&ticket.distinctConfig(config)&&
                        ticket.state()==State.WAITING&&!Files.exists(dir.resolve("claim"),LinkOption.NOFOLLOW_LINKS)){
                        ticket.readInputs();
                        result.add(ticket);
                    }
                }catch(IOException|RuntimeException ignored){}
            }
        }
        return java.util.List.copyOf(result);
    }
    /** Null while no complete claim exists. A stale pending guest must not block forever. */
    Long claimPid() throws IOException {
        Path file=directory.resolve("claim");
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))return null;
        if(Files.size(file)>256)throw new IOException("Invalid guest claim");
        var lines=Files.readAllLines(file);
        if(lines.size()!=2)return null; // CREATE_NEW writer may still be writing.
        if(!nonce.equals(lines.getFirst()))throw new IOException("Wrong guest claim nonce");
        try{long pid=Long.parseLong(lines.get(1));if(pid<=0||pid==hostPid)throw new IllegalArgumentException();return pid;}
        catch(IllegalArgumentException e){throw new IOException("Invalid guest claim PID",e);}
    }
    boolean pendingGuestExited()throws IOException{
        Long pid=claimPid();
        return pid!=null&&ProcessHandle.of(pid).filter(ProcessHandle::isAlive).isEmpty();
    }
    State claimedState()throws IOException{
        State state=state();
        if(state==State.WAITING)return state;
        Long claimed=claimPid();
        var lines=Files.readAllLines(directory.resolve("guest"));
        if(claimed==null||lines.size()!=3||!nonce.equals(lines.getFirst())||!Long.toString(claimed).equals(lines.get(2)))
            throw new IOException("Guest status is not from claimed process");
        return state;
    }
    public boolean canJoin() {
        long age=System.currentTimeMillis()-issuedAt;
        return age>=0 && age<=MAX_WAIT_MS && hostAlive();
    }
    public boolean hostAlive() {
        if(!Files.isRegularFile(directory.resolve("host"))) return false;
        return ProcessHandle.of(hostPid).filter(ProcessHandle::isAlive).filter(p->p.info().startInstant().map(s->!s.isAfter(Instant.ofEpochMilli(issuedAt))).orElse(true)).isPresent();
    }
    public void report(State state) throws IOException {
        if(state==State.WAITING) throw new IllegalArgumentException("Guest cannot report WAITING");
        if(!Files.isRegularFile(directory.resolve("host"))) return;
        long pid=ProcessHandle.current().pid();
        String data=nonce+"\n"+state.name()+"\n"+pid+"\n";
        Path file=Files.createTempFile(directory,"status-",".tmp");
        try {
            Files.writeString(file,data);
            try { Files.move(file,directory.resolve("guest"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException e) { Files.move(file,directory.resolve("guest"),StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(file); }
    }
    public State state() throws IOException {
        Path file=directory.resolve("guest");
        if(!Files.isRegularFile(file)) return State.WAITING;
        var lines=Files.readAllLines(file);
        if(lines.size()!=3 || !nonce.equals(lines.get(0))) throw new IOException("Invalid guest status");
        try {
            State state=State.valueOf(lines.get(1));
            long pid=Long.parseLong(lines.get(2));
            if(pid<=0 || state==State.WAITING) throw new IllegalArgumentException("Invalid status");
            if(state==State.JOINED && ProcessHandle.of(pid).filter(ProcessHandle::isAlive).isEmpty()) return State.LEFT;
            return state;
        } catch(IllegalArgumentException e) { throw new IOException("Invalid guest status",e); }
    }
    public void close() throws IOException {
        Files.deleteIfExists(directory.resolve("host"));
        Files.deleteIfExists(directory.resolve("guest"));
        Files.deleteIfExists(directory.resolve("inputs"));
        Files.deleteIfExists(directory.resolve("host-config"));
        Files.deleteIfExists(directory.resolve("claim"));
        Files.deleteIfExists(directory.resolve("display"));
        Files.deleteIfExists(directory.resolve("display-ack"));
        // Never recursively delete arbitrary user data.
        try(var files=Files.newDirectoryStream(directory,"status-*.tmp")) {
            for(Path p:files) Files.deleteIfExists(p);
        } catch(NoSuchFileException ignored) {}
        Files.deleteIfExists(directory);
    }
}
