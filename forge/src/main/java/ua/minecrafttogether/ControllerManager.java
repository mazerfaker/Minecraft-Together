package ua.minecrafttogether;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;

/** Experimental movement only; no synthetic OS input and no GUI navigation. */
final class ControllerManager {
    private boolean owned;
    private KeyMapping[] keys(Minecraft c) { var o=c.options; return new KeyMapping[]{o.keyUp,o.keyDown,o.keyLeft,o.keyRight,o.keyJump,o.keyShift,o.keySprint}; }
    void release(Minecraft c) { if (owned) { for (var k:keys(c)) k.setDown(false); owned=false; } }
    void tick(Minecraft c, LocalProfile p, boolean active) {
        int id=p.controller();
        if (!active || id<0 || c.player==null || c.screen!=null || !GLFW.glfwJoystickIsGamepad(id)) { release(c); return; }
        try (MemoryStack s=MemoryStack.stackPush()) {
            var state=GLFWGamepadState.malloc(s);
            if (!GLFW.glfwGetGamepadState(id,state)) { release(c); return; }
            float x=ControllerAxes.normalize(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X)), y=ControllerAxes.normalize(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y));
            boolean[] values={y<-.25f,y>.25f,x<-.25f,x>.25f,state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_A)==GLFW.GLFW_PRESS,state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_B)==GLFW.GLFW_PRESS,state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB)==GLFW.GLFW_PRESS};
            var keys=keys(c); for (int i=0;i<keys.length;i++) keys[i].setDown(values[i]);
            owned=true;
            c.player.turn(axis(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_X))*35,axis(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y))*35);
        }
    }
    static float axis(float v) { return ControllerAxes.deadZone(v,.20f); }
}
