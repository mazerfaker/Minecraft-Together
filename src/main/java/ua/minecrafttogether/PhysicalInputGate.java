package ua.minecrafttogether;

import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.*;

/** Client-window-local callback filter; never sends OS input or touches another window. */
final class PhysicalInputGate {
    private long window;
    private GLFWKeyCallback oldKey,key;
    private GLFWMouseButtonCallback oldButton,button;
    private GLFWCursorPosCallback oldCursor,cursor;
    private GLFWScrollCallback oldScroll,scroll;
    private GLFWCharCallback oldChar,character;
    private boolean blocking;
    void update(Minecraft c, boolean block) {
        if(block==blocking)return;
        // Install once after vanilla has initialized the window callbacks. Keep delegates alive.
        if(block && window==0) {
            window=c.getWindow().handle();
            key=GLFWKeyCallback.create((w,k,s,a,m)->{if(!blocking&&oldKey!=null)oldKey.invoke(w,k,s,a,m);});
            oldKey=GLFW.glfwSetKeyCallback(window,key);
            button=GLFWMouseButtonCallback.create((w,b,a,m)->{if(!blocking&&oldButton!=null)oldButton.invoke(w,b,a,m);});
            oldButton=GLFW.glfwSetMouseButtonCallback(window,button);
            cursor=GLFWCursorPosCallback.create((w,x,y)->{if(!blocking&&oldCursor!=null)oldCursor.invoke(w,x,y);});
            oldCursor=GLFW.glfwSetCursorPosCallback(window,cursor);
            scroll=GLFWScrollCallback.create((w,x,y)->{if(!blocking&&oldScroll!=null)oldScroll.invoke(w,x,y);});
            oldScroll=GLFW.glfwSetScrollCallback(window,scroll);
            character=GLFWCharCallback.create((w,ch)->{if(!blocking&&oldChar!=null)oldChar.invoke(w,ch);});
            oldChar=GLFW.glfwSetCharCallback(window,character);
        }
        KeyMapping.releaseAll();
        blocking=block;
        c.mouseHandler.setIgnoreFirstMove();
    }
    // Leave the installed delegates in pass-through mode after a session. Vanilla owns window teardown.
}
