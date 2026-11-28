package ua.minecrafttogether;
import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

/** Per-instance preferences, independent of device ownership. */
record ControllerSettings(int sensitivity,int deadZone,boolean invertY) {
    ControllerSettings {
        if(sensitivity<25||sensitivity>200||sensitivity%25!=0||deadZone<5||deadZone>40||deadZone%5!=0)
            throw new IllegalArgumentException("Invalid controller settings");
    }
    static ControllerSettings defaults(){return new ControllerSettings(100,20,false);}
    ControllerSettings nextSensitivity(){return new ControllerSettings(sensitivity==200?25:sensitivity+25,deadZone,invertY);}
    ControllerSettings nextDeadZone(){return new ControllerSettings(sensitivity,deadZone==40?5:deadZone+5,invertY);}
    ControllerSettings toggleY(){return new ControllerSettings(sensitivity,deadZone,!invertY);}
    float look(float value,boolean vertical){return ControllerAxes.deadZone(value,deadZone/100f)*35f*sensitivity/100f*(vertical&&invertY?-1:1);}
    float movement(float value){return ControllerAxes.deadZone(value,deadZone/100f);}
    static ControllerSettings load(Path file)throws IOException{
        if(!Files.exists(file))return defaults();
        var p=new Properties();
        try(var reader=Files.newBufferedReader(file)){p.load(reader);}
        return new ControllerSettings(Integer.parseInt(p.getProperty("sensitivity","100")),Integer.parseInt(p.getProperty("deadZone","20")),Boolean.parseBoolean(p.getProperty("invertY","false")));
    }
    void save(Path file)throws IOException{
        var p=new Properties();
        p.setProperty("sensitivity",Integer.toString(sensitivity));
        p.setProperty("deadZone",Integer.toString(deadZone));
        p.setProperty("invertY",Boolean.toString(invertY));
        Files.createDirectories(file.toAbsolutePath().getParent());
        var tmp=Files.createTempFile(file.toAbsolutePath().getParent(),"mct-pad-",".tmp");
        try{
            try(var writer=Files.newBufferedWriter(tmp)){p.store(writer,"Minecraft Together controller preferences");}
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
