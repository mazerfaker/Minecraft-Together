package ua.minecrafttogether;
import java.nio.file.*;
public final class LocalGuestTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Local guest check "+count);}
    private static void invalid(Runnable r){try{r.run();}catch(IllegalArgumentException e){count++;return;}throw new AssertionError("Invalid profile accepted");}
    public static void main(String[] args)throws Exception{
        check(LocalGuestProfile.validName("Player2"));
        check(LocalGuestProfile.validName("abc"));
        check(LocalGuestProfile.validName("abcdefghijklmnop"));
        check(!LocalGuestProfile.validName("ab"));
        check(!LocalGuestProfile.validName("abcdefghijklmnopq"));
        check(!LocalGuestProfile.validName("Player 2"));
        check(!LocalGuestProfile.validName(null));
        invalid(()->LocalGuestProfile.select("PLAYER1","Player1",null));
        var a=LocalGuestProfile.select("Player2","Player1",null);
        check(a.localId()!=null);
        check(LocalGuestProfile.select("player2","Player1",a).localId().equals(a.localId()));
        check(!LocalGuestProfile.select("Player3","Player1",a).localId().equals(a.localId()));
        var dir=Files.createTempDirectory("mct-local-profile-");
        var file=dir.resolve("p2.txt");
        try{
            check(LocalGuestProfile.load(file)==null);
            a.save(file);check(LocalGuestProfile.load(file).equals(a));
            Files.writeString(file,"bad name\ninvalid\n");
            try{LocalGuestProfile.load(file);throw new AssertionError("Invalid file accepted");}catch(java.io.IOException expected){count++;}
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("PASS: "+count+" local guest profile assertions");
    }
}
