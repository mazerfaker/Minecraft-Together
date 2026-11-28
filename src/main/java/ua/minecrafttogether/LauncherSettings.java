package ua.minecrafttogether;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/** Explicit executable/arguments only. No shell, token extraction or identity changes. */
final class LauncherSettings {
    static List<String> parse(String executable,String arguments){
        var command=new ArrayList<String>();
        command.add(executable.strip());
        if(!arguments.isBlank())for(String arg:arguments.split("\\|",-1)){
            if(arg.isBlank())throw new IllegalArgumentException("Empty launcher argument");
            command.add(arg.strip());
        }
        return LocalSessionManager.validateCommand(command);
    }
    static void save(Path file,List<String> command) throws IOException{
        var checked=LocalSessionManager.validateCommand(command);
        for(String arg:checked)if(arg.contains("\n")||arg.contains("\r")||arg.startsWith("#")||arg.contains("|"))
            throw new IllegalArgumentException("Unsupported launcher argument");
        Path tmp=Files.createTempFile(file.toAbsolutePath().getParent(),"mct-launch-",".tmp");
        try{
            Files.write(tmp,checked);
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
