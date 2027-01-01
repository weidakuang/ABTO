package com.abto.client;

import com.sun.management.OperatingSystemMXBean;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import java.lang.management.ManagementFactory;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.InputEvent;
import org.lwjgl.glfw.GLFW;

public final class GameMonitor {
    private static final OperatingSystemMXBean OS =
        ManagementFactory.getOperatingSystemMXBean() instanceof OperatingSystemMXBean bean ? bean : null;
    private static boolean enabled = Boolean.parseBoolean(System.getProperty("abto.hud", "true"));
    private static long last, cpu, rx, tx;
    private static Meter previous;
    private static String fps, load, heap, down, up;
    private static int width, split, loadX;

    private GameMonitor() {}

    static void register() {
        AddGuiOverlayLayersEvent.BUS.addListener(e -> e.getLayeredDraw().add(
            Identifier.fromNamespaceAndPath("abto", "monitor"), GameMonitor::draw));
        InputEvent.Key.BUS.addListener(e -> {
            if (e.getKey() == GLFW.GLFW_KEY_F8 && e.getAction() == GLFW.GLFW_PRESS && e.getModifiers() == 0
                    && playing(Minecraft.getInstance())) {
                enabled = !enabled;
                last = 0;
            }
        });
    }

    private static boolean playing(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.gui.screen() == null;
    }

    public static boolean visible(Minecraft mc) {
        return enabled && playing(mc) && !mc.gui.hud.isHidden() && !mc.getDebugOverlay().showDebugScreen();
    }

    private static final class Meter extends ChannelDuplexHandler {
        volatile long received, sent;

        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
            if (msg instanceof ByteBuf buf) received += buf.readableBytes();
            ctx.fireChannelRead(msg);
        }

        @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
            if (msg instanceof ByteBuf buf) sent += buf.readableBytes();
            ctx.write(msg, promise);
        }
    }

    private static Meter meter(Minecraft mc) {
        var listener = mc.getConnection();
        if (listener == null || listener.getConnection().isMemoryConnection()) return null;
        Channel channel = listener.getConnection().channel();
        if (channel == null || !channel.isActive()) return null;
        var pipeline = channel.pipeline();
        var meter = pipeline.get(Meter.class);
        if (meter == null) {
            meter = new Meter();
            pipeline.addFirst("abto_wire_meter", meter);
        }
        return meter;
    }

    private static String rate(long bytes, long elapsed) {
        double value = bytes * 1e9 / elapsed;
        if (value < 1000) return Math.round(value) + " B/s";
        if (value < 1e6) return String.format(Locale.ROOT, "%.1f kB/s", value / 1000);
        return String.format(Locale.ROOT, "%.2f MB/s", value / 1e6);
    }

    private static void sample(Minecraft mc, long now) {
        var meter = meter(mc);
        var runtime = Runtime.getRuntime();
        long elapsed = now - last;
        long process = OS == null ? -1 : OS.getProcessCpuTime();
        long received = meter == null ? 0 : meter.received;
        long sent = meter == null ? 0 : meter.sent;
        boolean valid = last != 0 && elapsed < 3_000_000_000L;
        boolean connected = valid && meter != null && meter == previous;
        down = "DN " + (connected ? rate(received - rx, elapsed) : "--");
        up = "UP " + (connected ? rate(sent - tx, elapsed) : "--");
        fps = mc.getFps() + " FPS";
        ProcessMetrics.refresh();
        double gpu = ProcessMetrics.gpuLoad();
        if (!(gpu > 0)) gpu = mc.getGpuUtilization();
        load = "CPU " + (valid && cpu >= 0 && process >= cpu ?
            Math.min(100, Math.round(100.0 * (process - cpu) / elapsed / runtime.availableProcessors())) + "%" : "--")
            + "   GPU " + (gpu > 0 && Double.isFinite(gpu) ? Math.round(gpu) + "%" : "--");
        long used = runtime.totalMemory() - runtime.freeMemory();
        long rss = ProcessMetrics.residentBytes();
        long physical = OS == null ? 0 : OS.getTotalMemorySize();
        heap = (rss > 0 && physical > 0 ? String.format(Locale.ROOT, "RAM %.2f GiB %d%%", rss / 1073741824.0,
            Math.round(100.0 * rss / physical)) : "RAM --")
            + "   HEAP " + Math.round(100.0 * used / runtime.maxMemory()) + "%";
        split = Math.max(80, mc.font.width(down) + 10);
        width = Math.max(168, Math.max(mc.font.width(heap), Math.max(split + mc.font.width(up),
            mc.font.width(fps) + 12 + mc.font.width(load))));
        loadX = 12 + width - mc.font.width(load);
        last = now;
        cpu = process;
        rx = received;
        tx = sent;
        previous = meter;
    }

    private static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        if (!visible(mc)) return;
        long now = System.nanoTime();
        if (last == 0 || now - last >= 500_000_000L) sample(mc, now);
        g.fill(5, 5, width + 17, 44, 0xb30b1420);
        g.fill(5, 5, 7, 44, 0xff47d8b3);
        g.text(mc.font, fps, 12, 10, 0xff6cf1c6, false);
        g.text(mc.font, load, loadX, 10, 0xfff5f9ff, false);
        g.text(mc.font, heap, 12, 21, 0xffccdae9, false);
        g.text(mc.font, down, 12, 32, 0xff83cdff, false);
        g.text(mc.font, up, 12 + split, 32, 0xffffca80, false);
    }
}
