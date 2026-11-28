package ua.minecrafttogether;

/** Sanitizes gamepad input independently of the native GLFW device and Minecraft. */
public final class ControllerAxes {
    private ControllerAxes() {}
    public static float normalize(float value) {
        if (!Float.isFinite(value)) return 0f;
        return Math.max(-1f, Math.min(1f, value));
    }
    public static float deadZone(float value, float threshold) {
        if (!Float.isFinite(threshold) || threshold < 0f || threshold >= 1f)
            throw new IllegalArgumentException("Invalid dead zone");
        float v=normalize(value);
        if (Math.abs(v)<=threshold) return 0f;
        return Math.copySign((Math.abs(v)-threshold)/(1f-threshold),v);
    }
}
