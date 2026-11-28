package ua.minecrafttogether;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.*;
import java.util.List;

/** Windows readers or filesystem scanners can temporarily deny rename/delete.
 * Retry only sharing-related AccessDeniedException, with a bounded delay.
 * Never write directly into a published message.
 */
final class SessionFiles {
    @FunctionalInterface interface IO<T>{T run()throws IOException;}
    static <T> T retry(IO<T> operation)throws IOException{
        for(int attempt=0;;attempt++){
            try{return operation.run();}
            catch(AccessDeniedException e){
                if(attempt>=7)throw e;
                try{Thread.sleep(5L*(attempt+1));}
                catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                    var failure=new InterruptedIOException("Interrupted session file operation");
                    failure.initCause(interrupted);throw failure;
                }
            }
        }
    }
    static void replace(Path source,Path target)throws IOException{
        retry(()->{
            try{Files.move(source,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(source,target,StandardCopyOption.REPLACE_EXISTING);}
            return null;
        });
    }
    static void delete(Path file)throws IOException{retry(()->Files.deleteIfExists(file));}
    static List<String> read(Path file,int max)throws IOException{
        return retry(()->{
            try{
                if(Files.size(file)>max)throw new IOException("Session message too large");
                return Files.readAllLines(file);
            }catch(NoSuchFileException e){return null;}
        });
    }
}
