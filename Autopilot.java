package pl.lodka;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;
import net.fabricmc.loader.api.FabricLoader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Autopilot implements ClientModInitializer {
    private final List<Vec3d> path = new ArrayList<>();
    private boolean recording, driving;
    private int index, ticks;
    private float lastYaw;
    private Vec3d lastPos;

    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("lodka-trasa.txt");

    @Override
    public void onInitializeClient() {
        load();
        KeyBinding rec = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("Nagrywaj okrazenie", GLFW.GLFW_KEY_R, "Lodka"));
        KeyBinding play = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("Autopilot", GLFW.GLFW_KEY_P, "Lodka"));

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (mc.player == null) { recording = driving = false; return; }
            boolean r = rec.wasPressed(), p = play.wasPressed();
            if (!(mc.player.getVehicle() instanceof AbstractBoatEntity boat)) {
                if (driving) stop(mc);
                if (r || p) say(mc, "Najpierw wsiadz do lodki");
                return;
            }
            if (r) {
                if (driving) stop(mc);
                recording = !recording;
                if (recording) path.clear();
                if (recording) say(mc, "Nagrywam...");
                else say(mc, save() ? "Zapisano: " + time(path.size()) : "Blad zapisu trasy");
            }
            if (p) {
                if (driving) { stop(mc); say(mc, "Autopilot OFF"); }
                else if (recording || path.size() < 40) say(mc, "Najpierw nagraj okrazenie");
                else {
                    driving = true;
                    index = nearest(boat.getPos(), 0, path.size());
                    ticks = 0;
                    lastYaw = boat.getYaw();
                    lastPos = boat.getPos();
                    say(mc, "Autopilot ON");
                }
            }
            if (recording) path.add(boat.getPos());
            if (driving) drive(mc, boat);
        });
    }

    private boolean save() {
        List<String> lines = new ArrayList<>();
        for (Vec3d v : path) lines.add(v.x + ";" + v.y + ";" + v.z);
        try {
            Files.write(file, lines);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                String[] a = line.split(";");
                path.add(new Vec3d(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
            }
        } catch (IOException | RuntimeException e) {
            path.clear();
        }
    }

    private void drive(MinecraftClient mc, AbstractBoatEntity boat) {
        Vec3d pos = boat.getPos();
        int n = path.size();
        int next = nearest(pos, index, 30);
        ticks++;
        // przejscie z konca trasy na poczatek = nowe okrazenie
        if (next < index && index - next > n / 2) {
            say(mc, "Okrazenie: " + time(ticks));
            ticks = 0;
        }
        index = next;
        if (path.get(index).distanceTo(pos) > 8) {
            stop(mc);
            say(mc, "Za daleko od trasy, autopilot OFF");
            return;
        }
        double speed = pos.distanceTo(lastPos); // bloki na tick
        Vec3d target = path.get((index + 6 + (int) (speed * 3)) % n);
        float wanted = (float) Math.toDegrees(Math.atan2(-(target.x - pos.x), target.z - pos.z));
        float turnRate = MathHelper.wrapDegrees(boat.getYaw() - lastYaw);
        // odejmujemy obrot z rozpedu, zeby lodka nie wezykowala
        float error = MathHelper.wrapDegrees(wanted - boat.getYaw()) - turnRate * 4;
        lastYaw = boat.getYaw();
        lastPos = pos;

        mc.options.rightKey.setPressed(error > 4);
        mc.options.leftKey.setPressed(error < -4);
        mc.options.forwardKey.setPressed(Math.abs(error) < 70 || speed < 0.2);
    }

    private int nearest(Vec3d pos, int from, int count) {
        int best = from;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int j = (from + i) % path.size();
            double d = path.get(j).squaredDistanceTo(pos);
            if (d < bestDist) { bestDist = d; best = j; }
        }
        return best;
    }

    private void stop(MinecraftClient mc) {
        driving = false;
        mc.options.forwardKey.setPressed(false);
        mc.options.leftKey.setPressed(false);
        mc.options.rightKey.setPressed(false);
    }

    private static String time(int t) { return String.format("%.2f s", t / 20.0); }

    private static void say(MinecraftClient mc, String s) {
        mc.player.sendMessage(Text.literal(s), true);
    }
}
