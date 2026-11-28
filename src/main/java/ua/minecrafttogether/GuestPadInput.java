package ua.minecrafttogether;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;

/** Only P2 owns the selected GLFW gamepad. P1's vanilla keyboard and mouse are untouched.
 * Require a neutral sample after menus, new devices or re-enable. Never move a virtual cursor.
 */
final class GuestPadInput {
    private int id=-1;
    private boolean armed;
    void reset(){id=-1;armed=false;}
    void suspend(){armed=false;}
    void cycle(){
        int old=id;id=-1;armed=false;
        for(int i=1;i<=16;i++){
            int n=Math.floorMod(old+i,16);
            if(GLFW.glfwJoystickIsGamepad(n)){id=n;return;}
        }
    }
    GuestMovement.Input poll(){
        if(id<0)cycle();
        if(id<0)return null;
        if(!GLFW.glfwJoystickIsGamepad(id)){armed=false;return null;}
        try(var stack=MemoryStack.stackPush()){
            var p=GLFWGamepadState.malloc(stack);
            if(!GLFW.glfwGetGamepadState(id,p)){armed=false;return null;}
            var input=GuestMovement.Input.pad(p.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X),p.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y),
                p.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_X),p.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y),
                p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_A)==GLFW.GLFW_PRESS);
            if(!armed){if(input.neutral())armed=true;return null;}
            return input;
        }
    }
    int device(){return id;}
}
