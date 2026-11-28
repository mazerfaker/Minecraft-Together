package ua.minecrafttogether;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Locale;

/** Starts only the explicitly configured launcher. Never reconstructs a Minecraft JVM command. */
final class LocalSessionManager {
    enum Event { NONE, JOINED, LEFT, TIMEOUT, GUEST_EXITED, ERROR }
    private SessionTicket ticket;
    private Process launched;
    private boolean joined;
    private long nextPoll;
    boolean active() { return ticket!=null; }
    SessionTicket ticket() { return ticket; }
    boolean joined() { return joined; }
    static List<String> readCommand(Path file) throws IOException {
        if(!Files.isRegularFile(file) || Files.size(file)>16_384) throw new IOException("Create minecraft-together-launch.txt with a trusted launcher command");
        List<String> args=Files.readAllLines(file).stream().map(String::strip).filter(s->!s.isBlank()&&!s.startsWith("#")).toList();
        return validateCommand(args);
    }
    static List<String> validateCommand(List<String> args) {
        if(args.isEmpty() || args.size()>64) throw new IllegalArgumentException("Invalid launcher arguments");
        Path executable=Path.of(args.getFirst());
        if(!executable.isAbsolute() || !Files.isRegularFile(executable)) throw new IllegalArgumentException("Launcher must be an existing absolute executable path");
        String name=executable.getFileName().toString().toLowerCase(Locale.ROOT);
        if(name.endsWith(".bat") || name.endsWith(".cmd") || name.endsWith(".ps1") || List.of("cmd.exe","powershell.exe","pwsh.exe","bash","sh","zsh","wscript.exe","cscript.exe").contains(name))
            throw new IllegalArgumentException("Shell commands are not accepted");
        for(String a:args) {
            String value=a.toLowerCase(Locale.ROOT);
            if(value.indexOf('\0')>=0 || value.contains("accesstoken") || value.contains("access_token") || value.contains("clienttoken") || value.contains("refresh_token") || value.contains("password"))
                throw new IllegalArgumentException("Do not provide credentials in launcher configuration");
        }
        return List.copyOf(args);
    }
    void start(Path commandFile,int port,InputAssignment inputs,Path hostConfig) throws IOException {
        if(active()) throw new IllegalStateException("A local session is already active");
        var command=readCommand(commandFile);
        SessionTicket created=prepare(port,inputs,hostConfig);
        try {
            ProcessBuilder builder=new ProcessBuilder(command);
            builder.directory(Path.of(command.getFirst()).getParent().toFile());
            builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            builder.environment().put(SessionTicket.DIR_ENV,created.directory().toString());
            builder.environment().put(SessionTicket.NONCE_ENV,created.nonce());
            launched=builder.start();
            launched.getOutputStream().close();
            ticket=created; joined=false; nextPoll=0;
        } catch(IOException | RuntimeException e) {
            try { created.close(); } catch(IOException cleanup) { e.addSuppressed(cleanup); }
            throw e;
        }
    }
    private SessionTicket prepare(int port,InputAssignment inputs,Path hostConfig)throws IOException{
        if(active())throw new IllegalStateException("Session already active");
        var created=SessionTicket.create(port);
        try{created.writeInputs(inputs);created.writeHostConfig(hostConfig);return created;}
        catch(IOException|RuntimeException e){try{created.close();}catch(IOException x){e.addSuppressed(x);}throw e;}
    }
    void startManual(int port,InputAssignment inputs,Path hostConfig)throws IOException{
        ticket=prepare(port,inputs,hostConfig);joined=false;nextPoll=0;
    }
    Event poll() {
        if(ticket==null || System.nanoTime()<nextPoll) return Event.NONE;
        nextPoll=System.nanoTime()+500_000_000L;
        try {
            SessionTicket.State state=ticket.claimedState();
            if(state==SessionTicket.State.LEFT) { close(); return Event.LEFT; }
            if(state==SessionTicket.State.JOINED && !joined) { joined=true; return Event.JOINED; }
            if(!joined && ticket.pendingGuestExited()){close();return Event.GUEST_EXITED;}
            if(!joined && !ticket.canJoin()) { close(); return Event.TIMEOUT; }
            // A launcher may hand off to a child and exit immediately; do not treat this as client failure.
            return Event.NONE;
        } catch(IOException | RuntimeException e) { close(); return Event.ERROR; }
    }
    void close() {
        SessionTicket old=ticket;
        ticket=null; launched=null; joined=false;
        if(old!=null) try { old.close(); } catch(IOException ignored) {}
        // Do not kill a launcher or unrelated process. Minecraft handles world disconnect.
    }
}
