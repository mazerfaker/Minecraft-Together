package ua.minecrafttogether;
import org.slf4j.LoggerFactory;

/** Local Minecraft log only. Fixed event codes; no paths, arguments, usernames or tokens. */
final class SessionDiagnostics {
    enum Event { HOST_WAIT_MANUAL, HOST_WAIT_LAUNCH, GUEST_CLAIM, GUEST_CONNECT, GUEST_JOINED, HOST_JOINED, GUEST_LEFT, HOST_ENDED, HOST_LOST, GUEST_EXITED, TIMEOUT, CONNECT_FAILED, DISPLAY_ACK, DISPLAY_REJECTED, PROTOCOL_ERROR, FOCUS_REQUEST, CANCELLED }
    static void record(Event event){LoggerFactory.getLogger("Minecraft Together").info("[MCT] {}",event.name());}
}
