package zone.moddev.mc.realisticdeposits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Properties;

import org.junit.jupiter.api.Test;

class ProjectIdentityTest {
	@Test
	void usesStablePublicIdentity() {
		assertEquals("realisticdeposits", RealisticDeposits.MOD_ID);
		assertEquals("Realistic Deposits", RealisticDeposits.NAME);
		assertEquals("0.10.0.110021", RealisticDeposits.VERSION);
		net.minecraftforge.fml.common.Mod annotation = RealisticDeposits.class.getAnnotation(
				net.minecraftforge.fml.common.Mod.class);
		assertTrue(annotation.guiFactory().endsWith("RealisticDepositsGuiFactory"));
		assertEquals("required-after:orespawn@[4.1.8.110021,5.0.0)", annotation.dependencies());
	}

	@Test
	void pinsThePublishedOreSpawnRelease() throws IOException {
		Properties properties = new Properties();

		try (InputStream input = Files.newInputStream(Paths.get("gradle.properties"))) {
			properties.load(input);
		}

		assertEquals("4.1.8.110021", properties.getProperty("orespawn_version"));
		assertEquals("[4.1.8.110021,5.0.0)", properties.getProperty("orespawn_version_range"));
		assertEquals("245586", properties.getProperty("orespawn_curse_project_id"));
		assertEquals("10228751", properties.getProperty("orespawn_curse_file_id"));
		assertEquals("09FADC5635633CA45B6C79E8EDB0B5857E72BA4A46CB34BBD802686CAC21B1D2",
				properties.getProperty("orespawn_sha256"));
	}
}
