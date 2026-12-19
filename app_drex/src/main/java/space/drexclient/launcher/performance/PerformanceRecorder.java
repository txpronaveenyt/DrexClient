package space.drexclient.launcher.performance;

import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import git.artdeell.drexexec.DrexExec;
import space.drexclient.launcher.instances.Instance;

public final class PerformanceRecorder {
    private final Instance profile;
    private final ScheduledExecutorService sampler = Executors.newSingleThreadScheduledExecutor();
    private final int coreCount = Math.max(1, Runtime.getRuntime().availableProcessors());
    private final int allocation;
    private final String configuredRenderer;
    private final long startedAt = System.currentTimeMillis();

    private boolean active;
    private boolean closed;
    private long previousTime, previousFrames, previousCpu;
    private long frameCount, measuredMs, cpuMs, lastSavedMs, lastRamMs;
    private double peakFps, lowFps = Double.POSITIVE_INFINITY, peakCpu, ramSum, peakRam;
    private int ramSamples;
    private int resolution;
    private String gameVersion, renderer;
    private boolean changedConfiguration;

    public PerformanceRecorder(Instance profile, String version, String renderer, int resolution,
                               int allocation) {
        this.profile = profile;
        gameVersion = version;
        this.renderer = renderer;
        configuredRenderer = profile.getLaunchRenderer();
        this.resolution = resolution;
        this.allocation = allocation;
        sampler.scheduleWithFixedDelay(this::sample, 1, 1, TimeUnit.SECONDS);
    }

    public synchronized void setGameplayActive(boolean enabled, String version, String renderer, int resolution) {
        if (closed) return;
        if (enabled) {
            if (measuredMs > 0 && (!this.renderer.equals(renderer) || this.resolution != resolution)) {
                changedConfiguration = true;
            }
            this.gameVersion = version;
            this.renderer = renderer;
            this.resolution = resolution;
        }
        if (active == enabled) return;
        active = enabled;
        previousTime = 0;
        if (!enabled) sampler.execute(this::flush);
    }

    private synchronized void sample() {
        if (!active || closed) return;
        long now = SystemClock.elapsedRealtime();
        long frames = DrexExec.presentedFrames();
        long cpu = Process.getElapsedCpuTime();
        if (previousTime != 0) {
            long elapsed = now - previousTime;
            long rendered = frames - previousFrames;
            if (elapsed > 0 && elapsed <= 3000 && rendered >= 0 && cpu >= previousCpu) {
                if (rendered > 0 || frameCount > 0) {
                    measuredMs += elapsed;
                    frameCount += rendered;
                    cpuMs += cpu - previousCpu;
                    double fps = 1000.0 * rendered / elapsed;
                    peakFps = Math.max(peakFps, fps);
                    lowFps = Math.min(lowFps, fps);
                    peakCpu = Math.max(peakCpu, cpuPercent(cpu - previousCpu, elapsed));
                    if (ramSamples == 0 || now - lastRamMs >= 5000) {
                        Debug.MemoryInfo memory = new Debug.MemoryInfo();
                        Debug.getMemoryInfo(memory);
                        double ramMb = memory.getTotalPss() / 1024.0;
                        lastRamMs = now;
                        if (ramMb > 0) {
                            ramSum += ramMb;
                            peakRam = Math.max(peakRam, ramMb);
                            ramSamples++;
                        }
                    }
                    if (measuredMs - lastSavedMs >= 8000) flush();
                }
            }
        }
        previousTime = now;
        previousFrames = frames;
        previousCpu = cpu;
    }

    private double cpuPercent(long cpuTime, long elapsed) {
        return Math.min(100, 100.0 * cpuTime / (elapsed * coreCount));
    }

    public synchronized void flush() {
        if (measuredMs < 2000 || frameCount == 0 || measuredMs == lastSavedMs) return;
        try {
            JSONObject report = new JSONObject()
                    .put("startedAt", startedAt)
                    .put("activeMs", measuredMs)
                    .put("fps", 1000.0 * frameCount / measuredMs)
                    .put("peakFps", peakFps)
                    .put("lowFps", lowFps)
                    .put("frameMs", (double) measuredMs / frameCount)
                    .put("cpu", cpuPercent(cpuMs, measuredMs))
                    .put("peakCpu", peakCpu)
                    .put("ram", ramSamples == 0 ? JSONObject.NULL : ramSum / ramSamples)
                    .put("peakRam", ramSamples == 0 ? JSONObject.NULL : peakRam)
                    .put("version", gameVersion)
                    .put("profileVersion", profile.versionId)
                    .put("configuredRenderer", configuredRenderer)
                    .put("renderer", renderer)
                    .put("resolution", resolution)
                    .put("allocation", allocation)
                    .put("mixed", changedConfiguration);
            if (PerformanceReport.save(profile, report)) lastSavedMs = measuredMs;
        } catch (JSONException e) {
            Log.w("DrexPerformance", "Could not summarize the last session", e);
        }
    }

    public synchronized void close() {
        if (closed) return;
        closed = true;
        sampler.execute(this::flush);
        sampler.shutdown();
    }
}
