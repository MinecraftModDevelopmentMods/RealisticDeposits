package zone.moddev.mc.realisticdeposits.generation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import org.junit.jupiter.api.Test;

class CopperRuntimeProbeTest {
    @Test
    void avoidsJdkTypesRestrictedByEclipse() throws Exception {
        String source = new String(Files.readAllBytes(Paths.get(
                "src/test/java/zone/moddev/mc/realisticdeposits/generation/CopperRuntimeProbe.java")),
                StandardCharsets.UTF_8);
        assertFalse(source.contains("com.sun.management"));
    }

    @Test
    void readsTheOperatingSystemProcessCpuCounterInNanoseconds() throws Exception {
        MBeanServer cpu = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = new ObjectName(ManagementFactory.OPERATING_SYSTEM_MXBEAN_NAME);
        long before = (Long) cpu.getAttribute(name, "ProcessCpuTime");
        long actual = CopperRuntimeProbe.processCpuTime(cpu, name);
        long after = (Long) cpu.getAttribute(name, "ProcessCpuTime");
        assertTrue(before >= 0 && actual >= before && actual <= after);
    }
}
