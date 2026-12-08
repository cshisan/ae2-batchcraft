package org.ae2bc.test;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.junit.jupiter.engine.JupiterTestEngine;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.core.LauncherConfig;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;
import org.junit.platform.reporting.legacy.xml.LegacyXmlReportGeneratingListener;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;

/* Forge 1.20.1 没有 JUnit 开发启动目标，在完整客户端加载后执行同一套回归用例。 */
@Mod.EventBusSubscriber(modid = "ae2_batchcraft", value = Dist.CLIENT)
public final class ForgeTestRunner {
    private static boolean started;

    private ForgeTestRunner() {
    }

    /* 客户端资源与注册表完成加载后串行执行测试并返回构建退出码。 */
    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (ForgeTestRunner.started || event.phase != TickEvent.Phase.END) {
            return;
        }
        ForgeTestRunner.started = true;
        int exitCode = 1;
        try {
            Path results = Path.of(System.getProperty("ae2bc.test.results"));
            Files.createDirectories(results);
            SummaryGeneratingListener summary = new SummaryGeneratingListener();
            Launcher launcher = LauncherFactory.create(LauncherConfig.builder()
                    .enableTestEngineAutoRegistration(false)
                    .addTestEngines(new JupiterTestEngine())
                    .build());
            launcher.registerTestExecutionListeners(summary,
                    new LegacyXmlReportGeneratingListener(results, new PrintWriter(System.err, true)));
            launcher.execute(LauncherDiscoveryRequestBuilder.request()
                    .selectors(DiscoverySelectors.selectPackage("org.ae2bc"))
                    .configurationParameter("junit.jupiter.execution.parallel.enabled", "false")
                    .build());
            TestExecutionSummary outcome = summary.getSummary();
            try (PrintWriter report = new PrintWriter(Files.newBufferedWriter(results.resolve("summary.txt")))) {
                outcome.printTo(report);
                outcome.printFailuresTo(report);
            }
            outcome.printTo(new PrintWriter(System.out, true));
            outcome.printFailuresTo(new PrintWriter(System.out, true));
            if (outcome.getTestsFoundCount() > 0 && outcome.getTotalFailureCount() == 0
                    && outcome.getTestsAbortedCount() == 0 && outcome.getTestsSkippedCount() == 0) {
                exitCode = 0;
            }
        } catch (IOException | RuntimeException exception) {
            exception.printStackTrace();
        }
        System.exit(exitCode);
    }
}
