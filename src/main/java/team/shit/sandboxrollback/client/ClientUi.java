package team.shit.sandboxrollback.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public final class ClientUi {
    private static boolean menuDown = false;

    private ClientUi() {
    }

    public static boolean menuPressed() {
        Minecraft mc = Minecraft.getInstance();
        boolean down = false;
        try {
            Method one = InputConstants.class.getMethod("isKeyDown", int.class);
            down = (Boolean) one.invoke(null, InputConstants.KEY_R);
        } catch (Exception ignored) {
            try {
                Method two = InputConstants.class.getMethod("isKeyDown",
                        com.mojang.blaze3d.platform.Window.class, int.class);
                down = (Boolean) two.invoke(null, mc.getWindow(), InputConstants.KEY_R);
            } catch (Exception ignored2) {
            }
        }
        boolean pressed = down && !menuDown;
        menuDown = down;
        return pressed;
    }

    public static void sendCommand(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(command);
        }
    }

    public static Screen currentScreen() {
        Minecraft mc = Minecraft.getInstance();
        try {
            Field field = Minecraft.class.getField("screen");
            return (Screen) field.get(mc);
        } catch (Exception ignored) {
        }
        try {
            Object gui = Minecraft.class.getField("gui").get(mc);
            Method method = gui.getClass().getMethod("screen");
            return (Screen) method.invoke(gui);
        } catch (Exception ignored) {
        }
        return null;
    }

    public static void openScreen(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        for (String name : new String[]{"setScreenAndShow", "setScreen"}) {
            try {
                Method method = Minecraft.class.getMethod(name, Screen.class);
                method.invoke(mc, screen);
                return;
            } catch (Exception ignored) {
            }
        }
    }
}
