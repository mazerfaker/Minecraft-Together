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
    private int previousActions,edges;
    boolean attackHeld(){return armed&&(previousActions&8)!=0;}
    int takeEdges(){int value=edges;edges=0;return value;}
    void reset(){id=-1;suspend();}
    void suspend(){armed=false;edges=0;previousActions=0;}
    void cycle(){
        int old=id;id=-1;suspend();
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
                p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_A)==GLFW.GLFW_PRESS).modes(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB)==GLFW.GLFW_PRESS,p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB)==GLFW.GLFW_PRESS);
            int actions=(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER)==GLFW.GLFW_PRESS?1:0)|(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER)==GLFW.GLFW_PRESS?2:0)|(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN)==GLFW.GLFW_PRESS?4:0)|(p.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER)>.35f?8:0)|(p.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER)>.35f?16:0)
                |(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_Y)==GLFW.GLFW_PRESS?32:0)|(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_B)==GLFW.GLFW_PRESS?64:0)
                |(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT)==GLFW.GLFW_PRESS?128:0)|(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT)==GLFW.GLFW_PRESS?256:0)
                |(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP)==GLFW.GLFW_PRESS?512:0)|(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_A)==GLFW.GLFW_PRESS?1024:0)|(p.buttons(GLFW.GLFW_GAMEPAD_BUTTON_X)==GLFW.GLFW_PRESS?2048:0);
            if(!armed){if(input.neutral()&&actions==0){armed=true;previousActions=0;}return null;}
            edges=actions&~previousActions;previousActions=actions;
            return input;
        }
    }
    int device(){return id;}
}
