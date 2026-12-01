package ua.minecrafttogether;
import java.nio.file.*;
import static ua.minecrafttogether.ViewportManager.*;
public final class PrototypeTest {
    static int checks;
    static void check(boolean ok) { checks++; if(!ok) throw new AssertionError("Check "+checks); }
    static void invalid(Runnable f) { try { f.run(); } catch(IllegalArgumentException expected) { checks++; return; } throw new AssertionError("Expected invalid argument"); }
    public static void main(String[] args) throws Exception {
        for(int w:new int[]{1280,1920,1921,2560}) for(int h:new int[]{720,1080,1081,1440}) for(int gap:new int[]{0,2,8}) {
            Rect r=new Rect(-100,50,w,h);
            Rect a=calculate(r,Layout.HORIZONTAL,1,gap),b=calculate(r,Layout.HORIZONTAL,2,gap);
            check(a.x()==r.x()&&b.x()==r.x()&&a.width()==w&&b.width()==w);
            check(a.y()==r.y()&&a.y()+a.height()+gap==b.y()&&b.y()+b.height()==r.y()+h);
            a=calculate(r,Layout.VERTICAL,1,gap); b=calculate(r,Layout.VERTICAL,2,gap);
            check(a.y()==r.y()&&b.y()==r.y()&&a.height()==h&&b.height()==h);
            check(a.x()==r.x()&&a.x()+a.width()+gap==b.x()&&b.x()+b.width()==r.x()+w);
            check(calculate(r,Layout.SINGLE,2,gap).equals(r));
        }
        invalid(()->calculate(new Rect(0,0,100,100),Layout.VERTICAL,3,0));
        invalid(()->calculate(new Rect(0,0,100,100),Layout.VERTICAL,1,100));
        invalid(()->new LocalProfile(3,25565,0,2));
        invalid(()->new LocalProfile(2,0,0,2));
        invalid(()->new LocalProfile(2,25565,16,2));
        check(Layout.SINGLE.next()==Layout.HORIZONTAL&&Layout.HORIZONTAL.next()==Layout.VERTICAL&&Layout.VERTICAL.next()==Layout.DUAL_MONITOR&&Layout.DUAL_MONITOR.next()==Layout.SINGLE);
        Rect left=new Rect(-2560,-200,2560,1440), primary=new Rect(0,0,1920,1080);
        check(calculate(left,Layout.DUAL_MONITOR,2,2).equals(left));
        check(calculate(primary,Layout.DUAL_MONITOR,1,2).equals(primary));
        check(!intersects(left,primary)); check(intersects(primary,new Rect(100,100,800,600)));
        for(int count=2;count<=5;count++) for(int first=0;first<count;first++) for(int second=0;second<count;second++) {
            if(first==second) continue;
            check(monitorIndex(Layout.DUAL_MONITOR,1,first,second,count)==first);
            check(monitorIndex(Layout.DUAL_MONITOR,2,first,second,count)==second);
            check(monitorIndex(Layout.HORIZONTAL,2,first,second,count)==first);
        }
        invalid(()->monitorIndex(Layout.DUAL_MONITOR,1,0,1,1));
        invalid(()->monitorIndex(Layout.DUAL_MONITOR,2,0,0,2));
        invalid(()->monitorIndex(Layout.DUAL_MONITOR,2,1,0,1));
        invalid(()->new LocalProfile(2,25565,0,2,0,0,Layout.DUAL_MONITOR));
        invalid(()->new LocalProfile(2,25565,0,2,0,1,Layout.SINGLE));
        Path dir=Files.createTempDirectory("mct-test"), f=dir.resolve("settings.properties");
        try { check(LocalProfile.load(f).equals(new LocalProfile(1,25565,-1,2))); Files.writeString(f,"player=2\ncontroller=0\nport=25566\ngap=4\n"); check(LocalProfile.load(f).equals(new LocalProfile(2,25566,0,4))); Files.writeString(f,"player=2\nmonitor1=1\nmonitor2=0\nlayout=dual_monitor\n"); check(LocalProfile.load(f).equals(new LocalProfile(2,25565,-1,2,1,0,Layout.DUAL_MONITOR))); } finally { Files.deleteIfExists(f); Files.deleteIfExists(dir); }
        Rect right=new Rect(1920,0,2560,1440), main=new Rect(0,0,1920,1080);
        check(calculate(right,Layout.DUAL_MONITOR,2,2).equals(right));
        check(!intersects(main,right));
        check(monitorIndex(Layout.DUAL_MONITOR,1,0,1,2)==0);
        check(monitorIndex(Layout.DUAL_MONITOR,2,0,1,2)==1);
        for(float v:new float[]{Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,0f,.2f,-.2f}) {
            check(ControllerAxes.deadZone(v,.2f)==0f);
        }
        check(ControllerAxes.deadZone(5f,.2f)==1f);
        check(ControllerAxes.deadZone(-5f,.2f)==-1f);
        check(Math.abs(ControllerAxes.deadZone(.6f,.2f)-.5f)<.00001f);
        check(Math.abs(ControllerAxes.deadZone(-.6f,.2f)+.5f)<.00001f);
        check(ControllerAxes.normalize(Float.NaN)==0f);
        invalid(()->ControllerAxes.deadZone(0,1));
        invalid(()->ControllerAxes.deadZone(0,-.1f));
        invalid(()->ControllerAxes.deadZone(0,Float.NaN));
        SessionTicket ticket=SessionTicket.create(25565);
        try {
            check(ticket.state()==SessionTicket.State.WAITING);
            check(ticket.canJoin());
            check(SessionTicket.read(ticket.directory().toString(),ticket.nonce()).equals(ticket));
            try { SessionTicket.read(ticket.directory().toString(),"wrong"); throw new AssertionError("Expected rejected nonce"); }
            catch(IllegalArgumentException expected) { checks++; }
            ticket.report(SessionTicket.State.JOINED);
            check(ticket.state()==SessionTicket.State.JOINED);
            ticket.report(SessionTicket.State.LEFT);
            check(ticket.state()==SessionTicket.State.LEFT);
            invalid(()->new SessionTicket(ticket.directory(),ticket.nonce(),ticket.hostPid(),0,ticket.issuedAt()));
            invalid(()->new SessionTicket(ticket.directory(),"invalid",ticket.hostPid(),25565,ticket.issuedAt()));
            Path cmd=Files.createTempFile("mct-command-",".txt");
            try {
                Path executable=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")?"java.exe":"java").toAbsolutePath();
                Files.writeString(cmd,executable+"\n-version\n");
                check(LocalSessionManager.readCommand(cmd).equals(java.util.List.of(executable.toString(),"-version")));
                Files.writeString(cmd,executable+"\n--accessToken\n");
                try { LocalSessionManager.readCommand(cmd); throw new AssertionError("Credential option accepted"); } catch(IllegalArgumentException expected) { checks++; }
                Files.writeString(cmd,"relative.exe\n");
                try { LocalSessionManager.readCommand(cmd); throw new AssertionError("Relative executable accepted"); } catch(IllegalArgumentException expected) { checks++; }
            } finally { Files.deleteIfExists(cmd); }
        } finally { ticket.close(); }
        check(!Files.exists(ticket.directory()));
        check(!ticket.canJoin());
        var settings=new DisplaySettings(Layout.DUAL_MONITOR,0,1,2);
        check(settings.swap().first()==1 && settings.swap().second()==0);
        check(settings.nextMonitor(true,2).equals(settings.swap()));
        check(settings.nextMonitor(false,2).equals(settings.swap()));
        check(settings.nextMonitor(true,3).first()==2);
        check(settings.nextMonitor(false,3).second()==2);
        check(settings.nextMonitor(true,1).equals(settings));
        invalid(()->new DisplaySettings(Layout.VERTICAL,1,1,0));
        var local=new LocalProfile(2,25565,0,2);
        check(settings.forPlayer(local).player()==2 && settings.forPlayer(local).controller()==0);
        check(settings.withLayout(Layout.SINGLE).forPlayer(local).startLayout()==Layout.HORIZONTAL);
        Path savedDir=Files.createTempDirectory("mct-display-"), saved=savedDir.resolve("profile.properties");
        try{
            Files.writeString(saved,"custom=value\n");
            settings.swap().forPlayer(local).save(saved);
            check(LocalProfile.load(saved).equals(settings.swap().forPlayer(local)));
            check(Files.readString(saved).contains("custom=value"));
        }finally{Files.deleteIfExists(saved);Files.deleteIfExists(savedDir);}
        SessionTicket sync=SessionTicket.create(25565);
        try{
            var protocol=new DisplayProtocol(sync);
            check(protocol.latest()==null);
            var update=new DisplayProtocol.Update(1,settings);
            protocol.publish(update);
            check(protocol.latest().equals(update));
            check(!protocol.rejected(1));
            protocol.acknowledge(1,false);
            check(protocol.rejected(1));
            check(!protocol.rejected(2));
            protocol.publish(new DisplayProtocol.Update(2,settings.withLayout(Layout.SINGLE)));
            check(protocol.latest().settings().layout()==Layout.SINGLE);
            protocol.acknowledge(2,true);
            check(!protocol.rejected(2));
            Files.writeString(sync.directory().resolve("display"),"bad\n1 SINGLE 0 1 2\n");
            try{protocol.latest();throw new AssertionError("Accepted wrong nonce");}catch(java.io.IOException expected){checks++;}
        }finally{sync.close();}
        check(!Files.exists(sync.directory()));
        var kbPad=InputAssignment.empty().join(-1).join(0);
        check(kbPad.ready()&&kbPad.forPlayer(1)==-1&&kbPad.forPlayer(2)==0);
        check(kbPad.swap().equals(InputAssignment.empty().join(0).join(-1)));
        check(InputAssignment.empty().join(1).join(2).ready());
        check(!InputAssignment.empty().join(-1).join(-1).ready());
        check(!InputAssignment.empty().join(2).join(2).ready());
        check(kbPad.join(3).equals(kbPad));
        invalid(()->new InputAssignment(0,0));
        invalid(()->new InputAssignment(-2,0));
        invalid(()->InputAssignment.empty().forPlayer(1));
        invalid(()->InputAssignment.empty().join(16));
        SessionTicket inputTicket=SessionTicket.create(25565);
        try{
            inputTicket.writeInputs(kbPad);
            check(inputTicket.readInputs().equals(kbPad));
            Files.writeString(inputTicket.directory().resolve("inputs"),"wrong\n-1\n0\n");
            try{inputTicket.readInputs();throw new AssertionError("Invalid input nonce accepted");}catch(java.io.IOException expected){checks++;}
        }finally{inputTicket.close();}
        check(!Files.exists(inputTicket.directory()));
        var input=new GamepadInput();
        check(input.update(1)==0);
        check(input.update(1)==0);
        check(input.update(0)==0);
        check(input.update(1)==1);
        check(input.update(3)==2);
        check(input.update(3)==0);
        input.reset();check(input.update(3)==0);
        check(!GamepadInput.trigger(Float.NaN,true));
        check(!GamepadInput.trigger(.20f,false));
        check(GamepadInput.trigger(.20f,true));
        check(GamepadInput.trigger(.4f,false));
        check(!GamepadInput.trigger(-1f,true));
        check(GamepadInput.wrapSlot(0,-1)==8);
        check(GamepadInput.wrapSlot(8,1)==0);
        var cursorPosition=new CursorPosition();
        cursorPosition.center(320,240);check(cursorPosition.x()==160&&cursorPosition.y()==120);
        cursorPosition.move(1000,-1000,320,240);check(cursorPosition.x()==319&&cursorPosition.y()==0);
        cursorPosition.move(Double.NaN,Double.POSITIVE_INFINITY,320,240);check(cursorPosition.x()==319&&cursorPosition.y()==0);
        cursorPosition.place(20,30,10,10);check(cursorPosition.x()==9&&cursorPosition.y()==9);
        cursorPosition.place(0,0,1000,1000);
        for(int frame=0;frame<20;frame++)cursorPosition.advance(1,0,50_000_000L,1000,1000);
        check(Math.abs(cursorPosition.x()-160)<.00001);
        cursorPosition.place(0,0,1000,1000);
        for(int frame=0;frame<100;frame++)cursorPosition.advance(1,0,10_000_000L,1000,1000);
        check(Math.abs(cursorPosition.x()-160)<.00001);
        cursorPosition.place(0,0,1000,1000);
        cursorPosition.advance(1,1,50_000_000L,1000,1000);
        check(Math.abs(Math.hypot(cursorPosition.x(),cursorPosition.y())-8)<.00001);
        cursorPosition.place(0,0,1000,1000);
        cursorPosition.advance(1,0,1_000_000_000L,1000,1000);check(cursorPosition.x()==8);
        cursorPosition.advance(1,1,-1000L,1000,1000);check(cursorPosition.x()==8&&cursorPosition.y()==0);
        cursorPosition.advance(Double.NaN,Double.POSITIVE_INFINITY,10_000_000L,1000,1000);check(cursorPosition.x()==8&&cursorPosition.y()==0);
        var neutralGate=new GamepadInput.NeutralGate();
        check(!neutralGate.allow(false));check(!neutralGate.allow(false));check(neutralGate.allow(true));check(neutralGate.allow(false));
        neutralGate.reset();check(!neutralGate.allow(false));check(neutralGate.allow(true));
        var repeat=new GamepadInput.NavigationRepeat();
        int navRightMask=GamepadInput.bit(true,GamepadInput.NAV_RIGHT),confirmMask=GamepadInput.bit(true,GamepadInput.CONFIRM),navLeftMask=GamepadInput.bit(true,GamepadInput.NAV_LEFT);
        check(repeat.update(navRightMask|confirmMask)==0);
        for(int i=0;i<7;i++)check(repeat.update(navRightMask|confirmMask)==0);
        check(repeat.update(navRightMask|confirmMask)==navRightMask);
        check(repeat.update(navRightMask)==0);check(repeat.update(navRightMask)==0);check(repeat.update(navRightMask)==navRightMask);
        check(repeat.update(navLeftMask|navRightMask)==0);check(repeat.update(navLeftMask)==0);
        repeat.reset();check(repeat.update(confirmMask)==0);
        for(int i=0;i<20;i++)check(repeat.update(confirmMask)==0);
        check(InputAssignment.empty().join(1).join(-1).retain(id->id!=1).equals(InputAssignment.empty().join(-1)));
        check(InputAssignment.empty().join(1).join(2).retain(id->false).equals(InputAssignment.empty()));
        Path launchDir=Files.createTempDirectory("mct-launch-settings-");
        try{
            Path launcher=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")?"java.exe":"java");
            var command=LauncherSettings.parse(launcher.toString(),"-version|--example");
            check(command.size()==3);
            Path commandFile=launchDir.resolve("launcher.txt");
            LauncherSettings.save(commandFile,command);
            check(LocalSessionManager.readCommand(commandFile).equals(command));
            invalid(()->LauncherSettings.parse(launcher.toString(),"--accessToken|secret"));
            invalid(()->LauncherSettings.parse(launcher.toString(),"a||b"));
            var session=new LocalSessionManager();
            session.startManual(25565,InputAssignment.empty().join(-1).join(0),launchDir);
            Path sessionDir=session.ticket().directory();
            check(session.active()&&!session.joined());
            check(!session.ticket().distinctConfig(launchDir));
            check(!session.ticket().claim(launchDir));
            check(SessionTicket.discover(launchDir).stream().noneMatch(x->x.directory().equals(sessionDir)));
            session.close();check(!Files.exists(sessionDir));
            Files.deleteIfExists(commandFile);
        }finally{Files.deleteIfExists(launchDir);}
        var slotCells=java.util.List.of(new SlotNavigation.Cell(0,0,0),new SlotNavigation.Cell(1,18,0),new SlotNavigation.Cell(2,0,18),new SlotNavigation.Cell(3,18,18));
        check(SlotNavigation.move(slotCells,-1,0,0)==0);
        check(SlotNavigation.move(slotCells,0,1,0)==1);
        check(SlotNavigation.move(slotCells,0,0,1)==2);
        check(SlotNavigation.move(slotCells,3,-1,0)==2);
        check(SlotNavigation.move(slotCells,1,0,-1)==1);
        check(SlotNavigation.move(slotCells,2,0,0)==2);
        check(SlotNavigation.move(java.util.List.of(),0,1,0)==-1);
        var tuning=ControllerSettings.defaults();
        check(tuning.sensitivity()==100&&tuning.deadZone()==20&&!tuning.invertY());
        check(tuning.look(.1f,false)==0);
        check(Math.abs(tuning.look(1f,false)-35f)<.001f);
        check(tuning.toggleY().look(1f,true)==-35f);
        check(new ControllerSettings(200,40,false).nextSensitivity().sensitivity()==25);
        check(new ControllerSettings(200,40,false).nextDeadZone().deadZone()==5);
        invalid(()->new ControllerSettings(0,20,false));
        invalid(()->new ControllerSettings(100,45,false));
        var padDir=Files.createTempDirectory("mct-pad-settings-");
        try{
            var file=padDir.resolve("pad.properties");
            check(ControllerSettings.load(file).equals(tuning));
            var custom=new ControllerSettings(150,30,true);custom.save(file);
            check(ControllerSettings.load(file).equals(custom));
            Files.deleteIfExists(file);
        }finally{Files.deleteIfExists(padDir);}
        var guard=new DeviceGuard();
        check(guard.sample(0,"guid-a",false)==DeviceGuard.State.WAITING);
        check(guard.sample(0,"guid-a",true)==DeviceGuard.State.ACTIVE);
        check(guard.sample(0,"guid-a",false)==DeviceGuard.State.ACTIVE);
        check(guard.sample(0,null,false)==DeviceGuard.State.DISCONNECTED);
        check(guard.sample(0,"guid-b",true)==DeviceGuard.State.MISMATCH);
        check(guard.sample(0,"guid-a",false)==DeviceGuard.State.WAITING);
        check(guard.sample(0,"guid-a",true)==DeviceGuard.State.ACTIVE);
        check(guard.sample(1,"guid-b",true)==DeviceGuard.State.ACTIVE);
        guard.reset();check(guard.sample(1,null,false)==DeviceGuard.State.DISCONNECTED);
        check(PerformancePreset.OFF.capFps(144)==144);
        check(PerformancePreset.BALANCED.capFps(144)==60);
        check(PerformancePreset.BALANCED.capFps(30)==30);
        check(PerformancePreset.LIGHT.capChunks(16)==6);
        check(PerformancePreset.MINIMUM.capChunks(2)==2);
        check(PerformancePreset.MINIMUM.next()==PerformancePreset.OFF);
        var perfDir=Files.createTempDirectory("mct-performance-");
        try{
            var file=perfDir.resolve("perf.txt");
            check(PerformancePreset.load(file)==PerformancePreset.OFF);
            PerformancePreset.LIGHT.save(file);check(PerformancePreset.load(file)==PerformancePreset.LIGHT);
            Files.deleteIfExists(file);
        }finally{Files.deleteIfExists(perfDir);}
        var frame=new FrameStats(4);
        check(frame.snapshot().count()==0);
        frame.mark(1_000_000_000L);frame.mark(1_020_000_000L);frame.mark(1_040_000_000L);
        check(frame.snapshot().count()==2);
        check(Math.abs(frame.snapshot().fps()-50)<.0001);
        check(Math.abs(frame.snapshot().p95Ms()-20)<.0001);
        frame.mark(1_070_000_000L);frame.mark(1_080_000_000L);frame.mark(1_100_000_000L);
        check(frame.snapshot().count()==4);
        check(frame.snapshot().maxMs()==30);
        frame.mark(4_000_000_000L);check(frame.snapshot().count()==0);
        frame.reset();check(frame.snapshot().count()==0);
        System.out.println("PASS: "+checks+" assertions (geometry/settings/controller-axis math and local session file protocol)");
    }
}
