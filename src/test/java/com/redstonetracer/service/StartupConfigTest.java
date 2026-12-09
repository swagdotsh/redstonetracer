package com.redstonetracer.service;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.CodecTestUtil;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class StartupConfigTest {
	@Test
	void configOnlyDropsIdentityAndRuntime() {
		CompoundTag full = new CompoundTag();
		full.putString("Hostname", "R1");
		full.putString("Mac", "0200.0000.0001");
		full.putString("Links", "x");
		full.putString("DhcpBindings", "b");
		full.putBoolean("StartupTracked", true);
		CompoundTag config = StartupConfig.configOnly(full);
		assertEquals(List.of("Hostname"), List.copyOf(config.keySet()));
	}

	@Test
	void errDisabledIsNotConfig() {
		CompoundTag port = new CompoundTag();
		port.putInt("Port", 3);
		port.putBoolean("Enabled", true);
		port.putBoolean("ErrDisabled", true);
		ListTag list = new ListTag();
		list.add(port);
		CompoundTag full = new CompoundTag();
		full.put("PortSecurity", list);
		CompoundTag stp = new CompoundTag();
		stp.putString("Mode", "pvst");
		stp.put("Tripped", new ListTag());
		full.put("Stp", stp);
		CompoundTag config = StartupConfig.configOnly(full);
		CompoundTag scrubbed = config.getListOrEmpty("PortSecurity").getCompoundOrEmpty(0);
		assertFalse(scrubbed.contains("ErrDisabled"));
		assertTrue(scrubbed.getBooleanOr("Enabled", false));
		assertFalse(config.getCompoundOrEmpty("Stp").contains("Tripped"));
		assertTrue(full.getListOrEmpty("PortSecurity").getCompoundOrEmpty(0).contains("ErrDisabled"), "the device's own data isn't changed");
	}

	@Test
	void reloadKeepsCablesAndOwner() {
		CompoundTag full = new CompoundTag();
		full.putString("Hostname", "R1");
		full.putString("Links", "x");
		full.putString("Owner", "u");
		full.putInt("PortLayout", 2);
		CompoundTag kept = StartupConfig.withoutConfig(full);
		assertFalse(kept.contains("Hostname"));
		assertTrue(kept.contains("Links"));
		assertTrue(kept.contains("Owner"));
		assertTrue(kept.contains("PortLayout"));
	}

	@Test
	void cdpSavesAndLoads() {
		Cdp cdp = new Cdp();
		assertTrue(cdp.isDefault());
		cdp.setEnabled(4, false);
		assertFalse(cdp.enabledOn(4));
		assertTrue(cdp.enabledOn(5));
		cdp.setRun(false);
		assertFalse(cdp.enabledOn(5));
		Cdp loaded = new Cdp();
		loaded.load(CodecTestUtil.roundTrip(Cdp.Saved.CODEC, cdp.save()));
		assertFalse(loaded.runs());
		assertTrue(loaded.disabledOn(4));
		Cdp old = new Cdp();
		old.load(CodecTestUtil.parse(Cdp.Saved.CODEC, "{}"));
		assertTrue(old.isDefault());
	}
}
