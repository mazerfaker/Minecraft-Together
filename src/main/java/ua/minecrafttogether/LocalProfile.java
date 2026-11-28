package ua.minecrafttogether;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;

/** Local settings only; identity and authentication remain with Minecraft. */
public record LocalProfile(int player, int port, int controller, int gap, int monitor1, int monitor2, ViewportManager.Layout startLayout) {
    public LocalProfile(int player, int port, int controller, int gap) {
        this(player, port, controller, gap, 0, 1, ViewportManager.Layout.HORIZONTAL);
    }
    public LocalProfile {
        if (player < 1 || player > 2 || port < 1024 || port > 65535 || controller < -1 || controller > 15 || gap < 0 || gap > 32 || monitor1 < 0 || monitor2 < 0 || monitor1 == monitor2 || startLayout == null || startLayout == ViewportManager.Layout.SINGLE)
            throw new IllegalArgumentException("Invalid Minecraft Together settings");
    }
    public static LocalProfile load(Path file) throws IOException {
        if (!Files.exists(file)) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "# Separate game directories required. Restart after editing.\nplayer=1\nport=25565\ncontroller=-1\ngap=2\nmonitor1=0\nmonitor2=1\nlayout=HORIZONTAL\n", StandardOpenOption.CREATE_NEW);
        }
        Properties p = new Properties();
        try (var reader = Files.newBufferedReader(file)) { p.load(reader); }
        return new LocalProfile(Integer.parseInt(p.getProperty("player","1")), Integer.parseInt(p.getProperty("port","25565")), Integer.parseInt(p.getProperty("controller","-1")), Integer.parseInt(p.getProperty("gap","2")), Integer.parseInt(p.getProperty("monitor1","0")), Integer.parseInt(p.getProperty("monitor2","1")), ViewportManager.Layout.valueOf(p.getProperty("layout","HORIZONTAL").strip().toUpperCase(java.util.Locale.ROOT)));
    }
}
