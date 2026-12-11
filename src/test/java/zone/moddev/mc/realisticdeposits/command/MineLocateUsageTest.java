package zone.moddev.mc.realisticdeposits.command;

import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class MineLocateUsageTest {
    @Test void rootUsageAdvertisesTheReadOnlyLocator() {
        assertTrue(new RealisticDepositsCommand().getUsage(null).contains("locate"));
    }
}
