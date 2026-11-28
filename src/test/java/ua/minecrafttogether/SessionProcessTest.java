package ua.minecrafttogether;

import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import static ua.minecrafttogether.ViewportManager.Layout;

/** Real separate JVMs on Windows CI; no Minecraft rendering or authentication. */
public final class SessionProcessTest {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("Process check "+checks);}
    static void waitFor(java.util.function.BooleanSupplier ready)throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
        while(!ready.getAsBoolean()){if(System.nanoTime()>until)throw new AssertionError("Process protocol timeout");Thread.sleep(25);}
    }
    static Process launch(SessionTicket ticket,Path config,String mode)throws Exception{
        String javaExe=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")?"java.exe":"java").toString();
        String cp=Path.of(SessionProcessTest.class.getProtectionDomain().getCodeSource().getLocation().toURI())+java.io.File.pathSeparator+Path.of(SessionTicket.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return new ProcessBuilder(javaExe,"-cp",cp,SessionProcessTest.class.getName(),mode,ticket.directory().toString(),ticket.nonce(),config.toString()).inheritIO().start();
    }
    public static void main(String[] args)throws Exception{
        if(args.length>0){
            var ticket=SessionTicket.read(args[1],args[2]);
            Path config=Path.of(args[3]);
            if(args[0].equals("reject")){if(ticket.claim(config))throw new AssertionError("Duplicate/same folder accepted");return;}
            if(!ticket.claim(config))throw new AssertionError("Claim rejected");
            if(args[0].equals("crash"))return;
            if(ticket.readInputs().forPlayer(2)!=0)throw new AssertionError("Wrong input");
            ticket.report(SessionTicket.State.JOINED);
            var protocol=new DisplayProtocol(ticket);
            waitFor(()->{try{return protocol.latest()!=null;}catch(Exception e){throw new RuntimeException(e);}});
            var update=protocol.latest();protocol.acknowledge(update.revision(),true);
            for(long revision=2;revision<=65;revision++){
                final long expected=revision;
                waitFor(()->{try{var u=protocol.latest();return u!=null&&u.revision()==expected;}catch(Exception e){throw new RuntimeException(e);}});
                protocol.acknowledge(revision,true);
            }
            ticket.report(SessionTicket.State.LEFT);
            return;
        }
        var attempts=new java.util.concurrent.atomic.AtomicInteger();
        check(SessionFiles.retry(()->{if(attempts.incrementAndGet()<3)throw new AccessDeniedException("test sharing violation");return 7;})==7);
        check(attempts.get()==3);
        attempts.set(0);
        try{SessionFiles.retry(()->{attempts.incrementAndGet();throw new AccessDeniedException("persistent test denial");});throw new AssertionError("Persistent denial ignored");}
        catch(AccessDeniedException expected){check(attempts.get()==8);}
        Path root=Files.createTempDirectory("mct-process-test-"),host=Files.createDirectory(root.resolve("host")),guest=Files.createDirectory(root.resolve("guest"));
        var manager=new LocalSessionManager();Process child=null;
        try{
            manager.startManual(25565,new InputAssignment(-1,0),host);
            var ticket=manager.ticket();
            var bad=launch(ticket,host,"reject");check(bad.waitFor(15,TimeUnit.SECONDS)&&bad.exitValue()==0);
            child=launch(ticket,guest,"normal");
            waitFor(()->{try{return ticket.claimedState()==SessionTicket.State.JOINED;}catch(Exception e){throw new RuntimeException(e);}});
            check(manager.poll()==LocalSessionManager.Event.JOINED);
            var duplicate=launch(ticket,guest,"reject");check(duplicate.waitFor(15,TimeUnit.SECONDS)&&duplicate.exitValue()==0);
            var protocol=new DisplayProtocol(ticket);
            protocol.publish(new DisplayProtocol.Update(1,new DisplaySettings(Layout.DUAL_MONITOR,0,1,2)));
            waitFor(()->{try{return Boolean.TRUE.equals(protocol.acknowledgement(1));}catch(Exception e){throw new RuntimeException(e);}});
            check(!protocol.rejected(1));check(protocol.acknowledgement(2)==null);
            for(long revision=2;revision<=65;revision++){
                final long expected=revision;
                protocol.publish(new DisplayProtocol.Update(revision,new DisplaySettings(revision%2==0?Layout.SINGLE:Layout.HORIZONTAL,0,1,2)));
                waitFor(()->{try{return Boolean.TRUE.equals(protocol.acknowledgement(expected));}catch(Exception e){throw new RuntimeException(e);}});
                check(!protocol.rejected(revision));
            }
            check(child.waitFor(15,TimeUnit.SECONDS)&&child.exitValue()==0);
            check(ticket.claimedState()==SessionTicket.State.LEFT);
            Thread.sleep(550);check(manager.poll()==LocalSessionManager.Event.LEFT);check(!Files.exists(ticket.directory()));
            manager.startManual(25565,new InputAssignment(-1,0),host);
            var crashTicket=manager.ticket();child=launch(crashTicket,guest,"crash");
            check(child.waitFor(15,TimeUnit.SECONDS)&&child.exitValue()==0);
            check(manager.poll()==LocalSessionManager.Event.GUEST_EXITED);check(!Files.exists(crashTicket.directory()));
        }finally{
            if(child!=null&&child.isAlive()){child.destroyForcibly();child.waitFor(5,TimeUnit.SECONDS);}
            manager.close();Files.deleteIfExists(guest);Files.deleteIfExists(host);Files.deleteIfExists(root);
        }
        System.out.println("PASS: "+checks+" cross-process assertions (claim, display ACK, leave, pending guest exit)");
    }
}
